package io.github.zolexx.rawi

import android.app.Application
import eu.kanade.tachiyomi.network.AndroidCookieJar
import eu.kanade.tachiyomi.network.interceptor.CloudflareInterceptor
import io.github.zolexx.rawi.desktop.Browser
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import java.net.Proxy
import java.nio.file.Files

/**
 * Passes a Cloudflare-style check in a real browser. Runs when RAWI_BROWSER (a Chromium) and
 * RAWI_TEST_CF_URL (a page that answers 403 + cf-mitigated until a cf_clearance cookie for the
 * browser's user agent comes back) are set, with a display for the browser window.
 */
class CloudflareTest {
    @Test
    fun passesCheckInBrowser() {
        val url = System.getenv("RAWI_TEST_CF_URL")
        assumeTrue(url != null && System.getenv("RAWI_BROWSER") != null)
        val dir = Files.createTempDirectory("rawi-cf").toFile()
        System.setProperty("rawi.data", dir.path)
        val jar = AndroidCookieJar()
        val client = OkHttpClient.Builder()
            .proxy(Proxy.NO_PROXY)
            .cookieJar(jar)
            .addInterceptor(CloudflareInterceptor(Application(dir), jar) { "Rawi" })
            .build()
        val request = Request.Builder().url(url!!).header("User-Agent", "SomeExtension/1.0").build()
        client.newCall(request).execute().use { response ->
            assertEquals(200, response.code)
            assertEquals("<html>passed</html>", response.body.string())
        }
        // Later requests reuse the clearance with no browser.
        val start = System.currentTimeMillis()
        client.newCall(request).execute().use { assertEquals(200, it.code) }
        assert(System.currentTimeMillis() - start < 2_000)
    }

    /** A visit that waits for the user ends when the browser window is closed (here by xdotool). */
    @Test
    fun visitEndsWhenWindowCloses() {
        val url = System.getenv("RAWI_TEST_CF_URL")
        assumeTrue(url != null && System.getenv("RAWI_BROWSER") != null && System.getenv("RAWI_TEST_XDOTOOL") != null)
        System.setProperty("rawi.data", Files.createTempDirectory("rawi-web").toFile().path)
        val closer = Thread {
            Thread.sleep(6_000)
            ProcessBuilder("xdotool", "search", "--onlyvisible", "--class", "chrom", "key", "--window", "%@", "ctrl+shift+w").start().waitFor()
        }.apply { start() }
        val start = System.currentTimeMillis()
        val visit = Browser.visit(url!!.toHttpUrl().resolve("/cf/solve")!!, timeoutMs = 120_000) { false }
        closer.join()
        assert(System.currentTimeMillis() - start < 30_000) { "The visit didn't end when the window closed" }
        assertEquals(listOf("cf_clearance"), visit.cookies.map { it.name })
    }
}
