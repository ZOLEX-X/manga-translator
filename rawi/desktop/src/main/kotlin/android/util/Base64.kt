// Stand-in for the Android class of the same name, for extension code running on a desktop.
package android.util

object Base64 {
    const val DEFAULT = 0
    const val NO_PADDING = 1
    const val NO_WRAP = 2
    const val CRLF = 4
    const val URL_SAFE = 8
    const val NO_CLOSE = 16

    @JvmStatic
    fun decode(str: String, flags: Int): ByteArray {
        // Lenient like Android: line breaks, spaces, missing padding and either alphabet are accepted.
        val clean = str.filterNot { it.isWhitespace() }.replace('-', '+').replace('_', '/').trimEnd('=')
        return java.util.Base64.getDecoder().decode(clean)
    }

    @JvmStatic
    fun decode(input: ByteArray, flags: Int): ByteArray = decode(String(input, Charsets.ISO_8859_1), flags)

    @JvmStatic
    fun decode(input: ByteArray, offset: Int, len: Int, flags: Int): ByteArray =
        decode(String(input, offset, len, Charsets.ISO_8859_1), flags)

    @JvmStatic
    fun encodeToString(input: ByteArray, flags: Int): String {
        var encoder = if (flags and URL_SAFE != 0) java.util.Base64.getUrlEncoder() else java.util.Base64.getEncoder()
        if (flags and NO_PADDING != 0) encoder = encoder.withoutPadding()
        val text = encoder.encodeToString(input)
        if (flags and NO_WRAP != 0) return text
        val eol = if (flags and CRLF != 0) "\r\n" else "\n"
        return text.chunked(76).joinToString(eol, postfix = eol)
    }

    @JvmStatic
    fun encodeToString(input: ByteArray, offset: Int, len: Int, flags: Int): String =
        encodeToString(input.copyOfRange(offset, offset + len), flags)

    @JvmStatic
    fun encode(input: ByteArray, flags: Int): ByteArray = encodeToString(input, flags).toByteArray(Charsets.ISO_8859_1)
}
