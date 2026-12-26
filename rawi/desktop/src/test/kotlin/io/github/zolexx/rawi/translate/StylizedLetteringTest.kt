package io.github.zolexx.rawi.translate

import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import java.awt.BasicStroke
import java.awt.Color
import java.awt.Font
import java.awt.RenderingHints
import java.awt.geom.AffineTransform
import java.awt.image.BufferedImage
import java.io.File

/** Lettering that plain reading gets wrong: white letters in black outlines, and lines at a slant. */
class StylizedLetteringTest {

    private val font: Font = File("../app/src/main/assets/fonts/ComicNeue-Bold.ttf")
        .let { Font.createFont(Font.TRUETYPE_FONT, it).deriveFont(40f) }

    /** A light screentone page with [lines] drawn in the middle, outlined or turned by [degrees]. */
    private fun page(lines: List<String>, outlined: Boolean = false, degrees: Double = 0.0): Triple<ByteArray, Int, Int> {
        val w = 700
        val h = 420
        val img = BufferedImage(w, h, BufferedImage.TYPE_BYTE_GRAY)
        val g = img.createGraphics()
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
        g.color = Color(235, 235, 235)
        g.fillRect(0, 0, w, h)
        g.color = Color(150, 150, 150)
        for (y in 0 until h step 6) for (x in (y / 6 % 2) * 3 until w step 6) g.fillRect(x, y, 1, 1)
        if (!outlined) {
            g.transform(AffineTransform.getRotateInstance(Math.toRadians(-degrees), w / 2.0, h / 2.0))
            g.color = Color.WHITE
            g.fillOval(120, 110, 460, 200)
            g.color = Color.BLACK
            g.stroke = BasicStroke(4f)
            g.drawOval(120, 110, 460, 200)
        }
        lines.forEachIndexed { i, line ->
            val metrics = g.getFontMetrics(font)
            val x = (w - metrics.stringWidth(line)) / 2f
            val y = h / 2f - 10 + (i - (lines.size - 1) / 2f) * 48 + 14
            val shape = font.createGlyphVector(g.fontRenderContext, line).getOutline(x, y)
            if (outlined) {
                g.color = Color.BLACK
                g.stroke = BasicStroke(10f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
                g.draw(shape)
                g.color = Color.WHITE
            } else {
                g.color = Color.BLACK
            }
            g.fill(shape)
        }
        g.dispose()
        val gray = ByteArray(w * h)
        img.raster.getDataElements(0, 0, w, h, gray)
        return Triple(gray, w, h)
    }

    @Test
    fun `the slant of a tilted line is measured`() {
        val (gray, w, h) = page(listOf("THIS CAN'T BE", "HAPPENING"), degrees = 12.0)
        val block = TextFinder.find(gray, w, h).single()
        Ocr.slant(block.pixels, block.cropWidth, block.cropHeight) shouldBe 12
    }

    @Test
    fun `outlined letters are found inside their outlines`() {
        val (gray, w, h) = page(listOf("GET OUT"), outlined = true)
        val block = TextFinder.find(gray, w, h).single()
        val letters = Ocr.outlinedLetters(block.pixels, block.cropWidth, block.cropHeight)!!
        // The letters' insides are ink now; the crop's corner is background, so paper.
        letters[0] shouldBe (-1).toByte()
        (letters.count { it == 0.toByte() } > block.cropWidth * block.cropHeight / 50) shouldBe true
    }

    @Test
    fun `outlined and tilted lettering reads`() {
        assumeTrue(Ocr.dataDir != null)
        val outlined = page(listOf("GET OUT OF", "MY WAY!"), outlined = true)
        Ocr.read(outlined.first, outlined.second, outlined.third, OcrScript.LATIN).joinToString(" ") { it.text }.uppercase() shouldContain "GET OUT OF MY WAY"
        val tilted = page(listOf("This can't be", "happening..."), degrees = 12.0)
        Ocr.read(tilted.first, tilted.second, tilted.third, OcrScript.LATIN).joinToString(" ") { it.text } shouldContain "This can't be happening"
    }
}
