package io.github.zolexx.rawi.data

import android.content.Context
import eu.kanade.tachiyomi.source.model.SManga
import io.github.zolexx.rawi.Rawi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable
import java.io.File

/** A manga, identified by its source and its URL within that source. */
@Serializable
data class MangaRef(
    val sourceId: Long,
    val url: String,
    val title: String,
    val thumbnailUrl: String? = null,
) {
    val key: String get() = "$sourceId|$url"

    /** A stable number per series, used to keep each series' translation glossary. */
    val seriesId: Long get() = key.hashCode().toLong() and 0xffffffffL

    fun toSManga(): SManga = SManga.create().also {
        it.url = url
        it.title = title
        it.thumbnail_url = thumbnailUrl
    }
}

@Serializable
data class Progress(val chapterUrl: String, val chapterName: String, val page: Int, val at: Long)

@Serializable
private data class LibraryData(
    val saved: List<MangaRef> = emptyList(),
    val progress: Map<String, Progress> = emptyMap(),
    val readChapters: Map<String, Set<String>> = emptyMap(),
)

/** The user's saved series and reading progress, in one small JSON file. */
class Library(context: Context) {
    private val file = File(context.filesDir, "library.json")
    private val data = MutableStateFlow(load())

    val saved: List<MangaRef> get() = data.value.saved
    val state: StateFlow<*> get() = data

    private fun load(): LibraryData =
        runCatching { Rawi.json.decodeFromString(LibraryData.serializer(), file.readText()) }.getOrNull()
            ?: LibraryData()

    @Synchronized
    private fun update(change: (LibraryData) -> LibraryData) {
        data.value = change(data.value)
        val tmp = File(file.path + ".tmp")
        tmp.writeText(Rawi.json.encodeToString(LibraryData.serializer(), data.value))
        tmp.renameTo(file)
    }

    fun isSaved(manga: MangaRef) = data.value.saved.any { it.key == manga.key }

    fun toggle(manga: MangaRef) = update { d ->
        if (d.saved.any { it.key == manga.key }) {
            d.copy(saved = d.saved.filterNot { it.key == manga.key })
        } else {
            d.copy(saved = listOf(manga) + d.saved)
        }
    }

    fun progress(manga: MangaRef): Progress? = data.value.progress[manga.key]

    fun readChapters(manga: MangaRef): Set<String> = data.value.readChapters[manga.key].orEmpty()

    fun saveProgress(manga: MangaRef, chapterUrl: String, chapterName: String, page: Int, finished: Boolean) =
        update { d ->
            val read = d.readChapters[manga.key].orEmpty().let { if (finished) it + chapterUrl else it }
            d.copy(
                progress = d.progress + (manga.key to Progress(chapterUrl, chapterName, page, System.currentTimeMillis())),
                readChapters = d.readChapters + (manga.key to read),
                // Saved series move to the top when read.
                saved = d.saved.sortedByDescending { it.key == manga.key },
            )
        }
}
