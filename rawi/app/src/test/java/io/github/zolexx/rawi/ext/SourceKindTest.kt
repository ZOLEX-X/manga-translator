package io.github.zolexx.rawi.ext

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

class SourceKindTest {
    @Test
    fun `18+ marked sources split into mixed and 18+ by name`() {
        SourceKind.contentKind(false, "Flame Comics") shouldBe SourceKind.REGULAR
        SourceKind.contentKind(true, "Comix") shouldBe SourceKind.MIXED
        SourceKind.contentKind(true, "HD Porn Comics") shouldBe SourceKind.ADULT
        SourceKind.contentKind(true, "AsmHentai") shouldBe SourceKind.ADULT
        SourceKind.contentKind(true, "Hentai18") shouldBe SourceKind.ADULT
        SourceKind.MIXED.shows(true, "Comix") shouldBe true
        SourceKind.MIXED.shows(true, "Doujins") shouldBe false
        SourceKind.ALL.shows(true, "Doujins") shouldBe true
        SourceKind.REGULAR.shows(true, "Comix") shouldBe false
    }
}
