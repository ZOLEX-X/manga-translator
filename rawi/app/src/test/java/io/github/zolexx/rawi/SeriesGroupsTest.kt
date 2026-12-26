package io.github.zolexx.rawi

import io.github.zolexx.rawi.data.groupByTitle
import io.github.zolexx.rawi.data.normalizeTitle
import io.github.zolexx.rawi.data.similarTitles
import io.github.zolexx.rawi.data.titleMatch
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

class SeriesGroupsTest {
    @Test
    fun sameSeriesFromTwoSourcesMatches() {
        normalizeTitle("Solo Leveling (Official)") shouldBe "solo leveling"
        normalizeTitle("SOLO LEVELING!") shouldBe "solo leveling"
        normalizeTitle("Pokémon: Adventures") shouldBe "pokemon adventures"
        normalizeTitle("ون بيس") shouldBe "ون بيس"
        normalizeTitle("[Webtoon]") shouldBe "webtoon"
    }

    @Test
    fun groupsKeepFirstFoundOrder() {
        val found = listOf("Solo Leveling", "Tower of God", "solo leveling (Official)", "Solo Leveling: Ragnarok")
        groupByTitle(found) { it } shouldBe listOf(
            listOf("Solo Leveling", "solo leveling (Official)"),
            listOf("Tower of God"),
            listOf("Solo Leveling: Ragnarok"),
        )
    }

    @Test
    fun closerTitlesRankFirst() {
        titleMatch("Solo Leveling", "solo leveling") shouldBe 0
        titleMatch("Solo Leveling: Ragnarok", "solo leveling") shouldBe 1
        titleMatch("The Leveling of Solo", "solo leveling") shouldBe 2
        titleMatch("Tower of God", "solo leveling") shouldBe 3
    }

    @Test
    fun `similar titles`() {
        similarTitles("Solo Leveling", "solo leveling!") shouldBe true
        similarTitles("Solo Leveling", "Solo Leveling: Ragnarok") shouldBe true
        similarTitles("One Piece (Official)", "One Piece") shouldBe true
        similarTitles("Solo", "Solo Leveling") shouldBe true
        similarTitles("One", "One Piece") shouldBe false
        similarTitles("Tower of God", "God of Tower") shouldBe false
    }
}
