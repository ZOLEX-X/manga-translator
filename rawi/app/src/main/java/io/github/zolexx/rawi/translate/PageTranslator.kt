package io.github.zolexx.rawi.translate

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.text.Layout
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import android.util.Log
import androidx.core.graphics.ColorUtils
import com.google.android.gms.tasks.Task
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.nl.languageid.LanguageIdentification
import com.google.mlkit.nl.languageid.LanguageIdentificationOptions
import com.google.mlkit.nl.translate.TranslateLanguage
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
import io.github.zolexx.rawi.Rawi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.max
import kotlin.math.min

/** Everything that decides how a page is translated; [cacheKey] changes when any of it does. */
data class TranslateConfig(
    val engine: TranslateEngine,
    val source: TranslateSource,
    val target: TranslateTarget,
    val provider: AiProvider,
    val apiKey: String,
    val model: String,
    val aiUrl: String,
    val glossary: String,
    val seriesId: Long?,
    val font: BubbleFont = BubbleFont.AUTO,
    /** Translate sound effects over the art too. */
    val sfx: Boolean = false,
) {
    val cacheKey: String
        get() = listOf(
            PageTranslator.VERSION, engine, source, target, font,
            if (engine == TranslateEngine.AI) "$provider:$model:${glossary.hashCode()}" else "",
            // Google pages translate again when the series' names change; with none, older pages still count.
            if (engine == TranslateEngine.GOOGLE) seriesGlossary(this).takeIf { it.isNotEmpty() }?.hashCode()?.toString().orEmpty() else "",
        ).plus(if (sfx) listOf("sfx") else emptyList()).joinToString("|") // Added only when on, so older cached pages still count.

    companion object {
        fun current(seriesId: Long?, sourceLang: String?): TranslateConfig {
            val s = Rawi.settings
            val provider = s.aiProvider.get()
            return TranslateConfig(
                engine = s.translateEngine.get(),
                source = s.translateSource.get().resolve(sourceLang),
                target = s.translateTarget.get(),
                provider = provider,
                apiKey = s.aiKey(provider).get().trim(),
                model = s.aiModel.get().trim(),
                aiUrl = s.aiUrl.get().trim(),
                glossary = s.glossary.get(),
                seriesId = seriesId,
                font = s.bubbleFont.get(),
                sfx = s.translateSfx.get(),
            )
        }
    }
}

/** One translated bubble: the text OCR read and the translation drawn. */
@kotlinx.serialization.Serializable
data class PageLine(val original: String, val translation: String)

/** What happened to one page. [note] explains a fallback, to show the reader once. */
class PageResult(val image: ByteArray?, val note: String? = null, val lines: List<PageLine> = emptyList())

/**
 * Translates the text of one page: ML Kit finds the text on the phone, a translator turns each
 * bubble into the target language, and the translation is drawn over the bubble.
 *
 * Heat: only one page is read or drawn at a time, pages are scaled down before reading, and the
 * default engines translate on a server, so the phone's processor does little work.
 */
object PageTranslator {

    const val VERSION = 3
    private const val TAG = "PageTranslator"

    // A webtoon strip is read in slices, so OCR sees text at a readable size.
    private const val TILE_MAX = 1600
    private const val TILE_OVERLAP = 200
    private const val MAX_WIDTH = 1280
    private const val MAX_PIXELS = 24_000_000
    private const val MIN_FLAT_SHARE = 0.6f
    private const val AI_CROP_MAX_SIDE = 512

    private val cpu = Mutex()
    private val recognizers = mutableMapOf<OcrScript, TextRecognizer>()
    private val translators = mutableMapOf<Pair<String, String>, Translator>()
    private val languageId by lazy {
        LanguageIdentification.getClient(LanguageIdentificationOptions.Builder().setConfidenceThreshold(0.6f).build())
    }

    suspend fun translate(page: ByteArray, config: TranslateConfig): PageResult {
        val online = onlineTranslator(config)
        val bitmap = cpu.withLock { decode(page) } ?: return PageResult(null)
        try {
            val bubbles = cpu.withLock {
                BubbleGrouper.group(recognize(bitmap, config.source.script).filter { BubbleGrouper.usable(it, plain = isPlain(bitmap, it.box)) })
                    // Text over artwork or screentone still gets translated, drawn in a caption box.
                    .onEach { it.flat = isPlain(bitmap, it.box) }
                    .filterNot { !config.sfx && !it.flat && BubbleGrouper.looksLikeSoundEffect(it.text) }
            }
            if (bubbles.isEmpty()) return PageResult(null)
            val crops = if (online?.wantsImages == true) bubbles.map { cropForAi(bitmap, it.box) } else null
            val texts = bubbles.map { TextCleanup.sentenceCase(it.text) }
            val inputs = texts.mapIndexed { i, text -> BubbleInput(text, crops?.get(i)) }

            var note: String? = null
            val fixes = Corrections.forSeries(config.seriesId, config.target.code)
            // Every line already fixed by hand needs no translator.
            val translations = if (fixes.isNotEmpty() && texts.all { Corrections.normalize(it) in fixes }) {
                Corrections.apply(fixes, texts, texts.map { null })
            } else {
                val raw = tryTranslators(online, inputs, config) { note = it }
                    ?: cpu.withLock { texts.map { offline(it, config.source.code, config.target.code) } }
                Corrections.apply(fixes, texts, raw)
            }
            bubbles.zip(translations).forEach { (bubble, t) -> bubble.translation = t.orEmpty() }
            val out = cpu.withLock {
                draw(bitmap, bubbles, config.target.rtl, config.font)
                ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }.toByteArray()
            }
            return PageResult(out, note, texts.zip(translations) { o, t -> PageLine(o, t.orEmpty()) })
        } finally {
            bitmap.recycle()
        }
    }

    /** The chosen engine, then Google, then the offline translator; null means use offline. */
    private suspend fun tryTranslators(
        online: PageTextTranslator?,
        inputs: List<BubbleInput>,
        config: TranslateConfig,
        onFallback: (String) -> Unit,
    ): List<String?>? {
        if (online == null) return null
        try {
            return online.translate(inputs, "auto", config.target.code)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "${config.engine} failed", e)
            onFallback("${config.engine.label} failed (${e.message}), used a backup translator")
        }
        if (online !is GoogleWebTranslator) {
            try {
                return GoogleWebTranslator(Rawi.network.client, seriesGlossary(config)).translate(inputs, "auto", config.target.code)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Google fallback failed", e)
            }
        }
        return null
    }

    private fun onlineTranslator(config: TranslateConfig): PageTextTranslator? = when (config.engine) {
        TranslateEngine.OFFLINE -> null
        TranslateEngine.GOOGLE -> GoogleWebTranslator(Rawi.network.client, seriesGlossary(config))
        TranslateEngine.AI -> {
            val needsKey = config.provider != AiProvider.LOCAL && config.provider != AiProvider.CUSTOM
            if (config.apiKey.isEmpty() && needsKey) {
                GoogleWebTranslator(Rawi.network.client, seriesGlossary(config))
            } else {
                AiTranslator(
                    client = Rawi.network.client,
                    provider = config.provider,
                    apiKey = config.apiKey,
                    model = config.model,
                    baseUrl = config.aiUrl,
                    targetName = config.target.englishName,
                    memory = config.seriesId?.let { SeriesMemory.forSeries(File(Rawi.app.filesDir, "translate_memory"), it) },
                    userGlossary = AiPrompt.parseUserGlossary(config.glossary),
                )
            }
        }
    }

    /** A mutable copy no wider than [MAX_WIDTH] and no bigger than [MAX_PIXELS], to bound memory. */
    private fun decode(bytes: ByteArray): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0) return null
        var sample = 1
        while (bounds.outWidth / sample > MAX_WIDTH * 2 ||
            (bounds.outWidth / sample).toLong() * (bounds.outHeight / sample) > MAX_PIXELS
        ) {
            sample *= 2
        }
        val options = BitmapFactory.Options().apply {
            inSampleSize = sample
            inMutable = true
        }
        val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options) ?: return null
        if (decoded.width <= MAX_WIDTH) return decoded
        val scale = MAX_WIDTH.toFloat() / decoded.width
        val scaled = Bitmap.createScaledBitmap(decoded, MAX_WIDTH, (decoded.height * scale).toInt(), true)
        decoded.recycle()
        return if (scaled.isMutable) scaled else scaled.copy(Bitmap.Config.ARGB_8888, true).also { scaled.recycle() }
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
            text.textBlocks.flatMap { it.lines }.mapNotNull { line ->
                val r = line.boundingBox ?: return@mapNotNull null
                OcrLine(
                    line.text,
                    Box(r.left.toFloat(), r.top.toFloat(), r.right.toFloat(), r.bottom.toFloat()).offsetY(tile.top.toFloat()),
                    confidence = line.confidence,
                    angle = line.angle,
                )
            }
        }
        return BubbleGrouper.dedupe(perTile, tiles, TILE_OVERLAP)
    }

    private suspend fun offline(text: String, from: String, to: String): String {
        // OCR text can be in another language than picked, such as English sound effects on a Korean page.
        val detected = languageId.identifyLanguage(text).await()
        val sourceCode = TranslateLanguage.fromLanguageTag(detected) ?: TranslateLanguage.fromLanguageTag(from)
            ?: return text
        val targetCode = TranslateLanguage.fromLanguageTag(to) ?: return text
        if (sourceCode == targetCode) return text
        val translator = translators.getOrPut(sourceCode to targetCode) {
            Translation.getClient(
                TranslatorOptions.Builder().setSourceLanguage(sourceCode).setTargetLanguage(targetCode).build(),
            )
        }
        // About 30 MB per language, once.
        translator.downloadModelIfNeeded(DownloadConditions.Builder().build()).await()
        return translator.translate(text).await()
    }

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
        val bytes = ByteArrayOutputStream().also { scaled.compress(Bitmap.CompressFormat.JPEG, 85, it) }.toByteArray()
        if (scaled !== crop) scaled.recycle()
        if (crop !== bitmap) crop.recycle()
        return bytes
    }

    private fun draw(bitmap: Bitmap, bubbles: List<Bubble>, rtl: Boolean, font: BubbleFont) {
        val canvas = Canvas(bitmap)
        val fill = Paint(Paint.ANTI_ALIAS_FLAG)
        for (bubble in bubbles) {
            if (bubble.translation.isBlank()) continue
            // Over art the sampled color is noise, so the caption gets a clean white box.
            val background = if (bubble.flat) sampleBackground(bitmap, bubble.box).first else Color.WHITE
            fill.color = background
            val cover = bubble.box.inflate(if (bubble.flat) 4f else 8f)
            val radius = if (bubble.flat) 6f else 14f
            canvas.drawRoundRect(RectF(cover.left, cover.top, cover.right, cover.bottom), radius, radius, fill)
            // In a bubble the translation may spread towards its outline, so a short line isn't drawn tiny.
            val area = if (bubble.flat) {
                BubbleGrouper.roomInBubble(textArea(bubble), background) { x, y ->
                    if (x in 0 until bitmap.width && y in 0 until bitmap.height) bitmap.getPixel(x, y) else null
                }
            } else {
                textArea(bubble)
            }
            val ink = if (ColorUtils.calculateLuminance(background) > 0.45) Color.BLACK else Color.WHITE
            val layout = fitText(bubble.translation, area.width.toInt(), area.height, rtl, ink, font)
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
    private fun fitText(text: String, width: Int, height: Float, rtl: Boolean, color: Int, font: BubbleFont): StaticLayout {
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            font.applyTo(this, rtl)
        }
        fun layout(size: Float): StaticLayout {
            paint.textSize = size
            return StaticLayout.Builder.obtain(text, 0, text.length, TextPaint(paint), max(1, width))
                .setAlignment(Layout.Alignment.ALIGN_CENTER)
                .setTextDirection(if (rtl) TextDirectionHeuristics.FIRSTSTRONG_RTL else TextDirectionHeuristics.FIRSTSTRONG_LTR)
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

    /** Most common color on the ring just outside the box (usually the bubble fill), and its share. */
    /** Text on a plain bubble or box, not over art. */
    private fun isPlain(bitmap: Bitmap, box: Box) = sampleBackground(bitmap, box).second >= MIN_FLAT_SHARE

    private fun sampleBackground(bitmap: Bitmap, box: Box): Pair<Int, Float> {
        val ring = box.inflate(3f)
        val counts = HashMap<Int, Int>()
        fun add(x: Int, y: Int) {
            if (x !in 0 until bitmap.width || y !in 0 until bitmap.height) return
            val c = bitmap.getPixel(x, y)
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
        val share = top.value.toFloat() / counts.values.sum()
        fun channel(v: Int) = (v shl 3) or (v shr 2)
        val key = top.key
        return Color.rgb(channel(key shr 10 and 31), channel(key shr 5 and 31), channel(key and 31)) to share
    }

    private suspend fun <T> Task<T>.await(): T = suspendCancellableCoroutine { cont ->
        addOnSuccessListener { cont.resume(it) }
        addOnFailureListener { cont.resumeWithException(it) }
        addOnCanceledListener { cont.cancel() }
    }
}
