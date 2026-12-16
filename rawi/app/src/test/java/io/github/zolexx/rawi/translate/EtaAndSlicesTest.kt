package io.github.zolexx.rawi.translate

import io.github.zolexx.rawi.reader.ImageSlices
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

class EtaAndSlicesTest {

    @Test
    fun `time left is the recent average times pages left`() {
        val eta = Eta(window = 3)
        eta.remaining(10) shouldBe null
        eta.add(1000)
        eta.add(3000)
        eta.remaining(5) shouldBe 10_000L
        // Old pages drop out of the window, so a slow start doesn't skew the estimate forever.
        repeat(3) { eta.add(2000) }
        eta.remaining(2) shouldBe 4_000L
    }

    @Test
    fun `tall strips are cut into bands that cover every row once`() {
        val bands = ImageSlices.bands(height = 10_000, scale = 0.5f)
        bands.first().first shouldBe 0
        bands.last().last shouldBe 9_999
        bands.zipWithNext().all { (a, b) -> a.last + 1 == b.first } shouldBe true
        bands.all { (it.last - it.first + 1) * 0.5f <= 2400 } shouldBe true
        ImageSlices.bands(height = 800, scale = 1f).size shouldBe 1
    }
}
