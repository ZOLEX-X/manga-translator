package io.github.zolexx.rawi.data

import android.app.Activity
import android.content.Context
import android.content.Intent
import io.github.zolexx.rawi.Rawi
import kotlinx.serialization.Serializable
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import kotlin.system.exitProcess

@Serializable
private data class PrefValue(val type: String, val value: String)

@Serializable
private data class BackupFile(
    val app: String = "Rawi",
    val version: Int = 1,
    val createdAt: Long,
    /** library.json as it was: saved series, lists, progress, history, stats. */
    val library: String,
    val settings: Map<String, PrefValue>,
    /** Hand-fixed translations and AI series memory, by path under filesDir. */
    val files: Map<String, String>,
    /** Packages of the extensions installed in Rawi, reinstalled from the repos on restore. */
    val extensions: List<String>,
)

/** One JSON file with everything worth keeping. API keys stay out of it. */
object Backup {
    private const val PREFS = "rawi"
    private val folders = listOf("corrections", "translate_memory")

    fun write(context: Context, out: OutputStream) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).all
            .filterKeys { !isSecret(it) }
            .mapNotNull { (key, value) ->
                val type = when (value) {
                    is String -> "string"
                    is Boolean -> "bool"
                    is Float -> "float"
                    is Int -> "int"
                    is Long -> "long"
                    else -> return@mapNotNull null
                }
                key to PrefValue(type, value.toString())
            }.toMap()
        val files = folders.flatMap { folder ->
            File(context.filesDir, folder).listFiles().orEmpty().filter { it.isFile }.map { "$folder/${it.name}" to it.readText() }
        }.toMap()
        val backup = BackupFile(
            createdAt = System.currentTimeMillis(),
            library = File(context.filesDir, "library.json").takeIf { it.exists() }?.readText() ?: "{}",
            settings = prefs,
            files = files,
            extensions = Rawi.extensions.installed.value.filter { it.isPrivate }.map { it.pkg },
        )
        out.bufferedWriter().use { it.write(Rawi.json.encodeToString(BackupFile.serializer(), backup)) }
    }

    /** Replaces the library and settings with the backup's; missing extensions install on the next start. */
    fun restore(context: Context, input: InputStream) {
        val backup = Rawi.json.decodeFromString(BackupFile.serializer(), input.bufferedReader().use { it.readText() })
        require(backup.app == "Rawi") { "This isn't a Rawi backup" }
        File(context.filesDir, "library.json").writeText(backup.library)
        for ((path, text) in backup.files) {
            val file = safeFile(context.filesDir, path) ?: continue
            file.parentFile?.mkdirs()
            file.writeText(text)
        }
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val editor = prefs.edit()
        prefs.all.keys.filterNot(::isSecret).forEach(editor::remove)
        for ((key, pref) in backup.settings) {
            if (isSecret(key)) continue
            when (pref.type) {
                "string" -> editor.putString(key, pref.value)
                "bool" -> editor.putBoolean(key, pref.value.toBoolean())
                "float" -> pref.value.toFloatOrNull()?.let { editor.putFloat(key, it) }
                "int" -> pref.value.toIntOrNull()?.let { editor.putInt(key, it) }
                "long" -> pref.value.toLongOrNull()?.let { editor.putLong(key, it) }
            }
        }
        val installed = Rawi.extensions.installed.value.map { it.pkg }.toSet()
        editor.putString("pending_extensions", backup.extensions.filter { it !in installed }.joinToString(","))
        editor.commit()
    }

    private fun isSecret(key: String) = key.startsWith("ai_key_") || key.startsWith("track_") || key == "sync_peers"

    /** The file for a backup [path], only inside the backup's own folders, so a crafted backup can't write elsewhere. */
    internal fun safeFile(filesDir: File, path: String): File? {
        val file = File(filesDir, path).canonicalFile
        return file.takeIf { folders.any { f -> file.path.startsWith(File(filesDir, f).canonicalPath + File.separator) } }
    }

    /** Starts Rawi fresh so every screen reads the restored data. */
    fun restart(activity: Activity) {
        val intent = activity.packageManager.getLaunchIntentForPackage(activity.packageName) ?: return
        activity.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        exitProcess(0)
    }
}
