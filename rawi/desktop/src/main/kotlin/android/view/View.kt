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

    // Nothing is laid out on screen here; sizes stay as set.
    open val width: Int get() = right - left
    open val height: Int get() = bottom - top
    private var left = 0
    private var top = 0
    private var right = 0
    private var bottom = 0
    open fun layout(l: Int, t: Int, r: Int, b: Int) {
        left = l
        top = t
        right = r
        bottom = b
    }
    open fun measure(widthMeasureSpec: Int, heightMeasureSpec: Int) {}
    open var importantForAccessibility: Int = 0
    open var translationX: Float = 0f
    open var translationY: Float = 0f
    open var alpha: Float = 1f
    open var visibility: Int = 0
    open fun setBackgroundColor(color: Int) {}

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
    open fun addView(view: View?, params: LayoutParams?) {}

    open class LayoutParams(@JvmField var width: Int, @JvmField var height: Int) {
        companion object {
            const val MATCH_PARENT = -1
            const val WRAP_CONTENT = -2
        }
    }
}
