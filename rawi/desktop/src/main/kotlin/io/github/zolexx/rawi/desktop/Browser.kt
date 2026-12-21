package io.github.zolexx.rawi.desktop

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Cookie
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.io.File
import java.net.Proxy
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/**
 * Edge (part of Windows 10 and 11) or Chrome, opened in a profile of Rawi's own, for what needs a
 * real browser: Cloudflare checks and signing in to a site. Rawi reads the site's cookies and the
 * browser's user agent over the browser's debugging port, so later requests pass as that browser.
 */
object Browser {
    private val profile get() = File(dataDir, "browser")
    private val agentsFile get() = File(dataDir, "browser_agents.json")
    private val json = Json { ignoreUnknownKeys = true }

    /** Cookie domain to the user agent its Cloudflare clearance was given to. */
    private val agents: MutableMap<String, String> by lazy {
        ConcurrentHashMap(
            runCatching { json.decodeFromString<Map<String, String>>(agentsFile.readText()) }.getOrDefault(emptyMap()),
        )
    }

    class Visit(val cookies: List<Cookie>, val userAgent: String)

    /** The browser to open; RAWI_BROWSER picks another. */
    fun find(): File? {
        System.getenv("RAWI_BROWSER")?.let { return File(it).takeIf(File::isFile) }
        fun env(name: String): String? = System.getenv(name)
        return listOfNotNull(
            env("ProgramFiles(x86)")?.let { "$it\\Microsoft\\Edge\\Application\\msedge.exe" },
            env("ProgramFiles")?.let { "$it\\Microsoft\\Edge\\Application\\msedge.exe" },
            env("ProgramFiles")?.let { "$it\\Google\\Chrome\\Application\\chrome.exe" },
            env("ProgramFiles(x86)")?.let { "$it\\Google\\Chrome\\Application\\chrome.exe" },
            env("LOCALAPPDATA")?.let { "$it\\Google\\Chrome\\Application\\chrome.exe" },
            "/usr/bin/microsoft-edge",
            "/usr/bin/google-chrome",
            "/usr/bin/chromium",
            "/Applications/Google Chrome.app/Contents/MacOS/Google Chrome",
        ).map(::File).firstOrNull { it.isFile }
    }

    /** The user agent a Cloudflare check for [host] was passed with, if any. */
    fun agentFor(host: String): String? = agents.entries.firstOrNull { (domain, _) -> host == domain || host.endsWith(".$domain") }?.value

    @Synchronized
    fun rememberAgent(domain: String, userAgent: String) {
        agents[domain] = userAgent
        agentsFile.parentFile?.mkdirs()
        agentsFile.writeText(json.encodeToString(agents.toMap()))
    }

    /**
     * Opens [url] and waits until [done] is happy with the site's cookies, the window is closed, or
     * [timeoutMs] passes; then closes the browser. One visit at a time, since they share a profile.
     */
    @Synchronized
    fun visit(url: HttpUrl, timeoutMs: Long = 5 * 60_000, done: (List<Cookie>) -> Boolean): Visit {
        val exe = find() ?: error("No browser found. Install Microsoft Edge or Google Chrome.")
        val portFile = File(profile, "DevToolsActivePort").apply { delete() }
        profile.mkdirs()
        val extra = System.getenv("RAWI_BROWSER_ARGS")?.split(' ')?.filter(String::isNotBlank).orEmpty()
        val process = ProcessBuilder(
            listOf(
                exe.path,
                "--user-data-dir=${profile.absolutePath}",
                "--remote-debugging-port=0",
                "--no-first-run",
                "--no-default-browser-check",
                "--new-window",
            ) + extra + url.toString(),
        ).redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start()
        val client = OkHttpClient.Builder().proxy(Proxy.NO_PROXY).readTimeout(0, TimeUnit.MILLISECONDS).build()
        try {
            val start = System.currentTimeMillis()
            while (!portFile.isFile || portFile.readLines().size < 2) {
                check(process.isAlive || portFile.isFile) { "The browser closed right away" }
                check(System.currentTimeMillis() - start < 30_000) { "The browser didn't start" }
                Thread.sleep(100)
            }
            val (port, path) = portFile.readLines()
            val session = Cdp(client, "ws://127.0.0.1:$port$path")
            try {
                val agent = session.call("Browser.getVersion")?.get("userAgent")?.jsonPrimitive?.content.orEmpty()
                var cookies = emptyList<Cookie>()
                while (System.currentTimeMillis() - start < timeoutMs) {
                    val result = session.call("Storage.getCookies") ?: break // closed by the user
                    cookies = result["cookies"]?.jsonArray.orEmpty().mapNotNull { toCookie(it.jsonObject) }.filter { it.domainMatches(url.host) }
                    if (done(cookies)) break
                    // Edge can keep running after its last window closes.
                    val pages = session.call("Target.getTargets")?.get("targetInfos")?.jsonArray.orEmpty()
                    if (pages.none { it.jsonObject["type"]?.jsonPrimitive?.content == "page" }) break
                    Thread.sleep(1_000)
                }
                runCatching { session.send("Browser.close") }
                return Visit(cookies, agent)
            } finally {
                session.close()
            }
        } finally {
            if (!process.waitFor(5, TimeUnit.SECONDS)) process.destroy()
            client.dispatcher.executorService.shutdown()
            client.connectionPool.evictAll()
        }
    }

    private fun Cookie.domainMatches(host: String) = host == domain || (!hostOnly && host.endsWith(".$domain"))

    /** A cookie as the browser's DevTools protocol lists it. */
    internal fun toCookie(o: JsonObject): Cookie? = runCatching {
        val domain = o["domain"]!!.jsonPrimitive.content
        Cookie.Builder()
            .name(o["name"]!!.jsonPrimitive.content)
            .value(o["value"]!!.jsonPrimitive.content)
            .path(o["path"]?.jsonPrimitive?.content ?: "/")
            .apply {
                if (domain.startsWith(".")) domain(domain.removePrefix(".")) else hostOnlyDomain(domain)
                o["expires"]?.jsonPrimitive?.doubleOrNull?.takeIf { it > 0 }?.let { expiresAt((it * 1000).toLong()) }
                if (o["secure"]?.jsonPrimitive?.booleanOrNull == true) secure()
                if (o["httpOnly"]?.jsonPrimitive?.booleanOrNull == true) httpOnly()
            }
            .build()
    }.getOrNull()

    /** A connection to the browser's DevTools socket: one call at a time, answers matched by id. */
    private class Cdp(client: OkHttpClient, url: String) : WebSocketListener() {
        private val messages = LinkedBlockingQueue<String>()
        private var nextId = 0
        @Volatile private var closed = false
        private val socket: WebSocket = client.newWebSocket(Request.Builder().url(url).build(), this)

        override fun onMessage(webSocket: WebSocket, text: String) {
            messages.put(text)
        }

        override fun onClosing(webSocket: WebSocket, code: Int, reason: String) = onEnd()
        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) = onEnd()

        private fun onEnd() {
            closed = true
            messages.put("{}")
        }

        fun send(method: String): Int {
            val id = ++nextId
            socket.send("""{"id":$id,"method":"$method"}""")
            return id
        }

        /** The call's result, or null once the browser is gone. */
        fun call(method: String): JsonObject? {
            if (closed) return null
            val id = send(method)
            val deadline = System.currentTimeMillis() + 10_000
            while (!closed) {
                val text = messages.poll(deadline - System.currentTimeMillis(), TimeUnit.MILLISECONDS) ?: return null
                val message = runCatching { Json.parseToJsonElement(text).jsonObject }.getOrNull() ?: continue
                if (message["id"]?.jsonPrimitive?.intOrNull == id) return message["result"]?.jsonObject ?: JsonObject(emptyMap())
            }
            return null
        }

        fun close() {
            socket.close(1000, null)
        }
    }
}
