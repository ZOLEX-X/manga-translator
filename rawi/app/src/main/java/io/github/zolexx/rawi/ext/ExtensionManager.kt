package io.github.zolexx.rawi.ext

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.net.Uri
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.toBitmap
import dalvik.system.DelegateLastClassLoader
import eu.kanade.tachiyomi.network.GET
import eu.kanade.tachiyomi.network.awaitSuccess
import eu.kanade.tachiyomi.source.Source
import eu.kanade.tachiyomi.source.SourceFactory
import io.github.zolexx.rawi.Rawi
import java.io.File
import java.security.MessageDigest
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

class InstalledExtension(
    val pkg: String,
    val name: String,
    val versionCode: Long,
    val versionName: String,
    val lib: String,
    val nsfw: Boolean,
    val signingKey: String,
    /** Installed into Rawi's own storage, not as a separate app. */
    val isPrivate: Boolean,
    val sources: List<Source>,
    val icon: Bitmap?,
    val error: String?,
    val trusted: Boolean,
) {
    val lang: String get() = sources.map { it.lang }.distinct().singleOrNull() ?: "all"
}

/**
 * Finds, installs and loads Tachiyomi-style extensions. An extension is an APK whose classes
 * implement the extension API in the extension-api module; Rawi loads its code with a class
 * loader, the same way other compatible readers do. Extensions installed from a repo are kept
 * inside Rawi ("private"), so no system install prompt is needed. Extensions installed as apps
 * by another reader are found too, and load once their signing key is trusted.
 */
class ExtensionManager(private val context: Context) {

    private val dir = File(context.filesDir, "exts")
    private val lock = Mutex()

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
        // Extensions installed or removed as apps (e.g. through Android's uninstall screen) show up at once.
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_REPLACED)
            addDataScheme("package")
        }
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                Rawi.scope.launch { reload() }
            }
        }
        ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        Rawi.scope.launch {
            reload()
            refreshRepos()
            installPending()
            // Repo keys make extensions installed by other readers trusted.
            if (_installed.value.any { !it.trusted }) reload()
        }
    }

    suspend fun reload() = withContext(Dispatchers.IO) {
        lock.withLock {
            _loading.value = true
            // Rawi has no 18+ sources: any that were installed before are deleted.
            val (adult, privates) = dir.listFiles { f -> f.name.endsWith(".ext") }.orEmpty().mapNotNull { loadPrivate(it) }
                .partition { it.nsfw }
            adult.forEach { File(dir, "${it.pkg}.ext").apply { setWritable(true) }.delete() }
            val privatePkgs = privates.map { it.pkg }.toSet()
            val shared = sharedPackages().filter { it.packageName !in privatePkgs }.mapNotNull { info ->
                runCatching { load(info, info.applicationInfo!!, isPrivate = false) }.getOrNull()
            }
            Rawi.library.blockSources((adult + shared.filter { it.nsfw }).flatMap { e -> e.sources.map { it.id } }.toSet())
            _installed.value = (privates + shared.filterNot { it.nsfw }).sortedBy { it.name.lowercase() }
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

    /** Downloads [ext] from its repo, checks it is signed by the repo's key, and loads it. */
    suspend fun install(ext: RepoExtension) = withContext(Dispatchers.IO) {
        val tmp = File(context.cacheDir, "ext-${ext.pkg}.apk")
        try {
            Rawi.network.client.newCall(GET(ext.apkUrl)).awaitSuccess().use { response ->
                tmp.outputStream().use { response.body.byteStream().copyTo(it) }
            }
            val info = archiveInfo(tmp) ?: error("Not a valid APK")
            check(info.packageName == ext.pkg) { "The repo sent a different package (${info.packageName})" }
            check(isExtension(info)) { "This APK is not an extension" }
            val key = signingKey(info)
            if (ext.signingKey != null) {
                check(key.equals(ext.signingKey, ignoreCase = true)) { "The APK is not signed by the repo's key" }
            }
            lock.withLock {
                dir.mkdirs()
                val target = File(dir, "${ext.pkg}.ext")
                target.setWritable(true)
                target.delete()
                tmp.copyTo(target)
                // Android 14 refuses to load code from a file the app can still write to.
                target.setReadOnly()
            }
            reload()
        } finally {
            tmp.delete()
        }
    }

    /** Installs the extensions a restored backup had, now that the repos are loaded. */
    private suspend fun installPending() {
        val pending = Rawi.settings.pendingExtensions.get().split(',').filter(String::isNotBlank)
        if (pending.isEmpty()) return
        Rawi.settings.pendingExtensions.set("")
        val available = _repos.value.flatMap { it.extensions }
        for (pkg in pending) {
            val ext = available.firstOrNull { it.pkg == pkg } ?: continue
            runCatching { install(ext) }
        }
    }

    /** Removes [ext]. One installed as its own app opens Android's uninstall screen instead. */
    suspend fun uninstall(ext: InstalledExtension) {
        if (!ext.isPrivate) {
            context.startActivity(
                Intent(Intent.ACTION_DELETE, Uri.parse("package:${ext.pkg}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
            return
        }
        withContext(Dispatchers.IO) {
            val file = File(dir, "${ext.pkg}.ext")
            check(file.delete() || !file.exists()) { "Couldn't delete ${ext.name}" }
        }
        reload()
    }

    suspend fun trust(ext: InstalledExtension) {
        val keys = Rawi.settings.trustedKeys.get().lines().filter(String::isNotBlank).toSet() + ext.signingKey
        Rawi.settings.trustedKeys.set(keys.joinToString("\n"))
        reload()
    }

    private fun loadPrivate(file: File): InstalledExtension? {
        val info = archiveInfo(file) ?: return null
        val app = info.applicationInfo ?: return null
        app.sourceDir = file.absolutePath
        app.publicSourceDir = file.absolutePath
        return runCatching { load(info, app, isPrivate = true) }.getOrNull()
    }

    private fun load(info: PackageInfo, app: ApplicationInfo, isPrivate: Boolean): InstalledExtension {
        val pm = context.packageManager
        val meta = app.metaData
        val key = signingKey(info)
        val name = meta?.getString(META_NAME) ?: pm.getApplicationLabel(app).toString().removePrefix("Tachiyomi: ")
        val versionName = info.versionName.orEmpty()
        val lib = meta?.get(META_LIB)?.toString() ?: versionName.substringBeforeLast('.')
        val nsfw = meta?.getInt(META_NSFW, 0) == 1 || (meta?.getInt(META_CONTENT_WARNING, 0) ?: 0) > 0
        val icon = runCatching { pm.getApplicationIcon(app).toBitmap(96, 96) }.getOrNull()
        val trusted = isPrivate || key in trustedKeys()

        fun result(sources: List<Source>, error: String?) = InstalledExtension(
            pkg = info.packageName, name = name, versionCode = info.longVersionCode, versionName = versionName,
            lib = lib, nsfw = nsfw, signingKey = key, isPrivate = isPrivate, sources = sources, icon = icon,
            error = error, trusted = trusted,
        )

        val libVersion = lib.toDoubleOrNull()
        if (libVersion == null || libVersion < LIB_MIN || libVersion > LIB_MAX) {
            return result(emptyList(), "Needs extension lib $lib; Rawi supports $LIB_MIN to $LIB_MAX")
        }
        if (!trusted) return result(emptyList(), "Not trusted yet")

        // Child-first: minified extensions ship classes with short names (a, b0, ...) that
        // must not resolve to the app's own classes.
        val loader = DelegateLastClassLoader(app.sourceDir, app.nativeLibraryDir, context.classLoader)
        val classes = meta?.getString(META_CLASS).orEmpty().split(';').map(String::trim).filter(String::isNotEmpty)
            .map { if (it.startsWith('.')) info.packageName + it else it }
        return try {
            val sources = classes.flatMap { cls ->
                when (val obj = Class.forName(cls, false, loader).getDeclaredConstructor().newInstance()) {
                    is Source -> listOf(obj)
                    is SourceFactory -> obj.createSources()
                    else -> error("$cls is not a source")
                }
            }
            result(sources, null)
        } catch (e: Throwable) {
            result(emptyList(), "Couldn't load: ${e.message ?: e.javaClass.simpleName}")
        }
    }

    private fun trustedKeys(): Set<String> = Rawi.settings.trustedKeys.get().lines().filter(String::isNotBlank).toSet() +
        _repos.value.mapNotNull { it.signingKey?.lowercase() }

    private fun sharedPackages(): List<PackageInfo> =
        context.packageManager.getInstalledPackages(FLAGS).filter(::isExtension)

    private fun archiveInfo(file: File): PackageInfo? =
        context.packageManager.getPackageArchiveInfo(file.absolutePath, FLAGS)

    private fun isExtension(info: PackageInfo) = info.reqFeatures.orEmpty().any { it.name == FEATURE }

    private fun signingKey(info: PackageInfo): String {
        val signers = info.signingInfo?.apkContentsSigners ?: return ""
        val digest = MessageDigest.getInstance("SHA-256").digest(signers.first().toByteArray())
        return digest.joinToString("") { "%02x".format(it) }
    }

    companion object {
        private const val FEATURE = "tachiyomi.extension"
        private const val META_CLASS = "tachiyomi.extension.class"
        private const val META_NSFW = "tachiyomi.extension.nsfw"
        private const val META_NAME = "tachiyomix.name"
        private const val META_LIB = "tachiyomix.extensionLib"
        private const val META_CONTENT_WARNING = "tachiyomix.contentWarning"
        const val LIB_MIN = 1.4
        const val LIB_MAX = 1.6

        @Suppress("DEPRECATION")
        private val FLAGS = PackageManager.GET_CONFIGURATIONS or PackageManager.GET_META_DATA or
            PackageManager.GET_SIGNING_CERTIFICATES
    }
}
