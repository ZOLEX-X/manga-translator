package io.github.zolexx.rawi.translate

import io.github.zolexx.rawi.Rawi
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import java.io.File

/**
 * Translations the user fixed by hand, per series and target language. A fixed line is used
 * again whenever the same text shows up, whichever translator is picked.
 */
object Corrections {
    private val serializer = MapSerializer(String.serializer(), MapSerializer(String.serializer(), String.serializer()))
    private val loaded = mutableMapOf<Long, Map<String, Map<String, String>>>()

    /** Case, spacing and punctuation differ between OCR reads of the same line, so they are ignored. */
    fun normalize(text: String): String =
        text.lowercase().map { if (it.isLetterOrDigit()) it else ' ' }.joinToString("").split(' ').filter(String::isNotEmpty).joinToString(" ")

    /** [translations] with any fixed line swapped in, matched on the original text. */
    fun apply(fixes: Map<String, String>, originals: List<String>, translations: List<String?>): List<String?> =
        originals.zip(translations) { original, translation -> fixes[normalize(original)] ?: translation }

    fun forSeries(seriesId: Long?, target: String): Map<String, String> =
        if (seriesId == null) emptyMap() else load(seriesId)[target].orEmpty()

    @Synchronized
    fun save(seriesId: Long, target: String, fixes: Map<String, String>) {
        if (fixes.isEmpty()) return
        val all = load(seriesId)
        val updated = all + (target to all[target].orEmpty() + fixes.mapKeys { normalize(it.key) })
        loaded[seriesId] = updated
        file(seriesId).apply { parentFile?.mkdirs() }.writeText(Rawi.json.encodeToString(serializer, updated))
    }

    @Synchronized
    private fun load(seriesId: Long): Map<String, Map<String, String>> = loaded.getOrPut(seriesId) {
        runCatching { Rawi.json.decodeFromString(serializer, file(seriesId).readText()) }.getOrDefault(emptyMap())
    }

    /** Drops what is held in memory, after a sync wrote new files. */
    @Synchronized
    fun forgetLoaded() = loaded.clear()

    private fun file(seriesId: Long) = File(Rawi.app.filesDir, "corrections/$seriesId.json")
}
