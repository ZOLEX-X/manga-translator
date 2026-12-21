package io.github.zolexx.rawi.reader

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** A panel of a page, as fractions of the page's width and height. */
data class Panel(val left: Float, val top: Float, val right: Float, val bottom: Float)

/** How to zoom a view so one panel fills it: scale about the view's centre, then shift by [x], [y]. */
data class PanelZoom(val scale: Float, val x: Float, val y: Float)

/**
 * Finds the panels of a comic page in reading order, for panel-by-panel reading: the page is cut
 * along its gutters (the empty strips between panels), rows top to bottom, and in each row left to
 * right or, for manga, right to left. Pages without at least two clear panels give none and show whole.
 */
object Panels {
    /** How far from the background a gray level must be to count as drawn. */
    private const val INK = 40
    /** Thinnest gutter, as a share of the page's size. */
    private const val MIN_GAP = 0.008f
    /** Smaller pieces are page numbers or stray marks, not panels. */
    private const val MIN_AREA = 0.02f
    private const val MAX_DEPTH = 6
    /** A panel's frame is looked for this many pixels in from each edge, for slightly tilted scans. */
    private const val FRAME_BAND = 4
    /** Share of a panel's edges that must be drawn on: most panels must have this, or the page shows whole. */
    private const val FRAMED = 0.6f
    /** Pages are looked at no wider than this; gutters are still several pixels wide. */
    private const val SAMPLE_WIDTH = 400
    /** A sliver of the page stays around a zoomed panel, and tiny panels zoom no more than this. */
    private const val MARGIN = 0.96f
    private const val MAX_ZOOM = 4f

    /** Panels of a [width] x [height] image whose colours (0xAARRGGBB) [argb] reads at x, y. */
    fun find(width: Int, height: Int, rightToLeft: Boolean, argb: (Int, Int) -> Int): List<Panel> {
        val step = max(1, (width + SAMPLE_WIDTH - 1) / SAMPLE_WIDTH)
        val w = width / step
        val h = height / step
        val gray = IntArray(w * h) { i ->
            val c = argb(i % w * step, i / w * step)
            ((c shr 16 and 255) * 299 + (c shr 8 and 255) * 587 + (c and 255) * 114) / 1000
        }
        return find(gray, w, h, rightToLeft)
    }

    /**
     * The zoom that brings [panel] of a page drawn at [pageLeft], [pageTop], [pageWidth] x [pageHeight]
     * (in the view's pixels) to the middle of a [viewWidth] x [viewHeight] view, as large as fits.
     */
    fun zoom(panel: Panel, pageLeft: Float, pageTop: Float, pageWidth: Float, pageHeight: Float, viewWidth: Float, viewHeight: Float): PanelZoom {
        val w = (panel.right - panel.left) * pageWidth
        val h = (panel.bottom - panel.top) * pageHeight
        if (w <= 0f || h <= 0f) return PanelZoom(1f, 0f, 0f)
        val scale = (min(viewWidth / w, viewHeight / h) * MARGIN).coerceIn(1f, MAX_ZOOM)
        val cx = pageLeft + (panel.left + panel.right) / 2 * pageWidth
        val cy = pageTop + (panel.top + panel.bottom) / 2 * pageHeight
        return PanelZoom(scale, (viewWidth / 2 - cx) * scale, (viewHeight / 2 - cy) * scale)
    }

    /** [gray] holds [width] x [height] gray levels, 0 black to 255 white, row by row. */
    fun find(gray: IntArray, width: Int, height: Int, rightToLeft: Boolean): List<Panel> {
        if (width < 8 || height < 8) return emptyList()
        val background = borderMedian(gray, width, height)
        val ink = BooleanArray(gray.size) { abs(gray[it] - background) > INK }
        fun rowInk(y: Int, l: Int, r: Int): Int = (l until r).count { ink[y * width + it] }
        fun colInk(x: Int, t: Int, b: Int): Int = (t until b).count { ink[it * width + x] }
        // A gutter may hold a few stray dots.
        fun empty(count: Int, length: Int) = count <= max(1, length / 100)
        val minRows = max(2, (height * MIN_GAP).toInt())
        val minCols = max(2, (width * MIN_GAP).toInt())
        val minArea = MIN_AREA * width * height
        val found = mutableListOf<IntArray>()

        fun cut(l0: Int, t0: Int, r0: Int, b0: Int, depth: Int) {
            var t = t0
            var b = b0
            var l = l0
            var r = r0
            while (t < b && empty(rowInk(t, l, r), r - l)) t++
            while (b > t && empty(rowInk(b - 1, l, r), r - l)) b--
            while (l < r && empty(colInk(l, t, b), b - t)) l++
            while (r > l && empty(colInk(r - 1, t, b), b - t)) r--
            if (r <= l || b <= t || (r - l).toFloat() * (b - t) < minArea) return
            if (depth < MAX_DEPTH) {
                val rows = pieces(t, b, minRows) { y -> empty(rowInk(y, l, r), r - l) }
                if (rows.size > 1) {
                    rows.forEach { (from, to) -> cut(l, from, r, to, depth + 1) }
                    return
                }
                val cols = pieces(l, r, minCols) { x -> empty(colInk(x, t, b), b - t) }
                if (cols.size > 1) {
                    (if (rightToLeft) cols.reversed() else cols).forEach { (from, to) -> cut(from, t, to, b, depth + 1) }
                    return
                }
            }
            found += intArrayOf(l, t, r, b)
        }

        cut(0, 0, width, height, 0)
        // Pages of loose drawings also split along empty rows; real panels have a frame or art up to their edges.
        fun edge(from: Int, to: Int, band: IntRange, at: (Int, Int) -> Boolean) = (from until to).count { i -> band.any { at(i, it) } }
        fun framed(box: IntArray): Boolean {
            val (l, t, r, b) = box
            val d = minOf(FRAME_BAND, (r - l) / 2, (b - t) / 2).coerceAtLeast(1)
            val inked = edge(l, r, t until t + d) { x, y -> ink[y * width + x] } +
                edge(l, r, b - d until b) { x, y -> ink[y * width + x] } +
                edge(t, b, l until l + d) { y, x -> ink[y * width + x] } +
                edge(t, b, r - d until r) { y, x -> ink[y * width + x] }
            return inked >= FRAMED * 2 * ((r - l) + (b - t))
        }
        if (found.size < 2 || found.count(::framed) * 2 < found.size) return emptyList()
        return found.map { (l, t, r, b) -> Panel(l / width.toFloat(), t / height.toFloat(), r / width.toFloat(), b / height.toFloat()) }
    }

    /** The stretches of [from] until [to] between gaps of at least [minGap] empty lines. */
    private fun pieces(from: Int, to: Int, minGap: Int, empty: (Int) -> Boolean): List<Pair<Int, Int>> {
        val parts = mutableListOf<Pair<Int, Int>>()
        var start = from
        var gapStart = -1
        for (i in from until to) {
            if (empty(i)) {
                if (gapStart < 0) gapStart = i
            } else {
                if (gapStart >= 0 && i - gapStart >= minGap) {
                    parts += start to gapStart
                    start = i
                }
                gapStart = -1
            }
        }
        parts += start to to
        return parts
    }

    /** The page's background: the middle gray level along its edges, white or black for most comics. */
    private fun borderMedian(gray: IntArray, width: Int, height: Int): Int {
        val edge = ArrayList<Int>(2 * (width + height))
        for (x in 0 until width) {
            edge += gray[x]
            edge += gray[(height - 1) * width + x]
        }
        for (y in 0 until height) {
            edge += gray[y * width]
            edge += gray[y * width + width - 1]
        }
        edge.sort()
        return edge[edge.size / 2]
    }
}
