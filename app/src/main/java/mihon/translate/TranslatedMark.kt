package mihon.translate

import okio.Buffer
import okio.ByteString
import okio.ByteString.Companion.encodeUtf8

/**
 * Tags pages this app has drawn with a JPEG comment, so a page saved translated (a download, or the
 * cache) is never translated a second time. Every decoder skips comment segments.
 */
object TranslatedMark {

    private val TEXT = "Tarjim".encodeUtf8()

    // A comment segment: FF FE, then its length, which counts the two length bytes.
    private val SEGMENT = Buffer()
        .writeByte(0xFF).writeByte(0xFE).writeShort(TEXT.size + 2).write(TEXT)
        .readByteString()

    private const val HEAD_SIZE = 64

    fun isTranslated(page: Buffer): Boolean {
        val head = page.peek().readByteString(minOf(page.size, HEAD_SIZE.toLong()))
        val offset = insertOffset(head) ?: return false
        return head.rangeEquals(offset, SEGMENT, 0, SEGMENT.size)
    }

    /** [jpeg] with the comment added; anything that isn't a JPEG is returned unchanged. */
    fun mark(jpeg: Buffer): Buffer {
        val head = jpeg.peek().readByteString(minOf(jpeg.size, HEAD_SIZE.toLong()))
        val offset = insertOffset(head) ?: return jpeg
        return Buffer().also {
            jpeg.read(it, offset.toLong())
            it.write(SEGMENT)
            it.writeAll(jpeg)
        }
    }

    /** After the JFIF header when there is one, since some readers want it right after the start marker. */
    private fun insertOffset(head: ByteString): Int? {
        if (head.size < 4 || head[0] != 0xFF.toByte() || head[1] != 0xD8.toByte()) return null
        if (head[2] != 0xFF.toByte() || head[3] != 0xE0.toByte()) return 2
        if (head.size < 6) return null
        val app0Length = (head[4].toInt() and 0xFF shl 8) or (head[5].toInt() and 0xFF)
        return 4 + app0Length
    }
}
