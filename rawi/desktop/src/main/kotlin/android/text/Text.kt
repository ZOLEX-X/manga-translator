// Stand-in for the Android class of the same name, for extension code running on a desktop.
package android.text

interface Editable : CharSequence

interface TextWatcher {
    fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int)
    fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int)
    fun afterTextChanged(s: Editable?)
}
