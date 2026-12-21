package io.github.zolexx.rawi.translate

import eu.kanade.tachiyomi.network.awaitSuccess
import io.github.zolexx.rawi.Rawi
import java.io.File
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * How bubble text is translated. Text is always found on the phone with ML Kit, which is light.
 * The cloud engines then do the heavy part on a server, so the phone stays cool.
 */
enum class TranslateEngine(val label: String, val note: String) {
    GOOGLE("Google Translate (free)", "Fast and light on the phone. No key needed."),
    AI("Cloud AI (your key)", "Best quality: reads each bubble, learns names. Light on the phone."),
    OFFLINE("On the phone (offline)", "Works without internet. Uses more battery and heat; Rawi pauses when the phone gets warm."),
}

/** One bubble as the translator gets it: OCR text and, for engines that can see, its picture. */
class BubbleInput(val text: String, val image: ByteArray? = null)

/**
 * Translates all bubbles of one page at once, so engines that can use the page as context do.
 * A null translation means "leave the original", for sound effects and other drawn text.
 */
interface PageTextTranslator {
    val wantsImages: Boolean get() = false
    suspend fun translate(bubbles: List<BubbleInput>, from: String, to: String): List<String?>
}

/**
 * Google Translate's free web endpoint, the one its browser widgets use. No key, but unofficial,
 * so Google may rate limit it; callers fall back to offline translation when it fails.
 */
class GoogleWebTranslator(
    private val client: OkHttpClient,
    private val glossary: Map<String, String> = emptyMap(),
) : PageTextTranslator {

    override suspend fun translate(bubbles: List<BubbleInput>, from: String, to: String): List<String?> =
        coroutineScope {
            bubbles.map { bubble -> async { translateKeepingTerms(bubble.text, from, to) } }.awaitAll()
        }

    // Names and terms go through as placeholders and come back as the series spells them.
    // If Google mangles a placeholder, the line is translated again without them.
    private suspend fun translateKeepingTerms(text: String, from: String, to: String): String {
        val (guarded, targets) = GlossaryGuard.protect(text, glossary)
        if (targets.isEmpty()) return translateOne(text, from, to)
        return GlossaryGuard.restore(translateOne(guarded, from, to), targets) ?: translateOne(text, from, to)
    }

    private suspend fun translateOne(text: String, from: String, to: String): String {
        val url = "https://translate.googleapis.com/translate_a/single".toHttpUrl().newBuilder()
            .addQueryParameter("client", "gtx")
            .addQueryParameter("sl", from)
            .addQueryParameter("tl", to)
            .addQueryParameter("dt", "t")
            .addQueryParameter("q", text)
            .build()
        val body = client.newCall(Request.Builder().url(url).build()).awaitSuccess().use { it.body.string() }
        // Shape: [[["translated part", "source part", ...], ...], ...]
        val sentences = Json.parseToJsonElement(body).jsonArray[0].jsonArray
        return sentences.joinToString("") { it.jsonArray[0].jsonPrimitive.content }
    }
}

/** Swaps glossary terms for placeholders a translator leaves alone, then puts their translations back. */
object GlossaryGuard {
    /** [text] with each glossary term found replaced by a placeholder, and the translations in placeholder order. */
    fun protect(text: String, glossary: Map<String, String>): Pair<String, List<String>> {
        var out = text
        val targets = mutableListOf<String>()
        // Longest first, so a full name wins over the given name inside it.
        for ((term, target) in glossary.entries.sortedByDescending { it.key.length }) {
            val regex = termRegex(term)
            if (!regex.containsMatchIn(out)) continue
            targets += target
            out = regex.replace(out, token(targets.size))
        }
        return out to targets
    }

    /** [translated] with the placeholders swapped back; null if the translator lost one. */
    fun restore(translated: String, targets: List<String>): String? {
        var out = translated
        targets.forEachIndexed { i, target ->
            val regex = Regex("Z\\s*Q\\s*${i + 1}\\s*X", RegexOption.IGNORE_CASE)
            if (!regex.containsMatchIn(out)) return null
            out = regex.replace(out, Regex.escapeReplacement(target))
        }
        return out
    }

    private fun token(n: Int) = "ZQ${n}X"

    // Whole words in scripts with spaces; anywhere in Chinese, Japanese and Korean, where words run
    // together or take endings ("진우가").
    private fun termRegex(term: String): Regex {
        val quoted = Regex.escape(term)
        val cjk = term.any { it.code in 0x2E80..0x9FFF || it.code in 0xAC00..0xD7AF || it.code in 0x1100..0x11FF }
        return Regex(if (cjk) quoted else "(?<![\\p{L}\\p{N}])$quoted(?![\\p{L}\\p{N}])", RegexOption.IGNORE_CASE)
    }
}

/** A series' names and terms: what the AI learned or the user typed for it, then the ones typed in settings. */
fun seriesGlossary(config: TranslateConfig): Map<String, String> =
    config.seriesId?.let { SeriesMemory.forSeries(File(Rawi.app.filesDir, "translate_memory"), it).glossary }.orEmpty() +
        AiPrompt.parseUserGlossary(config.glossary)
