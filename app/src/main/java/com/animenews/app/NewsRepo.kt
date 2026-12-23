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
import java.io.ByteArrayOutputStream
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
    val titleHe: String = "",
    val summaryHe: String = "",
    val imageUrl: String = "",
)

object NewsRepo {

    /** הקטגוריות לבחירת התראות (בלי "הכל"). */
    val NOTIFY_CATEGORIES = listOf("סדרות", "טריילרים", "הכרזות", "סרטים", "מנגה", "משחקים")
    val CATEGORIES = listOf("הכל") + NOTIFY_CATEGORIES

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
    private const val KEY_TRANSLATE = "translate_on"
    private const val KEY_NOTIFY = "notify_cats"

    private val IMG_TAG = Regex("""<img[^>]+src=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
    private val IMG_EXT = Regex("""\.(jpe?g|png|webp|gif)(\?.*)?$""", RegexOption.IGNORE_CASE)
    private val OG_A = Regex(
        """<meta[^>]+(?:property|name)=["'](?:og:image|twitter:image)["'][^>]*content=["']([^"']+)["']""",
        RegexOption.IGNORE_CASE,
    )
    private val OG_B = Regex(
        """<meta[^>]+content=["']([^"']+)["'][^>]+(?:property|name)=["'](?:og:image|twitter:image)["']""",
        RegexOption.IGNORE_CASE,
    )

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
        conn.setRequestProperty("User-Agent", "Mozilla/5.0 (Android) AnimeNewsApp/1.3")
        conn.setRequestProperty("Accept", "application/rss+xml, application/xml, text/xml, */*")
        if (conn.responseCode !in 200..299) {
            conn.disconnect()
            throw IllegalStateException("HTTP ${conn.responseCode}")
        }
        return conn.inputStream
    }

    /** מנקה כתובת תמונה: מוסיף https, מתקן & ומחזיר ריק אם הכתובת לא תקינה. */
    private fun normImg(raw: String?): String {
        var u = (raw ?: "").trim().replace("&amp;", "&")
        if (u.startsWith("//")) u = "https:$u"
        if (u.startsWith("http://")) u = "https://" + u.removePrefix("http://")
        return if (u.startsWith("https://")) u else ""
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
        var img = ""
        var htmlImg = ""
        var cats = mutableListOf<String>()

        var ev = p.eventType
        while (ev != XmlPullParser.END_DOCUMENT) {
            if (ev == XmlPullParser.START_TAG) {
                when (p.name) {
                    "item", "entry" -> {
                        inItem = true
                        title = ""; link = ""; desc = ""; date = 0L; img = ""; htmlImg = ""
                        cats = mutableListOf()
                    }
                    "title" -> if (inItem) title = p.nextText()
                    "link" -> if (inItem) {
                        val href = p.getAttributeValue(null, "href")
                        val text = p.nextText()
                        link = (if (!href.isNullOrBlank()) href else text).trim()
                    }
                    "media:thumbnail" ->
                        if (inItem && img.isBlank()) img = normImg(p.getAttributeValue(null, "url"))
                    "media:content", "enclosure" ->
                        if (inItem && img.isBlank()) {
                            val u = p.getAttributeValue(null, "url")
                            val type = p.getAttributeValue(null, "type") ?: ""
                            val medium = p.getAttributeValue(null, "medium") ?: ""
                            if (type.startsWith("image") || medium == "image" ||
                                (u != null && IMG_EXT.containsMatchIn(u))
                            ) img = normImg(u)
                        }
                    "description", "summary", "content:encoded" ->
                        if (inItem) {
                            val t = p.nextText()
                            if (desc.isBlank()) desc = t
                            if (htmlImg.isBlank()) htmlImg = normImg(IMG_TAG.find(t)?.groupValues?.get(1))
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
                            imageUrl = img.ifBlank { htmlImg },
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

    private fun has(text: String, vararg words: String) = words.any { it in text }

    private fun classify(title: String, cats: List<String>): String {
        val t = (title + " " + cats.joinToString(" ")).lowercase()
        return when {
            has(t, "trailer", "teaser", "key visual", "promo video", "opening theme", "ending theme", " pv") -> "טריילרים"
            has(t, "movie", "film", "theatrical", "box office", "cinema") -> "סרטים"
            has(t, "manga", "novel", "webtoon", "chapter") -> "מנגה"
            has(t, "game", "gacha", "playstation", "nintendo", "steam") -> "משחקים"
            has(
                t, "announce", "reveal", "confirmed", "green-lit", "greenlit", "adaptation",
                "sequel", "new season", "premiere", "release date", "delay", "to air",
            ) -> "הכרזות"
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

    // ---- תמונות: גיבוי לכתבות שה-RSS שלהן לא כולל תמונה ----

    private fun fetchOgImage(link: String): String? {
        return try {
            val conn = URL(link).openConnection() as HttpURLConnection
            conn.connectTimeout = 6_000
            conn.readTimeout = 6_000
            conn.instanceFollowRedirects = true
            conn.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) AnimeNewsApp/1.3")
            conn.setRequestProperty("Accept", "text/html")
            if (conn.responseCode !in 200..299) {
                conn.disconnect()
                return null
            }
            val html = conn.inputStream.use { s ->
                val out = ByteArrayOutputStream()
                val buf = ByteArray(8192)
                var total = 0
                while (total < 150_000) {
                    val n = s.read(buf)
                    if (n < 0) break
                    out.write(buf, 0, n)
                    total += n
                }
                out.toString("UTF-8")
            }
            val found = (OG_A.find(html) ?: OG_B.find(html))?.groupValues?.get(1)
            normImg(found).ifBlank { null }
        } catch (e: Exception) {
            null
        }
    }

    /** מחפש תמונה (og:image) לכתבות שחסרה להן, בקבוצות של 10, ומדווח אחרי כל קבוצה. */
    suspend fun fillImages(
        items: List<NewsItem>,
        onProgress: (List<NewsItem>) -> Unit,
    ): List<NewsItem> {
        val result = items.toMutableList()
        val todo = result.indices.filter { result[it].imageUrl.isBlank() }.take(40)
        for (batch in todo.chunked(10)) {
            val found = coroutineScope {
                batch.map { i -> async(Dispatchers.IO) { fetchOgImage(result[i].link) } }.awaitAll()
            }
            batch.forEachIndexed { k, i ->
                found[k]?.let { result[i] = result[i].copy(imageUrl = it) }
            }
            onProgress(result.toList())
        }
        return result
    }

    // ---- שמירה מקומית ----

    private fun prefs(ctx: Context) = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun cached(ctx: Context): List<NewsItem> {
        val raw = prefs(ctx).getString(KEY_CACHE, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).map {
                val o = arr.getJSONObject(it)
                NewsItem(
                    title = o.getString("title"),
                    summary = o.getString("summary"),
                    link = o.getString("link"),
                    date = o.getLong("date"),
                    source = o.getString("source"),
                    category = o.getString("category"),
                    titleHe = o.optString("titleHe", ""),
                    summaryHe = o.optString("summaryHe", ""),
                    imageUrl = o.optString("imageUrl", ""),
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
                    .put("titleHe", it.titleHe).put("summaryHe", it.summaryHe)
                    .put("imageUrl", it.imageUrl)
            )
        }
        prefs(ctx).edit().putString(KEY_CACHE, arr.toString()).apply()
    }

    /** כתבות שכבר תורגמו או שכבר נמצאה להן תמונה שומרות אותן גם אחרי רענון. */
    fun withCachedTranslations(ctx: Context, items: List<NewsItem>): List<NewsItem> {
        val known = cached(ctx)
            .filter { it.titleHe.isNotBlank() || it.imageUrl.isNotBlank() }
            .associateBy { it.link }
        return items.map { n ->
            val old = known[n.link]
            if (old != null) {
                n.copy(
                    titleHe = old.titleHe,
                    summaryHe = old.summaryHe,
                    imageUrl = n.imageUrl.ifBlank { old.imageUrl },
                )
            } else n
        }
    }

    fun hasSeen(ctx: Context): Boolean = prefs(ctx).contains(KEY_SEEN)

    fun unseen(ctx: Context, items: List<NewsItem>): List<NewsItem> {
        val seen = prefs(ctx).getStringSet(KEY_SEEN, emptySet()) ?: emptySet()
        return items.filter { it.link !in seen }
    }

    fun markSeen(ctx: Context, items: List<NewsItem>) {
        val old = prefs(ctx).getStringSet(KEY_SEEN, emptySet()) ?: emptySet()
        val now = items.map { it.link }.toSet()
        val merged = if (old.size + now.size > 600) now else old + now
        prefs(ctx).edit().putStringSet(KEY_SEEN, merged).apply()
    }

    // ---- הגדרות ----

    fun translationOn(ctx: Context): Boolean = prefs(ctx).getBoolean(KEY_TRANSLATE, true)

    fun setTranslationOn(ctx: Context, on: Boolean) {
        prefs(ctx).edit().putBoolean(KEY_TRANSLATE, on).apply()
    }

    fun enabledCategories(ctx: Context): Set<String> =
        prefs(ctx).getStringSet(KEY_NOTIFY, null)?.toSet() ?: NOTIFY_CATEGORIES.toSet()

    fun setEnabledCategories(ctx: Context, cats: Set<String>) {
        prefs(ctx).edit().putStringSet(KEY_NOTIFY, cats).apply()
    }
}
