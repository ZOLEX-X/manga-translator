// Stand-in for the Android class of the same name, for extension code running on a desktop.
package android.content.res

import android.util.DisplayMetrics

open class Resources {
    open val displayMetrics: DisplayMetrics = DisplayMetrics()
    open val configuration: Configuration = Configuration()

    companion object {
        private val system = Resources()

        @JvmStatic
        fun getSystem(): Resources = system
    }
}
