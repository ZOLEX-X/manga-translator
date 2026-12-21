package io.github.zolexx.rawi.data

import io.github.zolexx.rawi.Rawi
import io.github.zolexx.rawi.translate.Corrections
import io.github.zolexx.rawi.translate.SeriesMemory
import io.github.zolexx.rawi.ui.deviceName
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.security.MessageDigest
import java.security.SecureRandom

@Serializable
private class SyncFile(val modified: Long, val text: String)

@Serializable
private class SyncPayload(
    val device: String,
    /** library.json: saved series, lists, progress, read marks, history, stats. */
    val library: String,
    /** Fixed translations and names & terms, by path under the data folder. */
    val files: Map<String, SyncFile> = emptyMap(),
    val repos: List<String> = emptyList(),
    val extensions: List<String> = emptyList(),
)

/** A device paired once with a code; [token] lets it sync again without one. */
@Serializable
data class SyncPeer(val name: String, val token: String, val address: String)

/** What a sync carries. When the two devices differ, the smaller choice wins. */
enum class SyncWhat(val label: String) {
    EVERYTHING("Everything"),
    LIBRARY("Library only"),
}

/** What a sync did, shown on both devices. */
data class SyncResult(val device: String, val seriesSaved: Int, val newExtensions: Int)

/**
 * Keeps the library the same on two devices on the same network, with no account. The first time,
 * one device shows a code and the other types it; both then remember each other and sync again with
 * one tap, and by themselves when Rawi opens. API keys, tracker sign-ins and settings stay on each device.
 */
object Sync {
    const val PORT = 47231
    private const val HELLO = "RAWI-SYNC 1"
    private const val MAX_BYTES = 64 shl 20
    private const val MAX_WRONG = 5
    private val folders = listOf("corrections", "translate_memory")
    private val safeName = Regex("[A-Za-z0-9_-][A-Za-z0-9._-]*")
    private val random = SecureRandom()

    @Volatile private var server: ServerSocket? = null
    @Volatile private var code: String? = null
    private var wrong = 0
    private var started = false
    /** Off in tests that drive each sync by hand. */
    internal var syncOnStart = true
    private val installLock = Mutex()

    private val _last = MutableStateFlow<String?>(null)
    /** The last thing a sync did or why it failed, for the sync screen. */
    val last: StateFlow<String?> get() = _last

    private val _installing = MutableStateFlow<String?>(null)
    /** Sources being installed after a sync, or how that went. */
    val installing: StateFlow<String?> get() = _installing

    fun newCode(): String = "%06d".format(random.nextInt(1_000_000))

    /** This device's addresses on the local network, to type on the other device if it can't find this one. */
    fun localAddresses(): List<String> = localInterfaces().map { it.address.hostAddress.orEmpty() }

    // ---- Paired devices ----

    val peers: List<SyncPeer>
        get() = runCatching {
            Rawi.json.decodeFromString(ListSerializer(SyncPeer.serializer()), Rawi.settings.syncPeers.get())
        }.getOrDefault(emptyList())

    @Synchronized
    private fun savePeer(peer: SyncPeer) {
        // Pairing the same device again replaces its old entry.
        setPeers(peers.filterNot { it.token == peer.token || it.name == peer.name } + peer)
    }

    @Synchronized
    fun forget(peer: SyncPeer) = setPeers(peers.filterNot { it.token == peer.token })

    private fun setPeers(list: List<SyncPeer>) =
        Rawi.settings.syncPeers.set(Rawi.json.encodeToString(ListSerializer(SyncPeer.serializer()), list))

    /**
     * Called once when the app opens: answers paired devices from now on and syncs with each one
     * that is reachable at its last address. Quiet when a device isn't there.
     */
    fun start() {
        synchronized(this) {
            if (started) return
            started = true
        }
        val paired = peers
        if (paired.isEmpty()) return
        Rawi.scope.launch(Dispatchers.IO) {
            listen()
            if (!syncOnStart) return@launch
            // Sources load first, so ones already here aren't fetched again.
            Rawi.extensions.loading.first { !it }
            for (peer in paired) {
                val socket = openPeer(peer) ?: continue
                runCatching { session(socket, peer) }
            }
        }
    }

    // ---- This device answering ----

    /** Starts answering other devices, once for the app's life; returns why it can't, or null. */
    @Synchronized
    fun listen(): String? {
        if (server != null) return null
        val socket = runCatching { ServerSocket().apply { reuseAddress = true; bind(InetSocketAddress(PORT)) } }
            .getOrElse { return "This device can't wait for the other one (${it.message}). Is Rawi open twice?" }
        server = socket
        Rawi.scope.launch(Dispatchers.IO) {
            while (true) {
                val client = runCatching { socket.accept() }.getOrNull() ?: break
                runCatching { serve(client) }.onFailure { _last.value = "Sync failed: ${it.message}" }
            }
        }
        return null
    }

    /** Lets a new device pair with [shown] while the code is on screen. */
    @Synchronized
    fun showCode(shown: String) {
        code = shown
        wrong = 0
        _last.value = null
    }

    @Synchronized
    fun hideCode() {
        code = null
    }

    private fun serve(socket: Socket): Unit = socket.use { s ->
        s.soTimeout = 30_000
        val input = DataInputStream(s.getInputStream().buffered())
        val output = DataOutputStream(s.getOutputStream().buffered())
        output.writeUTF("$HELLO ${deviceName()}")
        output.flush()
        // A device searching the network hangs up here.
        val ask = runCatching { input.readUTF() }.getOrNull() ?: return
        val parts = ask.split(' ')
        val theirWhat = parts.drop(1).lastOrNull()?.let { w -> SyncWhat.entries.firstOrNull { it.name == w } }
        val what = smaller(Rawi.settings.syncWhat.get(), theirWhat ?: SyncWhat.EVERYTHING)
        val shown = code
        var newToken: String? = null
        var known: SyncPeer? = null
        when {
            parts[0] == "AGAIN" && parts.size >= 2 -> {
                known = peers.firstOrNull { same(it.token, parts[1]) }
                if (known == null) {
                    output.writeUTF("FORGOT")
                    output.flush()
                    return
                }
            }
            parts[0] == "PAIR" && parts.size >= 3 && shown != null && same(parts[1], shown) -> newToken = parts[2]
            // Rawi 2.5 / Windows 0.12 sends only the code, and syncs once without pairing.
            parts.size == 1 && shown != null && same(ask, shown) -> Unit
            else -> {
                wrongCode()
                output.writeUTF("NO")
                output.flush()
                return
            }
        }
        output.writeUTF(if (parts.size == 1) "OK" else "OK ${what.name}")
        output.flush()
        val theirs = read(input)
        val result = apply(theirs, what)
        write(output, payload(what))
        val address = s.inetAddress.hostAddress.orEmpty()
        when {
            newToken != null -> {
                savePeer(SyncPeer(theirs.device, newToken, address))
                hideCode()
            }
            known != null -> savePeer(known.copy(name = theirs.device, address = address))
        }
        _last.value = describe(result)
    }

    @Synchronized
    private fun wrongCode() {
        if (++wrong >= MAX_WRONG && code != null) {
            code = null
            _last.value = "Too many wrong codes. Close this and open it again for a new code."
        }
    }

    // ---- This device asking ----

    /** Pairs with the device showing [code], at [address] or, when blank, the first one found on the network. */
    suspend fun pair(code: String, address: String?): SyncResult = withContext(Dispatchers.IO) {
        val socket = if (address.isNullOrBlank()) {
            find() ?: error("No device found. Check both are on the same Wi-Fi, or type the address shown on the other device.")
        } else {
            open(address.trim()) ?: error("Nothing answered at ${address.trim()}. Is the code still showing there?")
        }
        val token = ByteArray(16).also(random::nextBytes).joinToString("") { "%02x".format(it) }
        session(socket, SyncPeer("", token, ""), code.trim())
    }

    /** Syncs again with a paired device, finding it on the network if its address changed. */
    suspend fun syncWith(peer: SyncPeer): SyncResult = withContext(Dispatchers.IO) {
        val socket = openPeer(peer) ?: find { it == "$HELLO ${peer.name}" }
            ?: error("${peer.name} isn't answering. Open Rawi on it, on the same Wi-Fi.")
        session(socket, peer)
    }

    /** Sends AGAIN for a paired [peer], or PAIR with [code]; then both sides swap and merge. */
    private fun session(socket: Socket, peer: SyncPeer, code: String? = null): SyncResult = socket.use { s ->
        val input = DataInputStream(s.getInputStream().buffered())
        val output = DataOutputStream(s.getOutputStream().buffered())
        val mine = Rawi.settings.syncWhat.get()
        output.writeUTF(if (code != null) "PAIR $code ${peer.token} ${mine.name}" else "AGAIN ${peer.token} ${mine.name}")
        output.flush()
        val reply = input.readUTF()
        val what = when {
            reply.startsWith("OK ") -> SyncWhat.entries.firstOrNull { it.name == reply.substring(3) } ?: mine
            reply == "FORGOT" -> error("${peer.name} doesn't know this device any more. Forget it here and pair again with a code.")
            else -> error("Wrong code, or Rawi on the other device is older than 2.6. Update both and try again.")
        }
        write(output, payload(what))
        val theirs = read(input)
        val result = apply(theirs, what)
        listen()
        savePeer(peer.copy(name = theirs.device, address = s.inetAddress.hostAddress.orEmpty()))
        _last.value = describe(result)
        result
    }

    private fun smaller(a: SyncWhat, b: SyncWhat) = if (a == SyncWhat.LIBRARY || b == SyncWhat.LIBRARY) SyncWhat.LIBRARY else SyncWhat.EVERYTHING

    private fun same(a: String, b: String) = MessageDigest.isEqual(a.toByteArray(), b.toByteArray())

    fun describe(result: SyncResult) =
        "Synced with ${result.device}. ${result.seriesSaved} series in your library." +
            if (result.newExtensions > 0) " Getting ${result.newExtensions} missing source(s)…" else ""

    /** Connects to a paired device at its last address, unless the network has since given that address to this device. */
    private fun openPeer(peer: SyncPeer) = peer.address.takeIf { it !in localAddresses() }?.let { open(it) }

    /** Connects to [host] and reads its greeting; null if no Rawi (that [accept]s) is answering there. */
    private fun open(host: String, timeoutMs: Int = 3_000, accept: (String) -> Boolean = { true }): Socket? {
        if (host.isBlank()) return null
        val socket = Socket()
        return runCatching {
            socket.connect(InetSocketAddress(host, PORT), timeoutMs)
            socket.soTimeout = 30_000
            // Unbuffered, so nothing past the greeting is read here.
            val hello = DataInputStream(socket.getInputStream()).readUTF()
            check(hello.startsWith(HELLO) && accept(hello))
            socket
        }.onFailure { socket.close() }.getOrNull()
    }

    /** Tries every address next to this device's own (the same /24) at once. */
    // shortcut: only /24 networks are searched; bigger ones need the address typed.
    private suspend fun find(accept: (String) -> Boolean = { true }): Socket? = coroutineScope {
        val own = localInterfaces().map { it.address.hostAddress.orEmpty() }.toSet()
        val candidates = own.flatMap { ip -> (1..254).map { ip.substringBeforeLast('.') + ".$it" } }.distinct() - own
        val io = Dispatchers.IO.limitedParallelism(64)
        val found = candidates.map { host -> async(io) { open(host, 700, accept) } }.awaitAll().filterNotNull()
        found.drop(1).forEach { it.close() }
        found.firstOrNull()
    }

    private fun localInterfaces() = runCatching { NetworkInterface.getNetworkInterfaces().toList() }.getOrDefault(emptyList())
        .filter { runCatching { it.isUp && !it.isLoopback }.getOrDefault(false) }
        .flatMap { it.interfaceAddresses }
        .filter { it.address is Inet4Address && it.address.isSiteLocalAddress }

    // ---- What moves ----

    private fun payload(what: SyncWhat): SyncPayload {
        if (what == SyncWhat.LIBRARY) return SyncPayload(device = deviceName(), library = Rawi.library.exportJson())
        val dir = Rawi.app.filesDir
        val files = folders.flatMap { folder ->
            File(dir, folder).listFiles().orEmpty().filter { it.isFile && safeName.matches(it.name) }
                .map { "$folder/${it.name}" to SyncFile(it.lastModified(), it.readText()) }
        }.toMap()
        return SyncPayload(
            device = deviceName(),
            library = Rawi.library.exportJson(),
            files = files,
            repos = Rawi.extensions.repoUrls(),
            extensions = Rawi.extensions.installed.value.map { it.pkg },
        )
    }

    // Both directions can run at once (each device syncing when it opens), so merging is one at a time.
    @Synchronized
    private fun apply(theirs: SyncPayload, what: SyncWhat): SyncResult {
        Rawi.library.mergeJson(theirs.library)
        if (what == SyncWhat.LIBRARY) return SyncResult(theirs.device, Rawi.library.saved.size, 0)
        val dir = Rawi.app.filesDir
        for ((path, file) in theirs.files) {
            // Only plain names in the two folders, so a crafted sync can't write anywhere else.
            val folder = path.substringBefore('/')
            val name = path.substringAfter('/')
            if (folder !in folders || !safeName.matches(name)) continue
            val target = File(File(dir, folder), name)
            if (target.exists() && target.lastModified() >= file.modified) continue
            target.parentFile?.mkdirs()
            target.writeText(file.text)
            target.setLastModified(file.modified)
        }
        Corrections.forgetLoaded()
        SeriesMemory.forgetLoaded()

        val repos = Rawi.extensions.repoUrls()
        val newRepos = theirs.repos.filter { it.isNotBlank() && it !in repos }
        if (newRepos.isNotEmpty()) Rawi.settings.repos.set((repos + newRepos).joinToString("\n"))
        val have = Rawi.extensions.installed.value.map { it.pkg }.toSet()
        val missing = theirs.extensions.filter { it !in have }.distinct()
        if (missing.isNotEmpty() || newRepos.isNotEmpty()) installMissing(theirs.device, missing, newRepos.isNotEmpty())
        return SyncResult(theirs.device, Rawi.library.saved.size, missing.size)
    }

    /** Installs the other device's sources from the repos, one sync at a time, and says how it went. */
    private fun installMissing(from: String, pkgs: List<String>, refresh: Boolean) = Rawi.scope.launch(Dispatchers.IO) {
        installLock.withLock {
            Rawi.extensions.loading.first { !it }
            val have = Rawi.extensions.installed.value.map { it.pkg }.toSet()
            val missing = pkgs.filter { it !in have }
            if (missing.isEmpty() && !refresh) return@withLock
            _installing.value = "Getting ${missing.size} source(s) from $from…"
            if (refresh || Rawi.extensions.repos.value.isEmpty()) runCatching { Rawi.extensions.refreshRepos() }
            val available = Rawi.extensions.repos.value.flatMap { it.extensions }
            val adult = Rawi.settings.showNsfw.get()
            var done = 0
            var hidden = 0
            val failed = mutableListOf<String>()
            for (pkg in missing) {
                val ext = available.firstOrNull { it.pkg == pkg }
                when {
                    ext == null -> failed += pkg.substringAfterLast('.')
                    ext.nsfw && !adult -> hidden++
                    else -> runCatching { Rawi.extensions.install(ext) }.onSuccess { done++ }.onFailure { failed += ext.name }
                }
            }
            _installing.value = buildString {
                append("Installed $done source(s) from $from.")
                if (hidden > 0) append(" Skipped $hidden 18+ source(s); turn on Show 18+ sources to get them.")
                if (failed.isNotEmpty()) append(" Couldn't get: ${failed.joinToString()} (not in your repos, or the download failed).")
            }
        }
    }

    private fun write(output: DataOutputStream, payload: SyncPayload) {
        val bytes = Rawi.json.encodeToString(SyncPayload.serializer(), payload).toByteArray()
        output.writeInt(bytes.size)
        output.write(bytes)
        output.flush()
    }

    private fun read(input: DataInputStream): SyncPayload {
        val size = input.readInt()
        require(size in 0..MAX_BYTES) { "The other device sent too much" }
        val bytes = ByteArray(size).also(input::readFully)
        return Rawi.json.decodeFromString(SyncPayload.serializer(), bytes.decodeToString())
    }
}
