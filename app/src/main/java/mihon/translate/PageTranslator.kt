package mihon.translate

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Build
import android.os.PowerManager
import android.text.Layout
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import androidx.core.content.getSystemService
import androidx.core.graphics.ColorUtils
import com.google.android.gms.tasks.Task
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.common.model.RemoteModelManager
import com.google.mlkit.nl.languageid.LanguageIdentification
import com.google.mlkit.nl.languageid.LanguageIdentificationOptions
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.TranslateRemoteModel
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.Translator
import com.google.mlkit.nl.translate.TranslatorOptions
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions
import com.google.mlkit.vision.text.devanagari.DevanagariTextRecognizerOptions
import com.google.mlkit.vision.text.japanese.JapaneseTextRecognizerOptions
import com.google.mlkit.vision.text.korean.KoreanTextRecognizerOptions
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.hippo.unifile.UniFile
import eu.kanade.tachiyomi.source.model.Page
import eu.kanade.tachiyomi.ui.reader.model.ReaderPage
import eu.kanade.tachiyomi.util.system.toast
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import logcat.LogPriority
import mihon.app.di.appGraph
import okio.Buffer
import tachiyomi.core.common.util.system.ImageUtil
import tachiyomi.core.common.util.system.logcat
import java.io.File
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.max
import kotlin.math.min
import kotlin.time.Duration.Companion.seconds

/** The series a page belongs to: its id for the learned glossary, and its source's language. */
data class SeriesInfo(val mangaId: Long?, val sourceLang: String?)

/**
 * Translates the text in a reader page on the device: ML Kit OCR finds the text, ML Kit
 * translates it, and the translation is drawn over each bubble.
 */
object PageTranslator {

    private const val TILE_MAX = 1600
    private const val TILE_OVERLAP = 200

    private val recognizers = mutableMapOf<OcrScript, TextRecognizer>()
    private val translators = mutableMapOf<Pair<String, String>, Translator>()
    private val languageId by lazy {
        LanguageIdentification.getClient(LanguageIdentificationOptions.Builder().setConfidenceThreshold(0.6f).build())
    }

    // Reading and drawing one page at a time keeps one page bitmap in memory and stops parallel model
    // downloads. Online calls run outside it, so several pages wait on the network at once.
    private val mutex = Mutex()

    private const val PREFETCH_PAGES = 3

    // Share of the ring around a bubble that must be one color for it to count as a flat bubble.
    private const val MIN_FLAT_SHARE = 0.6f

    private const val AI_CROP_MAX_SIDE = 512

    // Bump when translation or drawing changes, so old cached pages aren't reused.
    private const val CACHE_VERSION = 3

    private const val DOWNLOAD_TRIES = 4

    private var cache: TranslationCache? = null

    // shortcut: kept pages aren't removed with their chapter, only oldest first past this size.
    private const val KEPT_BYTES = 2L * 1024 * 1024 * 1024
    private var kept: TranslationCache? = null

    private const val QUEUE_DIR = "translate_queue"
    private var queueJob: Job? = null
    private val workScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var prefetchJob: Job? = null

    // The page on screen, the pages ahead and downloads can ask for the same page; it's translated once.
    private val running = mutableMapOf<String, Deferred<Translated>>()

    // Pages on screen go first: background work stops while one of them waits.
    private val visibleWaiting = AtomicInteger(0)

    /** A drawn page, or null when it has no text; [fellBack] when the online engine failed and offline was used. */
    internal class Translated(val page: Buffer?, val fellBack: Boolean)

    private class PageText(val bubbles: List<Bubble>, val crops: List<ByteArray>?)

    /**
     * Returns [page] translated when the reader setting is on, otherwise [page] unchanged.
     * With [readerPage], the next pages of its chapter are translated ahead in the background.
     * [onWait] runs before a page that isn't saved translated gets translated, to show the original meanwhile.
     */
    suspend fun translateIfEnabled(
        context: Context,
        page: Buffer,
        readerPage: ReaderPage? = null,
        series: SeriesInfo? = null,
        onWait: (suspend () -> Unit)? = null,
    ): Buffer {
        val prefs = context.appGraph.readerPreferences
        if (!prefs.translatePages.get() || ImageUtil.isAnimatedAndSupported(page)) return page
        // Downloads left to translate when the app last closed carry on.
        startQueue(context)
        return try {
            withContext(Dispatchers.Default) {
                visibleWaiting.incrementAndGet()
                val translated = try {
                    translateCached(context, page, series, onWait = onWait)
                } finally {
                    visibleWaiting.decrementAndGet()
                }
                readerPage?.let { prefetchAfter(context, it, series) }
                translated
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logcat(LogPriority.ERROR, e) { "Page translation failed" }
            withContext(Dispatchers.Main) { context.toast("Translation failed: ${e.message}") }
            page
        }
    }

    /**
     * With [strict], an online failure throws instead of falling back to offline translation. With [keep],
     * the result is also kept for good, for downloaded chapters. [onWait] runs when the page has to be
     * translated rather than read from disk.
     */
    private suspend fun translateCached(
        context: Context,
        page: Buffer,
        series: SeriesInfo?,
        isPrefetch: Boolean = false,
        strict: Boolean = false,
        keep: Boolean = false,
        onWait: (suspend () -> Unit)? = null,
    ): Buffer {
        if (TranslatedMark.isTranslated(page)) return page
        val prefs = context.appGraph.readerPreferences
        val source = prefs.translateSource.get().resolve(series?.sourceLang)
        val target = prefs.translateTarget.get()
        val online = onlineTranslator(context, prefs.translateEngine.get(), target, series)
        val engineKey = when (online) {
            null -> TranslateEngine.OFFLINE.name
            is AiTranslator -> {
                val provider = prefs.translateAiProvider.get()
                val model = prefs.translateAiModel.get().trim()
                // A changed glossary should retranslate pages, not reuse the old wording.
                val glossary = prefs.translateGlossary.get().hashCode()
                "${TranslateEngine.AI.name}:${provider.name}:$model:$glossary"
            }
            is PhoneAiTranslator -> "${TranslateEngine.PHONE_AI.name}:${prefs.translateGlossary.get().hashCode()}"
            else -> TranslateEngine.GOOGLE.name
        }
        val cache = cache ?: TranslationCache(File(context.cacheDir, "translated_pages")).also { cache = it }
        val kept = kept ?: TranslationCache(File(context.filesDir, "translated_downloads"), KEPT_BYTES)
            .also { kept = it }
        val key = cache.key(page, "$CACHE_VERSION|${source.name}|${target.name}|$engineKey")

        kept.get(key)?.let { return if (it.size == 0L) page else it }
        cache.get(key)?.let { hit ->
            if (keep) kept.put(key, hit)
            return if (hit.size == 0L) page else hit
        }
        // A page waiting on screen goes before any further background page.
        if (isPrefetch && visibleWaiting.get() > 0) return page

        val job = synchronized(running) {
            running.getOrPut(key) {
                val original = page.copy()
                workScope.async {
                    translate(context, original, source, target, online, strict)
                        .also { if (!it.fellBack) cache.put(key, it.page) }
                }
            }
        }
        onWait?.invoke()
        val result = try {
            job.await()
        } finally {
            synchronized(running) { if (running[key] === job) running.remove(key) }
        }
        check(!strict || !result.fellBack) { "Online translation failed" }
        if (keep) kept.put(key, result.page)
        return result.page?.copy() ?: page
    }

    /**
     * Queues a page the downloader just saved to be translated in the background, so the download
     * itself runs at full speed. Pages are kept translated for good; a page that keeps failing is
     * translated while reading instead.
     */
    fun queueDownloadedPage(context: Context, file: UniFile, series: SeriesInfo) {
        if (!context.appGraph.readerPreferences.translatePages.get()) return
        val name = "${series.mangaId}~${series.sourceLang}~${System.nanoTime()}"
        val queue = File(context.filesDir, QUEUE_DIR).apply { mkdirs() }
        try {
            file.openInputStream().use { input -> File(queue, name).outputStream().use { input.copyTo(it) } }
        } catch (e: IOException) {
            // The download matters more; this page is translated while reading instead.
            logcat(LogPriority.WARN, e) { "Couldn't queue ${file.name} for translation" }
            File(queue, name).delete()
            return
        }
        startQueue(context)
    }

    private fun startQueue(context: Context) {
        synchronized(this) {
            if (queueJob?.isActive == true) return
            queueJob = workScope.launch { runQueue(context) }
        }
    }

    // One page at a time, oldest first, and only while no page on screen waits.
    private suspend fun runQueue(context: Context) {
        val queue = File(context.filesDir, QUEUE_DIR)
        while (true) {
            val next = queue.listFiles()?.minByOrNull { it.name } ?: return
            while (visibleWaiting.get() > 0 || isHot(context)) delay(5.seconds)
            val (mangaId, sourceLang) = next.name.split('~')
            val series = SeriesInfo(mangaId.toLongOrNull(), sourceLang.takeIf { it != "null" })
            val page = Buffer().also { buffer -> next.inputStream().use { buffer.readFrom(it) } }
            if (!ImageUtil.isAnimatedAndSupported(page)) translateWithRetries(context, page, series)
            next.delete()
        }
    }

    // Translating ahead keeps the processor busy; a warm phone gets a rest so it doesn't overheat and lag.
    private fun isHot(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return false
        val power = context.getSystemService<PowerManager>() ?: return false
        return power.currentThermalStatus >= PowerManager.THERMAL_STATUS_LIGHT
    }

    private suspend fun translateWithRetries(context: Context, page: Buffer, series: SeriesInfo) {
        repeat(DOWNLOAD_TRIES) { attempt ->
            try {
                translateCached(context, page, series, strict = true, keep = true)
                return
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logcat(LogPriority.WARN, e) { "Translating a downloaded page failed (try ${attempt + 1})" }
                // Long waits ride out the per-minute limits of free AI keys: 10, 20 then 40 seconds.
                if (attempt < DOWNLOAD_TRIES - 1) delay((10L shl attempt).seconds)
            }
        }
    }

    private fun prefetchAfter(context: Context, current: ReaderPage, series: SeriesInfo?) {
        if (isHot(context)) return
        val pages = runCatching { current.chapter.pages }.getOrNull() ?: return
        val upcoming = pages.drop(current.index + 1).take(PREFETCH_PAGES)
        prefetchJob?.cancel()
        prefetchJob = workScope.launch {
            for (next in upcoming) {
                // Only pages the reader already downloaded; prefetching never starts a download.
                if (next.status != Page.State.Ready) continue
                val stream = next.stream ?: continue
                launch {
                    try {
                        val bytes = withContext(Dispatchers.IO) { stream().use { Buffer().readFrom(it) } }
                        if (ImageUtil.isAnimatedAndSupported(bytes)) return@launch
                        translateCached(context, bytes, series, isPrefetch = true)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        logcat(LogPriority.WARN, e) { "Translating page ${next.number} ahead failed" }
                    }
                }
            }
        }
    }

    internal suspend fun translate(
        context: Context,
        page: Buffer,
        source: TranslateSource,
        target: TranslateTarget,
        online: PageTextTranslator? = null,
        strict: Boolean = false,
    ): Translated {
        val wantsImages = online?.wantsImages == true
        val found = mutex.withLock { readText(page, source.script, wantsImages) } ?: return Translated(null, false)
        val texts = found.bubbles.map { TextCleanup.sentenceCase(it.text) }
        val inputs = texts.mapIndexed { i, line -> BubbleInput(line, found.crops?.get(i)) }

        val onlineTranslations = online?.let { tryOnline(context, it, inputs, target, strict) }
        val translations = onlineTranslations
            ?: mutex.withLock { texts.map { translateText(context, it, source.code, target.code) } }
        // Null means "leave the original": sound effects and other text drawn as art.
        found.bubbles.zip(translations).forEach { (bubble, translation) -> bubble.translation = translation.orEmpty() }

        val drawn = mutex.withLock { drawPage(page, found.bubbles, target.rtl) }
        return Translated(drawn, fellBack = online != null && onlineTranslations == null)
    }

    /** Null when the page has no text. */
    private suspend fun readText(page: Buffer, script: OcrScript, withCrops: Boolean): PageText? {
        val bitmap = BitmapFactory.decodeStream(page.peek().inputStream()) ?: return null
        try {
            // Text over artwork rather than a flat bubble is a sound effect or a sign: covering it would
            // hide the art, so it stays as drawn and isn't sent to the translator at all.
            val bubbles = BubbleGrouper.group(recognize(bitmap, script))
                .filter { sampleBackground(bitmap, it.box).second >= MIN_FLAT_SHARE }
            if (bubbles.isEmpty()) return null
            return PageText(bubbles, if (withCrops) bubbles.map { cropForAi(bitmap, it.box) } else null)
        } finally {
            bitmap.recycle()
        }
    }

    private fun drawPage(page: Buffer, bubbles: List<Bubble>, rtl: Boolean): Buffer? {
        val options = BitmapFactory.Options().apply { inMutable = true }
        val bitmap = BitmapFactory.decodeStream(page.peek().inputStream(), null, options) ?: return null
        draw(bitmap, bubbles, rtl)
        val jpeg = Buffer().also { bitmap.compress(Bitmap.CompressFormat.JPEG, 95, it.outputStream()) }
        bitmap.recycle()
        return TranslatedMark.mark(jpeg)
    }

    private suspend fun recognize(bitmap: Bitmap, script: OcrScript): List<OcrLine> {
        val recognizer = recognizers.getOrPut(script) {
            TextRecognition.getClient(
                when (script) {
                    OcrScript.LATIN -> TextRecognizerOptions.DEFAULT_OPTIONS
                    OcrScript.JAPANESE -> JapaneseTextRecognizerOptions.Builder().build()
                    OcrScript.KOREAN -> KoreanTextRecognizerOptions.Builder().build()
                    OcrScript.CHINESE -> ChineseTextRecognizerOptions.Builder().build()
                    OcrScript.DEVANAGARI -> DevanagariTextRecognizerOptions.Builder().build()
                },
            )
        }
        val tiles = BubbleGrouper.tiles(bitmap.height, TILE_MAX, TILE_OVERLAP)
        val perTile = tiles.map { tile ->
            val whole = tiles.size == 1
            val slice = if (whole) bitmap else Bitmap.createBitmap(bitmap, 0, tile.top, bitmap.width, tile.height)
            val text = recognizer.process(InputImage.fromBitmap(slice, 0)).await()
            if (slice !== bitmap) slice.recycle()
            text.textBlocks.flatMap { block -> block.lines }.mapNotNull { line ->
                val r = line.boundingBox ?: return@mapNotNull null
                OcrLine(
                    line.text,
                    Box(
                        r.left.toFloat(),
                        r.top.toFloat(),
                        r.right.toFloat(),
                        r.bottom.toFloat(),
                    ).offsetY(tile.top.toFloat()),
                )
            }
        }
        return BubbleGrouper.dedupe(perTile, tiles, TILE_OVERLAP)
    }

    private suspend fun translateText(context: Context, text: String, from: String, to: String): String {
        // OCR text can be in another language than picked, such as English sound effects on a Korean page.
        val detected = languageId.identifyLanguage(text).await()
        val sourceCode = TranslateLanguage.fromLanguageTag(detected) ?: TranslateLanguage.fromLanguageTag(from)
            ?: error("Can't translate from $from")
        val targetCode = TranslateLanguage.fromLanguageTag(to) ?: error("Can't translate to $to")
        if (sourceCode == targetCode) return text

        val translator = translators.getOrPut(sourceCode to targetCode) {
            Translation.getClient(
                TranslatorOptions.Builder().setSourceLanguage(sourceCode).setTargetLanguage(targetCode).build(),
            )
        }
        // About 30 MB per language, once; after that translation works offline.
        if (!isDownloaded(sourceCode) || !isDownloaded(targetCode)) {
            withContext(Dispatchers.Main) {
                context.toast("Downloading translation model, the first page may take a minute")
            }
        }
        translator.downloadModelIfNeeded(DownloadConditions.Builder().build()).await()
        return translator.translate(text).await()
    }

    private suspend fun onlineTranslator(
        context: Context,
        engine: TranslateEngine,
        target: TranslateTarget,
        series: SeriesInfo?,
    ): PageTextTranslator? {
        val graph = context.appGraph
        val prefs = graph.readerPreferences
        val client = graph.networkHelper.client
        return when (engine) {
            TranslateEngine.OFFLINE -> null
            TranslateEngine.GOOGLE -> GoogleWebTranslator(client)
            TranslateEngine.AI -> {
                val provider = prefs.translateAiProvider.get()
                val key = prefs.translateAiKey(provider).get().trim()
                // Models on the user's own computer usually need no key.
                val needsKey = provider != AiProvider.LOCAL && provider != AiProvider.CUSTOM
                if (key.isEmpty() && needsKey) return null
                AiTranslator(
                    client = client,
                    provider = provider,
                    apiKey = key,
                    model = prefs.translateAiModel.get().trim(),
                    baseUrl = prefs.translateAiUrl.get().trim(),
                    targetName = target.englishName,
                    memory = seriesMemory(context, series),
                    userGlossary = AiPrompt.parseUserGlossary(prefs.translateGlossary.get()),
                )
            }
            TranslateEngine.PHONE_AI -> {
                if (PhoneAiModel.state(context) != PhoneAiModel.State.Ready) {
                    warn(context, "The offline AI isn't downloaded yet, using basic offline translation")
                    return null
                }
                PhoneAiTranslator(
                    context = context,
                    targetName = target.englishName,
                    memory = seriesMemory(context, series),
                    userGlossary = AiPrompt.parseUserGlossary(prefs.translateGlossary.get()),
                )
            }
        }
    }

    private fun seriesMemory(context: Context, series: SeriesInfo?): SeriesMemory? =
        series?.mangaId?.let { SeriesMemory.forSeries(File(context.filesDir, "translate_memory"), it) }

    private const val WARNING_GAP_MS = 20_000L
    private var lastWarning = 0L

    /** Null when the online engine fails, so the page falls back to offline translation. */
    private suspend fun tryOnline(
        context: Context,
        translator: PageTextTranslator,
        inputs: List<BubbleInput>,
        target: TranslateTarget,
        strict: Boolean,
    ): List<String?>? = try {
        // "auto" lets the engine notice when the picked source language is wrong.
        translator.translate(inputs, "auto", target.code)
    } catch (e: Exception) {
        if (strict || e is CancellationException) throw e
        logcat(LogPriority.WARN, e) { "Online translation failed, using offline" }
        warn(context, "AI translation failed, so this page used basic offline translation: ${e.message}")
        null
    }

    // At most one warning every few seconds, since several pages are translated at once.
    private suspend fun warn(context: Context, message: String) {
        val now = System.currentTimeMillis()
        if (now - lastWarning < WARNING_GAP_MS) return
        lastWarning = now
        withContext(Dispatchers.Main) { context.toast(message) }
    }

    /** A small JPEG of the bubble and a margin around it, so a model that can see reads the text itself. */
    private fun cropForAi(bitmap: Bitmap, box: Box): ByteArray {
        val padded = box.inflate(max(box.width, box.height) * 0.1f + 8f)
        val left = padded.left.toInt().coerceIn(0, bitmap.width - 1)
        val top = padded.top.toInt().coerceIn(0, bitmap.height - 1)
        val right = padded.right.toInt().coerceIn(left + 1, bitmap.width)
        val bottom = padded.bottom.toInt().coerceIn(top + 1, bitmap.height)
        val crop = Bitmap.createBitmap(bitmap, left, top, right - left, bottom - top)
        val scale = min(1f, AI_CROP_MAX_SIDE.toFloat() / max(crop.width, crop.height))
        val scaled = if (scale < 1f) {
            Bitmap.createScaledBitmap(
                crop,
                (crop.width * scale).toInt().coerceAtLeast(1),
                (crop.height * scale).toInt().coerceAtLeast(1),
                true,
            )
        } else {
            crop
        }
        val bytes = java.io.ByteArrayOutputStream().also {
            scaled.compress(Bitmap.CompressFormat.JPEG, 85, it)
        }.toByteArray()
        if (scaled !== crop) scaled.recycle()
        if (crop !== bitmap) crop.recycle()
        return bytes
    }

    private suspend fun isDownloaded(language: String): Boolean =
        RemoteModelManager.getInstance().isModelDownloaded(TranslateRemoteModel.Builder(language).build()).await()

    private fun draw(bitmap: Bitmap, bubbles: List<Bubble>, rtl: Boolean) {
        val canvas = Canvas(bitmap)
        val fill = Paint(Paint.ANTI_ALIAS_FLAG)
        for (bubble in bubbles) {
            if (bubble.translation.isBlank()) continue
            val background = sampleBackground(bitmap, bubble.box).first
            fill.color = background
            val cover = bubble.box.inflate(4f)
            canvas.drawRoundRect(RectF(cover.left, cover.top, cover.right, cover.bottom), 6f, 6f, fill)

            val area = textArea(bubble)
            val ink = if (ColorUtils.calculateLuminance(background) > 0.45) Color.BLACK else Color.WHITE
            val layout = fitText(bubble.translation, area.width.toInt(), area.height, rtl, ink)
            canvas.save()
            canvas.translate(area.left, area.top + (area.height - layout.height) / 2)
            layout.draw(canvas)
            canvas.restore()
        }
    }

    /** A vertical Japanese column is too narrow for horizontal text, so widen it around its center. */
    private fun textArea(bubble: Bubble): Box {
        if (!bubble.vertical) return bubble.box
        val half = max(bubble.box.width, bubble.box.height * 0.7f) / 2
        return Box(bubble.box.centerX - half, bubble.box.top, bubble.box.centerX + half, bubble.box.bottom)
    }

    /** Largest text size, by binary search, at which the text wraps inside the area. */
    private fun fitText(text: String, width: Int, height: Float, rtl: Boolean, color: Int): StaticLayout {
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            typeface = Typeface.DEFAULT_BOLD
        }
        fun layout(size: Float): StaticLayout {
            paint.textSize = size
            return StaticLayout.Builder.obtain(text, 0, text.length, TextPaint(paint), max(1, width))
                .setAlignment(Layout.Alignment.ALIGN_CENTER)
                .setTextDirection(if (rtl) TextDirectionHeuristics.RTL else TextDirectionHeuristics.LTR)
                .setLineSpacing(0f, 1.1f)
                .build()
        }
        var low = 10f
        var high = min(64f, max(low, height))
        var best = layout(low)
        repeat(10) {
            val mid = (low + high) / 2
            val candidate = layout(mid)
            if (candidate.height <= height) {
                best = candidate
                low = mid
            } else {
                high = mid
            }
        }
        return best
    }

    /** Most common color on the ring just outside the box, which is usually the bubble fill. */
    private fun sampleBackground(bitmap: Bitmap, box: Box): Pair<Int, Float> {
        val ring = box.inflate(3f)
        val counts = HashMap<Int, Int>()
        fun add(x: Int, y: Int) {
            if (x !in 0 until bitmap.width || y !in 0 until bitmap.height) return
            val c = bitmap.getPixel(x, y)
            // Quantize so near-identical colors count together.
            val key = (Color.red(c) shr 3 shl 10) or (Color.green(c) shr 3 shl 5) or (Color.blue(c) shr 3)
            counts[key] = (counts[key] ?: 0) + 1
        }
        val step = max(1, ((ring.width + ring.height) / 200).toInt())
        for (x in ring.left.toInt()..ring.right.toInt() step step) {
            add(x, ring.top.toInt())
            add(x, ring.bottom.toInt())
        }
        for (y in ring.top.toInt()..ring.bottom.toInt() step step) {
            add(ring.left.toInt(), y)
            add(ring.right.toInt(), y)
        }
        val top = counts.maxByOrNull { it.value } ?: return Color.WHITE to 1f
        val key = top.key
        val share = top.value.toFloat() / counts.values.sum()
        fun channel(v: Int) = (v shl 3) or (v shr 2)
        return Color.rgb(channel(key shr 10 and 31), channel(key shr 5 and 31), channel(key and 31)) to share
    }

    private suspend fun <T> Task<T>.await(): T = suspendCancellableCoroutine { cont ->
        addOnSuccessListener { cont.resume(it) }
        addOnFailureListener { cont.resumeWithException(it) }
        addOnCanceledListener { cont.cancel() }
    }
}
