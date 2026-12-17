// Stand-in for the Android class of the same name, for extension code running on a desktop.
package android.os

import java.util.Locale

class LocaleList(private vararg val locales: Locale) {
    fun size(): Int = locales.size
    fun get(index: Int): Locale? = locales.getOrNull(index)
    fun isEmpty(): Boolean = locales.isEmpty()

    companion object {
        @JvmStatic fun getDefault(): LocaleList = LocaleList(Locale.getDefault())
        @JvmStatic fun getAdjustedDefault(): LocaleList = getDefault()
    }
}
