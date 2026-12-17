package io.github.zolexx.rawi

import io.github.zolexx.rawi.data.Backup
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import org.junit.jupiter.api.Test
import java.nio.file.Files

class BackupPathTest {
    private val dir = Files.createTempDirectory("files").toFile()

    @Test
    fun `backup files only land in their own folders`() {
        Backup.safeFile(dir, "corrections/12.json") shouldNotBe null
        Backup.safeFile(dir, "translate_memory/5.json") shouldNotBe null
        Backup.safeFile(dir, "../outside.json") shouldBe null
        Backup.safeFile(dir, "corrections/../library.json") shouldBe null
        Backup.safeFile(dir, "exts/evil.ext") shouldBe null
        Backup.safeFile(dir, "corrections") shouldBe null
    }
}
