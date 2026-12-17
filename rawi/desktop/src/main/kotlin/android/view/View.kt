// Stand-in for the Android class of the same name, for extension code running on a desktop.
package android.view

import android.content.Context

open class View(val context: Context?) {
    open var isEnabled: Boolean = true
    open val rootView: View get() = this
    open val parent: ViewParent? get() = null
    open var layoutParams: ViewGroup.LayoutParams? = null
    open fun <T : View> findViewById(id: Int): T? = null
    open fun post(action: Runnable): Boolean = true.also { action.run() }

    object MeasureSpec {
        const val EXACTLY = 1 shl 30
        const val UNSPECIFIED = 0

        @JvmStatic fun makeMeasureSpec(size: Int, mode: Int): Int = size or mode
    }
}

interface ViewParent

open class ViewGroup(context: Context?) : View(context), ViewParent {
    open fun removeView(view: View?) {}
    open fun addView(view: View?) {}

    open class LayoutParams(@JvmField var width: Int, @JvmField var height: Int) {
        companion object {
            const val MATCH_PARENT = -1
            const val WRAP_CONTENT = -2
        }
    }
}
