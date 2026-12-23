package com.animenews.app

import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.Translator
import com.google.mlkit.nl.translate.TranslatorOptions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await

/**
 * תרגום מאנגלית לעברית שרץ על המכשיר עצמו (Google ML Kit).
 * בפעם הראשונה יורד מודל שפה של כ-30MB, ואחר כך התרגום עובד גם בלי אינטרנט.
 */
object HebrewTranslator {

    private val client: Translator by lazy {
        Translation.getClient(
            TranslatorOptions.Builder()
                .setSourceLanguage(TranslateLanguage.ENGLISH)
                .setTargetLanguage(TranslateLanguage.HEBREW)
                .build()
        )
    }

    /** מוריד את המודל אם צריך. מחזיר false אם ההורדה נכשלה. */
    suspend fun prepare(wifiOnly: Boolean): Boolean = try {
        val conditions = DownloadConditions.Builder().apply { if (wifiOnly) requireWifi() }.build()
        client.downloadModelIfNeeded(conditions).await()
        true
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        false
    }

    suspend fun translate(text: String): String? = try {
        client.translate(text).await()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    }

    /**
     * מתרגם כותרות וסיכומים שעדיין לא תורגמו, לפי הסדר, ומדווח על התקדמות.
     * נעצר ברגע שתרגום אחד נכשל, ומחזיר את מה שהצליח.
     */
    suspend fun translateMissing(
        items: List<NewsItem>,
        onProgress: (List<NewsItem>, Int, Int) -> Unit,
    ): List<NewsItem> {
        val result = items.toMutableList()
        val todo = result.indices.filter { result[it].titleHe.isBlank() }
        for ((n, i) in todo.withIndex()) {
            val current = result[i]
            val title = translate(current.title) ?: return result
            val summary = if (current.summary.isBlank()) "" else (translate(current.summary) ?: "")
            result[i] = current.copy(titleHe = title, summaryHe = summary)
            if ((n + 1) % 4 == 0 || n == todo.lastIndex) onProgress(result.toList(), n + 1, todo.size)
        }
        return result
    }
}
