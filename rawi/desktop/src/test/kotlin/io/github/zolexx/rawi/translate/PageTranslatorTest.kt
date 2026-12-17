package io.github.zolexx.rawi.translate

import io.github.zolexx.rawi.Rawi
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import java.io.File
import java.nio.file.Files

/**
 * Translates real pages end to end (text finding, Tesseract, Google Translate, drawing) and saves the
 * results next to them as *-out.jpg. Needs pages named like "ja-1.png" (language first) in the folder
 * named by RAWI_TEST_PAGES and Tesseract with its language data; skipped otherwise.
 */
class PageTranslatorTest {
    @Test
    fun `pages translate`() {
        val dir = System.getenv("RAWI_TEST_PAGES")?.let(::File)
        assumeTrue(dir != null && dir.isDirectory && Ocr.dataDir != null)
        System.setProperty("rawi.data", Files.createTempDirectory("rawi-test").toString())
        Rawi.init()
        // RAWI_TEST_FAKE draws a fixed Arabic sentence instead of calling Google, for runs without the network.
        if (System.getenv("RAWI_TEST_FAKE") != null) {
            PageTranslator.testTranslator = object : PageTextTranslator {
                override suspend fun translate(bubbles: List<BubbleInput>, from: String, to: String) =
                    bubbles.map { "إلى أين تظن أنك ذاهب؟ (${it.text.length})" }
            }
        }
        val target = TranslateTarget.entries.firstOrNull { it.code == System.getenv("RAWI_TEST_TARGET") } ?: TranslateTarget.ARABIC
        val pages = dir!!.listFiles { f -> f.extension in setOf("png", "jpg", "jpeg", "webp") && !f.name.contains("-out") }!!.sorted()
        for (page in pages) {
            val source = TranslateSource.entries.first { it.code == page.name.substringBefore('-').substringBefore('.') }
            val config = TranslateConfig(
                TranslateEngine.GOOGLE, source, target, AiProvider.GEMINI, "", "", "", "", null,
            )
            val started = System.currentTimeMillis()
            val result = runBlocking { PageTranslator.translate(page.readBytes(), config) }
            println("== ${page.name} (${System.currentTimeMillis() - started} ms) ${result.note.orEmpty()}")
            result.lines.forEach { println("  ${it.original}  ->  ${it.translation}") }
            result.image?.let { File(dir, page.nameWithoutExtension + "-out.jpg").writeBytes(it) }
        }
    }
}
