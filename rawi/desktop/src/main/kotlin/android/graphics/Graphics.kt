// Stand-in for the Android class of the same name, for extension code running on a desktop.
package android.graphics

import java.awt.BasicStroke
import java.awt.Font
import java.awt.RenderingHints
import java.awt.Shape
import java.awt.font.FontRenderContext
import java.awt.font.TextLayout
import java.awt.geom.AffineTransform
import java.awt.geom.Rectangle2D
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import javax.imageio.IIOImage
import javax.imageio.ImageIO
import javax.imageio.ImageWriteParam
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** An image in memory, backed by a BufferedImage, for extensions that reassemble scrambled pages. */
class Bitmap internal constructor(internal var image: BufferedImage) {
    val width: Int get() = image.width
    val height: Int get() = image.height
    val isRecycled: Boolean get() = false
    val config: Config get() = Config.ARGB_8888

    fun recycle() {}

    fun getPixel(x: Int, y: Int): Int = image.getRGB(x, y)
    fun setPixel(x: Int, y: Int, color: Int) = image.setRGB(x, y, color)

    fun getPixels(pixels: IntArray, offset: Int, stride: Int, x: Int, y: Int, width: Int, height: Int) {
        image.getRGB(x, y, width, height, pixels, offset, stride)
    }

    fun setPixels(pixels: IntArray, offset: Int, stride: Int, x: Int, y: Int, width: Int, height: Int) {
        image.setRGB(x, y, width, height, pixels, offset, stride)
    }

    fun eraseColor(color: Int) {
        image.setRGB(0, 0, width, height, IntArray(width * height) { color }, 0, width)
    }

    /** Pixels as Android's ARGB_8888 stores them: R, G, B, A bytes. */
    fun copyPixelsFromBuffer(src: java.nio.Buffer) {
        val bytes = src as java.nio.ByteBuffer
        val argb = IntArray(width * height) {
            val r = bytes.get().toInt() and 0xFF
            val g = bytes.get().toInt() and 0xFF
            val b = bytes.get().toInt() and 0xFF
            val a = bytes.get().toInt() and 0xFF
            (a shl 24) or (r shl 16) or (g shl 8) or b
        }
        image.setRGB(0, 0, width, height, argb, 0, width)
    }

    fun copy(config: Config?, isMutable: Boolean): Bitmap = createBitmap(this, 0, 0, width, height)

    fun compress(format: CompressFormat, quality: Int, stream: OutputStream): Boolean {
        val rgb = BufferedImage(width, height, if (format == CompressFormat.PNG) BufferedImage.TYPE_INT_ARGB else BufferedImage.TYPE_INT_RGB)
        rgb.createGraphics().apply { drawImage(image, 0, 0, null); dispose() }
        if (format == CompressFormat.PNG) return ImageIO.write(rgb, "png", stream)
        // JPEG stands in for WebP, which Java can't write; readers detect the format from the bytes.
        val writer = ImageIO.getImageWritersByFormatName("jpeg").next()
        val params = writer.defaultWriteParam.apply {
            compressionMode = ImageWriteParam.MODE_EXPLICIT
            compressionQuality = quality.coerceIn(1, 100) / 100f
        }
        ImageIO.createImageOutputStream(stream).use { out ->
            writer.output = out
            writer.write(null, IIOImage(rgb, null, null), params)
        }
        writer.dispose()
        return true
    }

    enum class Config { ALPHA_8, RGB_565, ARGB_4444, ARGB_8888, RGBA_F16, HARDWARE }

    enum class CompressFormat { JPEG, PNG, WEBP, WEBP_LOSSY, WEBP_LOSSLESS }

    companion object {
        @JvmStatic
        fun createBitmap(width: Int, height: Int, config: Config?): Bitmap =
            Bitmap(BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB))

        @JvmStatic
        fun createBitmap(colors: IntArray, width: Int, height: Int, config: Config?): Bitmap =
            Bitmap(BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB).apply { setRGB(0, 0, width, height, colors, 0, width) })

        @JvmStatic
        fun createBitmap(source: Bitmap, x: Int, y: Int, width: Int, height: Int): Bitmap {
            val out = BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB)
            out.createGraphics().apply { drawImage(source.image.getSubimage(x, y, width, height), 0, 0, null); dispose() }
            return Bitmap(out)
        }

        @JvmStatic
        fun createBitmap(source: Bitmap): Bitmap = createBitmap(source, 0, 0, source.width, source.height)

        @JvmStatic
        fun createScaledBitmap(source: Bitmap, width: Int, height: Int, filter: Boolean): Bitmap {
            val out = BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB)
            out.createGraphics().apply {
                setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR)
                drawImage(source.image, 0, 0, width, height, null)
                dispose()
            }
            return Bitmap(out)
        }
    }
}

object BitmapFactory {
    class Options {
        @JvmField var inJustDecodeBounds = false
        @JvmField var inSampleSize = 1
        @JvmField var outWidth = 0
        @JvmField var outHeight = 0
        @JvmField var inPreferredConfig: Bitmap.Config? = null
        @JvmField var outMimeType: String? = null
        @JvmField var inMutable = false
    }

    @JvmStatic
    @JvmOverloads
    fun decodeStream(stream: InputStream?, outPadding: Rect? = null, opts: Options? = null): Bitmap? {
        val bytes = stream?.readBytes() ?: return null
        // Java reads JPEG, PNG and GIF; Skia also reads WebP, which most sites serve now.
        val image = ImageIO.read(ByteArrayInputStream(bytes)) ?: decodeWithSkia(bytes) ?: return null
        opts?.outWidth = image.width
        opts?.outHeight = image.height
        if (opts?.inJustDecodeBounds == true) return null
        return Bitmap(image)
    }

    private fun decodeWithSkia(bytes: ByteArray): BufferedImage? = runCatching {
        org.jetbrains.skia.Image.makeFromEncoded(bytes).use { image ->
            val info = org.jetbrains.skia.ImageInfo(image.width, image.height, org.jetbrains.skia.ColorType.BGRA_8888, org.jetbrains.skia.ColorAlphaType.UNPREMUL)
            org.jetbrains.skia.Bitmap().use { bitmap ->
                bitmap.allocPixels(info)
                image.readPixels(bitmap, 0, 0)
                val argb = IntArray(image.width * image.height)
                ByteBuffer.wrap(bitmap.readPixels(info, image.width * 4, 0, 0)!!).order(ByteOrder.LITTLE_ENDIAN).asIntBuffer().get(argb)
                BufferedImage(image.width, image.height, BufferedImage.TYPE_INT_ARGB).apply { setRGB(0, 0, width, height, argb, 0, width) }
            }
        }
    }.getOrNull()

    @JvmStatic
    @JvmOverloads
    fun decodeByteArray(data: ByteArray, offset: Int, length: Int, opts: Options? = null): Bitmap? =
        decodeStream(ByteArrayInputStream(data, offset, length), null, opts)
}

class Canvas(private val bitmap: Bitmap) {
    private val g = run {
        // Drawing colored text needs a full-color image; decoded pages can be gray or paletted.
        val type = bitmap.image.type
        if (type != BufferedImage.TYPE_INT_ARGB && type != BufferedImage.TYPE_INT_RGB) {
            bitmap.image = BufferedImage(bitmap.width, bitmap.height, BufferedImage.TYPE_INT_ARGB).also {
                it.createGraphics().apply { drawImage(bitmap.image, 0, 0, null); dispose() }
            }
        }
        bitmap.image.createGraphics().apply {
            setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR)
            setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON)
        }
    }
    private val saved = ArrayDeque<Pair<AffineTransform, Shape?>>()

    val width: Int get() = bitmap.width
    val height: Int get() = bitmap.height

    fun drawBitmap(source: Bitmap, src: Rect?, dst: Rect, paint: Paint?) {
        val s = src ?: Rect(0, 0, source.width, source.height)
        g.drawImage(source.image, dst.left, dst.top, dst.right, dst.bottom, s.left, s.top, s.right, s.bottom, null)
    }

    fun drawBitmap(source: Bitmap, src: Rect?, dst: RectF, paint: Paint?) = drawBitmap(source, src, dst.toRect(), paint)

    fun drawBitmap(source: Bitmap, left: Float, top: Float, paint: Paint?) {
        g.drawImage(source.image, left.toInt(), top.toInt(), null)
    }

    fun drawColor(color: Int) {
        g.color = java.awt.Color(color, true)
        g.fillRect(0, 0, bitmap.width, bitmap.height)
    }

    fun save(): Int {
        saved.addLast(g.transform to g.clip)
        return saved.size
    }

    fun restore() {
        val (transform, clip) = saved.removeLastOrNull() ?: return
        g.transform = transform
        g.clip = clip
    }

    fun translate(dx: Float, dy: Float) = g.translate(dx.toDouble(), dy.toDouble())
    fun scale(sx: Float, sy: Float) = g.scale(sx.toDouble(), sy.toDouble())
    fun rotate(degrees: Float) = g.rotate(Math.toRadians(degrees.toDouble()))
    fun rotate(degrees: Float, px: Float, py: Float) = g.rotate(Math.toRadians(degrees.toDouble()), px.toDouble(), py.toDouble())

    fun clipRect(left: Float, top: Float, right: Float, bottom: Float): Boolean {
        g.clip(Rectangle2D.Float(left, top, right - left, bottom - top))
        return true
    }

    fun clipRect(rect: Rect): Boolean = clipRect(rect.left.toFloat(), rect.top.toFloat(), rect.right.toFloat(), rect.bottom.toFloat())

    fun drawRect(left: Float, top: Float, right: Float, bottom: Float, paint: Paint) =
        paint(Rectangle2D.Float(left, top, right - left, bottom - top), paint)

    fun drawRect(rect: RectF, paint: Paint) = drawRect(rect.left, rect.top, rect.right, rect.bottom, paint)
    fun drawRect(rect: Rect, paint: Paint) = drawRect(rect.left.toFloat(), rect.top.toFloat(), rect.right.toFloat(), rect.bottom.toFloat(), paint)

    /** [y] is the baseline, as on Android; Java shapes Arabic and lays out right-to-left text. */
    fun drawText(text: String, x: Float, y: Float, paint: Paint) {
        if (text.isEmpty()) return
        val layout = TextLayout(text, paint.awtFont(), g.fontRenderContext)
        val dx = when (paint.textAlign) {
            Paint.Align.LEFT -> 0f
            Paint.Align.CENTER -> -layout.advance / 2
            Paint.Align.RIGHT -> -layout.advance
        }
        paint(layout.getOutline(AffineTransform.getTranslateInstance((x + dx).toDouble(), y.toDouble())), paint)
    }

    fun drawText(text: CharSequence, start: Int, end: Int, x: Float, y: Float, paint: Paint) =
        drawText(text.subSequence(start, end).toString(), x, y, paint)

    private fun paint(shape: Shape, paint: Paint) {
        g.setRenderingHint(
            RenderingHints.KEY_ANTIALIASING,
            if (paint.isAntiAlias) RenderingHints.VALUE_ANTIALIAS_ON else RenderingHints.VALUE_ANTIALIAS_OFF,
        )
        g.color = java.awt.Color(paint.color, true)
        if (paint.style != Paint.Style.STROKE) g.fill(shape)
        if (paint.style != Paint.Style.FILL) {
            g.stroke = paint.awtStroke()
            g.draw(shape)
        }
    }
}

open class Paint @JvmOverloads constructor(flags: Int = 0) {
    var color: Int = 0xFF000000.toInt()
    var isAntiAlias: Boolean = flags and ANTI_ALIAS_FLAG != 0
    var isFilterBitmap: Boolean = flags and FILTER_BITMAP_FLAG != 0
    var textSize: Float = 12f
    var textAlign: Align = Align.LEFT
    var style: Style = Style.FILL
    var strokeWidth: Float = 0f
    var strokeMiter: Float = 4f
    var strokeJoin: Join = Join.MITER
    var strokeCap: Cap = Cap.BUTT
    private var face: Typeface? = null

    constructor(paint: Paint) : this() {
        set(paint)
    }

    var alpha: Int
        get() = color ushr 24
        set(value) {
            color = (color and 0xFFFFFF) or (value.coerceIn(0, 255) shl 24)
        }

    fun getTypeface(): Typeface? = face

    fun setTypeface(typeface: Typeface?): Typeface? {
        face = typeface
        return typeface
    }

    fun setARGB(a: Int, r: Int, g: Int, b: Int) {
        color = (a shl 24) or (r shl 16) or (g shl 8) or b
    }

    fun set(src: Paint) {
        color = src.color
        isAntiAlias = src.isAntiAlias
        isFilterBitmap = src.isFilterBitmap
        textSize = src.textSize
        textAlign = src.textAlign
        style = src.style
        strokeWidth = src.strokeWidth
        strokeMiter = src.strokeMiter
        strokeJoin = src.strokeJoin
        strokeCap = src.strokeCap
        face = src.face
    }

    fun measureText(text: String): Float =
        if (text.isEmpty()) 0f else TextLayout(text, awtFont(), RENDER_CONTEXT).advance

    fun measureText(text: CharSequence, start: Int, end: Int): Float = measureText(text.subSequence(start, end).toString())

    fun getTextBounds(text: String, start: Int, end: Int, bounds: Rect) {
        val part = text.substring(start, end)
        if (part.isEmpty()) return bounds.set(0, 0, 0, 0)
        val box = TextLayout(part, awtFont(), RENDER_CONTEXT).bounds
        bounds.set(box.x.toInt(), box.y.toInt(), (box.x + box.width).toInt(), (box.y + box.height).toInt())
    }

    /** Distances from the baseline, negative above it, as on Android. */
    val fontMetrics: FontMetrics
        get() = FontMetrics().also { getFontMetrics(it) }

    fun getFontMetrics(metrics: FontMetrics?): Float {
        val line = awtFont().getLineMetrics("Ag", RENDER_CONTEXT)
        metrics?.apply {
            ascent = -line.ascent
            descent = line.descent
            top = -line.ascent
            bottom = line.descent
            leading = line.leading
        }
        return line.ascent + line.descent + line.leading
    }

    internal fun awtFont(): Font = (face ?: Typeface.DEFAULT).font.deriveFont(textSize)

    internal fun awtStroke() = BasicStroke(
        strokeWidth.coerceAtLeast(1f),
        when (strokeCap) {
            Cap.BUTT -> BasicStroke.CAP_BUTT
            Cap.ROUND -> BasicStroke.CAP_ROUND
            Cap.SQUARE -> BasicStroke.CAP_SQUARE
        },
        when (strokeJoin) {
            Join.MITER -> BasicStroke.JOIN_MITER
            Join.ROUND -> BasicStroke.JOIN_ROUND
            Join.BEVEL -> BasicStroke.JOIN_BEVEL
        },
        strokeMiter.coerceAtLeast(1f),
    )

    enum class Align { LEFT, CENTER, RIGHT }
    enum class Style { FILL, STROKE, FILL_AND_STROKE }
    enum class Join { MITER, ROUND, BEVEL }
    enum class Cap { BUTT, ROUND, SQUARE }

    class FontMetrics {
        @JvmField var ascent = 0f
        @JvmField var descent = 0f
        @JvmField var top = 0f
        @JvmField var bottom = 0f
        @JvmField var leading = 0f
    }

    companion object {
        const val ANTI_ALIAS_FLAG = 1
        const val FILTER_BITMAP_FLAG = 2
        private val RENDER_CONTEXT = FontRenderContext(null, true, true)
    }
}

/** A font, backed by a Java font; sizes come from the [Paint]. */
class Typeface private constructor(internal val font: Font) {
    val style: Int get() = font.style
    val isBold: Boolean get() = font.isBold
    val isItalic: Boolean get() = font.isItalic

    companion object {
        const val NORMAL = 0
        const val BOLD = 1
        const val ITALIC = 2
        const val BOLD_ITALIC = 3

        @JvmField val DEFAULT = Typeface(Font(Font.SANS_SERIF, Font.PLAIN, 12))
        @JvmField val DEFAULT_BOLD = Typeface(Font(Font.SANS_SERIF, Font.BOLD, 12))
        @JvmField val SANS_SERIF = DEFAULT
        @JvmField val SERIF = Typeface(Font(Font.SERIF, Font.PLAIN, 12))
        @JvmField val MONOSPACE = Typeface(Font(Font.MONOSPACED, Font.PLAIN, 12))

        /** TrueType and OpenType files; throws when the file isn't a font, as Android does. */
        @JvmStatic fun createFromFile(file: File): Typeface = Typeface(Font.createFont(Font.TRUETYPE_FONT, file))
        @JvmStatic fun createFromFile(path: String): Typeface = createFromFile(File(path))
        @JvmStatic fun create(family: Typeface?, style: Int): Typeface = Typeface((family ?: DEFAULT).font.deriveFont(style))
        @JvmStatic fun create(familyName: String?, style: Int): Typeface = Typeface(Font(familyName ?: Font.SANS_SERIF, style, 12))
        @JvmStatic fun defaultFromStyle(style: Int): Typeface = create(DEFAULT, style)
    }
}

class Color {
    companion object {
        const val BLACK = 0xFF000000.toInt()
        const val DKGRAY = 0xFF444444.toInt()
        const val GRAY = 0xFF888888.toInt()
        const val LTGRAY = 0xFFCCCCCC.toInt()
        const val WHITE = 0xFFFFFFFF.toInt()
        const val RED = 0xFFFF0000.toInt()
        const val GREEN = 0xFF00FF00.toInt()
        const val BLUE = 0xFF0000FF.toInt()
        const val YELLOW = 0xFFFFFF00.toInt()
        const val CYAN = 0xFF00FFFF.toInt()
        const val MAGENTA = 0xFFFF00FF.toInt()
        const val TRANSPARENT = 0

        private val names = mapOf(
            "black" to BLACK, "darkgray" to DKGRAY, "darkgrey" to DKGRAY, "gray" to GRAY, "grey" to GRAY,
            "lightgray" to LTGRAY, "lightgrey" to LTGRAY, "white" to WHITE, "red" to RED, "green" to GREEN,
            "blue" to BLUE, "yellow" to YELLOW, "cyan" to CYAN, "magenta" to MAGENTA, "aqua" to 0xFF00FFFF.toInt(),
            "fuchsia" to 0xFFFF00FF.toInt(), "lime" to 0xFF00FF00.toInt(), "maroon" to 0xFF800000.toInt(),
            "navy" to 0xFF000080.toInt(), "olive" to 0xFF808000.toInt(), "purple" to 0xFF800080.toInt(),
            "silver" to 0xFFC0C0C0.toInt(), "teal" to 0xFF008080.toInt(), "transparent" to TRANSPARENT,
        )

        /** "#RRGGBB", "#AARRGGBB" or a color name, as Android reads them. */
        @JvmStatic
        fun parseColor(colorString: String): Int {
            if (colorString.startsWith("#")) {
                val hex = colorString.substring(1)
                val value = hex.toLongOrNull(16)
                if (value != null && hex.length == 6) return (value or 0xFF000000).toInt()
                if (value != null && hex.length == 8) return value.toInt()
            } else {
                names[colorString.lowercase()]?.let { return it }
            }
            throw IllegalArgumentException("Unknown color")
        }

        @JvmStatic fun rgb(red: Int, green: Int, blue: Int): Int = argb(255, red, green, blue)
        @JvmStatic fun argb(alpha: Int, red: Int, green: Int, blue: Int): Int = (alpha shl 24) or (red shl 16) or (green shl 8) or blue
        @JvmStatic fun alpha(color: Int): Int = color ushr 24
        @JvmStatic fun red(color: Int): Int = color shr 16 and 0xFF
        @JvmStatic fun green(color: Int): Int = color shr 8 and 0xFF
        @JvmStatic fun blue(color: Int): Int = color and 0xFF
    }
}

class Rect() {
    @JvmField var left = 0
    @JvmField var top = 0
    @JvmField var right = 0
    @JvmField var bottom = 0

    constructor(left: Int, top: Int, right: Int, bottom: Int) : this() {
        set(left, top, right, bottom)
    }

    constructor(r: Rect) : this(r.left, r.top, r.right, r.bottom)

    fun set(left: Int, top: Int, right: Int, bottom: Int) {
        this.left = left
        this.top = top
        this.right = right
        this.bottom = bottom
    }

    fun width(): Int = right - left
    fun height(): Int = bottom - top
    fun isEmpty(): Boolean = left >= right || top >= bottom
    fun offset(dx: Int, dy: Int) = set(left + dx, top + dy, right + dx, bottom + dy)
    override fun toString() = "Rect($left, $top - $right, $bottom)"
}

class RectF() {
    @JvmField var left = 0f
    @JvmField var top = 0f
    @JvmField var right = 0f
    @JvmField var bottom = 0f

    constructor(left: Float, top: Float, right: Float, bottom: Float) : this() {
        this.left = left
        this.top = top
        this.right = right
        this.bottom = bottom
    }

    fun width(): Float = right - left
    fun height(): Float = bottom - top
    internal fun toRect() = Rect(left.toInt(), top.toInt(), right.toInt(), bottom.toInt())
}

class Point() {
    @JvmField var x = 0
    @JvmField var y = 0

    constructor(x: Int, y: Int) : this() {
        this.x = x
        this.y = y
    }
}
