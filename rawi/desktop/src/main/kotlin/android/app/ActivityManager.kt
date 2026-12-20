// Stand-in for the Android class of the same name, for extension code running on a desktop.
package android.app

import java.lang.management.ManagementFactory

/** Only memory figures, which some sites ask for as part of a browser fingerprint. */
class ActivityManager {
    fun getMemoryInfo(outInfo: MemoryInfo) {
        val os = ManagementFactory.getOperatingSystemMXBean() as? com.sun.management.OperatingSystemMXBean
        outInfo.totalMem = os?.totalMemorySize ?: Runtime.getRuntime().maxMemory()
        outInfo.availMem = os?.freeMemorySize ?: Runtime.getRuntime().freeMemory()
    }

    class MemoryInfo {
        @JvmField var totalMem = 0L
        @JvmField var availMem = 0L
        @JvmField var threshold = 0L
        @JvmField var lowMemory = false
    }
}
