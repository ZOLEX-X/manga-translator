package io.github.zolexx.rawi.translate

import android.content.Context
import android.os.Build
import android.os.PowerManager
import io.github.zolexx.rawi.Rawi
import io.github.zolexx.rawi.reader.ChapterLoader
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okio.Buffer
import java.io.File

/** Time left from how long recent pages took; null until one page is done. */
class Eta(private val window: Int = 6) {
    private val recent = ArrayDeque<Long>()

    fun add(ms: Long) {
        recent.addLast(ms)
        if (recent.size > window) recent.removeFirst()
    }

    fun remaining(pagesLeft: Int): Long? = if (recent.isEmpty()) null else recent.average().toLong() * pagesLeft
}

/**
 * Translates every page of the open chapter, one page at a time, starting at the page on screen.
 * Reports progress and time left, and rests while the phone is warm.
 */
class ChapterTranslator(
    private val context: Context,
    private val scope: CoroutineScope,
    private val loader: ChapterLoader,
    private val config: TranslateConfig,
) {
    data class Status(
        val done: Int = 0,
        val total: Int = 0,
        val running: Boolean = false,
        val cooling: Boolean = false,
        val etaMs: Long? = null,
        val failed: Int = 0,
        val note: String? = null,
    ) {
        val fraction: Float get() = if (total == 0) 0f else done.toFloat() / total
        val finished: Boolean get() = total > 0 && done + failed >= total
    }

    private val _status = MutableStateFlow(Status())
    val status: StateFlow<Status> get() = _status

    /** Page index to its cache key; a page whose cached file is empty has no text to translate. */
    private val _ready = MutableStateFlow<Map<Int, String>>(emptyMap())
    val ready: StateFlow<Map<Int, String>> get() = _ready

    @Volatile
    var focus: Int = 0

    private var job: Job? = null
    private val failed: MutableSet<Int> = java.util.Collections.synchronizedSet(mutableSetOf())
    private val eta = Eta()

    fun start() {
        if (job?.isActive == true) return
        job = scope.launch(Dispatchers.Default) { translateAll() }
    }

    /** The text of a translated page, for fixing lines by hand; null if it isn't translated. */
    suspend fun lines(index: Int): List<PageLine>? = withContext(Dispatchers.IO) {
        _ready.value[index]?.let { texts.get(it) }
    }

    /** Throws away page [index]'s translation and translates it again first, e.g. after a fix. */
    fun retranslate(index: Int) {
        _ready.value[index]?.let { key ->
            cache.remove(key)
            texts.remove(key)
        }
        failed.remove(index)
        _ready.update { it - index }
        _status.update { it.copy(done = _ready.value.size, failed = failed.size) }
        focus = index
        start()
    }

    fun hasFailed(index: Int): Boolean = index in failed

    /** Tries the pages that failed again, e.g. after the network came back. */
    fun retryFailed() {
        failed.clear()
        _status.update { it.copy(failed = 0, note = null) }
        start()
    }

    fun stop() {
        job?.cancel()
        _status.update { it.copy(running = false, cooling = false) }
    }

    /** The translated image for [index], or null to show the original. */
    suspend fun image(index: Int): ByteArray? = withContext(Dispatchers.IO) {
        val key = _ready.value[index] ?: return@withContext null
        cache.get(key)?.takeIf { it.size > 0 }?.readByteArray()
    }

    /** Translates every page not done yet, returning when all are done or failed. */
    suspend fun translateAll() {
        val total = loader.pages().size
        _status.update { it.copy(total = total, running = true) }
        while (true) {
            val next = nextPage(total) ?: break
            while (isWarm()) {
                _status.update { it.copy(cooling = true) }
                delay(COOL_DOWN_MS)
            }
            _status.update { it.copy(cooling = false) }
            try {
                val key = retryOnce { translatePage(next) }
                _ready.update { it + (next to key) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                failed += next
                _status.update { it.copy(failed = failed.size, note = "Page ${next + 1}: ${e.message}") }
            }
            val done = _ready.value.size
            _status.update { it.copy(done = done, etaMs = eta.remaining(total - done - failed.size)) }
            // On-phone translation works the processor hard; a short rest between pages keeps it cooler.
            if (config.engine == TranslateEngine.OFFLINE) delay(OFFLINE_REST_MS)
        }
        _status.update { it.copy(running = false, cooling = false, etaMs = 0) }
    }

    /** Translates page [index] into the cache, if it isn't there yet, and returns its cache key. */
    private suspend fun translatePage(index: Int): String {
        val original = loader.bytes(index)
        val key = cache.key(Buffer().write(original), config.cacheKey)
        if (cache.get(key) == null) {
            val started = System.currentTimeMillis()
            val result = PageTranslator.translate(original, config)
            eta.add(System.currentTimeMillis() - started)
            cache.put(key, result.image?.let { Buffer().write(it) })
            if (result.lines.isNotEmpty()) texts.put(key, result.lines)
            result.note?.let { note -> _status.update { it.copy(note = note) } }
        }
        return key
    }

    // A dropped connection or a busy server is usually gone a moment later.
    private suspend fun <T> retryOnce(block: suspend () -> T): T = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        delay(RETRY_DELAY_MS)
        block()
    }

    /** The first page from the one on screen onward that isn't done, then any page before it. */
    private fun nextPage(total: Int): Int? {
        val done = _ready.value.keys + failed
        val from = focus.coerceIn(0, (total - 1).coerceAtLeast(0))
        return (from until total).firstOrNull { it !in done } ?: (0 until from).firstOrNull { it !in done }
    }

    private fun isWarm(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return false
        val power = context.getSystemService(PowerManager::class.java) ?: return false
        val limit = if (config.engine == TranslateEngine.OFFLINE) {
            PowerManager.THERMAL_STATUS_LIGHT
        } else {
            PowerManager.THERMAL_STATUS_MODERATE
        }
        return power.currentThermalStatus >= limit
    }

    companion object {
        private const val COOL_DOWN_MS = 10_000L
        private const val OFFLINE_REST_MS = 400L
        private const val RETRY_DELAY_MS = 1500L
        val cache by lazy { TranslationCache(File(Rawi.app.cacheDir, "translated")) }
        private val texts by lazy { PageTexts(File(Rawi.app.cacheDir, "translated_text")) }
    }
}

/**
 * The lines of each translated page, next to the page cache, keyed the same way.
 * shortcut: never trimmed (about 1 KB a page; Android clears cacheDir when space is low), trim with the page cache if it grows.
 */
private class PageTexts(private val dir: File) {
    private val serializer = kotlinx.serialization.builtins.ListSerializer(PageLine.serializer())

    fun get(key: String): List<PageLine>? =
        runCatching { Rawi.json.decodeFromString(serializer, File(dir, key).readText()) }.getOrNull()

    fun put(key: String, lines: List<PageLine>) {
        dir.mkdirs()
        File(dir, key).writeText(Rawi.json.encodeToString(serializer, lines))
    }

    fun remove(key: String) {
        File(dir, key).delete()
    }
}
