// Stand-in for the Android class of the same name, for extension code running on a desktop.
package android.os

import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class Looper private constructor() {
    companion object {
        private val main = Looper()
        @JvmStatic fun getMainLooper(): Looper = main
        @JvmStatic fun myLooper(): Looper? = null
    }
}

/** Runs posted work on one background thread; there is no Android main thread here. */
open class Handler @JvmOverloads constructor(looper: Looper? = null) {
    fun post(r: Runnable): Boolean = true.also { executor.execute(r) }
    fun postDelayed(r: Runnable, delayMillis: Long): Boolean = true.also { executor.schedule(r, delayMillis, TimeUnit.MILLISECONDS) }
    fun removeCallbacksAndMessages(token: Any?) {}

    companion object {
        private val executor = Executors.newSingleThreadScheduledExecutor { Thread(it, "android-handler").apply { isDaemon = true } }
    }
}
