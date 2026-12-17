package io.github.zolexx.rawi

import io.github.zolexx.rawi.data.DayStats
import io.github.zolexx.rawi.data.Stats
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import java.time.LocalDate

class StatsTest {
    private val today = LocalDate.of(2026, 12, 17)
    private val read = DayStats(readMs = 60_000)

    @Test
    fun `streak counts days in a row and allows nothing yet today`() {
        val days = mapOf("2026-12-14" to read, "2026-12-15" to read, "2026-12-16" to read, "2026-12-12" to read)
        Stats.streak(days, today) shouldBe 3
        Stats.streak(days + ("2026-12-17" to DayStats(chapters = 1)), today) shouldBe 4
        Stats.streak(mapOf("2026-12-15" to read), today) shouldBe 0
    }

    @Test
    fun `last days fills empty days, oldest first`() {
        val days = Stats.lastDays(mapOf("2026-12-16" to read), today, 3)
        days.map { it.first.dayOfMonth } shouldBe listOf(15, 16, 17)
        days.map { it.second.readMs } shouldBe listOf(0L, 60_000L, 0L)
    }
}
