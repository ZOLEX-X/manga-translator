package io.github.zolexx.rawi.translate

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Test

class TranslateConfigTest {
    private val config = TranslateConfig(
        TranslateEngine.AI, TranslateSource.JAPANESE, TranslateTarget.ARABIC, AiProvider.GEMINI, "", "", "", "", null,
    )

    @Test
    fun soundEffectsOffKeepsOlderCachedPages() {
        // The key before the sound effect option existed.
        assertEquals(
            listOf(PageTranslator.VERSION, config.engine, config.source, config.target, config.font, "GEMINI::0", "").joinToString("|"),
            config.cacheKey,
        )
    }

    @Test
    fun soundEffectsOnTranslatesAgain() {
        assertNotEquals(config.cacheKey, config.copy(sfx = true).cacheKey)
    }
}
