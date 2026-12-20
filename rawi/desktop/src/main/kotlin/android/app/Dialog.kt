// Stand-in for the Android class of the same name, for extension code running on a desktop.
package android.app

import android.content.Context
import android.content.DialogInterface
import android.view.View
import android.view.Window

/** Never shown: the only dialogs extensions open hold a WebView, which can't be made here. */
open class Dialog @JvmOverloads constructor(val context: Context, themeResId: Int = 0) : DialogInterface {
    private var onCancel: DialogInterface.OnCancelListener? = null
    private var onDismiss: DialogInterface.OnDismissListener? = null
    open val window: Window? = Window()
    open val isShowing: Boolean get() = false
    open fun setContentView(view: View) {}
    open fun setOnCancelListener(listener: DialogInterface.OnCancelListener?) { onCancel = listener }
    open fun setOnDismissListener(listener: DialogInterface.OnDismissListener?) { onDismiss = listener }
    open fun setCancelable(flag: Boolean) {}
    open fun show() {}
    override fun cancel() {
        onCancel?.onCancel(this)
        dismiss()
    }
    override fun dismiss() {
        onDismiss?.onDismiss(this)
    }
}
