package io.github.zolexx.rawi

import eu.kanade.tachiyomi.source.model.SChapter
import io.github.zolexx.rawi.data.Tracking
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

class TrackingTest {
    private fun chapter(name: String, number: Float = -1f) = SChapter.create().apply {
        this.name = name
        chapter_number = number
    }

    @Test
    fun `chapter number comes from the source, else from the name`() {
        Tracking.chapterNumber(chapter("Whatever", 12.5f)) shouldBe 12
        Tracking.chapterNumber(chapter("Vol.2 Ch.15 - The Gate")) shouldBe 15
        Tracking.chapterNumber(chapter("Chapter 7")) shouldBe 7
        Tracking.chapterNumber(chapter("Episode 40")) shouldBe 40
        Tracking.chapterNumber(chapter("الفصل 3")) shouldBe 3
        Tracking.chapterNumber(chapter("Oneshot")) shouldBe null
    }
}
