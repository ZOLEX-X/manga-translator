package io.github.zolexx.rawi.data

import io.github.zolexx.rawi.Rawi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

/** New chapters found in one series: its title and the new chapter names, newest first. */
data class SeriesNews(val title: String, val chapters: List<String>)

/**
 * Checks every saved series for new chapters. With "Download new chapters" on, the new ones are
 * queued for download. The first check of a series only learns its chapters; nothing is new yet.
 */
suspend fun checkLibraryUpdates(pauseMs: Long = 1_000): List<SeriesNews> {
    val library = Rawi.library
    val news = mutableListOf<SeriesNews>()
    for (manga in library.saved) {
        val source = Rawi.extensions.source(manga.sourceId) ?: continue
        try {
            val chapters = source.getMangaUpdate(manga.toSManga(), emptyList(), fetchDetails = false, fetchChapters = true).chapters()
            if (chapters.isEmpty()) continue
            val known = library.knownChapters(manga)?.toSet()
            if (known != null) {
                val fresh = chapters.filter { it.url !in known }
                if (fresh.isNotEmpty()) {
                    news += SeriesNews(manga.title, fresh.map { it.name })
                    library.addUpdates(manga, fresh.map { it.url to it.name })
                    if (Rawi.settings.autoDownload.get()) Rawi.downloads.enqueue(manga, fresh)
                }
            }
            library.setChapters(manga, chapters.map { it.url })
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // One broken source shouldn't stop the others.
        }
        delay(pauseMs)
    }
    return news
}
