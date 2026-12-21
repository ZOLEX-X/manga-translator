package io.github.zolexx.rawi.work

import android.content.Context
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
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.io.File

// The desktop's download runner: a coroutine while Rawi is open, instead of Android's WorkManager.

private var job: Job? = null

@Synchronized
fun startDownloadWork(context: Context) {
    if (job?.isActive == true) return
    job = Rawi.scope.launch { runQueue() }
}

@Synchronized
fun stopDownloadWork(context: Context) {
    job?.cancel()
    job = null
}

private suspend fun runQueue() {
    val downloads = Rawi.downloads
    Rawi.extensions.loading.first { !it }
    while (true) {
        val task = downloads.next() ?: break
        try {
            downloads.finished(task, download(task))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // A chapter that can't be fetched leaves the queue so the rest still download.
            downloads.finished(task, null)
            downloads.progress.value = DownloadProgress(task, "Couldn't download ${task.chapterName}: ${e.message}", 0f)
        }
    }
    downloads.progress.value = null
}

/** Saves one chapter, translating its pages first when "Save downloads translated" is on. */
private suspend fun download(task: DownloadTask): DownloadInfo = coroutineScope {
    val downloads = Rawi.downloads
    val source = Rawi.extensions.source(task.manga.sourceId) ?: error("the source for ${task.manga.title} isn't installed")
    val chapter = SChapter.create().apply {
        url = task.chapterUrl
        name = task.chapterName
    }
    // A saved chapter being translated reads its own pages, so it needs no connection.
    val loader = ChapterLoader(source, chapter, this, if (task.translate) downloads.pageFiles(task.manga, task.chapterUrl) else null)
    downloads.progress.value = DownloadProgress(task, "Getting pages…", 0f)
    val count = loader.pages().size
    check(count > 0) { "the chapter has no pages" }

    val config = TranslateConfig.current(task.manga.seriesId, source.lang)
    val translator = if (task.translate || Rawi.settings.translateDownloads.get()) ChapterTranslator(Rawi.app, this, loader, config) else null
    if (translator != null) {
        val watch = launch {
            translator.status.collect { s ->
                downloads.progress.value = DownloadProgress(task, "Translating page ${s.done}/$count", s.fraction)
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
        if (translator == null) downloads.progress.value = DownloadProgress(task, "Saving page ${i + 1}/$count", i.toFloat() / count)
        File(part, Downloads.pageName(i)).writeBytes(translator?.image(i) ?: loader.bytes(i))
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
