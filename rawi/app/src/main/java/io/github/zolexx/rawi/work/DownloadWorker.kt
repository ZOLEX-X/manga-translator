package io.github.zolexx.rawi.work

import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import eu.kanade.tachiyomi.source.model.SChapter
import io.github.zolexx.rawi.Rawi
import io.github.zolexx.rawi.data.DownloadInfo
import io.github.zolexx.rawi.data.DownloadProgress
import io.github.zolexx.rawi.data.DownloadTask
import io.github.zolexx.rawi.data.Downloads
import io.github.zolexx.rawi.reader.ChapterLoader
import io.github.zolexx.rawi.translate.ChapterTranslator
import io.github.zolexx.rawi.translate.TranslateConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import java.io.File

/** Starts working through the download queue in the background. The desktop app has its own version. */
fun startDownloadWork(context: Context) {
    val request = OneTimeWorkRequestBuilder<DownloadWorker>()
        .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
        .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
        .build()
    WorkManager.getInstance(context).enqueueUniqueWork(WORK, ExistingWorkPolicy.APPEND_OR_REPLACE, request)
}

fun stopDownloadWork(context: Context) {
    WorkManager.getInstance(context).cancelUniqueWork(WORK)
}

private const val WORK = "downloads"

/** Works through the download queue one chapter at a time, translating pages when that's on. */
class DownloadWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    private val downloads get() = Rawi.downloads

    override suspend fun getForegroundInfo(): ForegroundInfo = foregroundInfo("Getting ready…", 0f)

    override suspend fun doWork(): Result {
        // A worker started while the app is in the background may not show a foreground notification;
        // it still runs, just with Android's normal time limit, and picks up again later.
        runCatching { setForeground(getForegroundInfo()) }
        // Started with the app closed, extensions may still be loading.
        withTimeoutOrNull(60_000) { Rawi.extensions.loading.first { !it } }
        var saved = 0
        var failed = 0
        while (true) {
            val task = downloads.next() ?: break
            try {
                val info = download(task)
                downloads.finished(task, info)
                saved++
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // A chapter that can't be fetched leaves the queue so the rest still download.
                downloads.finished(task, null)
                failed++
                report(task, "Couldn't download ${task.chapterName}: ${e.message}", 0f)
            }
        }
        downloads.progress.value = null
        if (saved + failed > 0) {
            Notifications.show(
                applicationContext,
                Notifications.DOWNLOAD_DONE_ID,
                Notifications.builder(applicationContext, Notifications.DOWNLOADS)
                    .setContentTitle("Downloads finished")
                    .setContentText(
                        "$saved chapter(s) saved" + if (failed > 0) ", $failed couldn't be downloaded" else "",
                    )
                    .setAutoCancel(true),
            )
        }
        return Result.success()
    }

    private suspend fun download(task: DownloadTask): DownloadInfo = coroutineScope {
        val source = Rawi.extensions.source(task.manga.sourceId)
            ?: error("the source for ${task.manga.title} isn't installed")
        val chapter = SChapter.create().apply {
            url = task.chapterUrl
            name = task.chapterName
        }
        // A saved chapter being translated reads its own pages, so it needs no connection.
        val loader = ChapterLoader(source, chapter, this, if (task.translate) downloads.pageFiles(task.manga, task.chapterUrl) else null)
        report(task, "Getting pages…", 0f)
        val count = loader.pages().size
        check(count > 0) { "the chapter has no pages" }

        val translate = task.translate || Rawi.settings.translateDownloads.get()
        val config = TranslateConfig.current(task.manga.seriesId, source.lang)
        val translator = if (translate) ChapterTranslator(applicationContext, this, loader, config) else null
        if (translator != null) {
            val watch = launch {
                translator.status.collect { s ->
                    val text = when {
                        s.cooling -> "Phone is warm, resting · ${s.done}/$count"
                        else -> "Translating page ${s.done}/$count"
                    }
                    report(task, text, s.fraction)
                }
            }
            translator.translateAll()
            watch.cancel()
        }

        val dir = downloads.chapterDir(task.manga.key, task.chapterUrl)
        val part = File(dir.path + ".part").apply {
            deleteRecursively()
            mkdirs()
        }
        for (i in 0 until count) {
            if (translator == null) report(task, "Saving page ${i + 1}/$count", i.toFloat() / count)
            val translated = translator?.image(i)
            File(part, Downloads.pageName(i)).writeBytes(translated ?: loader.bytes(i))
        }
        val info = DownloadInfo(
            mangaKey = task.manga.key,
            chapterUrl = task.chapterUrl,
            chapterName = task.chapterName,
            pages = count,
            translatedTo = if (translator != null) config.target.name else null,
            untranslatedPages = translator?.status?.value?.failed ?: 0,
        )
        File(part, Downloads.INFO).writeText(Rawi.json.encodeToString(DownloadInfo.serializer(), info))
        dir.deleteRecursively()
        check(part.renameTo(dir)) { "couldn't save the pages" }
        info
    }

    private suspend fun report(task: DownloadTask, text: String, fraction: Float) {
        downloads.progress.value = DownloadProgress(task, text, fraction)
        runCatching { setForeground(foregroundInfo("${task.manga.title} · ${task.chapterName}\n$text", fraction)) }
    }

    private fun foregroundInfo(text: String, fraction: Float): ForegroundInfo {
        val left = downloads.queue.value.size
        val notification = Notifications.builder(applicationContext, Notifications.DOWNLOADS)
            .setContentTitle(if (left > 0) "Downloading · $left chapter(s) left" else "Downloading")
            .setContentText(text.substringAfter('\n'))
            .setStyle(androidx.core.app.NotificationCompat.BigTextStyle().bigText(text))
            .setProgress(100, (fraction * 100).toInt(), fraction == 0f)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .build()
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(Notifications.DOWNLOAD_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(Notifications.DOWNLOAD_ID, notification)
        }
    }
}
