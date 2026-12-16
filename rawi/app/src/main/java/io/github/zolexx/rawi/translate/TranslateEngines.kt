package io.github.zolexx.rawi.translate

import eu.kanade.tachiyomi.network.awaitSuccess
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
class GoogleWebTranslator(private val client: OkHttpClient) : PageTextTranslator {

    override suspend fun translate(bubbles: List<BubbleInput>, from: String, to: String): List<String?> =
        coroutineScope {
            bubbles.map { bubble -> async { translateOne(bubble.text, from, to) } }.awaitAll()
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
