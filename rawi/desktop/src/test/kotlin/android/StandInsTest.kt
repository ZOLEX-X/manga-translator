package android

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.util.LruCache
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Surface
import org.junit.jupiter.api.Test
import java.io.ByteArrayOutputStream
import java.io.File
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue

class StandInsTest {

    /** What MangaTek's speech-bubble painter does: decode a WebP page, draw outlined Arabic text, save. */
    @Test
    fun drawsTextOnWebpPage() {
        val webp = Surface.makeRasterN32Premul(200, 100).use { surface ->
            surface.canvas.clear(0xFFFFFFFF.toInt())
            surface.makeImageSnapshot().use { it.encodeToData(EncodedImageFormat.WEBP, 90)!!.bytes }
        }
        val bitmap = BitmapFactory.decodeStream(webp.inputStream(), null, BitmapFactory.Options())!!
        assertEquals(200, bitmap.width)

        val font = File("../app/src/main/assets/fonts/Tajawal-Bold.ttf")
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            setTypeface(Typeface.createFromFile(font))
            textSize = 32f
            textAlign = Paint.Align.CENTER
        }
        assertTrue(paint.measureText("مرحبا") > 20f)
        assertTrue(paint.fontMetrics.ascent < 0 && paint.fontMetrics.descent > 0)

        val canvas = Canvas(bitmap)
        canvas.save()
        canvas.translate(0f, 0f)
        canvas.rotate(5f, 100f, 50f)
        canvas.clipRect(0f, 0f, 200f, 100f)
        paint.style = Paint.Style.STROKE
        paint.strokeJoin = Paint.Join.ROUND
        paint.strokeWidth = 3f
        paint.color = Color.parseColor("#ffffff")
        canvas.drawText("مرحبا", 100f, 60f, paint)
        paint.style = Paint.Style.FILL
        paint.color = Color.BLACK
        canvas.drawText("مرحبا", 100f, 60f, paint)
        canvas.restore()

        val dark = (40 until 160).map { x -> (30 until 70).count { y -> bitmap.getPixel(x, y) and 0xFF < 128 } }.sum()
        assertTrue(dark > 50, "text was drawn ($dark dark pixels)")
        assertEquals(0xFFFFFFFF.toInt(), bitmap.getPixel(2, 2))

        val out = ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.WEBP_LOSSY, 100, it) }.toByteArray()
        assertNotNull(BitmapFactory.decodeByteArray(out, 0, out.size))
    }

    @Test
    fun parsesColors() {
        assertEquals(0xFF112233.toInt(), Color.parseColor("#112233"))
        assertEquals(0x80112233.toInt(), Color.parseColor("#80112233"))
        assertEquals(Color.RED, Color.parseColor("Red"))
        assertTrue(runCatching { Color.parseColor("rgb(1,2,3)") }.isFailure)
    }

    @Test
    fun lruCacheEvictsLeastRecentlyUsed() {
        val cache = LruCache<String, Int>(2)
        cache.put("a", 1)
        cache.put("b", 2)
        cache.get("a")
        cache.put("c", 3)
        assertNull(cache.get("b"))
        assertEquals(1, cache.get("a"))
        assertEquals(2, cache.size())
    }
}
