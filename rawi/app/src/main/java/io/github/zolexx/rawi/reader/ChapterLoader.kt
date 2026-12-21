package io.github.zolexx.rawi.reader

import io.github.zolexx.rawi.data.replaceFile
import eu.kanade.tachiyomi.source.Source
import eu.kanade.tachiyomi.source.model.Page
import eu.kanade.tachiyomi.source.model.SChapter
import eu.kanade.tachiyomi.source.online.HttpSource
import io.github.zolexx.rawi.Rawi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okio.ByteString.Companion.encodeUtf8
import java.io.File

/**
 * Loads a chapter's page list and page images through its extension, cached on disk.
 * A downloaded chapter is read from its [saved] page files instead.
 */
class ChapterLoader(
    private val source: Source,
    val chapter: SChapter,
    private val scope: CoroutineScope,
    private val saved: List<File>? = null,
) {
    private val dir = File(Rawi.app.cacheDir, "pages/" + chapter.url.encodeUtf8().md5().hex())
    private val listLock = Mutex()
    private var pageList: List<Page>? = null
    private val loads = mutableMapOf<Int, Deferred<ByteArray>>()

    suspend fun pages(): List<Page> = listLock.withLock {
        pageList ?: (saved?.map { Page() } ?: withContext(Dispatchers.IO) { source.getPageList(chapter) }).also { pageList = it }
    }

    /** The image bytes of page [index]; each page is downloaded once, three at a time. */
    suspend fun bytes(index: Int): ByteArray {
        val job = synchronized(loads) {
            loads[index]?.takeUnless { it.isCancelled } ?: scope.async(Dispatchers.IO) { download(index) }
                .also { loads[index] = it }
        }
        return try {
            job.await()
        } catch (e: Exception) {
            synchronized(loads) { if (loads[index] === job) loads.remove(index) }
            throw e
        }
    }

    private suspend fun download(index: Int): ByteArray {
        saved?.let { return it[index].readBytes() }
        val file = File(dir, index.toString())
        if (file.exists()) return file.readBytes()
        val page = pages()[index]
        val http = source as? HttpSource ?: error("${source.name} has no online pages")
        val bytes = downloads.withPermit {
            if (page.imageUrl.isNullOrEmpty()) page.imageUrl = http.getImageUrl(page)
            http.getImage(page).use { response ->
                check(response.isSuccessful) { "HTTP ${response.code}" }
                response.body.bytes()
            }
        }
        dir.mkdirs()
        val tmp = File(dir, "$index.tmp")
        tmp.writeBytes(bytes)
        replaceFile(tmp, file)
        trimCache()
        return bytes
    }

    companion object {
        private val downloads = Semaphore(3)
        private const val MAX_CACHE = 400L * 1024 * 1024

        // Oldest chapters go first once the page cache passes its size.
        private fun trimCache() {
            val chapters = File(Rawi.app.cacheDir, "pages").listFiles()?.toList() ?: return
            var total = chapters.sumOf { d -> d.listFiles()?.sumOf { it.length() } ?: 0 }
            for (d in chapters.sortedBy { it.lastModified() }) {
                if (total <= MAX_CACHE) break
                total -= d.listFiles()?.sumOf { it.length() } ?: 0
                d.deleteRecursively()
            }
        }
    }
}
