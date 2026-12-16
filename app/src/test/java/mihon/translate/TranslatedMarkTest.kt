package mihon.translate

import io.kotest.matchers.shouldBe
import okio.Buffer
import okio.ByteString.Companion.decodeHex
import org.junit.jupiter.api.Test

class TranslatedMarkTest {

    // Start marker, a JFIF header of 16 bytes, then the start of a quantization table.
    private val jfif = "ffd8ffe000104a46494600010100000100010000ffdb0043".decodeHex()

    @Test
    fun marksJpegAfterItsHeaderAndKeepsItsBytes() {
        val page = Buffer().write(jfif)
        TranslatedMark.isTranslated(page) shouldBe false

        val marked = TranslatedMark.mark(page)
        TranslatedMark.isTranslated(marked) shouldBe true
        val bytes = marked.readByteString()
        bytes.substring(0, 20) shouldBe jfif.substring(0, 20)
        bytes.substring(20, 24) shouldBe "fffe0008".decodeHex()
        bytes.substring(30) shouldBe jfif.substring(20)
    }

    @Test
    fun leavesOtherImagesAlone() {
        val png = "89504e470d0a1a0a0000000d49484452".decodeHex()
        val marked = TranslatedMark.mark(Buffer().write(png))
        TranslatedMark.isTranslated(marked) shouldBe false
        marked.readByteString() shouldBe png
    }
}
