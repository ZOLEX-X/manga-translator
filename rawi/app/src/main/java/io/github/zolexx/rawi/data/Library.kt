package io.github.zolexx.rawi.data

import android.content.Context
import eu.kanade.tachiyomi.source.model.SManga
import io.github.zolexx.rawi.Rawi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable
import java.io.File
import java.time.LocalDate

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
internal data class LibraryData(
    val saved: List<MangaRef> = emptyList(),
    val progress: Map<String, Progress> = emptyMap(),
    val readChapters: Map<String, Set<String>> = emptyMap(),
    /** Chapter URLs of saved series as last seen, to count unread chapters. */
    val chapters: Map<String, List<String>> = emptyMap(),
    /** Series shown in History; removing one from History keeps its progress. */
    val seen: Map<String, MangaRef> = emptyMap(),
    /** The user's library lists, in their order. */
    val lists: List<String> = listOf("Manga", "Manhwa", "Manhua"),
    /** Lists each saved series is in. */
    val mangaLists: Map<String, Set<String>> = emptyMap(),
    /** Lists kept out of sight until the user unlocks them. */
    val hiddenLists: Set<String> = emptySet(),
    /** Reading per day, keyed by ISO date. */
    val stats: Map<String, DayStats> = emptyMap(),
    /** Tracking-site links per series: service name to link. */
    val tracks: Map<String, Map<String, TrackLink>> = emptyMap(),
    /** When each series was last saved or removed, so a sync knows which came last. */
    val savedAt: Map<String, Long> = emptyMap(),
    val removedAt: Map<String, Long> = emptyMap(),
    /** Sources known to be 18+ or mixed, so their series stay out of sight while those sources are off. */
    @kotlinx.serialization.SerialName("blockedSources")
    val adultSources: Set<Long> = emptySet(),
    /** New chapters found by library checks, newest first. */
    val updates: List<ChapterUpdate> = emptyList(),
)

/** A new chapter of a saved series, found when the library was checked. */
@Serializable
data class ChapterUpdate(val manga: MangaRef, val chapterUrl: String, val chapterName: String, val at: Long) {
    val key: String get() = manga.key + "|" + chapterUrl
}

private const val MAX_UPDATES = 300

private fun List<ChapterUpdate>.newestDistinct() = sortedByDescending { it.at }.distinctBy { it.key }.take(MAX_UPDATES)

/**
 * Two devices' libraries made one: the latest save or removal of a series wins, the latest place
 * in a series wins, and everything else is added together.
 */
// shortcut: read marks, lists, history and list membership only add up, so un-marking or deleting
// on one device comes back if the other still has it; day stats take the larger, so reading on both
// devices on one day undercounts. Add change times per item if users notice.
internal fun mergeLibraries(mine: LibraryData, other: LibraryData): LibraryData {
    fun <V> merge(a: Map<String, V>, b: Map<String, V>, pick: (V, V) -> V): Map<String, V> =
        (a.keys + b.keys).associateWith { key -> listOfNotNull(a[key], b[key]).reduce(pick) }
    val savedAt = merge(mine.savedAt, other.savedAt, ::maxOf)
    val removedAt = merge(mine.removedAt, other.removedAt, ::maxOf)
    return LibraryData(
        saved = (mine.saved + other.saved).distinctBy { it.key }
            .filter { (savedAt[it.key] ?: 0) >= (removedAt[it.key] ?: -1) },
        progress = merge(mine.progress, other.progress) { a, b -> if (b.at > a.at) b else a },
        readChapters = merge(mine.readChapters, other.readChapters) { a, b -> a + b },
        chapters = merge(mine.chapters, other.chapters) { a, b -> if (b.size > a.size) b else a },
        seen = other.seen + mine.seen,
        lists = (mine.lists + other.lists).distinct(),
        mangaLists = merge(mine.mangaLists, other.mangaLists) { a, b -> a + b },
        hiddenLists = mine.hiddenLists + other.hiddenLists,
        stats = merge(mine.stats, other.stats) { a, b ->
            DayStats(maxOf(a.readMs, b.readMs), maxOf(a.chapters, b.chapters), maxOf(a.pages, b.pages))
        },
        tracks = merge(mine.tracks, other.tracks) { a, b -> b + a },
        savedAt = savedAt,
        removedAt = removedAt,
        adultSources = mine.adultSources + other.adultSources,
        updates = (mine.updates + other.updates).newestDistinct(),
    )
}

data class HistoryEntry(val manga: MangaRef, val progress: Progress)

/**
 * Puts [tmp] in place of [target] in one step. File.renameTo can't replace a file on Windows, so
 * there every save after the first was lost.
 */
fun replaceFile(tmp: File, target: File) {
    val replace = java.nio.file.StandardCopyOption.REPLACE_EXISTING
    repeat(5) {
        try {
            java.nio.file.Files.move(tmp.toPath(), target.toPath(), replace, java.nio.file.StandardCopyOption.ATOMIC_MOVE)
            return
        } catch (_: java.io.IOException) {
            // On Windows a virus scanner or backup tool can hold the file for a moment.
            Thread.sleep(50)
        }
    }
    java.nio.file.Files.copy(tmp.toPath(), target.toPath(), replace)
    tmp.delete()
}

/** The user's saved series and reading progress, in one small JSON file. */
class Library(context: Context) {
    private val file = File(context.filesDir, "library.json")
    private val data = MutableStateFlow(load())

    val saved: List<MangaRef> get() = data.value.saved
    val state: StateFlow<*> get() = data

    /** Whether hidden lists show, for this session only; set after the user unlocks them. */
    val showHidden = MutableStateFlow(false)

    private fun load(): LibraryData =
        runCatching { Rawi.json.decodeFromString(LibraryData.serializer(), file.readText()) }.getOrNull()
            ?: LibraryData()

    @Synchronized
    private fun update(change: (LibraryData) -> LibraryData) {
        data.value = change(data.value)
        val tmp = File(file.path + ".tmp")
        tmp.writeText(Rawi.json.encodeToString(LibraryData.serializer(), data.value))
        replaceFile(tmp, file)
    }

    fun isSaved(manga: MangaRef) = data.value.saved.any { it.key == manga.key }

    /** Saved series that look like [manga] by title, from any source, leaving out [manga] itself and hidden ones. */
    fun similar(manga: MangaRef): List<MangaRef> =
        data.value.saved.filter { it.key != manga.key && !isHidden(it) && similarTitles(it.title, manga.title) }

    fun toggle(manga: MangaRef) = update { d ->
        val now = System.currentTimeMillis()
        if (d.saved.any { it.key == manga.key }) {
            d.copy(saved = d.saved.filterNot { it.key == manga.key }, removedAt = d.removedAt + (manga.key to now))
        } else {
            d.copy(saved = listOf(manga) + d.saved, savedAt = d.savedAt + (manga.key to now))
        }
    }

    /** The whole library as JSON, to send to another device. */
    fun exportJson(): String = Rawi.json.encodeToString(LibraryData.serializer(), data.value)

    /** Adds another device's library (from [exportJson]) to this one. */
    fun mergeJson(json: String) {
        val other = Rawi.json.decodeFromString(LibraryData.serializer(), json)
        update { mergeLibraries(it, other) }
    }

    /** Remembers these sources as 18+ or mixed, so their series hide while those sources are off. */
    fun markAdult(ids: Set<Long>) {
        if (ids.isEmpty() || data.value.adultSources.containsAll(ids)) return
        update { it.copy(adultSources = it.adultSources + ids) }
    }

    val updates: List<ChapterUpdate> get() = data.value.updates

    /** Records new chapters ([url] to name, newest first) found in [manga]. */
    fun addUpdates(manga: MangaRef, chapters: List<Pair<String, String>>) {
        if (chapters.isEmpty()) return
        val now = System.currentTimeMillis()
        update { d -> d.copy(updates = (chapters.map { (url, name) -> ChapterUpdate(manga, url, name, now) } + d.updates).newestDistinct()) }
    }

    fun clearUpdates() = update { it.copy(updates = emptyList()) }

    fun progress(manga: MangaRef): Progress? = data.value.progress[manga.key]

    fun readChapters(manga: MangaRef): Set<String> = data.value.readChapters[manga.key].orEmpty()

    val lists: List<String> get() = data.value.lists

    fun listsOf(manga: MangaRef): Set<String> = data.value.mangaLists[manga.key].orEmpty()

    fun setLists(manga: MangaRef, lists: Set<String>) = update { it.copy(mangaLists = it.mangaLists + (manga.key to lists)) }

    fun addList(name: String) = update { d ->
        val n = name.trim()
        if (n.isEmpty() || n in d.lists) d else d.copy(lists = d.lists + n)
    }

    fun renameList(old: String, new: String) = update { d ->
        val name = new.trim()
        if (name.isEmpty() || name in d.lists) return@update d
        d.copy(
            lists = d.lists.map { if (it == old) name else it },
            hiddenLists = if (old in d.hiddenLists) d.hiddenLists - old + name else d.hiddenLists,
            mangaLists = d.mangaLists.mapValues { (_, lists) -> if (old in lists) lists - old + name else lists },
        )
    }

    fun deleteList(name: String) = update { d ->
        d.copy(lists = d.lists - name, mangaLists = d.mangaLists.mapValues { it.value - name }, hiddenLists = d.hiddenLists - name)
    }

    fun isListHidden(name: String) = name in data.value.hiddenLists

    fun setListHidden(name: String, hidden: Boolean) =
        update { it.copy(hiddenLists = if (hidden) it.hiddenLists + name else it.hiddenLists - name) }

    /** In a hidden list, and hidden lists aren't unlocked. */
    /** Whether [manga] is out of sight: in a locked list, or from an 18+ source while those are off. */
    fun isHidden(manga: MangaRef): Boolean =
        (!showHidden.value && data.value.hiddenLists.isNotEmpty() && listsOf(manga).any { it in data.value.hiddenLists }) ||
            (manga.sourceId in data.value.adultSources && !Rawi.settings.adultSources.get())

    /** When [manga] was added to the library, or null if that isn't known (added before Rawi 2.1). */
    fun savedAt(manga: MangaRef): Long? = data.value.savedAt[manga.key]

    val stats: Map<String, DayStats> get() = data.value.stats

    fun tracks(manga: MangaRef): Map<String, TrackLink> = data.value.tracks[manga.key].orEmpty()

    fun setTrack(manga: MangaRef, service: TrackService, link: TrackLink?) = update { d ->
        val mine = d.tracks[manga.key].orEmpty().let { if (link == null) it - service.name else it + (service.name to link) }
        d.copy(tracks = d.tracks + (manga.key to mine))
    }

    /** Adds reading time to today, e.g. when the reader closes. */
    fun addReadingTime(ms: Long) {
        if (ms > 0) update { it.copy(stats = it.stats.addToday(DayStats(readMs = ms))) }
    }

    private fun Map<String, DayStats>.addToday(add: DayStats): Map<String, DayStats> {
        val day = LocalDate.now().toString()
        val old = this[day] ?: DayStats()
        return this + (day to DayStats(old.readMs + add.readMs, old.chapters + add.chapters, old.pages + add.pages))
    }

    /** Unread chapters of a series, or null until its chapter list has been loaded once. */
    fun unread(manga: MangaRef): Int? = data.value.chapters[manga.key]?.let { urls ->
        val read = readChapters(manga)
        urls.count { it !in read }
    }

    /** Chapter URLs seen last time, or null if the series was never checked. */
    fun knownChapters(manga: MangaRef): List<String>? = data.value.chapters[manga.key]

    fun setChapters(manga: MangaRef, urls: List<String>) {
        if (data.value.chapters[manga.key] != urls) update { it.copy(chapters = it.chapters + (manga.key to urls)) }
    }

    fun markRead(manga: MangaRef, urls: Collection<String>, read: Boolean) = update { d ->
        val old = d.readChapters[manga.key].orEmpty()
        d.copy(readChapters = d.readChapters + (manga.key to if (read) old + urls else old - urls.toSet()))
    }

    /** Series read, most recent first. */
    fun history(): List<HistoryEntry> = data.value.let { d ->
        d.seen.mapNotNull { (key, manga) -> d.progress[key]?.let { HistoryEntry(manga, it) } }.sortedByDescending { it.progress.at }
    }

    fun removeHistory(manga: MangaRef) = update { it.copy(seen = it.seen - manga.key) }

    fun clearHistory() = update { it.copy(seen = emptyMap()) }

    /** Saves the place in [manga]; [readMs] and [pagesRead] go to today's reading stats. */
    fun saveProgress(
        manga: MangaRef,
        chapterUrl: String,
        chapterName: String,
        page: Int,
        finished: Boolean,
        readMs: Long = 0,
        pagesRead: Int = 0,
    ) =
        update { d ->
            val old = d.readChapters[manga.key].orEmpty()
            val read = if (finished) old + chapterUrl else old
            val newlyRead = if (finished && chapterUrl !in old) 1 else 0
            d.copy(
                stats = d.stats.addToday(DayStats(readMs, newlyRead, pagesRead)),
                progress = d.progress + (manga.key to Progress(chapterUrl, chapterName, page, System.currentTimeMillis())),
                readChapters = d.readChapters + (manga.key to read),
                seen = d.seen + (manga.key to manga),
                // Saved series move to the top when read.
                saved = d.saved.sortedByDescending { it.key == manga.key },
            )
        }
}

/** How the library is ordered. */
enum class LibrarySort(val label: String) {
    ADDED("Recently added"),
    TITLE("Title A to Z"),
    LAST_READ("Last read"),
    UPDATED("Latest new chapter"),
    UNREAD("Most unread"),
}

/** Which saved series the library shows. */
enum class LibraryFilter(val label: String) {
    ALL("All series"),
    UNREAD("With unread chapters"),
    STARTED("Started"),
    NOT_STARTED("Not started"),
}
