package io.github.zolexx.rawi.translate

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

class TextCleanupTest {

    @Test
    fun `all caps becomes sentence case`() {
        TextCleanup.sentenceCase("WOW... APPARENTLY, YUNSEOP TOLD YOU ABSOLUTELY NOTHING.") shouldBe
            "Wow... Apparently, yunseop told you absolutely nothing."
        TextCleanup.sentenceCase("I DON'T KNOW! I'M SCARED.") shouldBe "I don't know! I'm scared."
    }

    @Test
    fun `mixed case and non-latin text stay the same`() {
        TextCleanup.sentenceCase("Hello there, NASA.") shouldBe "Hello there, NASA."
        TextCleanup.sentenceCase("こんにちは") shouldBe "こんにちは"
    }
}
