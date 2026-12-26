package io.github.zolexx.rawi.translate

import io.github.zolexx.rawi.Rawi
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import java.io.File
import java.nio.file.Files

/**
 * Translates the test pages with a real Gemini key, given only through the environment so it never lands in a file:
 * RAWI_AI_KEY=<key> RAWI_TEST_PAGES=<dir of en/ja/ko pages> ./gradlew :desktop:test --tests '*AiTranslateTest*'
 */
class AiTranslateTest {
    @Test
    fun `Gemini translates the test pages`() {
        val key = System.getenv("RAWI_AI_KEY")
        val dir = System.getenv("RAWI_TEST_PAGES")?.let(::File)
        assumeTrue(key != null && dir != null)
        System.setProperty("rawi.data", Files.createTempDirectory("rawi-ai").toString())
        Rawi.init()
        val models = runBlocking { AiModels.list(Rawi.network.client, AiProvider.GEMINI, key!!, "") }
        println("MODELS ${models.size} helium=${models.filter { "helium" in it.first }}")
        for (model in listOf("Helium")) {
            for (page in dir!!.listFiles { f -> f.name.endsWith(".png") }!!.sorted()) {
                val source = TranslateSource.entries.first { it.code == page.name.substringBefore('-').substringBefore('.') }
                val config = TranslateConfig(TranslateEngine.AI, source, TranslateTarget.ARABIC, AiProvider.GEMINI, key, model, "", "", null)
                val started = System.currentTimeMillis()
                val result = runBlocking { PageTranslator.translate(page.readBytes(), config) }
                println("== $model ${page.name} ${System.currentTimeMillis() - started} ms note=${result.note}")
                result.lines.forEach { println("   ${it.original} -> ${it.translation}") }
                result.image?.let { File(dir, page.nameWithoutExtension + "-ai.jpg").writeBytes(it) }
            }
        }
    }
}
