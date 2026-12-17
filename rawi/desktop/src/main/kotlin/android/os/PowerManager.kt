// Stand-in for the Android class of the same name. Context.getSystemService returns no instance on a
// desktop, so only the constants are used.
package android.os

abstract class PowerManager {
    abstract val currentThermalStatus: Int

    companion object {
        const val THERMAL_STATUS_NONE = 0
        const val THERMAL_STATUS_LIGHT = 1
        const val THERMAL_STATUS_MODERATE = 2
        const val THERMAL_STATUS_SEVERE = 3
    }
}
