package io.github.zolexx.rawi.desktop

import android.content.SharedPreferences
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.Cookie
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/** What sites see Rawi as. A desktop browser, so sites send their full desktop pages. */
const val DEFAULT_USER_AGENT =
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/142.0.0.0 Safari/537.36"

/** The folder Rawi.exe is in, which holds the runtime, app and ocr folders; null when run from a build. */
val rawiHome: String? get() = System.getProperty("rawi.home")

/** Where Rawi keeps its files: %APPDATA%\Rawi on Windows, ~/.rawi elsewhere. */
val dataDir: File by lazy {
    System.getProperty("rawi.data")?.let(::File)
        ?: System.getenv("APPDATA")?.let { File(it, "Rawi") }
        ?: File(System.getProperty("user.home"), ".rawi")
}

/** SharedPreferences kept in a JSON file, written on every change. */
class JsonPreferences(private val file: File) : SharedPreferences {
    private val values = ConcurrentHashMap<String, Any>()
    private val listeners = mutableSetOf<SharedPreferences.OnSharedPreferenceChangeListener>()

    init {
        runCatching {
            Json.parseToJsonElement(file.readText()).jsonObject.forEach { (key, entry) ->
                val o = entry.jsonObject
                val v = o["v"]!!
                values[key] = when (o["t"]!!.jsonPrimitive.content) {
                    "s" -> v.jsonPrimitive.content
                    "i" -> v.jsonPrimitive.content.toInt()
                    "l" -> v.jsonPrimitive.content.toLong()
                    "f" -> v.jsonPrimitive.content.toFloat()
                    "b" -> v.jsonPrimitive.booleanOrNull ?: false
                    else -> v.jsonArray.mapNotNull { it.jsonPrimitive.contentOrNull }.toSet()
                }
            }
        }
    }

    @Synchronized
    private fun save() {
        val json = buildJsonObject {
            values.forEach { (key, v) ->
                put(
                    key,
                    buildJsonObject {
                        when (v) {
                            is String -> { put("t", "s"); put("v", v) }
                            is Int -> { put("t", "i"); put("v", v) }
                            is Long -> { put("t", "l"); put("v", v) }
                            is Float -> { put("t", "f"); put("v", v) }
                            is Boolean -> { put("t", "b"); put("v", v) }
                            is Set<*> -> { put("t", "set"); put("v", JsonArray(v.map { JsonPrimitive(it.toString()) })) }
                        }
                    },
                )
            }
        }
        file.parentFile?.mkdirs()
        val tmp = File(file.path + ".tmp")
        tmp.writeText(json.toString())
        if (!tmp.renameTo(file)) {
            file.delete()
            tmp.renameTo(file)
        }
    }

    override fun getAll(): Map<String, *> = HashMap(values)
    override fun getString(key: String, defValue: String?): String? = values[key] as? String ?: defValue
    @Suppress("UNCHECKED_CAST")
    override fun getStringSet(key: String, defValues: Set<String>?): Set<String>? = values[key] as? Set<String> ?: defValues
    override fun getInt(key: String, defValue: Int): Int = (values[key] as? Number)?.toInt() ?: defValue
    override fun getLong(key: String, defValue: Long): Long = (values[key] as? Number)?.toLong() ?: defValue
    override fun getFloat(key: String, defValue: Float): Float = (values[key] as? Number)?.toFloat() ?: defValue
    override fun getBoolean(key: String, defValue: Boolean): Boolean = values[key] as? Boolean ?: defValue
    override fun contains(key: String): Boolean = values.containsKey(key)
    override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) {
        synchronized(listeners) { listeners += listener }
    }
    override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) {
        synchronized(listeners) { listeners -= listener }
    }

    override fun edit(): SharedPreferences.Editor = object : SharedPreferences.Editor {
        private val changes = mutableMapOf<String, Any?>()
        private var clear = false
        override fun putString(key: String, value: String?) = apply { changes[key] = value }
        override fun putStringSet(key: String, values: Set<String>?) = apply { changes[key] = values?.toSet() }
        override fun putInt(key: String, value: Int) = apply { changes[key] = value }
        override fun putLong(key: String, value: Long) = apply { changes[key] = value }
        override fun putFloat(key: String, value: Float) = apply { changes[key] = value }
        override fun putBoolean(key: String, value: Boolean) = apply { changes[key] = value }
        override fun remove(key: String) = apply { changes[key] = null }
        override fun clear() = apply { clear = true }
        override fun commit(): Boolean {
            if (clear) values.clear()
            changes.forEach { (k, v) -> if (v == null) values.remove(k) else values[k] = v }
            runCatching { save() }
            val all = synchronized(listeners) { listeners.toList() }
            changes.keys.forEach { key -> all.forEach { it.onSharedPreferenceChanged(this@JsonPreferences, key) } }
            return true
        }
        override fun apply() {
            commit()
        }
    }
}

/** The cookie store shared by the HTTP client and extensions, saved between runs. */
object Cookies {
    private val file get() = File(dataDir, "cookies.json")
    private val cookies = ConcurrentHashMap<String, Cookie>()
    private var loaded = false

    private fun key(c: Cookie) = "${c.domain}|${c.path}|${c.name}"

    @Synchronized
    private fun load() {
        if (loaded) return
        loaded = true
        runCatching {
            Json.parseToJsonElement(file.readText()).jsonArray.forEach { e ->
                val o = e.jsonObject
                val url = o["url"]!!.jsonPrimitive.content.toHttpUrlOrNull() ?: return@forEach
                Cookie.parse(url, o["cookie"]!!.jsonPrimitive.content)?.let { cookies[key(it)] = it }
            }
        }
    }

    fun set(url: String, header: String) {
        load()
        val httpUrl = url.toHttpUrlOrNull() ?: return
        val cookie = Cookie.parse(httpUrl, header) ?: return
        if (cookie.expiresAt < System.currentTimeMillis()) cookies.remove(key(cookie)) else cookies[key(cookie)] = cookie
    }

    fun header(url: String): String? {
        load()
        val httpUrl = url.toHttpUrlOrNull() ?: return null
        val now = System.currentTimeMillis()
        cookies.values.removeIf { it.expiresAt < now }
        return cookies.values.filter { it.matches(httpUrl) }.joinToString("; ") { "${it.name}=${it.value}" }.ifEmpty { null }
    }

    fun clear() {
        cookies.clear()
        save()
    }

    @Synchronized
    fun save() {
        load()
        val list = JsonArray(
            cookies.values.filter { it.persistent }.map { c ->
                buildJsonObject {
                    put("url", "https://${c.domain}${c.path}")
                    put("cookie", c.toString())
                }
            },
        )
        file.parentFile?.mkdirs()
        file.writeText(list.toString())
    }
}
