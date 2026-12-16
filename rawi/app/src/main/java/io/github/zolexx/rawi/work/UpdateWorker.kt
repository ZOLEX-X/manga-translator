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
import io.github.zolexx.rawi.data.UpdateInterval
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.delay
import java.util.concurrent.TimeUnit

/** Checks every series in the library for new chapters and tells the user about them. */
class UpdateWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val library = Rawi.library
        // Started with the app closed, extensions may still be loading.
        withTimeoutOrNull(60_000) { Rawi.extensions.loading.first { !it } }
        val news = mutableListOf<Pair<String, List<String>>>()
        for (manga in library.saved) {
            val source = Rawi.extensions.source(manga.sourceId) ?: continue
            try {
                val chapters = source.getMangaUpdate(manga.toSManga(), emptyList(), fetchDetails = false, fetchChapters = true)
                    .chapters()
                if (chapters.isEmpty()) continue
                val known = library.knownChapters(manga)?.toSet()
                // The first check of a series only learns its chapters; nothing is new yet.
                if (known != null) {
                    val fresh = chapters.filter { it.url !in known }.map { it.name }
                    if (fresh.isNotEmpty()) news += manga.title to fresh
                }
                library.setChapters(manga, chapters.map { it.url })
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // One broken source shouldn't stop the others.
            }
            delay(PAUSE_MS)
        }
        if (news.isNotEmpty()) notify(news)
        return Result.success()
    }

    private fun notify(news: List<Pair<String, List<String>>>) {
        val lines = news.map { (title, chapters) -> "$title: ${chapters.size} new · ${chapters.first()}" }
        val style = NotificationCompat.InboxStyle()
        lines.take(6).forEach(style::addLine)
        if (lines.size > 6) style.setSummaryText("and ${lines.size - 6} more")
        Notifications.show(
            applicationContext,
            Notifications.UPDATES_ID,
            Notifications.builder(applicationContext, Notifications.UPDATES)
                .setContentTitle(if (news.size == 1) "New chapter: ${news[0].first}" else "${news.size} series have new chapters")
                .setContentText(lines.first())
                .setStyle(style)
                .setAutoCancel(true),
        )
    }

    companion object {
        private const val PERIODIC = "library_updates"
        private const val NOW = "library_updates_now"
        private const val PAUSE_MS = 1_000L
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
