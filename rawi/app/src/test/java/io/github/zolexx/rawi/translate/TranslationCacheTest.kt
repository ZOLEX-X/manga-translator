package io.github.zolexx.rawi.translate

import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import okio.Buffer
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class TranslationCacheTest {

    @TempDir
    lateinit var dir: File

    @Test
    fun `stores pages and remembers pages without text`() {
        val cache = TranslationCache(dir)
        val page = Buffer().writeUtf8("original image")
        val key = cache.key(page, "ar")

        cache.get(key) shouldBe null
        cache.put(key, Buffer().writeUtf8("translated image"))
        cache.get(key)!!.readUtf8() shouldBe "translated image"

        val blankKey = cache.key(Buffer().writeUtf8("art only"), "ar")
        cache.put(blankKey, null)
        cache.get(blankKey)!!.size shouldBe 0L
    }

    @Test
    fun `different settings give different keys`() {
        val cache = TranslationCache(dir)
        val page = Buffer().writeUtf8("original image")
        cache.key(page, "ar") shouldNotBe cache.key(page, "en")
        cache.key(page, "ar") shouldBe cache.key(page, "ar")
    }

    @Test
    fun `drops the oldest pages past the size limit`() {
        val cache = TranslationCache(dir, maxBytes = 25)
        cache.put("old", Buffer().writeUtf8("0123456789"))
        File(dir, "old").setLastModified(1_000)
        cache.put("mid", Buffer().writeUtf8("0123456789"))
        File(dir, "mid").setLastModified(2_000)
        cache.put("new", Buffer().writeUtf8("0123456789"))

        cache.get("old") shouldBe null
        cache.get("mid") shouldNotBe null
        cache.get("new") shouldNotBe null
    }
}
