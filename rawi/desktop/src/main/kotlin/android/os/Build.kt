// Stand-in for the Android class of the same name, for extension code running on a desktop.
package android.os

object Build {
    @JvmField val MODEL: String = "Desktop"
    @JvmField val MANUFACTURER: String = "Rawi"
    @JvmField val BRAND: String = "Rawi"
    @JvmField val DEVICE: String = "desktop"
    @JvmField val PRODUCT: String = "desktop"
    @JvmField val FINGERPRINT: String = "rawi/desktop/desktop:14/desktop/1:user/release-keys"

    object VERSION {
        @JvmField val SDK_INT: Int = 34
        @JvmField val RELEASE: String = "14"
    }

    object VERSION_CODES {
        const val O = 26
        const val P = 28
        const val Q = 29
        const val R = 30
        const val S = 31
        const val TIRAMISU = 33
        const val UPSIDE_DOWN_CAKE = 34
    }
}
