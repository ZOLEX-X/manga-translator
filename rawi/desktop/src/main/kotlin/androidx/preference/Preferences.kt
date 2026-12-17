// Stand-in for the Android class of the same name, for extension code running on a desktop.
package androidx.preference

import android.content.Context
import android.content.SharedPreferences
import android.widget.EditText

/**
 * Source settings as extensions describe them. Rawi reads the list to show its own settings screen;
 * values live in the source's SharedPreferences, as on Android.
 */
open class Preference(val context: Context) {
    var key: String? = null
    var title: CharSequence? = null
    var summary: CharSequence? = null
    var isVisible: Boolean = true
    var isEnabled: Boolean = true
    var isPersistent: Boolean = true
    var isIconSpaceReserved: Boolean = false
    private var default: Any? = null
    val defaultValue: Any? get() = default
    var sharedPreferences: SharedPreferences? = null
        internal set
    var onPreferenceChangeListener: OnPreferenceChangeListener? = null
    var onPreferenceClickListener: OnPreferenceClickListener? = null

    fun setDefaultValue(value: Any?) {
        default = value
    }

    fun setTitle(resId: Int) {}
    fun setSummary(resId: Int) {}
    fun callChangeListener(newValue: Any?): Boolean = onPreferenceChangeListener?.onPreferenceChange(this, newValue) ?: true

    fun interface OnPreferenceChangeListener {
        fun onPreferenceChange(preference: Preference, newValue: Any?): Boolean
    }

    fun interface OnPreferenceClickListener {
        fun onPreferenceClick(preference: Preference): Boolean
    }
}

open class PreferenceGroup(context: Context) : Preference(context) {
    val preferences = mutableListOf<Preference>()
    val preferenceCount: Int get() = preferences.size

    open fun addPreference(preference: Preference): Boolean {
        preference.sharedPreferences = sharedPreferences
        return preferences.add(preference)
    }

    fun getPreference(index: Int): Preference = preferences[index]
    fun removePreference(preference: Preference): Boolean = preferences.remove(preference)
    fun removeAll() = preferences.clear()
    fun <T : Preference> findPreference(key: CharSequence): T? {
        @Suppress("UNCHECKED_CAST")
        return preferences.firstOrNull { it.key == key.toString() } as T?
    }
}

class PreferenceScreen(context: Context, prefs: SharedPreferences) : PreferenceGroup(context) {
    init {
        sharedPreferences = prefs
    }
}

open class PreferenceCategory(context: Context) : PreferenceGroup(context)

abstract class DialogPreference(context: Context) : Preference(context) {
    var dialogTitle: CharSequence? = null
    var dialogMessage: CharSequence? = null
    var positiveButtonText: CharSequence? = null
    var negativeButtonText: CharSequence? = null
}

open class EditTextPreference(context: Context) : DialogPreference(context) {
    var text: String?
        get() = sharedPreferences?.getString(key.orEmpty(), defaultValue as? String) ?: defaultValue as? String
        set(value) {
            sharedPreferences?.edit()?.putString(key.orEmpty(), value)?.apply()
        }
    var onBindEditTextListener: OnBindEditTextListener? = null

    fun interface OnBindEditTextListener {
        fun onBindEditText(editText: EditText)
    }
}

open class ListPreference(context: Context) : DialogPreference(context) {
    var entries: Array<CharSequence> = emptyArray()
    var entryValues: Array<CharSequence> = emptyArray()
    var value: String?
        get() = sharedPreferences?.getString(key.orEmpty(), defaultValue as? String) ?: defaultValue as? String
        set(v) {
            sharedPreferences?.edit()?.putString(key.orEmpty(), v)?.apply()
        }
    val entry: CharSequence? get() = findIndexOfValue(value).takeIf { it >= 0 }?.let { entries.getOrNull(it) }

    fun findIndexOfValue(value: String?): Int = entryValues.indexOfFirst { it.toString() == value }
    fun setValueIndex(index: Int) {
        value = entryValues[index].toString()
    }
}

open class MultiSelectListPreference(context: Context) : DialogPreference(context) {
    var entries: Array<CharSequence> = emptyArray()
    var entryValues: Array<CharSequence> = emptyArray()
    var values: Set<String>
        @Suppress("UNCHECKED_CAST")
        get() = sharedPreferences?.getStringSet(key.orEmpty(), defaultValue as? Set<String>) ?: (defaultValue as? Set<String>).orEmpty()
        set(v) {
            sharedPreferences?.edit()?.putStringSet(key.orEmpty(), v)?.apply()
        }
}

abstract class TwoStatePreference(context: Context) : Preference(context) {
    var isChecked: Boolean
        get() = sharedPreferences?.getBoolean(key.orEmpty(), defaultValue as? Boolean ?: false) ?: (defaultValue as? Boolean ?: false)
        set(v) {
            sharedPreferences?.edit()?.putBoolean(key.orEmpty(), v)?.apply()
        }
    var summaryOn: CharSequence? = null
    var summaryOff: CharSequence? = null
}

open class SwitchPreferenceCompat(context: Context) : TwoStatePreference(context)

open class SwitchPreference(context: Context) : TwoStatePreference(context)

open class CheckBoxPreference(context: Context) : TwoStatePreference(context)

object PreferenceManager {
    @JvmStatic
    fun getDefaultSharedPreferences(context: Context): SharedPreferences =
        context.getSharedPreferences(context.packageName + "_preferences", Context.MODE_PRIVATE)
}
