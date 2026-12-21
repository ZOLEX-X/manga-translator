package io.github.zolexx.rawi.translate

import kotlin.math.max
import kotlin.math.min

/**
 * Finds the text on a comic page without reading it: dark, letter-sized shapes that sit close
 * together on a light background, then light letters on a dark one (white text in black bubbles).
 * Tesseract then reads each block on its own, cleaned of the art around it, which works far better
 * on comics than letting it lay out a whole page.
 */
object TextFinder {

    /**
     * One block of text. [pixels] is a grayscale crop of [box] (row-major, [cropWidth] wide) that keeps
     * only the block's letters, dark; everything else is white. [light] when the letters were light on dark.
     */
    class Block(val box: Box, val glyphHeight: Float, val pixels: ByteArray, val cropWidth: Int, val cropHeight: Int, val light: Boolean = false)

    private const val DARK = 120
    private const val LIGHT = 180
    private const val GROW = 2

    /** [gray] is one byte of luminance (0 black to 255 white) per pixel, row by row. */
    fun find(gray: ByteArray, width: Int, height: Int): List<Block> {
        val dark = findDark(gray, width, height, light = false)
        // The page in negative, so light letters on dark become dark letters on light.
        val inverted = ByteArray(gray.size) { (255 - lum(gray[it])).toByte() }
        val light = findDark(inverted, width, height, light = true).filter { b -> dark.none { it.box.overlaps(b.box) } }
        return dark + light
    }

    private fun Box.overlaps(o: Box) = left < o.right && o.left < right && top < o.bottom && o.top < bottom

    private fun findDark(gray: ByteArray, width: Int, height: Int, light: Boolean): List<Block> {
        // Dark pixels grown by a few pixels, so the strokes of one character (kanji, hangul, "i") form one shape.
        val mask = grow(BooleanArray(width * height) { lum(gray[it]) < DARK }, width, height, GROW)
        val labels = IntArray(width * height)
        val sets = UnionFind()
        // Pass 1: label grown pixels, joining 8-connected neighbors.
        for (y in 0 until height) {
            val row = y * width
            for (x in 0 until width) {
                if (!mask[row + x]) continue
                var label = 0
                fun join(other: Int) {
                    if (other == 0) return
                    if (label == 0) label = other else sets.union(label, other)
                }
                if (x > 0) join(labels[row + x - 1])
                if (y > 0) {
                    val up = row - width + x
                    join(labels[up])
                    if (x > 0) join(labels[up - 1])
                    if (x < width - 1) join(labels[up + 1])
                }
                labels[row + x] = if (label == 0) sets.add() else label
            }
        }
        // Pass 2: one box per connected shape.
        val shapes = HashMap<Int, Shape>()
        for (y in 0 until height) {
            val row = y * width
            for (x in 0 until width) {
                val l = labels[row + x]
                if (l == 0) continue
                val root = sets.find(l)
                labels[row + x] = root
                shapes.getOrPut(root) { Shape(root, x, y) }.add(x, y, lum(gray[row + x]) < DARK)
            }
        }

        val maxGlyph = max(40f, width * 0.08f)
        val glyphs = shapes.values.onEach { it.shrink(GROW) }.filter { it.isGlyph(maxGlyph, width) }.sortedBy { it.top }
        val groups = group(glyphs)

        return groups.mapNotNull { members ->
            // A lone shape is noise, unless it's word-shaped (letters that touched once grown).
            if (members.size < 2 && members[0].w < members[0].h * 2) return@mapNotNull null
            val heights = members.map { it.h }.sorted()
            val glyphHeight = heights[heights.size / 2].toFloat()
            val left = members.minOf { it.left }
            val top = members.minOf { it.top }
            val right = members.maxOf { it.right }
            val bottom = members.maxOf { it.bottom }
            // Letters on a bubble leave most of their block light; dark art doesn't.
            var lightPixels = 0
            for (y in top..bottom) for (x in left..right) if (lum(gray[y * width + x]) >= LIGHT) lightPixels++
            if (lightPixels < (right - left + 1) * (bottom - top + 1) * 0.4f) return@mapNotNull null

            val pad = max(4, (glyphHeight * 0.5f).toInt())
            val cl = max(0, left - pad)
            val ct = max(0, top - pad)
            val cw = min(width, right + pad + 1) - cl
            val ch = min(height, bottom + pad + 1) - ct
            // The block's shapes, plus small marks inside it that aren't letter-sized (dakuten, dots, commas).
            val keep = members.mapTo(HashSet()) { it.root }
            shapes.values.filterTo(ArrayList()) { it.left >= cl && it.right < cl + cw && it.top >= ct && it.bottom < ct + ch && it.h <= glyphHeight * 1.5f }
                .forEach { keep += it.root }
            val crop = ByteArray(cw * ch) { -1 } // white
            for (y in 0 until ch) {
                for (x in 0 until cw) {
                    val src = (ct + y) * width + cl + x
                    // A letter's pixels plus a 1-pixel edge around them keep its anti-aliasing.
                    if (near(labels, width, height, cl + x, ct + y, keep)) crop[y * cw + x] = gray[src]
                }
            }
            Block(Box(left.toFloat(), top.toFloat(), right + 1f, bottom + 1f), glyphHeight, crop, cw, ch, light)
        }
    }

    /** Joins glyphs whose boxes, grown by part of their height, overlap and whose sizes are alike. */
    private fun group(glyphs: List<Shape>): Collection<List<Shape>> {
        val parent = IntArray(glyphs.size) { it }
        fun find(i: Int): Int {
            var r = i
            while (parent[r] != r) r = parent[r]
            return r
        }
        for (i in glyphs.indices) {
            val a = glyphs[i]
            val reach = a.bottom + a.h // glyphs are sorted by top; none further down can touch
            for (j in i + 1 until glyphs.size) {
                val b = glyphs[j]
                if (b.top > reach + b.h) break
                val big = max(a.h, b.h)
                if (big > min(a.h, b.h) * 3) continue
                // Gaps between letters, words and lines are a share of the letter size.
                val gx = big * 1.1f
                val gy = big * 1.0f
                val overlaps = a.left - gx < b.right && b.left - gx < a.right &&
                    a.top - gy < b.bottom && b.top - gy < a.bottom
                if (overlaps) parent[find(i)] = find(j)
            }
        }
        return glyphs.indices.groupBy(::find).values.map { ids -> ids.map { glyphs[it] } }
    }

    private fun near(labels: IntArray, width: Int, height: Int, x: Int, y: Int, keep: Set<Int>): Boolean {
        for (dy in -1..1) {
            val yy = y + dy
            if (yy !in 0 until height) continue
            for (dx in -1..1) {
                val xx = x + dx
                if (xx !in 0 until width) continue
                val l = labels[yy * width + xx]
                if (l != 0 && l in keep) return true
            }
        }
        return false
    }

    private fun lum(b: Byte) = b.toInt() and 0xff

    /** Grows true pixels by [r] in every direction (a square), in two passes. */
    private fun grow(mask: BooleanArray, width: Int, height: Int, r: Int): BooleanArray {
        val across = BooleanArray(mask.size)
        for (y in 0 until height) {
            val row = y * width
            var last = -r - 1 // last true pixel seen in this row
            for (x in 0 until width + r) {
                if (x < width && mask[row + x]) last = x
                val target = x - r
                if (target >= 0 && x - last <= 2 * r) across[row + target] = true
            }
        }
        val out = BooleanArray(mask.size)
        for (x in 0 until width) {
            var last = -r - 1
            for (y in 0 until height + r) {
                if (y < height && across[y * width + x]) last = y
                val target = y - r
                if (target >= 0 && y - last <= 2 * r) out[target * width + x] = true
            }
        }
        return out
    }

    private class Shape(val root: Int, x: Int, y: Int) {
        var left = x
        var top = y
        var right = x
        var bottom = y
        var count = 0
        val w get() = right - left + 1
        val h get() = bottom - top + 1

        /** Adds a pixel of the grown mask; [dark] when it was dark before growing. */
        fun add(x: Int, y: Int, dark: Boolean) {
            if (x < left) left = x
            if (x > right) right = x
            if (y < top) top = y
            if (y > bottom) bottom = y
            if (dark) count++
        }

        /** Takes the growth back off the box, so it fits the dark pixels again. */
        fun shrink(by: Int) {
            if (right - left > 2 * by) { left += by; right -= by }
            if (bottom - top > 2 * by) { top += by; bottom -= by }
        }

        /** Letter- or word-sized: not a dot, a long art line or a big dark area. */
        fun isGlyph(maxGlyph: Float, pageWidth: Int): Boolean {
            if (count < 6 || h < 6 || h > maxGlyph || w > pageWidth / 2) return false
            val density = count.toFloat() / (w * h)
            if (density < 0.08f || density > 0.85f) return false
            if (w > h * 3 && density > 0.6f) return false // a straight bar of art
            if (w > maxGlyph * 2 && h < maxGlyph / 3 && density < 0.2f) return false // a thin wavy line
            return true
        }
    }

    /** Union-find over labels 1..n, grown as labels are added. */
    private class UnionFind {
        private var parent = IntArray(1024)
        private var size = 1 // label 0 means "no label"

        fun add(): Int {
            if (size == parent.size) parent = parent.copyOf(size * 2)
            parent[size] = size
            return size++
        }

        fun find(i: Int): Int {
            var r = i
            while (parent[r] != r) r = parent[r]
            var c = i
            while (parent[c] != r) {
                val next = parent[c]
                parent[c] = r
                c = next
            }
            return r
        }

        fun union(a: Int, b: Int) {
            val ra = find(a)
            val rb = find(b)
            if (ra != rb) parent[max(ra, rb)] = min(ra, rb)
        }
    }
}
