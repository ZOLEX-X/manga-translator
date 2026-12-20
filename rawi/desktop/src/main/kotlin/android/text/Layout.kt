// Stand-in for the Android classes of the same names, for extension code running on a desktop.
package android.text

import android.graphics.Canvas
import android.graphics.Paint

open class TextPaint @JvmOverloads constructor(flags: Int = 0) : Paint(flags) {
    @JvmField var bgColor = 0
    @JvmField var baselineShift = 0
    @JvmField var linkColor = 0
    @JvmField var density = 1f
}

/** Text wrapped to a width and drawn line by line, with the line's top at y = 0. */
abstract class Layout internal constructor(
    private val lines: List<String>,
    private val paint: TextPaint,
    val width: Int,
    private val alignment: Alignment,
    private val spacingMult: Float,
    private val spacingAdd: Float,
) {
    enum class Alignment { ALIGN_NORMAL, ALIGN_OPPOSITE, ALIGN_CENTER }

    private val lineHeight: Float
        get() = paint.fontMetrics.let { (it.descent - it.ascent) * spacingMult + spacingAdd }

    val height: Int get() = kotlin.math.ceil(lineHeight * lines.size).toInt()
    val lineCount: Int get() = lines.size

    fun getLineWidth(line: Int): Float = paint.measureText(lines[line])

    fun draw(canvas: Canvas) {
        val ascent = paint.fontMetrics.ascent
        val align = paint.textAlign
        paint.textAlign = Paint.Align.LEFT
        lines.forEachIndexed { i, line ->
            // Directionality 0..2 are the strong ones: left-to-right, right-to-left, Arabic.
            val strong = line.firstOrNull { Character.getDirectionality(it) in 0..2 }
            val rtl = strong != null && Character.getDirectionality(strong) != Character.DIRECTIONALITY_LEFT_TO_RIGHT
            val free = width - paint.measureText(line)
            val x = when (alignment) {
                Alignment.ALIGN_CENTER -> free / 2
                Alignment.ALIGN_NORMAL -> if (rtl) free else 0f
                Alignment.ALIGN_OPPOSITE -> if (rtl) 0f else free
            }
            canvas.drawText(line, x, i * lineHeight - ascent, paint)
        }
        paint.textAlign = align
    }
}

class StaticLayout private constructor(
    lines: List<String>,
    paint: TextPaint,
    width: Int,
    alignment: Alignment,
    spacingMult: Float,
    spacingAdd: Float,
) : Layout(lines, paint, width, alignment, spacingMult, spacingAdd) {

    class Builder private constructor(private val text: String, private val paint: TextPaint, private val width: Int) {
        private var alignment = Alignment.ALIGN_NORMAL
        private var spacingMult = 1f
        private var spacingAdd = 0f

        fun setAlignment(alignment: Alignment) = apply { this.alignment = alignment }
        fun setLineSpacing(spacingAdd: Float, spacingMult: Float) = apply {
            this.spacingAdd = spacingAdd
            this.spacingMult = spacingMult
        }
        fun setBreakStrategy(strategy: Int) = this
        fun setHyphenationFrequency(frequency: Int) = this
        fun setIncludePad(includePad: Boolean) = this
        fun setMaxLines(maxLines: Int) = this
        fun setTextDirection(heuristic: Any?) = this

        fun build(): StaticLayout = StaticLayout(wrap(), paint, width, alignment, spacingMult, spacingAdd)

        /** Breaks at spaces, and inside a word only when the word alone is too wide. */
        private fun wrap(): List<String> = text.split('\n').flatMap { paragraph ->
            val lines = mutableListOf<String>()
            var current = ""
            for (word in paragraph.split(' ')) {
                val candidate = if (current.isEmpty()) word else "$current $word"
                if (current.isNotEmpty() && paint.measureText(candidate) > width) {
                    lines += current
                    current = word
                } else {
                    current = candidate
                }
                while (current.length > 1 && paint.measureText(current) > width) {
                    var cut = current.length - 1
                    while (cut > 1 && paint.measureText(current.substring(0, cut)) > width) cut--
                    lines += current.substring(0, cut)
                    current = current.substring(cut)
                }
            }
            lines + current
        }

        companion object {
            @JvmStatic
            fun obtain(source: CharSequence, start: Int, end: Int, paint: TextPaint, width: Int): Builder =
                Builder(source.subSequence(start, end).toString(), paint, width.coerceAtLeast(1))
        }
    }

    companion object {
        const val BREAK_STRATEGY_SIMPLE = 0
        const val BREAK_STRATEGY_HIGH_QUALITY = 1
        const val BREAK_STRATEGY_BALANCED = 2
        const val HYPHENATION_FREQUENCY_NONE = 0
        const val HYPHENATION_FREQUENCY_NORMAL = 1
    }
}
