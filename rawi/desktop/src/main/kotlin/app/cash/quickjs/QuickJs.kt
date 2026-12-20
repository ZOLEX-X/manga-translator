package app.cash.quickjs

import org.mozilla.javascript.ConsString
import org.mozilla.javascript.Context
import org.mozilla.javascript.NativeArray
import org.mozilla.javascript.RhinoException
import org.mozilla.javascript.Scriptable
import org.mozilla.javascript.Undefined
import org.mozilla.javascript.Wrapper
import java.io.Closeable

/** Stand-in for the QuickJS library some extensions bundle on Android. Desktop version: Rhino. */
class QuickJsException(message: String?) : RuntimeException(message)

@Suppress("UNUSED")
class QuickJs private constructor() : Closeable {
    private var scope: Scriptable? = null

    fun evaluate(script: String): Any? = evaluate(script, "?")

    fun evaluate(script: String, fileName: String): Any? {
        val cx = Context.enter()
        try {
            cx.languageVersion = Context.VERSION_ES6
            cx.setInterpretedMode(true) // big obfuscated scripts overflow the JVM method size limit when compiled
            val s = scope ?: cx.initStandardObjects().also { scope = it }
            return toJava(cx.evaluateString(s, script, fileName, 1, null))
        } catch (e: RhinoException) {
            throw QuickJsException(e.details())
        } finally {
            Context.exit()
        }
    }

    override fun close() { scope = null }

    // QuickJS hands back String, Integer, Double, Boolean, null, or Object[] for arrays.
    private fun toJava(value: Any?): Any? = when (value) {
        null, is Undefined -> null
        is ConsString, is CharSequence -> value.toString()
        is Boolean -> value
        is Number -> value.toDouble().let { d -> if (d % 1.0 == 0.0 && d in Int.MIN_VALUE.toDouble()..Int.MAX_VALUE.toDouble()) d.toInt() else d }
        is NativeArray -> Array(value.length.toInt()) { toJava(value.get(it, value)) }
        is Wrapper -> value.unwrap()
        else -> null
    }

    companion object {
        @JvmStatic fun create(): QuickJs = QuickJs()
    }
}
