package io.github.zolexx.rawi.data

import kotlinx.serialization.Serializable
import java.time.LocalDate

/** Reading done on one day. */
@Serializable
data class DayStats(val readMs: Long = 0, val chapters: Int = 0, val pages: Int = 0) {
    val active: Boolean get() = readMs > 0 || chapters > 0
}

object Stats {
    /** Days in a row with some reading, ending today, or yesterday if nothing was read yet today. */
    fun streak(days: Map<String, DayStats>, today: LocalDate): Int {
        var day = if (days[today.toString()]?.active == true) today else today.minusDays(1)
        var count = 0
        while (days[day.toString()]?.active == true) {
            count++
            day = day.minusDays(1)
        }
        return count
    }

    /** The [count] days up to [today], oldest first, with empty days filled in. */
    fun lastDays(days: Map<String, DayStats>, today: LocalDate, count: Int): List<Pair<LocalDate, DayStats>> =
        (count - 1 downTo 0).map { today.minusDays(it.toLong()) }.map { it to (days[it.toString()] ?: DayStats()) }
}
