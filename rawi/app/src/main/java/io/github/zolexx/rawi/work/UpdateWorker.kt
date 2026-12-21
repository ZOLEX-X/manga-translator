package io.github.zolexx.rawi.work

import android.content.Context
import androidx.core.app.NotificationCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import io.github.zolexx.rawi.Rawi
import io.github.zolexx.rawi.data.SeriesNews
import io.github.zolexx.rawi.data.UpdateInterval
import io.github.zolexx.rawi.data.checkLibraryUpdates
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.TimeUnit

/** Checks every series in the library for new chapters and tells the user about them. */
class UpdateWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        // Started with the app closed, extensions may still be loading.
        withTimeoutOrNull(60_000) { Rawi.extensions.loading.first { !it } }
        val news = checkLibraryUpdates()
        if (news.isNotEmpty()) notify(news)
        io.github.zolexx.rawi.ui.RawiWidget.refresh(applicationContext)
        return Result.success()
    }

    private fun notify(news: List<SeriesNews>) {
        val lines = news.map { (title, chapters) -> "$title: ${chapters.size} new · ${chapters.first()}" }
        val style = NotificationCompat.InboxStyle()
        lines.take(6).forEach(style::addLine)
        if (lines.size > 6) style.setSummaryText("and ${lines.size - 6} more")
        Notifications.show(
            applicationContext,
            Notifications.UPDATES_ID,
            Notifications.builder(applicationContext, Notifications.UPDATES)
                .setContentTitle(if (news.size == 1) "New chapter: ${news[0].title}" else "${news.size} series have new chapters")
                .setContentText(lines.first())
                .setStyle(style)
                .setAutoCancel(true),
        )
    }

    companion object {
        private const val PERIODIC = "library_updates"
        private const val NOW = "library_updates_now"
        private val online = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

        /**
         * Sets the periodic check to the interval chosen in settings. At app start [changed] is false,
         * so an existing schedule is kept rather than pushed back on every launch.
         */
        fun schedule(context: Context, interval: UpdateInterval, changed: Boolean = true) {
            val work = WorkManager.getInstance(context)
            if (interval.hours == 0) {
                work.cancelUniqueWork(PERIODIC)
                return
            }
            val request = PeriodicWorkRequestBuilder<UpdateWorker>(interval.hours.toLong(), TimeUnit.HOURS)
                .setConstraints(online)
                .setInitialDelay(interval.hours.toLong(), TimeUnit.HOURS)
                .build()
            val policy = if (changed) ExistingPeriodicWorkPolicy.CANCEL_AND_REENQUEUE else ExistingPeriodicWorkPolicy.KEEP
            work.enqueueUniquePeriodicWork(PERIODIC, policy, request)
        }

        fun checkNow(context: Context) {
            val request = OneTimeWorkRequestBuilder<UpdateWorker>().setConstraints(online).build()
            WorkManager.getInstance(context).enqueueUniqueWork(NOW, ExistingWorkPolicy.KEEP, request)
        }
    }
}
