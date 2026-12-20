// Stand-in for the Android class of the same name, for extension code running on a desktop.
package android.app

import android.content.ContextWrapper
import android.content.SharedPreferences
import io.github.zolexx.rawi.desktop.JsonPreferences
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/** The app as extensions see it: files under [dataDir], settings as JSON files. */
open class Application(private val dataDir: File) : ContextWrapper() {
    override val filesDir: File get() = File(dataDir, "files").apply { mkdirs() }
    override val cacheDir: File get() = File(dataDir, "cache").apply { mkdirs() }
    override val packageName: String get() = "io.github.zolexx.rawi"

    private val prefs = ConcurrentHashMap<String, SharedPreferences>()

    override fun getSharedPreferences(name: String, mode: Int): SharedPreferences =
        prefs.getOrPut(name) { JsonPreferences(File(dataDir, "shared_prefs/$name.json")) }

    @Suppress("UNCHECKED_CAST")
    override fun <T> getSystemService(serviceClass: Class<T>): T? =
        if (serviceClass == ActivityManager::class.java) ActivityManager() as T else null

    // No activities run here, so there is nothing to report to these.
    open fun registerActivityLifecycleCallbacks(callback: ActivityLifecycleCallbacks) {}
    open fun unregisterActivityLifecycleCallbacks(callback: ActivityLifecycleCallbacks) {}

    interface ActivityLifecycleCallbacks {
        fun onActivityCreated(activity: Activity, savedInstanceState: android.os.Bundle?)
        fun onActivityStarted(activity: Activity)
        fun onActivityResumed(activity: Activity)
        fun onActivityPaused(activity: Activity)
        fun onActivityStopped(activity: Activity)
        fun onActivitySaveInstanceState(activity: Activity, outState: android.os.Bundle)
        fun onActivityDestroyed(activity: Activity)
    }
}

/** Extensions have link-handling activities; they never run here. */
open class Activity : ContextWrapper() {
    override val filesDir: File get() = error("No activities on desktop")
    override val cacheDir: File get() = error("No activities on desktop")
    override val packageName: String get() = "io.github.zolexx.rawi"
    override fun getSharedPreferences(name: String, mode: Int): SharedPreferences = error("No activities on desktop")
    open val intent: android.content.Intent? get() = null
    protected open fun onCreate(savedInstanceState: android.os.Bundle?) {}
    open fun finish() {}
    open val application: Application get() = error("No activities on desktop")
    open val isDestroyed: Boolean get() = true
    open val isFinishing: Boolean get() = true
}
