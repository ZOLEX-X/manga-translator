// Stand-in for the Android class of the same name, for extension code running on a desktop.
package android.view

import android.graphics.drawable.Drawable

/** The window of a dialog that is never shown; settings are kept and ignored. */
open class Window {
    open var attributes: WindowManager.LayoutParams = WindowManager.LayoutParams()
    open fun addFlags(flags: Int) {}
    open fun clearFlags(flags: Int) {}
    open fun setBackgroundDrawable(drawable: Drawable?) {}
    open fun setDimAmount(amount: Float) {}
    open fun setLayout(width: Int, height: Int) {}
}

interface WindowManager {
    open class LayoutParams : ViewGroup.LayoutParams(MATCH_PARENT, MATCH_PARENT) {
        @JvmField var alpha = 1f
        @JvmField var dimAmount = 1f
        @JvmField var flags = 0

        companion object {
            const val FLAG_DIM_BEHIND = 0x2
            const val FLAG_NOT_TOUCHABLE = 0x10
            const val FLAG_NOT_FOCUSABLE = 0x8
        }
    }
}
