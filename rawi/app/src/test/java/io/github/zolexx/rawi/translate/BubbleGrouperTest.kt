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
}
