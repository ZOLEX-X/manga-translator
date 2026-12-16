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
}
