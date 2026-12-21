package io.github.zolexx.rawi.data

import io.github.zolexx.rawi.Rawi
import io.github.zolexx.rawi.translate.Corrections
import io.github.zolexx.rawi.translate.SeriesMemory
import io.github.zolexx.rawi.ui.deviceName
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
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

/** What a sync did, shown on both devices. */
data class SyncResult(val device: String, val seriesSaved: Int, val newExtensions: Int)

/**
 * Keeps the library the same on two devices on the same network, with no account: one device shows
 * a code and waits, the other finds it and sends the code. Both then hold the merged library.
 * API keys, tracker sign-ins and settings stay on each device.
 */
object Sync {
    const val PORT = 47231
    private const val HELLO = "RAWI-SYNC 1"
    private const val MAX_BYTES = 64 shl 20
    private val folders = listOf("corrections", "translate_memory")
    private val safeName = Regex("[A-Za-z0-9_-][A-Za-z0-9._-]*")

    fun newCode(): String = "%06d".format(SecureRandom().nextInt(1_000_000))

    /** This device's addresses on the local network, to type on the other device if it can't find this one. */
    fun localAddresses(): List<String> = localInterfaces().map { it.address.hostAddress.orEmpty() }

    /**
     * Waits for the other device while [code] is shown, and syncs each time it connects with the
     * right code. Blocks until [ServerSocket.close], or throws after too many wrong codes.
     */
    fun host(server: ServerSocket, code: String, onResult: (Result<SyncResult>) -> Unit) {
        var wrong = 0
        while (wrong < 5) {
            val socket = runCatching { server.accept() }.getOrNull() ?: return
            socket.use { s ->
                s.soTimeout = 30_000
                val input = DataInputStream(s.getInputStream().buffered())
                val output = DataOutputStream(s.getOutputStream().buffered())
                output.writeUTF("$HELLO ${deviceName()}")
                output.flush()
                // A device searching the network hangs up here.
                val given = runCatching { input.readUTF() }.getOrNull() ?: return@use
                if (given != code) {
                    wrong++
                    output.writeUTF("NO")
                    output.flush()
                    return@use
                }
                output.writeUTF("OK")
                output.flush()
                onResult(runCatching { apply(read(input)).also { write(output, payload()) } })
            }
        }
        server.close()
        error("Too many wrong codes")
    }

    /** Syncs with the device showing [code], at [address] or, when blank, the first one found on the network. */
    suspend fun join(code: String, address: String?): SyncResult = withContext(Dispatchers.IO) {
        val socket = if (address.isNullOrBlank()) {
            find() ?: error("No device found. Check both are on the same Wi-Fi, or type the address shown on the other device.")
        } else {
            open(address.trim()) ?: error("Nothing answered at ${address.trim()}. Is the code still showing there?")
        }
        socket.use { s ->
            val input = DataInputStream(s.getInputStream().buffered())
            val output = DataOutputStream(s.getOutputStream().buffered())
            output.writeUTF(code.trim())
            output.flush()
            check(input.readUTF() == "OK") { "Wrong code" }
            write(output, payload())
            apply(read(input))
        }
    }

    /** Connects to [host] and reads its greeting; null if no Rawi is waiting there. */
    private fun open(host: String, timeoutMs: Int = 3_000): Socket? {
        val socket = Socket()
        return runCatching {
            socket.connect(InetSocketAddress(host, PORT), timeoutMs)
            socket.soTimeout = 30_000
            // Unbuffered, so nothing past the greeting is read here.
            val hello = DataInputStream(socket.getInputStream()).readUTF()
            check(hello.startsWith(HELLO))
            socket
        }.onFailure { socket.close() }.getOrNull()
    }

    /** Tries every address next to this device's own (the same /24) at once. */
    // shortcut: only /24 networks are searched; bigger ones need the address typed.
    private suspend fun find(): Socket? = coroutineScope {
        val own = localInterfaces().map { it.address.hostAddress.orEmpty() }.toSet()
        val candidates = own.flatMap { ip -> (1..254).map { ip.substringBeforeLast('.') + ".$it" } }.distinct() - own
        val io = Dispatchers.IO.limitedParallelism(64)
        val found = candidates.map { host -> async(io) { open(host, 700) } }.awaitAll().filterNotNull()
        found.drop(1).forEach { it.close() }
        found.firstOrNull()
    }

    private fun localInterfaces() = runCatching { NetworkInterface.getNetworkInterfaces().toList() }.getOrDefault(emptyList())
        .filter { runCatching { it.isUp && !it.isLoopback }.getOrDefault(false) }
        .flatMap { it.interfaceAddresses }
        .filter { it.address is Inet4Address && it.address.isSiteLocalAddress }

    private fun payload(): SyncPayload {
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

    private fun apply(theirs: SyncPayload): SyncResult {
        Rawi.library.mergeJson(theirs.library)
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
        if (missing.isNotEmpty() || newRepos.isNotEmpty()) {
            Rawi.scope.launch {
                runCatching { Rawi.extensions.refreshRepos() }
                val available = Rawi.extensions.repos.value.flatMap { it.extensions }
                for (pkg in missing) {
                    val ext = available.firstOrNull { it.pkg == pkg } ?: continue
                    runCatching { Rawi.extensions.install(ext) }
                }
            }
        }
        return SyncResult(theirs.device, Rawi.library.saved.size, missing.size)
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
