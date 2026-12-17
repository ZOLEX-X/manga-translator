// Stand-in for the Android class of the same name, for extension code running on a desktop.
package android.app

import android.content.Context
import android.content.SharedPreferences
import io.github.zolexx.rawi.desktop.JsonPreferences
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/** The app as extensions see it: files under [dataDir], settings as JSON files. */
open class Application(private val dataDir: File) : Context() {
    override val filesDir: File get() = File(dataDir, "files").apply { mkdirs() }
    override val cacheDir: File get() = File(dataDir, "cache").apply { mkdirs() }
    override val packageName: String get() = "io.github.zolexx.rawi"

    private val prefs = ConcurrentHashMap<String, SharedPreferences>()

    override fun getSharedPreferences(name: String, mode: Int): SharedPreferences =
        prefs.getOrPut(name) { JsonPreferences(File(dataDir, "shared_prefs/$name.json")) }
}

/** Extensions have link-handling activities; they never run here. */
open class Activity : Context() {
    override val filesDir: File get() = error("No activities on desktop")
    override val cacheDir: File get() = error("No activities on desktop")
    override val packageName: String get() = "io.github.zolexx.rawi"
    override fun getSharedPreferences(name: String, mode: Int): SharedPreferences = error("No activities on desktop")
    open val intent: android.content.Intent? get() = null
    protected open fun onCreate(savedInstanceState: android.os.Bundle?) {}
    open fun finish() {}
}
