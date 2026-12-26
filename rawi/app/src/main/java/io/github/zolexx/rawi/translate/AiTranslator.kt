package io.github.zolexx.rawi.translate

import android.util.Base64
import eu.kanade.tachiyomi.network.await
import kotlinx.coroutines.delay
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit

enum class AiProtocol { OPENAI, ANTHROPIC, GEMINI }

/**
 * AI services the user can pick. Most speak OpenAI's chat format, so a custom URL covers any
 * other compatible service or a model running on the user's own computer.
 */
enum class AiProvider(
    val label: String,
    val protocol: AiProtocol,
    val baseUrl: String,
    val defaultModel: String,
    val vision: Boolean,
) {
    GEMINI(
        "Google Gemini",
        AiProtocol.GEMINI,
        "https://generativelanguage.googleapis.com/v1beta",
        "gemini-flash-latest",
        true,
    ),
    OPENAI("OpenAI (ChatGPT)", AiProtocol.OPENAI, "https://api.openai.com/v1", "gpt-6-luna", true),
    CLAUDE("Anthropic Claude", AiProtocol.ANTHROPIC, "https://api.anthropic.com/v1", "claude-haiku-5-5", true),
    DEEPSEEK("DeepSeek", AiProtocol.OPENAI, "https://api.deepseek.com", "deepseek-chat", false),
    OPENROUTER(
        "OpenRouter (hundreds of models)",
        AiProtocol.OPENAI,
        "https://openrouter.ai/api/v1",
        "openrouter/auto",
        true,
    ),
    GROQ("Groq", AiProtocol.OPENAI, "https://api.groq.com/openai/v1", "llama-3.3-70b-versatile", false),
    MISTRAL("Mistral", AiProtocol.OPENAI, "https://api.mistral.ai/v1", "mistral-small-latest", true),
    LOCAL("Ollama / LM Studio on your PC", AiProtocol.OPENAI, "http://192.168.1.2:11434/v1", "gemma3", true),
    CUSTOM("Other OpenAI-compatible", AiProtocol.OPENAI, "", "", false),
}

/**
 * Translates a page with a large language model. It gets every bubble of the page in reading
 * order, a picture of each bubble when the model can see, the series glossary and the last lines
 * of the story, so it can fix OCR mistakes, skip sound effects and keep names and genders straight.
 */
class AiTranslator(
    client: OkHttpClient,
    private val provider: AiProvider,
    apiKey: String,
    model: String,
    baseUrl: String,
    private val targetName: String,
    private val memory: SeriesMemory?,
    private val userGlossary: Map<String, String>,
) : PageTextTranslator {

    private val client = aiClient(client)

    // A pasted key often carries a space or line break.
    private val apiKey = apiKey.trim()
    private val model = AiPrompt.modelId(provider, model)
    private val baseUrl = baseUrl.ifBlank { provider.baseUrl }.trimEnd('/')

    override val wantsImages: Boolean get() = provider.vision

    override suspend fun translate(bubbles: List<BubbleInput>, from: String, to: String): List<String?> {
        val glossary = AiPrompt.relevantGlossary(memory?.glossary.orEmpty() + userGlossary, bubbles.map { it.text })
        val prompt = AiPrompt.user(bubbles.map { it.text }, glossary, memory?.recentLines.orEmpty())
        val images = if (provider.vision) bubbles.map { it.image } else emptyList()

        val answer = when (provider.protocol) {
            AiProtocol.OPENAI -> callOpenAi(AiPrompt.system(targetName), prompt, images)
            AiProtocol.ANTHROPIC -> callAnthropic(AiPrompt.system(targetName), prompt, images)
            AiProtocol.GEMINI -> callGemini(AiPrompt.system(targetName), prompt, images)
        }
        val result = AiPrompt.parse(answer, bubbles.size)
        memory?.learn(result.glossary, bubbles.map { it.text }.zip(result.translations))
        return result.translations
    }

    private fun imageLabel(index: Int) = "Picture of bubble ${index + 1}:"

    private fun dataUrl(image: ByteArray) = "data:image/jpeg;base64," + base64(image)

    private fun base64(image: ByteArray) = Base64.encodeToString(image, Base64.NO_WRAP)

    private suspend fun callOpenAi(system: String, prompt: String, images: List<ByteArray?>): String {
        val body = buildJsonObject {
            put("model", model)
            putJsonArray("messages") {
                add(
                    buildJsonObject {
                        put("role", "system")
                        put("content", system)
                    },
                )
                add(
                    buildJsonObject {
                        put("role", "user")
                        putJsonArray("content") {
                            add(
                                buildJsonObject {
                                    put("type", "text")
                                    put("text", prompt)
                                },
                            )
                            images.forEachIndexed { i, image ->
                                if (image == null) return@forEachIndexed
                                add(
                                    buildJsonObject {
                                        put("type", "text")
                                        put("text", imageLabel(i))
                                    },
                                )
                                add(
                                    buildJsonObject {
                                        put("type", "image_url")
                                        putJsonObject("image_url") { put("url", dataUrl(image)) }
                                    },
                                )
                            }
                        }
                    },
                )
            }
        }
        val request = Request.Builder().url("$baseUrl/chat/completions")
            .apply { if (apiKey.isNotBlank()) header("Authorization", "Bearer $apiKey") }
            .post(body.toString().toRequestBody(JSON))
            .build()
        val response = post(request)
        return response["choices"]!!.jsonArray[0].jsonObject["message"]!!.jsonObject["content"]!!.jsonPrimitive.content
    }

    private suspend fun callAnthropic(system: String, prompt: String, images: List<ByteArray?>): String {
        val body = buildJsonObject {
            put("model", model)
            // Thinking shares this budget; current Claude models reject a custom temperature.
            put("max_tokens", 16000)
            putJsonObject("output_config") { put("effort", "low") }
            put("system", system)
            putJsonArray("messages") {
                add(
                    buildJsonObject {
                        put("role", "user")
                        putJsonArray("content") {
                            images.forEachIndexed { i, image ->
                                if (image == null) return@forEachIndexed
                                add(
                                    buildJsonObject {
                                        put("type", "text")
                                        put("text", imageLabel(i))
                                    },
                                )
                                add(
                                    buildJsonObject {
                                        put("type", "image")
                                        putJsonObject("source") {
                                            put("type", "base64")
                                            put("media_type", "image/jpeg")
                                            put("data", base64(image))
                                        }
                                    },
                                )
                            }
                            add(
                                buildJsonObject {
                                    put("type", "text")
                                    put("text", prompt)
                                },
                            )
                        }
                    },
                )
            }
        }
        val request = Request.Builder().url("$baseUrl/messages")
            .header("x-api-key", apiKey)
            .header("anthropic-version", "2023-06-01")
            .post(body.toString().toRequestBody(JSON))
            .build()
        val response = post(request)
        return response["content"]!!.jsonArray
            .first { it.jsonObject["type"]?.jsonPrimitive?.content == "text" }
            .jsonObject["text"]!!.jsonPrimitive.content
    }

    private suspend fun callGemini(system: String, prompt: String, images: List<ByteArray?>): String {
        val body = buildJsonObject {
            putJsonObject("systemInstruction") {
                putJsonArray("parts") { add(buildJsonObject { put("text", system) }) }
            }
            putJsonArray("contents") {
                add(
                    buildJsonObject {
                        put("role", "user")
                        putJsonArray("parts") {
                            add(buildJsonObject { put("text", prompt) })
                            images.forEachIndexed { i, image ->
                                if (image == null) return@forEachIndexed
                                add(buildJsonObject { put("text", imageLabel(i)) })
                                add(
                                    buildJsonObject {
                                        putJsonObject("inline_data") {
                                            put("mime_type", "image/jpeg")
                                            put("data", base64(image))
                                        }
                                    },
                                )
                            }
                        }
                    },
                )
            }
            putJsonObject("generationConfig") {
                put("responseMimeType", "application/json")
                put("temperature", 0.3)
                // Flash models think at "medium" by default, which made a page take many seconds.
                // "low" is the lowest level every current Gemini model accepts; other models reject it.
                if (model.startsWith("gemini-")) {
                    putJsonObject("thinkingConfig") { put("thinkingLevel", "low") }
                }
            }
        }
        val request = Request.Builder().url("$baseUrl/models/$model:generateContent")
            .header("x-goog-api-key", apiKey)
            .post(body.toString().toRequestBody(JSON))
            .build()
        val response = post(request)
        return response["candidates"]!!.jsonArray[0].jsonObject["content"]!!.jsonObject["parts"]!!.jsonArray
            .joinToString("") { it.jsonObject["text"]?.jsonPrimitive?.content.orEmpty() }
    }

    private suspend fun post(request: Request): JsonObject = aiPost(client, request)

    private companion object {
        val JSON = "application/json".toMediaType()
    }
}

/**
 * Sends a request to an AI service. A busy service (429, 500, 503) gets one more try after a pause; a refusal
 * becomes an error carrying the service's own reason, such as "unexpected model name format".
 */
/** Big models can take a minute or more on a busy day (Gemini Helium took 30 to 120 s), longer than pages and sources get. */
internal fun aiClient(client: OkHttpClient): OkHttpClient =
    client.newBuilder().readTimeout(150, TimeUnit.SECONDS).callTimeout(180, TimeUnit.SECONDS).build()

internal suspend fun aiPost(client: OkHttpClient, request: Request): JsonObject {
    repeat(2) { attempt ->
        val (code, text) = client.newCall(request).await().use { it.code to it.body.string() }
        if (code in 200..299) return Json.parseToJsonElement(text).jsonObject
        if (attempt == 0 && code in setOf(429, 500, 503)) {
            delay(2_000)
        } else {
            throw IOException("HTTP $code: ${AiPrompt.errorReason(text)}")
        }
    }
    error("unreachable")
}

/** The models an AI service offers for chat, as (id, name), for the settings' model list. */
object AiModels {
    suspend fun list(client: OkHttpClient, provider: AiProvider, apiKey: String, baseUrl: String): List<Pair<String, String>> {
        val base = baseUrl.ifBlank { provider.baseUrl }.trimEnd('/')
        val request = Request.Builder().get().apply {
            when (provider.protocol) {
                AiProtocol.GEMINI -> url("$base/models?pageSize=1000").header("x-goog-api-key", apiKey)
                AiProtocol.ANTHROPIC -> url("$base/models?limit=1000").header("x-api-key", apiKey).header("anthropic-version", "2023-06-01")
                AiProtocol.OPENAI -> url("$base/models").apply { if (apiKey.isNotBlank()) header("Authorization", "Bearer $apiKey") }
            }
        }.build()
        val root = aiPost(aiClient(client), request)
        return AiPrompt.chatModels(provider, root)
    }
}

/** The prompt and answer format, kept apart from the network code so it can be tested. */
object AiPrompt {

    class Result(val translations: List<String?>, val glossary: Map<String, String>)

    fun system(targetName: String) = """
        You are an expert translator of manga, manhwa and manhua into $targetName, writing like the best fan translators.
        You get the speech bubbles of one page in reading order. Each has text from OCR, which can be wrong,
        and often a picture of the bubble: read the picture to fix OCR mistakes.
        Rules:
        - Keep the exact meaning. Never drop or add a negation. Keep names, numbers and who does what to whom.
        - Use the previous lines of the story to know who speaks, their gender and the tone.
        - Use the glossary for names and terms, exactly as given.
        - Write natural, short dialogue that fits a speech bubble.
        - Return null for text that should stay as drawn: sound effects and onomatopoeia drawn as art
          (like WHISH, BOOM, ゴゴゴ), signatures, watermarks, credits and random OCR noise.
        - If a bubble is already in $targetName, return it as it is.${styleRule(targetName)}
        Answer with only a JSON object:
        {"translations": [one string or null per bubble, same order and same count],
         "glossary": {"name or term as in the source": "its $targetName form"}}
        Put in the glossary only character names, places, titles, skills and other recurring terms found on this page.
    """.trimIndent()

    // Extra guidance for languages where literal translations read badly.
    private fun styleRule(targetName: String) = when (targetName) {
        "Arabic" -> "\n        - Write clear, simple Modern Standard Arabic, the way good Arabic fan translations read; " +
            "use Arabic punctuation (، ؟ !), keep each name in the same Arabic spelling every time, and add no diacritics."
        else -> ""
    }

    fun user(texts: List<String>, glossary: Map<String, String>, recentLines: List<String>): String = buildString {
        if (glossary.isNotEmpty()) {
            appendLine("Glossary:")
            glossary.forEach { (source, target) -> appendLine("$source = $target") }
            appendLine()
        }
        if (recentLines.isNotEmpty()) {
            appendLine("Previous lines of the story (original => translation):")
            recentLines.forEach(::appendLine)
            appendLine()
        }
        appendLine("Bubbles on this page (${texts.size}):")
        texts.forEachIndexed { i, text -> appendLine("${i + 1}. $text") }
    }

    /** Reads the model's JSON answer; tolerates code fences and text around it. */
    fun parse(answer: String, count: Int): Result {
        val json = answer.substring(answer.indexOf('{').coerceAtLeast(0), answer.lastIndexOf('}') + 1)
        val root = Json.parseToJsonElement(json).jsonObject
        val translations = (root["translations"] as JsonArray).map { element ->
            if (element is JsonNull) null else element.jsonPrimitive.contentOrNull?.takeIf { it.isNotBlank() }
        }
        check(translations.size == count) { "AI returned ${translations.size} lines for $count bubbles" }
        val glossary = (root["glossary"] as? JsonObject).orEmpty()
            .mapValues { it.value.jsonPrimitive.contentOrNull.orEmpty() }
            .filter { it.key.isNotBlank() && it.value.isNotBlank() }
        return Result(translations, glossary)
    }

    /** Only the terms that appear on this page, so the prompt stays short as a series' glossary grows. */
    fun relevantGlossary(glossary: Map<String, String>, texts: List<String>): Map<String, String> {
        val page = texts.joinToString("\n").lowercase()
        return glossary.filterKeys { it.lowercase() in page }
    }

    /**
     * The model id to send. A name typed as shown on Google's site ("Helium", "Gemini 3.5 Flash") becomes its id
     * ("gemini-helium", "gemini-3.5-flash"); empty means the service's default.
     */
    fun modelId(provider: AiProvider, typed: String): String {
        val name = typed.trim().removePrefix("models/")
        if (name.isEmpty()) return provider.defaultModel
        if (provider.protocol != AiProtocol.GEMINI) return name
        val id = name.lowercase().replace(Regex("\\s+"), "-")
        return if (id.startsWith("gemini") || id.startsWith("gemma")) id else "gemini-$id"
    }

    /** The reason in an AI service's error answer (Google, OpenAI and Anthropic all use error.message). */
    fun errorReason(body: String): String {
        val message = runCatching {
            val error = Json.parseToJsonElement(body).jsonObject["error"]
            (error as? JsonObject)?.get("message")?.jsonPrimitive?.contentOrNull ?: error?.jsonPrimitive?.contentOrNull
        }.getOrNull()
        return (message ?: body).trim().removePrefix("* ").take(160).ifBlank { "no reason given" }
    }

    // Models a translation can't use: speech, pictures, music, agents.
    private val notForText = Regex("tts|image|banana|lyria|robotics|transcribe|computer-use|antigravity|deep-research|embedding|audio|whisper|dall-e|moderation")

    /** (id, name) of the chat models in a service's model list, best known names first. */
    fun chatModels(provider: AiProvider, root: JsonObject): List<Pair<String, String>> {
        val models = when (provider.protocol) {
            AiProtocol.GEMINI -> root["models"]?.jsonArray.orEmpty().map { it.jsonObject }
                .filter { m -> m["supportedGenerationMethods"]?.jsonArray?.any { it.jsonPrimitive.content == "generateContent" } == true }
                .map { m -> m["name"]!!.jsonPrimitive.content.removePrefix("models/") to (m["displayName"]?.jsonPrimitive?.contentOrNull ?: "") }
            else -> root["data"]?.jsonArray.orEmpty().map { it.jsonObject }
                .map { m -> m["id"]!!.jsonPrimitive.content to (m["display_name"]?.jsonPrimitive?.contentOrNull ?: m["name"]?.jsonPrimitive?.contentOrNull ?: "") }
        }
        return models.filterNot { notForText.containsMatchIn(it.first) }.map { (id, name) -> id to name.ifBlank { id } }
    }

    /** "Name = translation" per line or separated by ";", as typed in settings. */
    fun parseUserGlossary(text: String): Map<String, String> = text.split('\n', ';')
        .mapNotNull { line ->
            val parts = line.split('=', limit = 2).map(String::trim)
            if (parts.size == 2 && parts[0].isNotEmpty() && parts[1].isNotEmpty()) parts[0] to parts[1] else null
        }
        .toMap()
}
