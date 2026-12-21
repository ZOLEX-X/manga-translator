package io.github.zolexx.rawi.ext

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import eu.kanade.tachiyomi.network.GET
import eu.kanade.tachiyomi.network.awaitSuccess
import eu.kanade.tachiyomi.source.Source
import eu.kanade.tachiyomi.source.SourceFactory
import io.github.zolexx.rawi.Rawi
import io.github.zolexx.rawi.desktop.dataDir
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import java.io.File
import java.net.URL
import java.net.URLClassLoader
import java.util.concurrent.ConcurrentHashMap

/** An installed extension. Same members as the Android app's, so the Browse screen is shared. */
class InstalledExtension(
    val pkg: String,
    val name: String,
    val versionCode: Long,
    val versionName: String,
    val lib: String,
    val nsfw: Boolean,
    val signingKey: String,
    val sources: List<Source>,
    val icon: Bitmap?,
    val error: String?,
) {
    /** Every desktop extension is installed inside Rawi from a repo that vouches for its key. */
    val isPrivate: Boolean get() = true
    val trusted: Boolean get() = true
    val lang: String get() = sources.map { it.lang }.distinct().singleOrNull() ?: "all"
}

/** What an install saved next to the converted code, so loading needs no APK parsing. */
@Serializable
private data class ExtensionMeta(
    val pkg: String,
    val name: String,
    val versionCode: Long,
    val versionName: String,
    val lib: String,
    val nsfw: Boolean,
    val signingKey: String,
    val classes: List<String>,
    val jar: String,
)

/**
 * Installs and loads Tachiyomi-style extensions on the desktop. An extension is an Android APK; its
 * code is converted once from Android's format (dex) to Java's (a jar) at install, then loaded with a
 * class loader against the extension API and the Android stand-ins in this module.
 */
class ExtensionManager(private val context: Context) {

    private val dir = File(dataDir, "extensions")
    private val lock = Mutex()
    private val loaders = ConcurrentHashMap<String, URLClassLoader>()

    private val _installed = MutableStateFlow<List<InstalledExtension>>(emptyList())
    val installed: StateFlow<List<InstalledExtension>> get() = _installed

    private val _repos = MutableStateFlow<List<Repo>>(emptyList())
    val repos: StateFlow<List<Repo>> get() = _repos

    private val _repoErrors = MutableStateFlow<Map<String, String>>(emptyMap())
    val repoErrors: StateFlow<Map<String, String>> get() = _repoErrors

    private val _loading = MutableStateFlow(true)
    val loading: StateFlow<Boolean> get() = _loading

    fun source(id: Long): Source? = _installed.value.firstNotNullOfOrNull { ext -> ext.sources.firstOrNull { it.id == id } }

    /** Working sources, leaving out adult ones unless Settings shows them. */
    val allSources: List<Source> get() = _installed.value.filter { it.error == null }.flatMap { it.sources }

    fun repoUrls(): List<String> = Rawi.settings.repos.get().lines().map(String::trim).filter(String::isNotEmpty)

    fun start() {
        Rawi.scope.launch {
            reload()
            refreshRepos()
        }
    }

    /** Loads every installed extension that isn't loaded yet, and drops files no extension uses. */
    suspend fun reload() = withContext(Dispatchers.IO) {
        lock.withLock {
            _loading.value = true
            // Rawi has no 18+ sources: any that were installed before are deleted (their jar goes below).
            val (adult, metas) = dir.listFiles { f -> f.name.endsWith(".json") }.orEmpty()
                .mapNotNull { runCatching { Rawi.json.decodeFromString(ExtensionMeta.serializer(), it.readText()) }.getOrNull() }
                .partition { it.nsfw }
            for (meta in adult) {
                // Loaded once to learn its source ids, so its series leave the library too.
                Rawi.library.blockSources(load(meta).sources.map { it.id }.toSet())
                loaders.remove(meta.pkg)?.close()
                File(dir, "${meta.pkg}.json").delete()
                File(dir, "${meta.pkg}.png").delete()
            }
            val current = _installed.value.associateBy { it.pkg }
            _installed.value = metas.map { meta ->
                current[meta.pkg]?.takeIf { it.versionCode == meta.versionCode && it.error == null } ?: load(meta)
            }.sortedBy { it.name.lowercase() }
            // Old jars can't be deleted on Windows while loaded; they go on the next start.
            val used = metas.flatMap { listOf(it.jar, "${it.pkg}.json", "${it.pkg}.png") }.toSet()
            dir.listFiles().orEmpty().filter { it.name !in used && it.name.endsWith(".jar") }.forEach { it.delete() }
            _loading.value = false
        }
    }

    suspend fun refreshRepos() = coroutineScope {
        val errors = mutableMapOf<String, String>()
        val repos = repoUrls().map { url ->
            async(Dispatchers.IO) {
                runCatching { Repos.fetch(Rawi.network.client, url) }
                    .onFailure { errors[url] = it.message ?: it.javaClass.simpleName }
                    .getOrNull()
            }
        }.awaitAll().filterNotNull()
        _repos.value = repos
        _repoErrors.value = errors
    }

    suspend fun addRepo(input: String) {
        val base = Repos.baseUrl(input)
        val repo = withContext(Dispatchers.IO) { Repos.fetch(Rawi.network.client, base) }
        Rawi.settings.repos.set((repoUrls().filter { it != base } + base).joinToString("\n"))
        _repos.value = _repos.value.filter { it.url != repo.url } + repo
    }

    fun removeRepo(url: String) {
        Rawi.settings.repos.set(repoUrls().filter { it != url }.joinToString("\n"))
        _repos.value = _repos.value.filter { it.url != url }
    }

    /** Downloads [ext], checks it is signed by its repo's key, converts its code and loads it. */
    suspend fun install(ext: RepoExtension) = withContext(Dispatchers.IO) {
        val tmp = File(context.cacheDir, "ext-${ext.pkg}.apk")
        try {
            Rawi.network.client.newCall(GET(ext.apkUrl)).awaitSuccess().use { response ->
                tmp.outputStream().use { response.body.byteStream().copyTo(it) }
            }
            ext.iconUrl?.let { url ->
                runCatching {
                    dir.mkdirs()
                    Rawi.network.client.newCall(GET(url)).awaitSuccess().use { r -> File(dir, "${ext.pkg}.png").writeBytes(r.body.bytes()) }
                }
            }
            installApk(tmp, ext.pkg, ext.signingKey, ext.name)
        } finally {
            tmp.delete()
        }
    }

    /** Checks an extension APK ([pkg] and [signingKey] when given), converts its code and loads it. */
    suspend fun installApk(apk: File, pkg: String? = null, signingKey: String? = null, name: String? = null) = withContext(Dispatchers.IO) {
        val info = ApkFile.read(apk)
        check(pkg == null || info.packageName == pkg) { "The repo sent a different package (${info.packageName})" }
        check(info.isExtension) { "This APK is not an extension" }
        check(signingKey == null || info.signingKey.equals(signingKey, ignoreCase = true)) {
            "The APK is not signed by the repo's key"
        }
        val classes = info.meta[META_CLASS].orEmpty().split(';').map(String::trim).filter(String::isNotEmpty)
            .map { if (it.startsWith('.')) info.packageName + it else it }
        check(classes.isNotEmpty()) { "The extension names no sources" }
        check(info.meta[META_NSFW] != "1" && (info.meta[META_CONTENT_WARNING]?.toIntOrNull() ?: 0) == 0) {
            "Rawi doesn't allow 18+ sources"
        }
        dir.mkdirs()
        val jar = File(dir, "${info.packageName}-${info.versionCode}.jar")
        val part = File(dir, jar.name + ".part")
        part.delete()
        DexFixer.toJar(apk, part)
        jar.delete()
        check(part.renameTo(jar)) { "Couldn't save the extension" }
        val meta = ExtensionMeta(
            pkg = info.packageName,
            name = info.meta[META_NAME] ?: name ?: info.packageName,
            versionCode = info.versionCode,
            versionName = info.versionName,
            lib = info.meta[META_LIB] ?: info.versionName.substringBeforeLast('.'),
            nsfw = info.meta[META_NSFW] == "1" || (info.meta[META_CONTENT_WARNING]?.toIntOrNull() ?: 0) > 0,
            signingKey = info.signingKey,
            classes = classes,
            jar = jar.name,
        )
        lock.withLock {
            loaders.remove(info.packageName)?.close()
            File(dir, "${info.packageName}.json").writeText(Rawi.json.encodeToString(ExtensionMeta.serializer(), meta))
            _installed.value = _installed.value.filter { it.pkg != info.packageName }
        }
        reload()
    }

    suspend fun uninstall(ext: InstalledExtension) {
        withContext(Dispatchers.IO) {
            lock.withLock {
                loaders.remove(ext.pkg)?.close()
                val meta = File(dir, "${ext.pkg}.json")
                check(meta.delete() || !meta.exists()) { "Couldn't delete ${ext.name}" }
                File(dir, "${ext.pkg}.png").delete()
                _installed.value = _installed.value.filter { it.pkg != ext.pkg }
            }
        }
        reload()
    }

    /** Every desktop extension is trusted through its repo's key; kept for the shared Browse screen. */
    suspend fun trust(ext: InstalledExtension) = reload()

    private fun load(meta: ExtensionMeta): InstalledExtension {
        val icon = File(dir, "${meta.pkg}.png").takeIf { it.exists() }?.let { f -> runCatching { f.inputStream().use(BitmapFactory::decodeStream) }.getOrNull() }
        fun result(sources: List<Source>, error: String?) = InstalledExtension(
            pkg = meta.pkg, name = meta.name, versionCode = meta.versionCode, versionName = meta.versionName,
            lib = meta.lib, nsfw = meta.nsfw, signingKey = meta.signingKey, sources = sources, icon = icon, error = error,
        )

        val libVersion = meta.lib.toDoubleOrNull()
        if (libVersion == null || libVersion < LIB_MIN || libVersion > LIB_MAX) {
            return result(emptyList(), "Needs extension lib ${meta.lib}; Rawi supports $LIB_MIN to $LIB_MAX")
        }
        val jar = File(dir, meta.jar)
        if (!jar.exists()) return result(emptyList(), "Files missing; install it again")
        return try {
            val loader = loaders.getOrPut(meta.pkg) { ExtensionClassLoader(arrayOf(jar.toURI().toURL()), javaClass.classLoader) }
            val sources = meta.classes.flatMap { cls ->
                when (val obj = Class.forName(cls, false, loader).getDeclaredConstructor().newInstance()) {
                    is Source -> listOf(obj)
                    is SourceFactory -> obj.createSources()
                    else -> error("$cls is not a source")
                }
            }
            result(sources, null)
        } catch (e: Throwable) {
            loaders.remove(meta.pkg)?.close()
            result(emptyList(), "Couldn't load: ${e.message ?: e.javaClass.simpleName}")
        }
    }

    companion object {
        private const val META_CLASS = "tachiyomi.extension.class"
        private const val META_NSFW = "tachiyomi.extension.nsfw"
        private const val META_NAME = "tachiyomix.name"
        private const val META_LIB = "tachiyomix.extensionLib"
        private const val META_CONTENT_WARNING = "tachiyomix.contentWarning"
        const val LIB_MIN = 1.4
        const val LIB_MAX = 1.6
    }
}

/**
 * Looks in the extension first, like Android's DelegateLastClassLoader: minified extensions have
 * classes with short names (a, b0, ...) that must not resolve to the app's own. Java, Kotlin and the
 * Android stand-ins always come from the app, so both sides see the same classes.
 */
internal class ExtensionClassLoader(urls: Array<URL>, parent: ClassLoader) : URLClassLoader(urls, parent) {
    private val shared = listOf("java.", "javax.", "kotlin.", "kotlinx.", "android.", "androidx.", "okhttp3.", "okio.")

    override fun loadClass(name: String, resolve: Boolean): Class<*> = synchronized(getClassLoadingLock(name)) {
        val cls = findLoadedClass(name)
            ?: if (shared.any(name::startsWith)) parent.loadClass(name) else runCatching { findClass(name) }.getOrNull() ?: parent.loadClass(name)
        if (resolve) resolveClass(cls)
        cls
    }
}
