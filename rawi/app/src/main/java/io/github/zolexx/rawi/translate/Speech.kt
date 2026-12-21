package io.github.zolexx.rawi.translate

import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import io.github.zolexx.rawi.Rawi
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** The phone's text-to-speech voice, for [readAloud]. */
object Speech {
    // Touched only on the main thread.
    private var engine: CompletableDeferred<TextToSpeech>? = null

    private suspend fun engine(): TextToSpeech = withContext(Dispatchers.Main) {
        engine ?: CompletableDeferred<TextToSpeech>().also { ready ->
            engine = ready
            lateinit var tts: TextToSpeech
            tts = TextToSpeech(Rawi.app) { status ->
                if (status == TextToSpeech.SUCCESS) {
                    ready.complete(tts)
                } else {
                    engine = null
                    ready.completeExceptionally(
                        SpeechException("This phone has no text-to-speech voice. Install Speech Services by Google from the Play Store."),
                    )
                }
            }
        }
    }.await()

    /** Speaks [lines] one after another in [language] ("ar", "en"), returning when the last is done. */
    suspend fun speak(lines: List<String>, language: String, rate: Float) {
        val tts = engine()
        val locale = Locale.forLanguageTag(language)
        val result = tts.setLanguage(locale)
        if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
            throw SpeechException(
                "No ${locale.getDisplayLanguage(Locale.ENGLISH)} voice on this phone. Add one in Android settings, " +
                    "Text-to-speech output, then the engine's settings.",
            )
        }
        tts.setSpeechRate(rate)
        val batch = System.nanoTime().toString()
        val last = "$batch-${lines.lastIndex}"
        suspendCancellableCoroutine { cont ->
            tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String) = Unit

                override fun onDone(utteranceId: String) {
                    if (utteranceId == last && cont.isActive) cont.resume(Unit)
                }

                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String) {
                    if (utteranceId.startsWith(batch) && cont.isActive) {
                        cont.resumeWithException(SpeechException("The phone's voice stopped with an error"))
                    }
                }
            })
            lines.forEachIndexed { i, line ->
                tts.speak(line, if (i == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD, null, "$batch-$i")
            }
            cont.invokeOnCancellation { tts.stop() }
        }
    }
}
