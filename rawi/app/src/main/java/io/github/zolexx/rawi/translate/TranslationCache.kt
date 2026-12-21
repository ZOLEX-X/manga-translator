package io.github.zolexx.rawi.translate

import io.github.zolexx.rawi.data.replaceFile
import okio.Buffer
import okio.ByteString.Companion.encodeUtf8
import java.io.File

/**
 * Translated pages on disk, keyed by the original image bytes and the translation settings,
 * so rereading or scrolling back shows them at once. An empty file means the page had no text.
 */
class TranslationCache(private val dir: File, private val maxBytes: Long = 300L * 1024 * 1024) {

    fun key(original: Buffer, settings: String): String =
        original.snapshot().md5().hex() + "_" + settings.encodeUtf8().md5().hex()

    /** Null when not cached; an empty buffer when the page has no text. */
    fun get(key: String): Buffer? {
        val file = File(dir, key)
        if (!file.exists()) return null
        file.setLastModified(System.currentTimeMillis())
        return Buffer().also { buffer -> file.inputStream().use { buffer.readFrom(it) } }
    }

    fun put(key: String, translated: Buffer?) {
        dir.mkdirs()
        val tmp = File(dir, "$key.tmp")
        tmp.outputStream().use { out -> translated?.peek()?.inputStream()?.copyTo(out) }
        replaceFile(tmp, File(dir, key))
        trim()
    }

    fun remove(key: String) {
        File(dir, key).delete()
    }

    private fun trim() {
        val files = dir.listFiles()?.filter { !it.name.endsWith(".tmp") } ?: return
        var total = files.sumOf { it.length() }
        if (total <= maxBytes) return
        for (file in files.sortedBy { it.lastModified() }) {
            total -= file.length()
            file.delete()
            if (total <= maxBytes) break
        }
    }
}
