// Stand-in for the Android class of the same name, for extension code running on a desktop.
package android.widget

import android.content.Context
import android.text.TextWatcher
import android.view.View

open class TextView(context: Context?) : View(context) {
    open var text: CharSequence? = null
    open var hint: CharSequence? = null
    open var error: CharSequence? = null
    open fun addTextChangedListener(watcher: TextWatcher?) {}
    open fun removeTextChangedListener(watcher: TextWatcher?) {}
    open fun setHorizontallyScrolling(whether: Boolean) {}
}

open class EditText(context: Context?) : TextView(context) {
    open fun selectAll() {}
    open fun setSelection(index: Int) {}
}

open class Button(context: Context?) : TextView(context)

open class FrameLayout(context: Context?) : android.view.ViewGroup(context) {
    open class LayoutParams @JvmOverloads constructor(width: Int, height: Int, @JvmField var gravity: Int = -1) :
        android.view.ViewGroup.LayoutParams(width, height)
}

class Toast private constructor(private val text: CharSequence?) {
    fun show() {
        io.github.zolexx.rawi.ui.Toasts.show(text?.toString().orEmpty())
    }

    companion object {
        const val LENGTH_SHORT = 0
        const val LENGTH_LONG = 1

        @JvmStatic
        fun makeText(context: Context?, text: CharSequence?, duration: Int): Toast = Toast(text)
    }
}
