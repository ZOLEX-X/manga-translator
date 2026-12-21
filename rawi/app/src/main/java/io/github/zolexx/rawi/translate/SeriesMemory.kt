package io.github.zolexx.rawi.translate

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

/**
 * What the AI has learned about one series: a glossary of names and terms, so they stay the same
 * on every page, and the last lines of the story, so the next page has context. Saved per series.
 */
class SeriesMemory private constructor(private val file: File, private var data: Data) {

    @Serializable
    private data class Data(
        val glossary: Map<String, String> = emptyMap(),
        val recentLines: List<String> = emptyList(),
    )

    val glossary: Map<String, String> get() = data.glossary
    val recentLines: List<String> get() = data.recentLines

    @Synchronized
    fun learn(newTerms: Map<String, String>, lines: List<Pair<String, String?>>) {
        // Known terms keep the spelling they were first given; new ones are added after them.
        val merged = data.glossary + newTerms.filterKeys { it !in data.glossary }
        val glossary = merged.entries.toList().takeLast(MAX_TERMS).associate { it.toPair() }
        val spoken = lines.mapNotNull { (original, translation) -> translation?.let { "$original => $it" } }
        data = Data(glossary, (data.recentLines + spoken).takeLast(MAX_LINES))
        save()
    }

    /** Sets how [term] is translated, as the user typed it; null removes it. */
    @Synchronized
    fun setTerm(term: String, translation: String?) {
        val glossary = data.glossary - term
        data = data.copy(glossary = if (translation.isNullOrBlank()) glossary else glossary + (term to translation.trim()))
        save()
    }

    private fun save() {
        file.parentFile?.mkdirs()
        file.writeText(json.encodeToString(Data.serializer(), data))
    }

    companion object {
        private const val MAX_TERMS = 300
        private const val MAX_LINES = 30
        private val json = Json { ignoreUnknownKeys = true }
        private val loaded = mutableMapOf<Long, SeriesMemory>()

        @Synchronized
        fun forSeries(dir: File, mangaId: Long): SeriesMemory = loaded.getOrPut(mangaId) {
            val file = File(dir, "$mangaId.json")
            val data = runCatching { json.decodeFromString(Data.serializer(), file.readText()) }.getOrNull() ?: Data()
            SeriesMemory(file, data)
        }

        /** Drops what is held in memory, after a sync wrote new files. */
        @Synchronized
        fun forgetLoaded() = loaded.clear()

        fun forFile(file: File): SeriesMemory = SeriesMemory(file, Data())
    }
}
