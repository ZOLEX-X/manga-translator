package io.github.zolexx.rawi

import io.github.zolexx.rawi.data.DayStats
import io.github.zolexx.rawi.data.LibraryData
import io.github.zolexx.rawi.data.MangaRef
import io.github.zolexx.rawi.data.Progress
import io.github.zolexx.rawi.data.mergeLibraries
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

class LibraryMergeTest {
    private val a = MangaRef(1, "/a", "A")
    private val b = MangaRef(1, "/b", "B")

    @Test
    fun `latest save or removal wins`() {
        // Phone removed A at 3; the PC still has it from before (no save time).
        val phone = LibraryData(saved = listOf(b), removedAt = mapOf(a.key to 3))
        val pc = LibraryData(saved = listOf(a, b))
        mergeLibraries(phone, pc).saved shouldBe listOf(b)
        mergeLibraries(pc, phone).saved shouldBe listOf(b)
        // Saved again on the PC at 5, after the removal.
        val pcAgain = pc.copy(savedAt = mapOf(a.key to 5))
        mergeLibraries(phone, pcAgain).saved shouldBe listOf(b, a)
    }

    @Test
    fun `newest place wins and read marks add up`() {
        val phone = LibraryData(
            progress = mapOf(a.key to Progress("/c2", "Chapter 2", 4, at = 200)),
            readChapters = mapOf(a.key to setOf("/c1")),
            stats = mapOf("2026-12-21" to DayStats(readMs = 10, chapters = 1, pages = 5)),
        )
        val pc = LibraryData(
            progress = mapOf(a.key to Progress("/c1", "Chapter 1", 9, at = 100), b.key to Progress("/x", "X", 0, at = 50)),
            readChapters = mapOf(a.key to setOf("/c0")),
            stats = mapOf("2026-12-21" to DayStats(readMs = 30, chapters = 0, pages = 2)),
        )
        val merged = mergeLibraries(pc, phone)
        merged.progress[a.key]?.chapterUrl shouldBe "/c2"
        merged.progress[b.key]?.chapterUrl shouldBe "/x"
        merged.readChapters[a.key] shouldBe setOf("/c0", "/c1")
        merged.stats["2026-12-21"] shouldBe DayStats(30, 1, 5)
        // Merging again changes nothing, so both devices end up the same.
        mergeLibraries(merged, phone) shouldBe merged
        mergeLibraries(phone, merged).progress shouldBe merged.progress
    }

    @Test
    fun `series from blocked sources never come back`() {
        val adult = MangaRef(9, "/x", "X")
        val phone = LibraryData(blockedSources = setOf(9L))
        val pc = LibraryData(
            saved = listOf(a, adult),
            seen = mapOf(adult.key to adult),
            progress = mapOf(adult.key to Progress("/c1", "Chapter 1", 0, at = 1)),
        )
        for (merged in listOf(mergeLibraries(phone, pc), mergeLibraries(pc, phone))) {
            merged.saved shouldBe listOf(a)
            merged.seen shouldBe emptyMap()
            merged.progress shouldBe emptyMap()
            merged.blockedSources shouldBe setOf(9L)
        }
    }
}
