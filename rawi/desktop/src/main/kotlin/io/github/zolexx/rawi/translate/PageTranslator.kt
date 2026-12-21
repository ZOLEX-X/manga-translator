package io.github.zolexx.rawi.translate

import io.github.zolexx.rawi.Rawi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.FilterMipmap
import org.jetbrains.skia.FilterMode
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageInfo
import org.jetbrains.skia.MipmapMode
import org.jetbrains.skia.Paint
import org.jetbrains.skia.RRect
import org.jetbrains.skia.Rect
import org.jetbrains.skia.Surface
import org.jetbrains.skia.paragraph.Alignment
import org.jetbrains.skia.paragraph.Direction
import org.jetbrains.skia.paragraph.Paragraph
import org.jetbrains.skia.paragraph.ParagraphBuilder
import org.jetbrains.skia.paragraph.ParagraphStyle
import org.jetbrains.skia.paragraph.TextStyle
import java.io.File
import java.io.IOException
import kotlin.math.abs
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
 * Translates the text of one page on the desktop: [Ocr] finds and reads the text, a translator turns
 * each bubble into the target language, and Skia draws the translation over the bubble.
 * The same steps and translators as the phone app, with Tesseract in place of ML Kit.
 */
object PageTranslator {

    const val VERSION = 1

    // A webtoon strip is read in slices, so the text finder works on a bounded image.
    private const val TILE_MAX = 1600
    private const val TILE_OVERLAP = 200
    private const val MAX_WIDTH = 1280
    private const val MIN_FLAT_SHARE = 0.6f
    private const val AI_CROP_MAX_SIDE = 512
    private const val LOCAL_AI_URL = "http://localhost:11434/v1"

    private val cpu = Mutex()

    /** Replaces every translator, for tests without the network. */
    internal var testTranslator: PageTextTranslator? = null

    /** A page scaled to at most [MAX_WIDTH] wide: the Skia image to draw on, and its pixels to read. */
    private class PageImage(val image: Image, val pixels: IntArray) {
        val width get() = image.width
        val height get() = image.height
        fun pixel(x: Int, y: Int) = pixels[y * width + x]
    }

    suspend fun translate(page: ByteArray, config: TranslateConfig): PageResult {
        val online = onlineTranslator(config)
        val img = cpu.withLock { decode(page) } ?: return PageResult(null)
        try {
            val bubbles = cpu.withLock {
                BubbleGrouper.group(recognize(img, config.source.script).filter(BubbleGrouper::usable))
                    // Text over artwork or screentone still gets translated, drawn in a caption box.
                    .onEach { it.flat = sampleBackground(img, it.box).second >= MIN_FLAT_SHARE }
                    .filterNot { !config.sfx && !it.flat && BubbleGrouper.looksLikeSoundEffect(it.text) }
            }
            if (bubbles.isEmpty()) return PageResult(null)
            val crops = if (online.wantsImages) bubbles.map { cropForAi(img, it.box) } else null
            val texts = bubbles.map { TextCleanup.sentenceCase(it.text) }
            val inputs = texts.mapIndexed { i, text -> BubbleInput(text, crops?.get(i)) }

            var note: String? = null
            val fixes = Corrections.forSeries(config.seriesId, config.target.code)
            // Every line already fixed by hand needs no translator.
            val translations = if (fixes.isNotEmpty() && texts.all { Corrections.normalize(it) in fixes }) {
                Corrections.apply(fixes, texts, texts.map { null })
            } else {
                Corrections.apply(fixes, texts, tryTranslators(online, inputs, config) { note = it })
            }
            bubbles.zip(translations).forEach { (bubble, t) -> bubble.translation = t.orEmpty() }
            val out = cpu.withLock { draw(img, bubbles, config.target.rtl, config.font) }
            return PageResult(out, note, texts.zip(translations) { o, t -> PageLine(o, t.orEmpty()) })
        } finally {
            img.image.close()
        }
    }

    /** The chosen engine, then Google; throws when both fail, so the page can be tried again. */
    private suspend fun tryTranslators(
        online: PageTextTranslator,
        inputs: List<BubbleInput>,
        config: TranslateConfig,
        onFallback: (String) -> Unit,
    ): List<String?> {
        try {
            return online.translate(inputs, "auto", config.target.code)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (online is GoogleWebTranslator) throw IOException("Google Translate failed: ${e.message}", e)
            onFallback("${config.engine.label} failed (${e.message}), used Google Translate")
        }
        return GoogleWebTranslator(Rawi.network.client, seriesGlossary(config)).translate(inputs, "auto", config.target.code)
    }

    // There is no offline translator on the desktop; that choice uses Google.
    private fun onlineTranslator(config: TranslateConfig): PageTextTranslator {
        testTranslator?.let { return it }
        val needsKey = config.provider != AiProvider.LOCAL && config.provider != AiProvider.CUSTOM
        if (config.engine != TranslateEngine.AI || (config.apiKey.isEmpty() && needsKey)) {
            return GoogleWebTranslator(Rawi.network.client, seriesGlossary(config))
        }
        return AiTranslator(
            client = Rawi.network.client,
            provider = config.provider,
            apiKey = config.apiKey,
            model = config.model,
            // The phone's default points at a PC on the network; here the model runs on this PC.
            baseUrl = config.aiUrl.ifBlank { if (config.provider == AiProvider.LOCAL) LOCAL_AI_URL else "" },
            targetName = config.target.englishName,
            memory = config.seriesId?.let { SeriesMemory.forSeries(File(Rawi.app.filesDir, "translate_memory"), it) },
            userGlossary = AiPrompt.parseUserGlossary(config.glossary),
        )
    }

    private fun decode(bytes: ByteArray): PageImage? {
        val source = runCatching { Image.makeFromEncoded(bytes) }.getOrNull() ?: return null
        val image = if (source.width <= MAX_WIDTH) {
            source
        } else {
            val h = (source.height * MAX_WIDTH.toFloat() / source.width).toInt().coerceAtLeast(1)
            Surface.makeRasterN32Premul(MAX_WIDTH, h).use { surface ->
                surface.canvas.drawImageRect(
                    source, Rect.makeWH(source.width.toFloat(), source.height.toFloat()), Rect.makeWH(MAX_WIDTH.toFloat(), h.toFloat()),
                    FilterMipmap(FilterMode.LINEAR, MipmapMode.LINEAR), null, true,
                )
                surface.makeImageSnapshot()
            }.also { source.close() }
        }
        val info = ImageInfo(image.width, image.height, ColorType.BGRA_8888, ColorAlphaType.UNPREMUL)
        val bytesOut = org.jetbrains.skia.Bitmap().use { bitmap ->
            bitmap.allocPixels(info)
            image.readPixels(bitmap, 0, 0)
            bitmap.readPixels(info, image.width * 4, 0, 0) ?: return null.also { image.close() }
        }
        // BGRA bytes to ARGB ints.
        val pixels = IntArray(image.width * image.height) { i ->
            val o = i * 4
            ((bytesOut[o + 3].toInt() and 0xff) shl 24) or ((bytesOut[o + 2].toInt() and 0xff) shl 16) or
                ((bytesOut[o + 1].toInt() and 0xff) shl 8) or (bytesOut[o].toInt() and 0xff)
        }
        return PageImage(image, pixels)
    }

    private fun recognize(img: PageImage, script: OcrScript): List<OcrLine> {
        val tiles = BubbleGrouper.tiles(img.height, TILE_MAX, TILE_OVERLAP)
        val perTile = tiles.map { tile ->
            val gray = ByteArray(img.width * tile.height) { i ->
                val c = img.pixels[tile.top * img.width + i]
                luminance(c).toInt().toByte()
            }
            Ocr.read(gray, img.width, tile.height, script).map { it.copy(box = it.box.offsetY(tile.top.toFloat())) }
        }
        return BubbleGrouper.dedupe(perTile, tiles, TILE_OVERLAP)
    }

    private fun cropForAi(img: PageImage, box: Box): ByteArray {
        val padded = box.inflate(max(box.width, box.height) * 0.1f + 8f)
        val left = padded.left.toInt().coerceIn(0, img.width - 1)
        val top = padded.top.toInt().coerceIn(0, img.height - 1)
        val right = padded.right.toInt().coerceIn(left + 1, img.width)
        val bottom = padded.bottom.toInt().coerceIn(top + 1, img.height)
        val scale = min(1f, AI_CROP_MAX_SIDE.toFloat() / max(right - left, bottom - top))
        val w = ((right - left) * scale).toInt().coerceAtLeast(1)
        val h = ((bottom - top) * scale).toInt().coerceAtLeast(1)
        return Surface.makeRasterN32Premul(w, h).use { surface ->
            surface.canvas.drawImageRect(
                img.image,
                Rect.makeLTRB(left.toFloat(), top.toFloat(), right.toFloat(), bottom.toFloat()),
                Rect.makeWH(w.toFloat(), h.toFloat()),
                FilterMipmap(FilterMode.LINEAR, MipmapMode.NONE), null, true,
            )
            surface.makeImageSnapshot().use { it.encodeToData(EncodedImageFormat.JPEG, 85)!!.bytes }
        }
    }

    private fun draw(img: PageImage, bubbles: List<Bubble>, rtl: Boolean, font: BubbleFont): ByteArray =
        Surface.makeRasterN32Premul(img.width, img.height).use { surface ->
            val canvas = surface.canvas
            canvas.drawImage(img.image, 0f, 0f)
            val fill = Paint().apply { isAntiAlias = true }
            for (bubble in bubbles) {
                if (bubble.translation.isBlank()) continue
                // Over art the sampled color is noise, so the caption gets a clean box: dark over dark art.
                val sampled = sampleBackground(img, bubble.box).first
                val background = when {
                    bubble.flat -> sampled
                    luminance(sampled) < 80 -> DARK_BOX
                    else -> WHITE
                }
                fill.color = background
                val cover = bubble.box.inflate(if (bubble.flat) 4f else 8f)
                val radius = if (bubble.flat) 6f else 14f
                canvas.drawRRect(RRect.makeLTRB(cover.left, cover.top, cover.right, cover.bottom, radius), fill)
                val area = if (bubble.flat) roomInBubble(img, textArea(bubble), background) else textArea(bubble)
                val ink = if (luminance(background) / 255f > 0.45f) BLACK else WHITE
                val paragraph = fitText(bubble.translation, area.width, area.height, rtlText(bubble.translation, rtl), ink, font)
                paragraph.paint(canvas, area.left, area.top + (area.height - paragraph.height) / 2)
                paragraph.close()
            }
            surface.makeImageSnapshot().use { it.encodeToData(EncodedImageFormat.JPEG, 90)!!.bytes }
        }

    /** Direction from the first strong letter, so a fix typed in English isn't laid out right to left. */
    internal fun rtlText(text: String, fallback: Boolean): Boolean {
        for (c in text) {
            when (Character.getDirectionality(c)) {
                Character.DIRECTIONALITY_RIGHT_TO_LEFT, Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC -> return true
                Character.DIRECTIONALITY_LEFT_TO_RIGHT -> return false
            }
        }
        return fallback
    }

    /** A vertical Japanese column is too narrow for horizontal text, so widen it around its center. */
    private fun textArea(bubble: Bubble): Box {
        if (!bubble.vertical) return bubble.box
        val half = max(bubble.box.width, bubble.box.height * 0.7f) / 2
        return Box(bubble.box.centerX - half, bubble.box.top, bubble.box.centerX + half, bubble.box.bottom)
    }

    /**
     * The space the translation may use: [area] grown towards the bubble's outline, so a short line in
     * a big bubble isn't drawn tiny. Scans out from the middle while the bubble's [fill] color goes on,
     * then keeps the inner part, since bubbles are round.
     */
    private fun roomInBubble(img: PageImage, area: Box, fill: Int): Box {
        fun same(x: Int, y: Int): Boolean {
            if (x !in 0 until img.width || y !in 0 until img.height) return false
            val c = img.pixel(x, y)
            return abs((c shr 16 and 0xff) - (fill shr 16 and 0xff)) + abs((c shr 8 and 0xff) - (fill shr 8 and 0xff)) +
                abs((c and 0xff) - (fill and 0xff)) < 60
        }
        val cx = area.centerX.toInt()
        val cy = area.centerY.toInt()
        val maxGrowX = area.width.toInt()
        val maxGrowY = area.height.toInt() * 2
        fun reach(from: Int, step: Int, limit: Int, at: (Int) -> Boolean): Int {
            var d = 0
            while (d < limit && at(from + step * (d + 1))) d++
            return d
        }
        val left = reach(area.left.toInt(), -1, maxGrowX) { same(it, cy) }
        val right = reach(area.right.toInt(), 1, maxGrowX) { same(it, cy) }
        val up = reach(area.top.toInt(), -1, maxGrowY) { same(cx, it) }
        val down = reach(area.bottom.toInt(), 1, maxGrowY) { same(cx, it) }
        // About two thirds of the free space: the inside of an oval, with a margin from its outline.
        val grownX = min(left, right) * 0.65f
        val grownY = min(up, down) * 0.55f
        return Box(area.left - grownX, area.top - grownY, area.right + grownX, area.bottom + grownY)
    }

    /** Largest text size, by binary search, at which the text wraps inside the area. */
    private fun fitText(text: String, width: Float, height: Float, rtl: Boolean, color: Int, font: BubbleFont): Paragraph {
        fun build(size: Float): Paragraph {
            val style = ParagraphStyle().apply {
                alignment = Alignment.CENTER
                direction = if (rtl) Direction.RTL else Direction.LTR
            }
            val textStyle = TextStyle().apply {
                this.color = color
                fontSize = size
                fontFamilies = font.families(rtl)
                fontStyle = org.jetbrains.skia.FontStyle.BOLD
                this.height = 1.1f
            }
            return ParagraphBuilder(style, BubbleFont.collection).use { builder ->
                builder.pushStyle(textStyle).addText(text).build()
            }.apply { this.layout(max(1f, width)) }
        }
        fun fits(p: Paragraph) = p.height <= height && p.longestLine <= width + 0.5f
        var low = 10f
        var high = min(64f, max(low, height))
        var best = build(low)
        repeat(10) {
            val mid = (low + high) / 2
            val candidate = build(mid)
            if (fits(candidate)) {
                best.close()
                best = candidate
                low = mid
            } else {
                candidate.close()
                high = mid
            }
        }
        return best
    }

    /** Most common color on the ring just outside the box (usually the bubble fill), and its share. */
    private fun sampleBackground(img: PageImage, box: Box): Pair<Int, Float> {
        val ring = box.inflate(3f)
        val counts = HashMap<Int, Int>()
        fun add(x: Int, y: Int) {
            if (x !in 0 until img.width || y !in 0 until img.height) return
            val c = img.pixel(x, y)
            val key = ((c shr 16 and 0xff) shr 3 shl 10) or ((c shr 8 and 0xff) shr 3 shl 5) or ((c and 0xff) shr 3)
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
        val top = counts.maxByOrNull { it.value } ?: return WHITE to 1f
        val share = top.value.toFloat() / counts.values.sum()
        fun channel(v: Int) = (v shl 3) or (v shr 2)
        val key = top.key
        val color = (0xff shl 24) or (channel(key shr 10 and 31) shl 16) or (channel(key shr 5 and 31) shl 8) or channel(key and 31)
        return color to share
    }

    private fun luminance(c: Int): Float = 0.299f * (c shr 16 and 0xff) + 0.587f * (c shr 8 and 0xff) + 0.114f * (c and 0xff)

    private const val WHITE = -0x1
    private const val BLACK = -0x1000000
    private const val DARK_BOX = -0xefeff0 // 0xFF101010
}
