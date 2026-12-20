// Stand-in for the Android class of the same name, for extension code running on a desktop.
package android.content

interface DialogInterface {
    fun cancel()
    fun dismiss()

    fun interface OnCancelListener {
        fun onCancel(dialog: DialogInterface)
    }

    fun interface OnDismissListener {
        fun onDismiss(dialog: DialogInterface)
    }
}
