// Stand-in for the Android class of the same name, for extension code running on a desktop.
package android.content

import android.content.res.Resources
import java.io.File

abstract class Context {
    abstract val filesDir: File
    abstract val cacheDir: File
    abstract val packageName: String
    abstract fun getSharedPreferences(name: String, mode: Int): SharedPreferences
    open val applicationContext: Context get() = this
    open val resources: Resources get() = Resources.getSystem()
    open val classLoader: ClassLoader get() = javaClass.classLoader
    open val codeCacheDir: File get() = File(cacheDir, "code_cache").apply { mkdirs() }

    /** No Android system services on a desktop; callers treat null as "not available". */
    open fun <T> getSystemService(serviceClass: Class<T>): T? = null

    /** Only "open this link" is meaningful on a desktop: it opens the browser. */
    open fun startActivity(intent: Intent) {
        val uri = intent.getData() ?: return
        runCatching { java.awt.Desktop.getDesktop().browse(java.net.URI(uri.toString())) }
    }

    companion object {
        const val MODE_PRIVATE = 0
    }
}

/** Android's base of Application and Activity; extensions call through it, so it has to exist. */
abstract class ContextWrapper : Context()
