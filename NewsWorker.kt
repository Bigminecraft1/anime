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

/** בודק ברקע כל שעה אם יש כתבות חדשות, ושולח התראה. */
class NewsWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {

    override suspend fun doWork(): Result {
        val ctx = applicationContext
        val items = try {
            NewsRepo.fetchAll()
        } catch (e: Exception) {
            return Result.retry()
        }
        if (items.isEmpty()) return Result.retry()

        val firstRun = !NewsRepo.hasSeen(ctx)
        val fresh = NewsRepo.unseen(ctx, items)
        NewsRepo.markSeen(ctx, items)
        NewsRepo.saveCache(ctx, items)

        // בהרצה הראשונה רק זוכרים מה כבר קיים, כדי לא להציף בהתראות.
        if (!firstRun && fresh.isNotEmpty()) notify(ctx, fresh)
        return Result.success()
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
        val title = if (fresh.size == 1) "כתבה חדשה באנימה" else "${fresh.size} כתבות חדשות באנימה"
        val body = fresh.take(3).joinToString("\n") { "• " + it.title }
        val n = NotificationCompat.Builder(ctx, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(title)
            .setContentText(fresh.first().title)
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
