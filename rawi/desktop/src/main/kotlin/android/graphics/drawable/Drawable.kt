// Stand-in for the Android class of the same name, for extension code running on a desktop.
package android.graphics.drawable

abstract class Drawable

open class ColorDrawable @JvmOverloads constructor(open var color: Int = 0) : Drawable()
