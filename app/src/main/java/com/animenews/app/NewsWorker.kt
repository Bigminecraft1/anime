package com.animenews.app

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit

/** בודק ברקע כל שעה אם יש כתבות חדשות, ושולח התראה על הקטגוריות שנבחרו. */
class NewsWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {

    override suspend fun doWork(): Result {
        val ctx = applicationContext
        val fetched = try {
            NewsRepo.fetchAll()
        } catch (e: Exception) {
            return Result.retry()
        }
        if (fetched.isEmpty()) return Result.retry()

        val items = NewsRepo.withCachedTranslations(ctx, fetched)
        val firstRun = !NewsRepo.hasSeen(ctx)
        val fresh = NewsRepo.unseen(ctx, items)
        NewsRepo.markSeen(ctx, items)
        NewsRepo.saveCache(ctx, items)

        // בהרצה הראשונה רק זוכרים מה כבר קיים, כדי לא להציף בהתראות.
        if (!firstRun) {
            val enabled = NewsRepo.enabledCategories(ctx)
            val wanted = fresh.filter { it.category in enabled }
            if (wanted.isNotEmpty()) notify(ctx, translateForNotice(ctx, wanted))
        }
        return Result.success()
    }

    /** מתרגם את שלוש הכותרות הראשונות להתראה, אם התרגום פעיל והמודל זמין ב-Wi-Fi. */
    private suspend fun translateForNotice(ctx: Context, fresh: List<NewsItem>): List<NewsItem> {
        if (!NewsRepo.translationOn(ctx)) return fresh
        if (!HebrewTranslator.prepare(wifiOnly = true)) return fresh
        val top = fresh.take(3).map {
            if (it.titleHe.isNotBlank()) it
            else it.copy(titleHe = HebrewTranslator.translate(it.title) ?: "")
        }
        return top + fresh.drop(3)
    }

    private fun notify(ctx: Context, fresh: List<NewsItem>) {
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, "חדשות אנימה", NotificationManager.IMPORTANCE_DEFAULT)
        )
        val open = PendingIntent.getActivity(
            ctx, 0, Intent(ctx, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        fun shown(n: NewsItem) = n.titleHe.ifBlank { n.title }
        val title = if (fresh.size == 1) "כתבה חדשה באנימה" else "${fresh.size} כתבות חדשות באנימה"
        val body = fresh.take(3).joinToString("\n") { "• " + shown(it) }
        val n = NotificationCompat.Builder(ctx, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(shown(fresh.first()))
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        try {
            NotificationManagerCompat.from(ctx).notify(1, n)
        } catch (e: SecurityException) {
            // המשתמש לא אישר התראות
        }
    }

    companion object {
        private const val CHANNEL = "news"

        fun schedule(ctx: Context) {
            val request = PeriodicWorkRequestBuilder<NewsWorker>(1, TimeUnit.HOURS)
                .setConstraints(
                    Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
                )
                .build()
            WorkManager.getInstance(ctx).enqueueUniquePeriodicWork(
                "anime-news-check", ExistingPeriodicWorkPolicy.KEEP, request
            )
        }
    }
}
