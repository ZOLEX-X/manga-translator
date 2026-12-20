// Stand-in for the Android class of the same name, for extension code running on a desktop.
package android.content.res

class Configuration {
    @JvmField var uiMode = UI_MODE_TYPE_NORMAL or UI_MODE_NIGHT_NO
    @JvmField var orientation = ORIENTATION_LANDSCAPE

    companion object {
        const val UI_MODE_TYPE_NORMAL = 1
        const val UI_MODE_NIGHT_MASK = 0x30
        const val UI_MODE_NIGHT_NO = 0x10
        const val UI_MODE_NIGHT_YES = 0x20
        const val ORIENTATION_PORTRAIT = 1
        const val ORIENTATION_LANDSCAPE = 2
    }
}
