package io.github.zolexx.rawi

import io.github.zolexx.rawi.reader.Panel
import io.github.zolexx.rawi.reader.PanelZoom
import io.github.zolexx.rawi.reader.Panels
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import kotlin.math.roundToInt

class PanelsTest {
    private val w = 200
    private val h = 300

    /** A white page with dark framed panels at these pixel boxes (left, top, right, bottom). */
    private fun page(vararg boxes: IntArray, background: Int = 255, ink: Int = 30): IntArray {
        val gray = IntArray(w * h) { background }
        for ((l, t, r, b) in boxes) for (y in t until b) for (x in l until r) gray[y * w + x] = ink
        return gray
    }

    private fun Panels.boxes(gray: IntArray, rtl: Boolean) = find(gray, w, h, rtl).map {
        listOf((it.left * w).roundToInt(), (it.top * h).roundToInt(), (it.right * w).roundToInt(), (it.bottom * h).roundToInt())
    }

    private val grid = arrayOf(
        intArrayOf(10, 10, 95, 100), intArrayOf(105, 10, 190, 100),
        intArrayOf(10, 110, 95, 200), intArrayOf(105, 110, 190, 200),
        intArrayOf(10, 210, 190, 290),
    )

    @Test
    fun rowsTopToBottomThenLeftToRight() {
        Panels.boxes(page(*grid), rtl = false) shouldBe listOf(
            listOf(10, 10, 95, 100), listOf(105, 10, 190, 100),
            listOf(10, 110, 95, 200), listOf(105, 110, 190, 200),
            listOf(10, 210, 190, 290),
        )
    }

    @Test
    fun mangaReadsRightToLeft() {
        Panels.boxes(page(*grid), rtl = true).take(2) shouldBe listOf(listOf(105, 10, 190, 100), listOf(10, 10, 95, 100))
    }

    @Test
    fun blackGuttersWork() {
        Panels.boxes(page(*grid, background = 0, ink = 220), rtl = false).size shouldBe 5
    }

    @Test
    fun pageNumberIsNoPanel() {
        val withNumber = page(intArrayOf(10, 10, 190, 140), intArrayOf(10, 150, 190, 280), intArrayOf(95, 288, 105, 296))
        Panels.boxes(withNumber, rtl = false) shouldBe listOf(listOf(10, 10, 190, 140), listOf(10, 150, 190, 280))
    }

    @Test
    fun onePanelPageShowsWhole() {
        Panels.find(page(intArrayOf(10, 10, 190, 290)), w, h, false) shouldBe emptyList()
    }

    @Test
    fun looseDrawingsShowWhole() {
        // Three crosses with empty rows between them: they split like panels, but have no frames.
        val gray = page()
        for ((x0, y0) in listOf(20 to 10, 90 to 110, 40 to 210)) for (i in 0 until 80) {
            gray[(y0 + i) * w + x0 + i] = 30
            gray[(y0 + i) * w + x0 + 79 - i] = 30
        }
        Panels.find(gray, w, h, false) shouldBe emptyList()
    }

    @Test
    fun colorsAreReadSmaller() {
        // The same grid on a page 4 times as large, read as colours: 800 wide is looked at 400 wide.
        val gray = page(*grid)
        val found = Panels.find(w * 4, h * 4, false) { x, y -> gray[y / 4 * w + x / 4].let { 0xFF000000.toInt() or (it shl 16) or (it shl 8) or it } }
        found.size shouldBe 5
        (found[1].left * w).roundToInt() shouldBe 105
    }

    @Test
    fun zoomCentresThePanel() {
        // A quarter of a 1000 x 1000 page, right half and middle rows: about twice as large, moved left.
        val z = Panels.zoom(Panel(0.5f, 0.25f, 1f, 0.75f), 0f, 0f, 1000f, 1000f, 1000f, 1000f)
        z.scale shouldBe 1.92f
        z.x shouldBe (500f - 750f) * 1.92f
        z.y shouldBe 0f
        // A tall panel already as tall as the view isn't shrunk below the page's own size.
        Panels.zoom(Panel(0.5f, 0f, 1f, 1f), 0f, 0f, 1000f, 1000f, 1000f, 1000f) shouldBe PanelZoom(1f, -250f, 0f)
    }
}
