package io.github.zolexx.rawi.translate

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

class BubbleGrouperTest {

    @Test
    fun `close lines merge, far lines stay apart`() {
        val bubbles = BubbleGrouper.group(
            listOf(
                OcrLine("second line", Box(100f, 130f, 300f, 155f)),
                OcrLine("first line", Box(100f, 100f, 300f, 125f)),
                OcrLine("far away", Box(100f, 600f, 300f, 625f)),
            ),
        )
        bubbles.size shouldBe 2
        bubbles[0].text shouldBe "first line second line"
        bubbles[0].box shouldBe Box(100f, 100f, 300f, 155f)
        bubbles[1].text shouldBe "far away"
    }

    @Test
    fun `a nearby line in a much bigger letter size stays separate`() {
        val bubbles = BubbleGrouper.group(
            listOf(
                OcrLine("whoa.. yui!", Box(100f, 100f, 200f, 120f)),
                OcrLine("BOOM", Box(90f, 124f, 300f, 184f)),
            ),
        )
        bubbles.size shouldBe 2
    }

    @Test
    fun `tilted, unsure and letterless lines are not translated`() {
        BubbleGrouper.usable(OcrLine("Wait for me", Box(0f, 0f, 200f, 20f), confidence = 0.9f)) shouldBe true
        BubbleGrouper.usable(OcrLine("You've grown", Box(0f, 0f, 200f, 20f), angle = 35f)) shouldBe false
        BubbleGrouper.usable(OcrLine("zzkt", Box(0f, 0f, 200f, 20f), confidence = 0.2f)) shouldBe false
        BubbleGrouper.usable(OcrLine("!?", Box(0f, 0f, 30f, 20f))) shouldBe false
        // Inside a plain bubble the same lines are dialogue in unusual lettering, so they stay.
        BubbleGrouper.usable(OcrLine("You've grown", Box(0f, 0f, 200f, 20f), angle = 35f), plain = true) shouldBe true
        BubbleGrouper.usable(OcrLine("Come back", Box(0f, 0f, 200f, 20f), confidence = 0.3f), plain = true) shouldBe true
        BubbleGrouper.usable(OcrLine("!?", Box(0f, 0f, 30f, 20f)), plain = true) shouldBe false
    }

    @Test
    fun `vertical columns read right to left without spaces`() {
        val bubble = BubbleGrouper.group(
            listOf(
                OcrLine("こんにちは", Box(100f, 100f, 130f, 250f)),
                OcrLine("元気", Box(140f, 100f, 170f, 180f)),
            ),
        ).single()
        bubble.vertical shouldBe true
        bubble.text shouldBe "元気こんにちは"
    }

    @Test
    fun `spaces kept for Korean and Latin, dropped between Japanese`() {
        BubbleGrouper.joinText(listOf("今日 は", "いい天気")) shouldBe "今日はいい天気"
        BubbleGrouper.joinText(listOf("안녕", "하세요")) shouldBe "안녕 하세요"
        BubbleGrouper.joinText(listOf("hello", "world ")) shouldBe "hello world"
    }

    @Test
    fun `tiles cover a tall strip and overlap lines count once`() {
        val tiles = BubbleGrouper.tiles(4000, maxHeight = 1600, overlap = 200)
        tiles.map { it.top } shouldBe listOf(0, 1400, 2800)
        tiles.last().let { it.top + it.height } shouldBe 4000
        BubbleGrouper.tiles(900).single().height shouldBe 900

        val line = OcrLine("x", Box(0f, 1440f, 50f, 1460f))
        BubbleGrouper.dedupe(listOf(listOf(line), listOf(line), emptyList()), tiles, 200).size shouldBe 1
    }

    @Test
    fun `short single words and stretched letters over art look like sound effects`() {
        listOf("WHISH", "BAM", "WHOOOSH", "ドドド").forEach { BubbleGrouper.looksLikeSoundEffect(it) shouldBe true }
        listOf("IMPOSSIBLE", "RYOUTA!?", "WHAT WERE MY TEN YEARS FOR", "Yes.").forEach {
            BubbleGrouper.looksLikeSoundEffect(it) shouldBe false
        }
    }

    @Test
    fun `a translation spreads towards the bubble's outline, past a letter's tail`() {
        // A white oval bubble 400 x 200 on grey art, its text in the middle, with an italic tail poking out on the left.
        val text = Box(150f, 120f, 250f, 160f)
        val pixel = { x: Int, y: Int ->
            val dx = (x - 200) / 200.0
            val dy = (y - 140) / 100.0
            when {
                x !in 0 until 400 || y !in 0 until 280 -> null
                x in 146..149 && y in 125..155 -> 0x000000
                dx * dx + dy * dy <= 1 -> 0xFFFFFF
                else -> 0x808080
            }
        }
        val room = BubbleGrouper.roomInBubble(text, 0xFFFFFF, pixel)
        (room.width > text.width * 1.5f) shouldBe true
        (room.height > text.height * 1.3f) shouldBe true
        // Its corners are still inside the oval.
        val dx = (room.left - 200) / 200.0
        val dy = (room.top - 140) / 100.0
        (dx * dx + dy * dy <= 1) shouldBe true
    }

    @Test
    fun `text that fills its bubble gets no more room`() {
        val text = Box(10f, 10f, 90f, 30f)
        val room = BubbleGrouper.roomInBubble(text, 0xFFFFFF) { x, y -> if (x in 8..92 && y in 8..32) 0xFFFFFF else 0x000000 }
        room shouldBe text
    }
}
