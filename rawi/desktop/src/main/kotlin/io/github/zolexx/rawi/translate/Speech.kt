package io.github.zolexx.rawi.translate

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.future.await
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.util.Locale
import kotlin.math.roundToInt

/**
 * The computer's voice, for [readAloud]: Windows' own voices through PowerShell (speak.ps1).
 * Elsewhere espeak-ng, or the command in RAWI_SPEECH_CMD (given the text file), for testing.
 */
object Speech {
    private val windows = System.getProperty("os.name").startsWith("Windows")

    /** Speaks [lines] in [language] ("ar", "en"), returning when done; cancelling stops the voice. */
    suspend fun speak(lines: List<String>, language: String, rate: Float) = withContext(Dispatchers.IO) {
        val dir = File(System.getProperty("java.io.tmpdir"), "rawi-speech").apply { mkdirs() }
        val text = File.createTempFile("page", ".txt", dir)
        try {
            // A line break alone is no pause for some voices; a full stop is.
            text.writeText(lines.joinToString("\n") { if (it.last() in ".!?…؟،:\"'”") it else "$it." })
            val custom = System.getenv("RAWI_SPEECH_CMD")
            val command = when {
                custom != null -> listOf(custom, text.path)
                windows -> {
                    val script = File(dir, "speak.ps1")
                    Speech::class.java.getResourceAsStream("/speak.ps1")!!.use { input -> script.outputStream().use { input.copyTo(it) } }
                    listOf(
                        "powershell.exe", "-NoProfile", "-NonInteractive", "-ExecutionPolicy", "Bypass",
                        "-File", script.path, text.path, language, String.format(Locale.ROOT, "%.2f", rate),
                    )
                }
                else -> listOf("espeak-ng", "-v", language, "-s", "${(170 * rate).roundToInt()}", "-f", text.path)
            }
            val process = try {
                ProcessBuilder(command).redirectErrorStream(true).start()
            } catch (e: IOException) {
                throw SpeechException(if (windows) "Couldn't start Windows PowerShell for read aloud" else "Read aloud needs espeak-ng on this computer")
            }
            val code = try {
                process.onExit().await().exitValue()
            } finally {
                if (process.isAlive) process.destroyForcibly()
            }
            if (code == 3) {
                val name = Locale.forLanguageTag(language).getDisplayLanguage(Locale.ENGLISH)
                throw SpeechException(
                    "Windows has no $name voice. Add $name in Windows Settings, Time & language, Language & region, " +
                        "with its speech option, then try again.",
                )
            }
            if (code != 0) {
                val why = process.inputStream.bufferedReader().readText().lines().lastOrNull { it.isNotBlank() }?.trim()
                throw SpeechException("Read aloud stopped" + (why?.let { ": $it" } ?: " (code $code)"))
            }
        } finally {
            text.delete()
        }
    }
}
