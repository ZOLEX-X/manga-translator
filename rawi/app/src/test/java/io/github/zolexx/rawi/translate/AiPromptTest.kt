package io.github.zolexx.rawi.translate

import io.kotest.matchers.shouldBe
import kotlinx.serialization.json.jsonObject
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.io.TempDir
import java.io.File

class AiPromptTest {

    @TempDir
    lateinit var dir: File

    @Test
    fun `parses translations, nulls for sound effects, and glossary`() {
        val answer = """
            ```json
            {"translations": ["أمسكوا به!", null], "glossary": {"Jiwoo": "جيوو", "": "x"}}
            ```
        """.trimIndent()
        val result = AiPrompt.parse(answer, 2)
        result.translations shouldBe listOf("أمسكوا به!", null)
        result.glossary shouldBe mapOf("Jiwoo" to "جيوو")
    }

    @Test
    fun `wrong number of lines is an error, not a shifted page`() {
        assertThrows<IllegalStateException> { AiPrompt.parse("""{"translations": ["a"]}""", 2) }
    }

    @Test
    fun `glossary keeps only terms on the page`() {
        val glossary = mapOf("Jiwoo" to "جيوو", "Kartein" to "كارتين")
        AiPrompt.relevantGlossary(glossary, listOf("WHERE IS JIWOO?")) shouldBe mapOf("Jiwoo" to "جيوو")
    }

    @Test
    fun `user glossary accepts lines and semicolons`() {
        AiPrompt.parseUserGlossary("Yunseop = يونسوب; Kayden=كايدن\nbad line\n = x") shouldBe
            mapOf("Yunseop" to "يونسوب", "Kayden" to "كايدن")
    }

    @Test
    fun `series memory keeps first spelling and recent lines, and survives a restart`() {
        val file = File(dir, "1.json")
        val memory = SeriesMemory.forFile(file)
        memory.learn(mapOf("Jiwoo" to "جيوو"), listOf("Get him!" to "أمسكوا به!", "WHISH" to null))
        memory.learn(mapOf("Jiwoo" to "جي وو", "Kayden" to "كايدن"), emptyList())

        val reloaded = SeriesMemory.forSeries(dir, 1)
        reloaded.glossary shouldBe mapOf("Jiwoo" to "جيوو", "Kayden" to "كايدن")
        reloaded.recentLines shouldBe listOf("Get him! => أمسكوا به!")
    }

    @Test
    fun `auto source follows the extension language`() {
        TranslateSource.AUTO.resolve("ko") shouldBe TranslateSource.KOREAN
        TranslateSource.AUTO.resolve("pt-BR") shouldBe TranslateSource.PORTUGUESE
        TranslateSource.AUTO.resolve("es-419") shouldBe TranslateSource.SPANISH
        TranslateSource.AUTO.resolve("all") shouldBe TranslateSource.ENGLISH
        TranslateSource.JAPANESE.resolve("en") shouldBe TranslateSource.JAPANESE
    }

    @Test
    fun `model names typed as Google shows them become model ids`() {
        AiPrompt.modelId(AiProvider.GEMINI, "Helium") shouldBe "gemini-helium"
        AiPrompt.modelId(AiProvider.GEMINI, " Gemini 3.5 Flash ") shouldBe "gemini-3.5-flash"
        AiPrompt.modelId(AiProvider.GEMINI, "models/gemini-flash-latest") shouldBe "gemini-flash-latest"
        AiPrompt.modelId(AiProvider.GEMINI, "gemma-4-31b-it") shouldBe "gemma-4-31b-it"
        AiPrompt.modelId(AiProvider.GEMINI, "") shouldBe AiProvider.GEMINI.defaultModel
        // Other services' ids can be mixed case, so they are only trimmed.
        AiPrompt.modelId(AiProvider.OPENROUTER, " Qwen/Qwen3 ") shouldBe "Qwen/Qwen3"
    }

    @Test
    fun `a refusal shows the service's reason`() {
        AiPrompt.errorReason("""{"error":{"code":400,"message":"* GenerateContentRequest.model: unexpected model name format","status":"INVALID_ARGUMENT"}}""") shouldBe
            "GenerateContentRequest.model: unexpected model name format"
        AiPrompt.errorReason("<html>Bad gateway</html>") shouldBe "<html>Bad gateway</html>"
        AiPrompt.errorReason("") shouldBe "no reason given"
    }

    @Test
    fun `model list keeps chat models only`() {
        val gemini = kotlinx.serialization.json.Json.parseToJsonElement(
            """{"models":[
                {"name":"models/gemini-helium","displayName":"Gemini Helium","supportedGenerationMethods":["generateContent"]},
                {"name":"models/gemini-3.8-flash-tts","displayName":"TTS","supportedGenerationMethods":["generateContent"]},
                {"name":"models/text-embedding-004","displayName":"Embedding","supportedGenerationMethods":["embedContent"]}]}""",
        ).jsonObject
        AiPrompt.chatModels(AiProvider.GEMINI, gemini) shouldBe listOf("gemini-helium" to "Gemini Helium")
        val openAi = kotlinx.serialization.json.Json.parseToJsonElement("""{"data":[{"id":"gpt-6-luna"},{"id":"dall-e-4"}]}""").jsonObject
        AiPrompt.chatModels(AiProvider.OPENAI, openAi) shouldBe listOf("gpt-6-luna" to "gpt-6-luna")
    }
}
