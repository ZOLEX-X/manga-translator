package io.github.zolexx.rawi.reader

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.graphics.Rect
import android.os.Build
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlin.math.ceil
import kotlin.math.max

/**
 * Decodes a page for the screen: scaled down to about the screen width, and cut into slices
 * no taller than [SLICE_MAX] pixels so long webtoon strips fit in GPU textures and memory.
 */
object ImageSlices {
    private const val SLICE_MAX = 2400

    /** The source rows each slice covers, for an image [height] tall shown [scale] times its size. */
    fun bands(height: Int, scale: Float): List<IntRange> {
        val band = max(1, (SLICE_MAX / scale).toInt())
        val count = ceil(height / band.toDouble()).toInt().coerceAtLeast(1)
        return (0 until count).map { i -> (i * band) until minOf(height, (i + 1) * band) }
    }

    fun decode(bytes: ByteArray, targetWidth: Int): List<ImageBitmap> {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        val w = bounds.outWidth
        val h = bounds.outHeight
        if (w <= 0 || h <= 0) error("Not an image this phone can show")
        var sample = 1
        while (w / (sample * 2) >= targetWidth) sample *= 2
        val scale = 1f / sample
        // Plain pages decode in one go; tall strips decode band by band.
        if (h * scale <= SLICE_MAX) {
            val opts = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts) ?: error("Couldn't decode page")
            return listOf(bmp.asImageBitmap())
        }
        val decoder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            BitmapRegionDecoder.newInstance(bytes, 0, bytes.size)
        } else {
            @Suppress("DEPRECATION")
            BitmapRegionDecoder.newInstance(bytes, 0, bytes.size, false)
        } ?: error("Couldn't decode page")
        try {
            val opts = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.RGB_565
            }
            return bands(h, scale).map { rows ->
                decoder.decodeRegion(Rect(0, rows.first, w, rows.last + 1), opts).asImageBitmap()
            }
        } finally {
            decoder.recycle()
        }
    }
}
