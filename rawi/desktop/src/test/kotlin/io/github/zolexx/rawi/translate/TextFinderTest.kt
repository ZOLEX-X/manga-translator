package io.github.zolexx.rawi.translate

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.awt.Color
import java.awt.Font
import java.awt.RenderingHints
import java.awt.image.BufferedImage

class TextFinderTest {
    /** A gray page with [text] in a bubble of [bubble] color and letters of [ink] color. */
    private fun page(bubble: Color, ink: Color): ByteArray {
        val img = BufferedImage(600, 300, BufferedImage.TYPE_BYTE_GRAY)
        val g = img.createGraphics()
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
        g.color = Color.WHITE
        g.fillRect(0, 0, 600, 300)
        g.color = bubble
        g.fillOval(40, 30, 520, 240)
        g.color = ink
        g.font = Font(Font.SANS_SERIF, Font.BOLD, 32)
        g.drawString("SO THERE IS TRULY", 150, 140)
        g.drawString("NO NEED TO ASK.", 165, 185)
        g.dispose()
        return (img.raster.dataBuffer as java.awt.image.DataBufferByte).data
    }

    @Test
    fun `finds dark text on light and light text on dark`() {
        val dark = TextFinder.find(page(Color.WHITE, Color.BLACK), 600, 300)
        assertEquals(listOf(false), dark.map { it.light })
        val light = TextFinder.find(page(Color.BLACK, Color.WHITE), 600, 300)
        assertEquals(listOf(true), light.map { it.light })
        // The crop handed to the reader has dark letters on white either way.
        val crop = light.single().pixels.map { it.toInt() and 0xff }
        assertTrue(crop.count { it < 100 } in 1 until crop.size / 2)
    }
}
