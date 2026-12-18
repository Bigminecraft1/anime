package com.animenews.app

import android.content.Context
import android.text.Html
import android.util.Xml
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import org.json.JSONArray
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Locale

data class NewsItem(
    val title: String,
    val summary: String,
    val link: String,
    val date: Long,
    val source: String,
    val category: String,
)

object NewsRepo {

    val CATEGORIES = listOf("הכל", "סדרות", "סרטים", "מנגה", "משחקים")

    // כדי להוסיף מקור חדשות, מוסיפים כאן שורה: שם האתר וכתובת ה-RSS שלו.
    private val FEEDS = listOf(
        "Anime News Network" to "https://www.animenewsnetwork.com/all/rss.xml",
        "MyAnimeList" to "https://myanimelist.net/rss/news.xml",
        "Anime Corner" to "https://animecorner.me/feed/",
        "Crunchyroll" to "https://cdn.crunchyroll.com/news/rss",
    )

    private const val PREFS = "anime_news"
    private const val KEY_CACHE = "cache"
    private const val KEY_SEEN = "seen"

    suspend fun fetchAll(): List<NewsItem> = coroutineScope {
        FEEDS.map { (name, url) ->
            async(Dispatchers.IO) {
                try {
                    download(url).use { parse(name, it) }
                } catch (e: Exception) {
                    emptyList()
                }
            }
        }.awaitAll()
            .flatten()
            .distinctBy { it.link }
            .sortedByDescending { it.date }
            .take(80)
    }

    private fun download(address: String): InputStream {
        val conn = URL(address).openConnection() as HttpURLConnection
        conn.connectTimeout = 10_000
        conn.readTimeout = 15_000
        conn.instanceFollowRedirects = true
        conn.setRequestProperty("User-Agent", "Mozilla/5.0 (Android) AnimeNewsApp/1.0")
        conn.setRequestProperty("Accept", "application/rss+xml, application/xml, text/xml, */*")
        if (conn.responseCode !in 200..299) {
            conn.disconnect()
            throw IllegalStateException("HTTP ${conn.responseCode}")
        }
        return conn.inputStream
    }

    private fun parse(source: String, input: InputStream): List<NewsItem> {
        val p = Xml.newPullParser()
        p.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        p.setInput(input, null)

        val out = mutableListOf<NewsItem>()
        var inItem = false
        var title = ""
        var link = ""
        var desc = ""
        var date = 0L
        var cats = mutableListOf<String>()

        var ev = p.eventType
        while (ev != XmlPullParser.END_DOCUMENT) {
            if (ev == XmlPullParser.START_TAG) {
                when (p.name) {
                    "item", "entry" -> {
                        inItem = true
                        title = ""; link = ""; desc = ""; date = 0L
                        cats = mutableListOf()
                    }
                    "title" -> if (inItem) title = p.nextText()
                    "link" -> if (inItem) {
                        val href = p.getAttributeValue(null, "href")
                        val text = p.nextText()
                        link = (if (!href.isNullOrBlank()) href else text).trim()
                    }
                    "description", "summary", "content:encoded" ->
                        if (inItem) {
                            val t = p.nextText()
                            if (desc.isBlank()) desc = t
                        }
                    "pubDate", "published", "updated", "dc:date" ->
                        if (inItem && date == 0L) date = parseDate(p.nextText())
                    "category" -> if (inItem) cats.add(p.nextText())
                }
            } else if (ev == XmlPullParser.END_TAG && (p.name == "item" || p.name == "entry")) {
                if (inItem && title.isNotBlank() && link.startsWith("http")) {
                    out.add(
                        NewsItem(
                            title = clean(title),
                            summary = clean(desc).let { if (it.length > 220) it.take(220).trimEnd() + "…" else it },
                            link = link,
                            date = date,
                            source = source,
                            category = classify(title, cats),
                        )
                    )
                }
                inItem = false
            }
            ev = p.next()
        }
        return out
    }

    private fun clean(s: String): String =
        Html.fromHtml(s, Html.FROM_HTML_MODE_COMPACT).toString()
            .replace('\uFFFC', ' ')
            .replace(Regex("\\s+"), " ")
            .trim()

    private fun classify(title: String, cats: List<String>): String {
        val t = (title + " " + cats.joinToString(" ")).lowercase()
        return when {
            listOf("movie", "film", "theatrical", "box office", "cinema").any { it in t } -> "סרטים"
            listOf("manga", "novel", "webtoon", "chapter").any { it in t } -> "מנגה"
            listOf("game", "gacha", "playstation", "switch", "steam").any { it in t } -> "משחקים"
            else -> "סדרות"
        }
    }

    private val DATE_FORMATS = listOf(
        "EEE, dd MMM yyyy HH:mm:ss Z",
        "EEE, dd MMM yyyy HH:mm:ss zzz",
        "yyyy-MM-dd'T'HH:mm:ssXXX",
        "yyyy-MM-dd'T'HH:mm:ss'Z'",
    )

    private fun parseDate(s: String): Long {
        val text = s.trim()
        for (f in DATE_FORMATS) {
            try {
                return SimpleDateFormat(f, Locale.US).parse(text)?.time ?: continue
            } catch (e: Exception) {
                // מנסים את הפורמט הבא
            }
        }
        return 0L
    }

    // ---- שמירה מקומית ----

    fun cached(ctx: Context): List<NewsItem> {
        val raw = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_CACHE, null)
            ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).map {
                val o = arr.getJSONObject(it)
                NewsItem(
                    o.getString("title"), o.getString("summary"), o.getString("link"),
                    o.getLong("date"), o.getString("source"), o.getString("category"),
                )
            }
        } catch (e: Exception) {
            emptyList()
        }
    }

    fun saveCache(ctx: Context, items: List<NewsItem>) {
        val arr = JSONArray()
        items.forEach {
            arr.put(
                JSONObject()
                    .put("title", it.title).put("summary", it.summary).put("link", it.link)
                    .put("date", it.date).put("source", it.source).put("category", it.category)
            )
        }
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_CACHE, arr.toString()).apply()
    }

    fun hasSeen(ctx: Context): Boolean =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).contains(KEY_SEEN)

    fun unseen(ctx: Context, items: List<NewsItem>): List<NewsItem> {
        val seen = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getStringSet(KEY_SEEN, emptySet()) ?: emptySet()
        return items.filter { it.link !in seen }
    }

    fun markSeen(ctx: Context, items: List<NewsItem>) {
        val prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val old = prefs.getStringSet(KEY_SEEN, emptySet()) ?: emptySet()
        val now = items.map { it.link }.toSet()
        val merged = if (old.size + now.size > 600) now else old + now
        prefs.edit().putStringSet(KEY_SEEN, merged).apply()
    }
}
