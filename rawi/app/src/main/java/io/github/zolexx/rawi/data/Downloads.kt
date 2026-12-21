package io.github.zolexx.rawi.data

import android.content.Context
import eu.kanade.tachiyomi.source.model.SChapter
import io.github.zolexx.rawi.Rawi
import io.github.zolexx.rawi.work.startDownloadWork
import io.github.zolexx.rawi.work.stopDownloadWork
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import okio.ByteString.Companion.encodeUtf8
import java.io.File

/** A chapter waiting to be downloaded. [translate] saves it translated even with "Save downloads translated" off. */
@Serializable
data class DownloadTask(val manga: MangaRef, val chapterUrl: String, val chapterName: String, val translate: Boolean = false) {
    val key: String get() = "${manga.key}|$chapterUrl"
}

/** What a finished download holds. [translatedTo] is the target language name, or null for original pages. */
@Serializable
data class DownloadInfo(
    val mangaKey: String,
    val chapterUrl: String,
    val chapterName: String,
    val pages: Int,
    val translatedTo: String? = null,
    val untranslatedPages: Int = 0,
)

/** What the download worker is doing right now, for the series page and the notification. */
data class DownloadProgress(val task: DownloadTask, val text: String, val fraction: Float)

/**
 * Chapters saved on the phone, translated when "Translate downloads" is on, so they read offline
 * with no translating while reading. Files live in filesDir/downloads/<series>/<chapter>/.
 */
class Downloads(private val context: Context) {
    private val root = File(context.filesDir, "downloads")
    private val queueFile = File(context.filesDir, "download_queue.json")
    private val queueSerializer = ListSerializer(DownloadTask.serializer())

    private val _queue = MutableStateFlow(loadQueue())
    val queue: StateFlow<List<DownloadTask>> get() = _queue

    private val _done = MutableStateFlow(scan())
    /** Finished downloads by "series key|chapter url". */
    val done: StateFlow<Map<String, DownloadInfo>> get() = _done

    val progress = MutableStateFlow<DownloadProgress?>(null)

    private fun loadQueue(): List<DownloadTask> =
        runCatching { Rawi.json.decodeFromString(queueSerializer, queueFile.readText()) }.getOrDefault(emptyList())

    private fun saveQueue() {
        val tmp = File(queueFile.path + ".tmp")
        tmp.writeText(Rawi.json.encodeToString(queueSerializer, _queue.value))
        replaceFile(tmp, queueFile)
    }

    private fun scan(): Map<String, DownloadInfo> =
        root.listFiles().orEmpty().flatMap { it.listFiles().orEmpty().toList() }
            // A ".part" folder is a chapter whose download was stopped halfway.
            .filter { dir -> !dir.name.endsWith(".part").also { if (it) dir.deleteRecursively() } }
            .mapNotNull { dir ->
                runCatching { Rawi.json.decodeFromString(DownloadInfo.serializer(), File(dir, INFO).readText()) }.getOrNull()
            }
            .associateBy { "${it.mangaKey}|${it.chapterUrl}" }

    fun chapterDir(mangaKey: String, chapterUrl: String) =
        File(root, mangaKey.encodeUtf8().md5().hex() + "/" + chapterUrl.encodeUtf8().md5().hex())

    fun info(manga: MangaRef, chapterUrl: String): DownloadInfo? = _done.value["${manga.key}|$chapterUrl"]

    /** Page image files of a finished download, in reading order, or null if it isn't downloaded. */
    fun pageFiles(manga: MangaRef, chapterUrl: String): List<File>? {
        val info = info(manga, chapterUrl) ?: return null
        val dir = chapterDir(manga.key, chapterUrl)
        return List(info.pages) { File(dir, pageName(it)) }.takeIf { files -> files.all { it.exists() } }
    }

    /** Downloaded chapters of a series, newest first as far as known, for reading offline. */
    fun savedChapters(manga: MangaRef): List<SChapter> {
        val order = Rawi.library.knownChapters(manga).orEmpty()
        return _done.value.values.filter { it.mangaKey == manga.key }
            .sortedBy { info -> order.indexOf(info.chapterUrl).let { if (it < 0) Int.MAX_VALUE else it } }
            .map { info ->
                SChapter.create().apply {
                    url = info.chapterUrl
                    name = info.chapterName
                }
            }
    }

    @Synchronized
    fun enqueue(manga: MangaRef, chapters: List<SChapter>) {
        val known = _queue.value.map { it.key }.toSet() + _done.value.keys
        // Oldest first, so a series downloads in reading order.
        val added = chapters.reversed()
            .map { DownloadTask(manga, it.url, it.name) }
            .filter { it.key !in known }
        if (added.isEmpty()) return
        _queue.update { it + added }
        saveQueue()
        start()
    }

    /** Translates saved chapters that hold original pages; their saved pages are read again, offline. */
    @Synchronized
    fun translateSaved(manga: MangaRef, chapters: List<SChapter>) {
        val queued = _queue.value.map { it.key }.toSet()
        val added = chapters.reversed()
            .map { DownloadTask(manga, it.url, it.name, translate = true) }
            .filter { it.key !in queued && _done.value[it.key]?.translatedTo == null && it.key in _done.value }
        if (added.isEmpty()) return
        _queue.update { it + added }
        saveQueue()
        start()
    }

    @Synchronized
    fun cancel(task: DownloadTask) {
        _queue.update { q -> q.filterNot { it.key == task.key } }
        saveQueue()
    }

    @Synchronized
    fun cancelAll() {
        _queue.value = emptyList()
        saveQueue()
        stopDownloadWork(context)
        progress.value = null
    }

    fun delete(manga: MangaRef, chapterUrl: String) {
        chapterDir(manga.key, chapterUrl).deleteRecursively()
        _done.update { it - "${manga.key}|$chapterUrl" }
    }

    fun deleteAll() {
        root.deleteRecursively()
        _done.value = emptyMap()
    }

    fun sizeBytes(): Long = root.walkBottomUp().filter { it.isFile }.sumOf { it.length() }

    /** The next chapter to download, or null when the queue is empty. Called by the worker. */
    fun next(): DownloadTask? = _queue.value.firstOrNull()

    /** Marks [task] done: its pages are in place and [info] is saved next to them. */
    @Synchronized
    internal fun finished(task: DownloadTask, info: DownloadInfo?) {
        val cancelled = _queue.value.none { it.key == task.key }
        when {
            info == null -> {}
            // Cancelled while it was downloading: don't keep it. A translation of a saved chapter keeps the pages it has.
            cancelled && !task.translate -> chapterDir(task.manga.key, task.chapterUrl).deleteRecursively()
            else -> _done.update { it + (task.key to info) }
        }
        _queue.update { q -> q.filterNot { it.key == task.key } }
        saveQueue()
    }

    fun start() = startDownloadWork(context)

    companion object {
        const val INFO = "info.json"
        fun pageName(index: Int) = "%03d".format(index + 1)
    }
}
