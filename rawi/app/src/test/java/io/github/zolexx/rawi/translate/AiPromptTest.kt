package io.github.zolexx.rawi.translate

import io.kotest.matchers.shouldBe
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
}
