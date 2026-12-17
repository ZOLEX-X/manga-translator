// Stand-in for the Android class of the same name, for extension code running on a desktop.
package android.content

import android.net.Uri

open class Intent() {
    var action: String? = null
    var data: Uri? = null
    private val extras = HashMap<String, Any?>()

    constructor(action: String?) : this() {
        this.action = action
    }

    constructor(action: String?, uri: Uri?) : this(action) {
        data = uri
    }

    fun addFlags(flags: Int): Intent = this
    fun setFlags(flags: Int): Intent = this
    fun putExtra(name: String, value: String?): Intent = apply { extras[name] = value }
    fun putExtra(name: String, value: Int): Intent = apply { extras[name] = value }
    fun putExtra(name: String, value: Boolean): Intent = apply { extras[name] = value }
    fun getStringExtra(name: String): String? = extras[name] as? String

    companion object {
        const val ACTION_VIEW = "android.intent.action.VIEW"
        const val ACTION_MAIN = "android.intent.action.MAIN"
        const val ACTION_SEARCH = "android.intent.action.SEARCH"
        const val FLAG_ACTIVITY_NEW_TASK = 0x10000000
        const val FLAG_ACTIVITY_CLEAR_TASK = 0x00008000
    }
}

open class ActivityNotFoundException(message: String? = null) : RuntimeException(message)
