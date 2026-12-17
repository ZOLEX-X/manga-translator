package io.github.zolexx.rawi.translate

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

class CorrectionsTest {
    @Test
    fun `a fixed line is found again despite case, spacing and punctuation`() {
        val fixes = mapOf(Corrections.normalize("Whoa.. Yui!") to "يوي!")
        Corrections.apply(fixes, listOf("WHOA... YUI!!", "Other line"), listOf("واو", "سطر")) shouldBe listOf("يوي!", "سطر")
    }

    @Test
    fun `normalize keeps letters of any script`() {
        Corrections.normalize("  こんにちは、 世界！ ") shouldBe "こんにちは 世界"
        Corrections.normalize("It's me") shouldBe "it s me"
    }
}
