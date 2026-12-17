package eu.kanade.tachiyomi.network

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.mozilla.javascript.ConsString
import org.mozilla.javascript.Undefined

/** Runs JavaScript for extensions that need it. Part of the extension API. Desktop version: Rhino. */
@Suppress("UNUSED", "UNCHECKED_CAST")
class JavaScriptEngine(context: Context) {

    suspend fun <T> evaluate(script: String): T = withContext(Dispatchers.Default) {
        val cx = org.mozilla.javascript.Context.enter()
        try {
            cx.languageVersion = org.mozilla.javascript.Context.VERSION_ES6
            cx.setInterpretedMode(true)
            val result = cx.evaluateString(cx.initStandardObjects(), script, "script", 1, null)
            toKotlin(result) as T
        } finally {
            org.mozilla.javascript.Context.exit()
        }
    }

    // QuickJS on Android hands back plain strings, ints, doubles and booleans.
    private fun toKotlin(value: Any?): Any? = when (value) {
        null, is Undefined -> null
        is ConsString, is CharSequence -> value.toString()
        is Number -> value.toDouble().let { d -> if (d % 1.0 == 0.0 && d in Int.MIN_VALUE.toDouble()..Int.MAX_VALUE.toDouble()) d.toInt() else d }
        is org.mozilla.javascript.Wrapper -> value.unwrap()
        else -> org.mozilla.javascript.Context.jsToJava(value, Any::class.java)
    }
}
