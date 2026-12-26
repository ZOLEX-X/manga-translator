package io.github.zolexx.rawi.data

import android.content.Context
import io.github.zolexx.rawi.translate.AiProvider
import io.github.zolexx.rawi.translate.BubbleFont
import io.github.zolexx.rawi.translate.TranslateEngine
import io.github.zolexx.rawi.translate.TranslateSource
import io.github.zolexx.rawi.translate.TranslateTarget
import io.github.zolexx.rawi.ui.theme.Palette
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

enum class ThemeMode(val label: String) { SYSTEM("Follow system"), LIGHT("Light"), DARK("Dark") }

/** App-wide text size; scales every screen's text. */
enum class TextSize(val label: String, val scale: Float) {
    NORMAL("Normal", 1f),
    LARGE("Large", 1.15f),
    HUGE("Extra large", 1.3f),
}

enum class UpdateInterval(val label: String, val hours: Int) {
    OFF("Never", 0),
    H6("Every 6 hours", 6),
    H12("Every 12 hours", 12),
    H24("Once a day", 24),
}

enum class LockAfter(val label: String, val ms: Long) {
    SOON("When I come back after 10 seconds", 10_000),
    ONE_MIN("After 1 minute away", 60_000),
    FIVE_MIN("After 5 minutes away", 300_000),
}

/** Sharpening for pages smaller than the screen, which look soft when stretched to fit. */
enum class Sharpen(val label: String, val amount: Float) { OFF("Off", 0f), LIGHT("Light", 0.6f), STRONG("Strong", 1.2f) }

enum class ReadingMode(val label: String) {
    WEBTOON("Vertical scroll (webtoon)"),
    PAGED_LTR("Pages, left to right"),
    PAGED_RTL("Pages, right to left (manga)"),
}

/** One saved setting, readable as a flow so the UI updates when it changes. */
class Pref<T>(
    private val read: () -> T,
    private val write: (T) -> Unit,
) {
    private val flow = MutableStateFlow(read())
    val state: StateFlow<T> get() = flow
    fun get(): T = flow.value
    fun set(value: T) {
        write(value)
        flow.value = value
    }
}

/** Client IDs of the Rawi apps registered on AniList and MyAnimeList; empty until they exist. */
/** Cover sizes the cover size slider offers, in dp. */
val COVER_SIZES = 70f..260f

/** Page size in the reader, per series: 1 is the normal size. */
val PAGE_SIZES = 0.4f..3f

/** Read-aloud voice speeds offered in settings: 1 is normal. */
val READ_ALOUD_SPEEDS = listOf(0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f)

const val ANILIST_CLIENT_ID = ""
const val MAL_CLIENT_ID = ""

class Settings(context: Context) {
    private val prefs = context.getSharedPreferences("rawi", Context.MODE_PRIVATE)

    private fun string(key: String, default: String) =
        Pref({ prefs.getString(key, default) ?: default }, { prefs.edit().putString(key, it).apply() })

    private fun bool(key: String, default: Boolean) =
        Pref({ prefs.getBoolean(key, default) }, { prefs.edit().putBoolean(key, it).apply() })

    private fun float(key: String, default: Float) =
        Pref({ prefs.getFloat(key, default) }, { prefs.edit().putFloat(key, it).apply() })

    private inline fun <reified E : Enum<E>> enum(key: String, default: E) = Pref(
        { runCatching { enumValueOf<E>(prefs.getString(key, default.name)!!) }.getOrDefault(default) },
        { prefs.edit().putString(key, it.name).apply() },
    )

    val palette = enum("palette", Palette.RAWI)
    val themeMode = enum("theme_mode", ThemeMode.SYSTEM)
    val pureBlack = bool("pure_black", false)
    val textSize = enum("text_size", TextSize.LARGE)

    val readingMode = enum("reading_mode", ReadingMode.WEBTOON)
    val keepScreenOn = bool("keep_screen_on", true)
    /** Webtoon auto-scroll speed in dp per second. */
    val autoScrollSpeed = float("auto_scroll_speed", 80f)
    /** 0 is normal brightness; up to 0.8 darkens the pages. */
    val dim = float("dim", 0f)
    /** A warm, amber tint for reading at night. */
    val warmFilter = bool("warm_filter", false)
    /** Volume down for the next page, volume up for the previous one. */
    val volumeKeys = bool("volume_keys", true)

    val translateOn = bool("translate_on", true)
    val translateSource = enum("translate_source", TranslateSource.AUTO)
    val translateTarget = enum("translate_target", TranslateTarget.ARABIC)
    val translateEngine = enum("translate_engine", TranslateEngine.GOOGLE)
    val bubbleFont = enum("bubble_font", BubbleFont.AUTO)
    /** Sound effects drawn over the art (BAM, ドン) are left as they are unless this is on. */
    val translateSfx = bool("translate_sfx", false)
    /** The reader shows each original page next to its translation. */
    val compareSideBySide = bool("compare_side_by_side", false)
    val readAloudSpeed = float("read_aloud_speed", 1f)
    /** Read aloud goes on to the next page when a page is done. */
    val readAloudNext = bool("read_aloud_next", true)
    /** Search across sources shows each series once, with every source that has it. */
    val searchMerged = bool("search_merged", true)
    val syncWhat = enum("sync_what", SyncWhat.EVERYTHING)
    /** 18+ and mixed sources; off unless turned on deep in Settings > About, after a warning. */
    val adultSources = bool("adult_sources", false)
    /** Browse: all sources, or only regular, mixed or 18+ ones (while 18+ sources are on). */
    val sourceKind = enum("source_kind", io.github.zolexx.rawi.ext.SourceKind.ALL)
    val librarySort = enum("library_sort", LibrarySort.ADDED)
    val libraryFilter = enum("library_filter", LibraryFilter.ALL)
    val libraryPopular = bool("library_popular", true)
    /** Paired devices as JSON, with their sync tokens; kept out of backups. */
    val syncPeers = string("sync_peers", "")
    val sharpen = enum("sharpen", Sharpen.OFF)
    /** Page modes only: steps through the panels of each page, zoomed in, before turning the page. */
    val panelByPanel = bool("panel_by_panel", false)
    /** Page modes: pages turn like a book's instead of sliding. */
    val bookTurn = bool("book_turn", false)
    val aiProvider = enum("ai_provider", AiProvider.GEMINI)
    val aiModel = string("ai_model", "")
    val aiUrl = string("ai_url", "")
    val glossary = string("glossary", "")
    private val keys = mutableMapOf<AiProvider, Pref<String>>()
    fun aiKey(provider: AiProvider): Pref<String> = keys.getOrPut(provider) { string("ai_key_${provider.name}", "") }

    /** Source languages shown in Browse, comma separated; empty shows every language. */
    val sourceLangs = string("source_langs", "en,ar")
    /** Pinned source ids, comma separated; pinned sources show first in Browse and in global search. */
    val pinnedSources = string("pinned_sources", "")
    /** Languages the language rows offer, comma separated; empty offers every language. */
    val barLangs = string("bar_langs", "")
    /** Chapter list order and filter. Sources list chapters newest first. */
    val chapterOldestFirst = bool("chapter_oldest_first", false)
    val chapterUnreadOnly = bool("chapter_unread_only", false)
    /** Smallest cover width in the cover grids, in dp; the grids fit as many as they can. */
    val coverSize = float("cover_size", 110f)

    private val pageSizes = HashMap<Long, Pref<Float>>()

    /** How big pages show for one series, on this device; one shared pref per series so every screen agrees. */
    fun pageSize(seriesId: Long): Pref<Float> = synchronized(pageSizes) { pageSizes.getOrPut(seriesId) { float("page_size_$seriesId", 1f) } }
    /** Queue new chapters of saved series for download when a library check finds them. */
    val autoDownload = bool("auto_download", false)

    /** Save downloaded chapters translated, with the translation settings at download time. */
    val translateDownloads = bool("translate_downloads", true)
    val updateInterval = enum("update_interval", UpdateInterval.H12)

    /** Ask for fingerprint, face or screen lock when Rawi opens. */
    val appLock = bool("app_lock", false)
    val lockAfter = enum("lock_after", LockAfter.SOON)
    /** Extension packages to install once repos load, after restoring a backup. */
    val pendingExtensions = string("pending_extensions", "")

    // Tracking. Client IDs come from apps registered on AniList / MyAnimeList; tokens are secrets kept out of backups.
    val anilistClientId = string("anilist_client_id", ANILIST_CLIENT_ID)
    val malClientId = string("mal_client_id", MAL_CLIENT_ID)
    val anilistToken = string("track_token_anilist", "")
    val anilistUserId = string("track_user_anilist", "")
    val malToken = string("track_token_mal", "")
    val malVerifier = string("track_verifier_mal", "")

    /** Extension repo index URLs, one per line. */
    val repos = string("repos", "")
    /** SHA-256 signing keys the user chose to trust for extensions installed outside Rawi. */
    val trustedKeys = string("trusted_keys", "")
}
