package io.github.zolexx.rawi.translate

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

class GlossaryGuardTest {
    private val glossary = mapOf("Jin-Woo" to "جين وو", "Sung Jin-Woo" to "سونغ جين وو", "진우" to "جين وو", "Hunter" to "صياد")

    @Test
    fun protectsWholeTermsLongestFirst() {
        val (text, targets) = GlossaryGuard.protect("SUNG JIN-WOO, you are a hunter? Jin-Wooks no.", glossary)
        text shouldBe "ZQ1X, you are a ZQ2X? Jin-Wooks no."
        targets shouldBe listOf("سونغ جين وو", "صياد")
    }

    @Test
    fun matchesInsideKoreanWords() {
        val (text, targets) = GlossaryGuard.protect("진우가 왔다", glossary)
        text shouldBe "ZQ1X가 왔다"
        targets shouldBe listOf("جين وو")
    }

    @Test
    fun restoresOrGivesUp() {
        GlossaryGuard.restore("هل أنت ZQ 1 X؟", listOf("سونغ جين وو")) shouldBe "هل أنت سونغ جين وو؟"
        GlossaryGuard.restore("هل أنت؟", listOf("سونغ جين وو")) shouldBe null
    }

    @Test
    fun arabicPromptHasStyleRule() {
        ("Modern Standard Arabic" in AiPrompt.system("Arabic")) shouldBe true
        ("Modern Standard Arabic" in AiPrompt.system("English")) shouldBe false
    }
}
