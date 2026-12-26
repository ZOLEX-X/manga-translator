package io.github.zolexx.rawi.translate

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

data class Box(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    val width get() = right - left
    val height get() = bottom - top
    val centerX get() = (left + right) / 2
    val centerY get() = (top + bottom) / 2

    fun inflate(by: Float) = Box(left - by, top - by, right + by, bottom + by)
    fun offsetY(dy: Float) = Box(left, top + dy, right, bottom + dy)
    fun overlaps(other: Box) = left < other.right && other.left < right && top < other.bottom && other.top < bottom
    fun union(
        other: Box,
    ) = Box(min(left, other.left), min(top, other.top), max(right, other.right), max(bottom, other.bottom))
}

/** One line of text found by OCR, in page pixels, with OCR's confidence (0 to 1) and tilt in degrees. */
data class OcrLine(val text: String, val box: Box, val confidence: Float = 1f, val angle: Float = 0f) {
    /** A vertical CJK column, common in Japanese manga. */
    val isVertical get() = box.height > box.width * 1.5f

    /** Line thickness: height of a horizontal line, width of a vertical column. */
    val thickness get() = if (isVertical) box.width else box.height
}

class Bubble(val text: String, val box: Box, val vertical: Boolean) {
    var translation: String = ""

    /** Sits on a plain bubble or box; otherwise the translation gets a caption box over the art. */
    var flat: Boolean = true
}

/** A horizontal slice of a tall page, so OCR sees webtoon text at a readable size. */
data class Tile(val top: Int, val height: Int)

object BubbleGrouper {

    /**
     * Joins lines whose boxes, grown by [gapFactor] times the line thickness, overlap.
     * Uses distance only, no bubble shape, so text over busy art may group oddly.
     */
    fun group(lines: List<OcrLine>, gapFactor: Float = 0.6f): List<Bubble> {
        // Lines of one bubble share a letter size; a nearby sound effect or sign usually doesn't.
        fun similarSize(a: OcrLine, b: OcrLine) = max(a.thickness, b.thickness) <= min(a.thickness, b.thickness) * 1.7f
        val parent = IntArray(lines.size) { it }
        fun find(i: Int): Int {
            if (parent[i] != i) parent[i] = find(parent[i])
            return parent[i]
        }
        fun grown(line: OcrLine): Box {
            val thickness = if (line.isVertical) line.box.width else line.box.height
            return line.box.inflate(thickness * gapFactor)
        }

        for (i in lines.indices) {
            for (j in i + 1 until lines.size) {
                if (lines[i].isVertical != lines[j].isVertical) continue
                if (!similarSize(lines[i], lines[j])) continue
                if (grown(lines[i]).overlaps(grown(lines[j]))) parent[find(i)] = find(j)
            }
        }

        return lines.indices.groupBy(::find).values
            .map { members ->
                val group = members.map { lines[it] }
                val vertical = group.first().isVertical
                // Vertical columns read right to left, horizontal lines top to bottom.
                val ordered = if (vertical) {
                    group.sortedByDescending {
                        it.box.centerX
                    }
                } else {
                    group.sortedBy { it.box.top }
                }
                Bubble(
                    text = joinText(ordered.map { it.text }),
                    box = ordered.map { it.box }.reduce(Box::union),
                    vertical = vertical,
                )
            }
            .sortedBy { it.box.top }
    }

    /**
     * Whether OCR's line is worth translating. Sound effects are drawn tilted and stylized, so OCR
     * reads them tilted or with low confidence; lines with no letters need no translation.
     * On a [plain] background (inside a speech bubble) a line is dialogue, however unusual its lettering
     * or tilt, so it only has to be readable at all.
     */
    fun usable(line: OcrLine, plain: Boolean = false): Boolean =
        line.text.any(Char::isLetter) &&
            (line.confidence <= 0f || line.confidence >= if (plain) MIN_CONFIDENCE_PLAIN else MIN_CONFIDENCE) &&
            (line.isVertical || abs(line.angle) <= if (plain) MAX_ANGLE_PLAIN else MAX_ANGLE)

    /**
     * The space a translation may use: [area] grown towards the bubble's outline, so a short line in a
     * big bubble isn't drawn tiny. Scans out from the middle while the bubble's [fill] color goes on, then
     * keeps the box that fits inside an oval that size, since bubbles are round. [pixel] gives a page pixel as 0xRRGGBB, null off the page.
     * The scan starts a little outside [area], so a letter's tail (italics, accents) poking out doesn't stop it.
     */
    fun roomInBubble(area: Box, fill: Int, pixel: (x: Int, y: Int) -> Int?): Box {
        fun same(x: Int, y: Int): Boolean {
            val c = pixel(x, y) ?: return false
            return abs((c shr 16 and 0xff) - (fill shr 16 and 0xff)) + abs((c shr 8 and 0xff) - (fill shr 8 and 0xff)) +
                abs((c and 0xff) - (fill and 0xff)) < 60
        }
        val cx = area.centerX.toInt()
        val cy = area.centerY.toInt()
        val margin = (min(area.width, area.height) * 0.15f).toInt().coerceIn(2, 8)
        fun reach(from: Int, step: Int, limit: Int, at: (Int) -> Boolean): Int {
            if (limit <= margin) return 0
            var d = margin
            while (d < limit && at(from + step * (d + 1))) d++
            return if (d == margin && !at(from + step * (margin + 1))) 0 else d
        }
        // The middle of three rows (and columns): one blocked by a letter or leaking out through the bubble's tail doesn't count.
        fun across(from: Int, step: Int, limit: Int, rows: List<Int>) = rows.map { y -> reach(from, step, limit) { same(it, y) } }.sorted()[1]
        fun along(from: Int, step: Int, limit: Int, cols: List<Int>) = cols.map { x -> reach(from, step, limit) { same(x, it) } }.sorted()[1]
        val rows = listOf(cy, (area.top + area.height * 0.3f).toInt(), (area.top + area.height * 0.7f).toInt())
        val cols = listOf(cx, (area.left + area.width * 0.3f).toInt(), (area.left + area.width * 0.7f).toInt())
        val maxGrowX = area.width.toInt()
        val maxGrowY = area.height.toInt() * 2
        val left = across(area.left.toInt(), -1, maxGrowX, rows)
        val right = across(area.right.toInt(), 1, maxGrowX, rows)
        val up = along(area.top.toInt(), -1, maxGrowY, cols)
        val down = along(area.bottom.toInt(), 1, maxGrowY, cols)
        // The largest box inside an oval reaching that far from the middle has 0.7 of its half-widths; never less than the text had.
        val halfW = max(area.width / 2, (area.width / 2 + min(left, right)) * 0.7f - 2)
        val halfH = max(area.height / 2, (area.height / 2 + min(up, down)) * 0.7f - 2)
        return Box(area.centerX - halfW, area.centerY - halfH, area.centerX + halfW, area.centerY + halfH)
    }

    /**
     * A guess that text drawn over art is a sound effect ("WHOOSH", "BAM", "ドドド"): one short word
     * without sentence punctuation, or a letter repeated three times. Used only off plain bubbles.
     */
    fun looksLikeSoundEffect(text: String): Boolean {
        val t = text.trim()
        val oneWord = t.split(whitespace).size == 1
        val short = t.count(Char::isLetter) <= 5 && t.none { it in "?!.,…？！。、" }
        return oneWord && (short || repeated.containsMatchIn(t))
    }

    private val whitespace = Regex("\\s+")
    private val repeated = Regex("(\\p{L})\\1\\1", RegexOption.IGNORE_CASE)

    private const val MIN_CONFIDENCE = 0.4f
    private const val MAX_ANGLE = 15f
    private const val MIN_CONFIDENCE_PLAIN = 0.3f
    private const val MAX_ANGLE_PLAIN = 40f

    private val cjk = Regex("[\\u3040-\\u30ff\\u3400-\\u9fff\\uac00-\\ud7af\\uff00-\\uffef]")
    private val hangul = Regex("[\\uac00-\\ud7af]")

    /** Joins lines with spaces, except between Japanese/Chinese characters, which have no word spaces. */
    fun joinText(parts: List<String>): String {
        val joined = parts.map(String::trim).filter(String::isNotEmpty).joinToString(" ")
        return buildString {
            joined.forEachIndexed { i, c ->
                val dropSpace = c == ' ' && i > 0 && i < joined.lastIndex &&
                    isUnspacedCjk(joined[i - 1]) && isUnspacedCjk(joined[i + 1])
                if (!dropSpace) append(c)
            }
        }
    }

    // Korean uses spaces between words, so Hangul keeps them.
    private fun isUnspacedCjk(c: Char) = cjk.matches(c.toString()) && !hangul.matches(c.toString())

    fun tiles(pageHeight: Int, maxHeight: Int = 1600, overlap: Int = 200): List<Tile> {
        if (pageHeight <= maxHeight) return listOf(Tile(0, pageHeight))
        val result = mutableListOf<Tile>()
        var top = 0
        while (true) {
            val height = min(maxHeight, pageHeight - top)
            result += Tile(top, height)
            if (top + height >= pageHeight) break
            top += maxHeight - overlap
        }
        return result
    }

    /** Keeps each line only in the tile that owns its center, so overlap lines count once. */
    fun dedupe(perTile: List<List<OcrLine>>, tiles: List<Tile>, overlap: Int): List<OcrLine> =
        tiles.indices.flatMap { i ->
            val tile = tiles[i]
            val low = if (i == 0) Float.NEGATIVE_INFINITY else tile.top + overlap / 2f
            val high = if (i == tiles.lastIndex) Float.POSITIVE_INFINITY else tile.top + tile.height - overlap / 2f
            perTile[i].filter { it.box.centerY >= low && it.box.centerY < high }
        }
}
