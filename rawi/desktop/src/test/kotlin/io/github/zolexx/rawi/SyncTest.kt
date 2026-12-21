package io.github.zolexx.rawi

import io.github.zolexx.rawi.data.MangaRef
import io.github.zolexx.rawi.data.Sync
import io.github.zolexx.rawi.data.SyncWhat
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import java.io.File
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.file.Files
import java.util.concurrent.TimeUnit
import kotlin.system.exitProcess

/**
 * Two Rawi processes on this machine sync over localhost: pairing with a code, syncing again with
 * the saved pairing, a wrong code, "Library only", and a device that forgot the other.
 */
class SyncTest {
    private val a = Files.createTempDirectory("rawi-sync-a").toFile()
    private val b = Files.createTempDirectory("rawi-sync-b").toFile()

    @Test
    fun `devices pair once and sync again`() {
        assumeTrue(runCatching { ServerSocket(Sync.PORT).close() }.isSuccess, "port ${Sync.PORT} is in use")
        val host = start(a, "PC-A", "host")
        try {
            waitForPort()
            run(b, "PHONE-B", "pair", "123456") shouldContain "Synced with PC-A. 2 series"
            File(b, "files/library.json").readText() shouldContain "From A"
            File(a, "files/library.json").readText() shouldContain "From B"
            File(b, "files/corrections/1.json").readText() shouldBe "fix one"
            File(a, "shared_prefs/rawi.json").readText() shouldContain "PHONE-B"
            File(b, "shared_prefs/rawi.json").readText() shouldContain "PC-A"

            // The code is gone once used, but the pairing works without it.
            File(a, "files/corrections/2.json").writeText("fix two")
            run(b, "PHONE-B", "again-library") shouldContain "Synced with PC-A"
            File(b, "files/corrections/2.json").exists() shouldBe false
            run(b, "PHONE-B", "again") shouldContain "Synced with PC-A"
            File(b, "files/corrections/2.json").readText() shouldBe "fix two"
            run(b, "PHONE-B", "auto") shouldContain "Synced with PC-A"

            run(b, "PHONE-C", "pair", "000000") shouldContain "Wrong code"
        } finally {
            host.destroy()
            host.waitFor(10, TimeUnit.SECONDS)
        }

        val forgetful = start(a, "PC-A", "forget")
        try {
            waitForPort()
            run(b, "PHONE-B", "again") shouldContain "doesn't know this device any more"
        } finally {
            forgetful.destroy()
            forgetful.waitFor(10, TimeUnit.SECONDS)
        }
    }

    private fun start(dir: File, name: String, vararg args: String): Process =
        ProcessBuilder(
            File(System.getProperty("java.home"), "bin/java").path, "-Drawi.data=$dir",
            "-cp", System.getProperty("java.class.path"), SyncTestMain::class.java.name, *args,
        ).redirectErrorStream(true).apply { environment()["COMPUTERNAME"] = name }.start()

    private fun run(dir: File, name: String, vararg args: String): String {
        val process = start(dir, name, *args)
        val out = process.inputStream.bufferedReader().readText()
        process.waitFor(60, TimeUnit.SECONDS)
        println("== ${args.toList()}: ${out.lines().lastOrNull { it.startsWith("RESULT") }}")
        return out.lines().lastOrNull { it.startsWith("RESULT") } ?: out
    }

    private fun waitForPort() {
        repeat(100) {
            if (runCatching { Socket().use { it.connect(InetSocketAddress("127.0.0.1", Sync.PORT), 200) } }.isSuccess) return
            Thread.sleep(200)
        }
        error("The host never started")
    }
}

/** One side of [SyncTest], in its own process because Rawi is one per process. */
object SyncTestMain {
    @JvmStatic
    fun main(args: Array<String>) {
        Sync.syncOnStart = args[0] == "auto"
        Rawi.init()
        val result = runCatching {
            when (args[0]) {
                "host" -> {
                    Rawi.library.toggle(MangaRef(1, "/a", "From A"))
                    File(Rawi.app.filesDir, "corrections").mkdirs()
                    File(Rawi.app.filesDir, "corrections/1.json").writeText("fix one")
                    check(Sync.listen() == null)
                    Sync.showCode("123456")
                    Thread.sleep(120_000)
                }
                "forget" -> {
                    Sync.peers.forEach(Sync::forget)
                    check(Sync.listen() == null)
                    Thread.sleep(120_000)
                }
                "pair" -> {
                    Rawi.library.toggle(MangaRef(1, "/b", "From B"))
                    Sync.describe(runBlocking { Sync.pair(args[1], "127.0.0.1") })
                }
                "again", "again-library" -> {
                    Rawi.settings.syncWhat.set(if (args[0] == "again") SyncWhat.EVERYTHING else SyncWhat.LIBRARY)
                    Sync.describe(runBlocking { Sync.syncWith(Sync.peers.single()) })
                }
                // Paired devices sync by themselves when Rawi opens.
                "auto" -> {
                    repeat(300) { Sync.last.value?.let { return@runCatching it }; Thread.sleep(100) }
                    error("no sync on start")
                }
                else -> error("unknown role")
            }
        }
        println("RESULT " + result.fold({ it.toString() }) { it.message })
        exitProcess(0)
    }
}
