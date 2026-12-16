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
     */
    fun usable(line: OcrLine): Boolean =
        line.text.any(Char::isLetter) &&
            (line.confidence <= 0f || line.confidence >= MIN_CONFIDENCE) &&
            (line.isVertical || abs(line.angle) <= MAX_ANGLE)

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
