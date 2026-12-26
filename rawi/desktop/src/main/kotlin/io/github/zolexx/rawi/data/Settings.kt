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

// The desktop app's settings. Names match the Android app's Settings, so screens shared with it compile here.

enum class ThemeMode(val label: String) { SYSTEM("Follow system"), LIGHT("Light"), DARK("Dark") }

enum class TextSize(val label: String, val scale: Float) {
    NORMAL("Normal", 1f),
    LARGE("Large", 1.15f),
    HUGE("Extra large", 1.3f),
}

/** Sharpening for pages smaller than the screen, which look soft when stretched to fit. */
enum class Sharpen(val label: String, val amount: Float) { OFF("Off", 0f), LIGHT("Light", 0.6f), STRONG("Strong", 1.2f) }

enum class ReadingMode(val label: String) {
    WEBTOON("Vertical scroll (webtoon)"),
    PAGED_LTR("Pages, left to right"),
    PAGED_RTL("Pages, right to left (manga)"),
}

/** How wide webtoon pages are drawn, as a share of the window. */
enum class PageWidth(val label: String, val fraction: Float) {
    NARROW("Narrow", 0.45f),
    MEDIUM("Medium", 0.6f),
    WIDE("Wide", 0.8f),
    FULL("Full window", 1f),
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

/** Interface sizes offered in Settings and stepped through with Ctrl + and Ctrl -. */
val UI_SCALES = listOf(0.8f, 0.9f, 1f, 1.1f, 1.25f, 1.5f, 1.75f, 2f)

/** Auto-scroll speeds, in screen points per second; 80 is shown as 1×. */
val AUTO_SCROLL_SPEEDS = listOf(20f, 40f, 60f, 80f, 100f, 120f, 160f, 240f, 320f)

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

    private fun int(key: String, default: Int) =
        Pref({ prefs.getInt(key, default) }, { prefs.edit().putInt(key, it).apply() })

    private fun float(key: String, default: Float) =
        Pref({ prefs.getFloat(key, default) }, { prefs.edit().putFloat(key, it).apply() })

    private inline fun <reified E : Enum<E>> enum(key: String, default: E) = Pref(
        { runCatching { enumValueOf<E>(prefs.getString(key, default.name)!!) }.getOrDefault(default) },
        { prefs.edit().putString(key, it.name).apply() },
    )

    val palette = enum("palette", Palette.RAWI)
    val themeMode = enum("theme_mode", ThemeMode.SYSTEM)
    val pureBlack = bool("pure_black", false)
    val textSize = enum("text_size", TextSize.NORMAL)
    val uiScale = float("ui_scale", 1f)

    val readingMode = enum("reading_mode", ReadingMode.WEBTOON)
    val pageWidth = enum("page_width", PageWidth.MEDIUM)
    val autoScrollSpeed = float("auto_scroll_speed", 80f)
    /** Key that pauses auto-scroll (tap to pause or resume, hold to pause while held), as a java.awt.event.KeyEvent code. */
    val autoScrollPauseKey = int("auto_scroll_pause_key", java.awt.event.KeyEvent.VK_SPACE)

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
    private val keys = HashMap<AiProvider, Pref<String>>()
    fun aiKey(provider: AiProvider): Pref<String> = keys.getOrPut(provider) { string("ai_key_${provider.name}", "") }

    /** Save downloaded chapters translated, with the translation settings at download time. */
    val translateDownloads = bool("translate_downloads", false)

    val anilistClientId = string("anilist_client_id", ANILIST_CLIENT_ID)
    val malClientId = string("mal_client_id", MAL_CLIENT_ID)
    val anilistToken = string("track_token_anilist", "")
    val anilistUserId = string("track_user_anilist", "")
    val malToken = string("track_token_mal", "")
    val malVerifier = string("track_verifier_mal", "")

    /** Extension repo index URLs, one per line. */
    val repos = string("repos", "")
    /** Kept for screens shared with Android; on the desktop every extension comes from a repo. */
    val trustedKeys = string("trusted_keys", "")
}
