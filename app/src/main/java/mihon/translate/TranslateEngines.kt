package mihon.translate

import eu.kanade.tachiyomi.network.awaitSuccess
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

enum class TranslateEngine(val label: String) {
    OFFLINE("Offline"),
    GOOGLE("Google (online)"),
    AI("AI (your key)"),
}

/** Translates all bubbles of one page at once, so engines that can use the page as context do. */
fun interface PageTextTranslator {
    suspend fun translate(texts: List<String>, from: String, to: String): List<String>
}

/**
 * Google Translate's free web endpoint, the one its browser widgets use. No key, but unofficial,
 * so Google may rate limit it; callers fall back to offline translation when it fails.
 */
class GoogleWebTranslator(private val client: OkHttpClient) : PageTextTranslator {

    override suspend fun translate(texts: List<String>, from: String, to: String): List<String> = coroutineScope {
        texts.map { text -> async { translateOne(text, from, to) } }.awaitAll()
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

/**
 * Gemini with the user's own API key. Gets the whole page in reading order, so it can keep track
 * of who speaks, their gender and the tone, which per-sentence translators can't.
 */
class GeminiTranslator(
    private val client: OkHttpClient,
    private val apiKey: String,
    private val model: String,
    private val targetName: String,
) : PageTextTranslator {

    override suspend fun translate(texts: List<String>, from: String, to: String): List<String> {
        val bubbles = texts.mapIndexed { i, text -> "${i + 1}. $text" }.joinToString("\n")
        val prompt = """
            You translate speech bubbles from a manga, manhwa or manhua page into $targetName.
            The bubbles are in reading order on one page: use them as context for who is speaking, their gender and tone.
            Write natural, short dialogue like a good fan translation. Keep the exact meaning and never drop a negation.
            Transliterate character names. The text comes from OCR, so fix obvious recognition mistakes.
            If a bubble is already in $targetName, keep it.
            Answer with only a JSON array of exactly ${texts.size} strings, one translation per bubble, in the same order.

            Bubbles:
            $bubbles
        """.trimIndent()

        val requestJson = buildJsonObject {
            putJsonArray("contents") {
                add(
                    buildJsonObject {
                        putJsonArray("parts") { add(buildJsonObject { put("text", prompt) }) }
                    },
                )
            }
            putJsonObject("generationConfig") {
                put("responseMimeType", "application/json")
                put("temperature", 0.3)
            }
        }
        val request = Request.Builder()
            .url("https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent")
            .header("x-goog-api-key", apiKey)
            .post(requestJson.toString().toRequestBody("application/json".toMediaType()))
            .build()
        val body = client.newCall(request).awaitSuccess().use { it.body.string() }

        val answer = Json.parseToJsonElement(body).jsonObject["candidates"]!!.jsonArray[0]
            .jsonObject["content"]!!.jsonObject["parts"]!!.jsonArray[0]
            .jsonObject["text"]!!.jsonPrimitive.content
        val translations = Json.parseToJsonElement(answer) as JsonArray
        check(translations.size == texts.size) { "AI returned ${translations.size} lines for ${texts.size} bubbles" }
        return translations.map { it.jsonPrimitive.content }
    }
}
