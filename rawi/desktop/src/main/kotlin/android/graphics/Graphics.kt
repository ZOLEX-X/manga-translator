// Stand-in for the Android class of the same name, for extension code running on a desktop.
package android.graphics

import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.io.OutputStream
import javax.imageio.IIOImage
import javax.imageio.ImageIO
import javax.imageio.ImageWriteParam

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
    }

    @JvmStatic
    @JvmOverloads
    fun decodeStream(stream: InputStream?, outPadding: Rect? = null, opts: Options? = null): Bitmap? {
        val image = stream?.let { ImageIO.read(it) } ?: return null
        opts?.outWidth = image.width
        opts?.outHeight = image.height
        if (opts?.inJustDecodeBounds == true) return null
        return Bitmap(image)
    }

    @JvmStatic
    @JvmOverloads
    fun decodeByteArray(data: ByteArray, offset: Int, length: Int, opts: Options? = null): Bitmap? =
        decodeStream(ByteArrayInputStream(data, offset, length), null, opts)
}

class Canvas(private val bitmap: Bitmap) {
    private val g = bitmap.image.createGraphics().apply {
        setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR)
    }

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
}

open class Paint @JvmOverloads constructor(flags: Int = 0) {
    var color: Int = 0
    var isAntiAlias: Boolean = false
    var isFilterBitmap: Boolean = false

    companion object {
        const val ANTI_ALIAS_FLAG = 1
        const val FILTER_BITMAP_FLAG = 2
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
