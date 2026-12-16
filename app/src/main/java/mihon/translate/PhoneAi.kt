package mihon.translate

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import androidx.core.content.getSystemService
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Content
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.ThinkingConfig
import eu.kanade.tachiyomi.util.system.toast
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import logcat.LogPriority
import mihon.app.di.appGraph
import tachiyomi.core.common.util.system.logcat
import java.io.File

/** Google's Gemma 4 E2B model, downloaded once through the system downloader so it resumes and shows progress. */
object PhoneAiModel {

    private const val FILE_NAME = "gemma-4-E2B-it.litertlm"
    private const val URL = "https://huggingface.co/litert-community/gemma-4-E2B-it-litert-lm/resolve/main/$FILE_NAME"

    sealed interface State {
        data object Missing : State
        data class Downloading(val percent: Int) : State
        data object Failed : State
        data object Ready : State
    }

    fun file(context: Context): File = File(context.getExternalFilesDir(null), FILE_NAME)

    fun state(context: Context): State {
        val downloadId = context.appGraph.readerPreferences.translatePhoneAiDownload.get()
        val manager = context.getSystemService<DownloadManager>()
        if (downloadId != -1L && manager != null) {
            manager.query(DownloadManager.Query().setFilterById(downloadId)).use { row ->
                if (row.moveToFirst()) {
                    when (row.getInt(row.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))) {
                        DownloadManager.STATUS_SUCCESSFUL -> Unit
                        DownloadManager.STATUS_FAILED -> return State.Failed
                        else -> {
                            val done = row.getLong(
                                row.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR),
                            )
                            val total = row.getLong(row.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES))
                            return State.Downloading(if (total > 0) (done * 100 / total).toInt() else 0)
                        }
                    }
                }
            }
        }
        return if (file(context).exists()) State.Ready else State.Missing
    }

    fun download(context: Context) {
        val manager = context.getSystemService<DownloadManager>() ?: return
        file(context).delete()
        val request = DownloadManager.Request(Uri.parse(URL))
            .setTitle("Tarjim offline AI")
            .setDescription("Gemma 4, about 2.6 GB")
            .setDestinationInExternalFilesDir(context, null, FILE_NAME)
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
        context.appGraph.readerPreferences.translatePhoneAiDownload.set(manager.enqueue(request))
    }

    suspend fun delete(context: Context) {
        PhoneAiEngine.close()
        val prefs = context.appGraph.readerPreferences
        val downloadId = prefs.translatePhoneAiDownload.get()
        if (downloadId != -1L) context.getSystemService<DownloadManager>()?.remove(downloadId)
        prefs.translatePhoneAiDownload.set(-1)
        file(context).delete()
    }
}

/**
 * Translates a page with the model on the phone, with the same prompt, glossary and story memory as
 * the online AI, so it also reads the bubble pictures to fix OCR mistakes and skips sound effects.
 */
class PhoneAiTranslator(
    private val context: Context,
    private val targetName: String,
    private val memory: SeriesMemory?,
    private val userGlossary: Map<String, String>,
) : PageTextTranslator {

    override val wantsImages: Boolean get() = true

    override suspend fun translate(bubbles: List<BubbleInput>, from: String, to: String): List<String?> {
        val texts = bubbles.map { it.text }
        val prompt = AiPrompt.user(texts, memory?.glossary.orEmpty() + userGlossary, memory?.recentLines.orEmpty())
        val answer = PhoneAiEngine.ask(context, AiPrompt.system(targetName), prompt, bubbles.map { it.image })
        val result = AiPrompt.parse(answer, bubbles.size)
        memory?.learn(result.glossary, texts.zip(result.translations))
        return result.translations
    }
}

/** One loaded model for the whole app; the phone runs one page at a time. */
private object PhoneAiEngine {

    // Each picture costs a few hundred tokens of the context, so only the first bubbles of a busy page get one.
    private const val MAX_IMAGES = 6
    private const val MAX_TOKENS = 4096
    private const val MAX_OUTPUT_TOKENS = 1024

    private val mutex = Mutex()

    // shortcut: the model stays loaded (about 0.7 GB) until the app closes; free it when idle if phones run short.
    private var engine: Engine? = null

    // Cleared when the model fails on pictures, so later pages send text only.
    private var picturesWork = true

    suspend fun ask(context: Context, system: String, prompt: String, images: List<ByteArray?>): String =
        mutex.withLock {
            withContext(Dispatchers.Default) {
                val loaded = engine ?: load(context).also { engine = it }
                if (picturesWork && images.any { it != null }) {
                    try {
                        return@withContext send(loaded, system, prompt, images)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        logcat(LogPriority.WARN, e) { "On-phone AI failed with pictures, sending text only" }
                        picturesWork = false
                    }
                }
                send(loaded, system, prompt, emptyList())
            }
        }

    suspend fun close() = mutex.withLock {
        engine?.close()
        engine = null
    }

    private suspend fun load(context: Context): Engine {
        val model = PhoneAiModel.file(context)
        check(PhoneAiModel.state(context) == PhoneAiModel.State.Ready) { "The offline AI isn't downloaded yet" }
        withContext(Dispatchers.Main) { context.toast("Loading the offline AI, the first page takes a little longer") }
        // The GPU is several times faster; phones without a usable GPU driver run it on the CPU.
        return try {
            start(context, model, Backend.GPU())
        } catch (e: Exception) {
            logcat(LogPriority.WARN, e) { "On-phone AI can't use the GPU, using the CPU" }
            start(context, model, Backend.CPU())
        }
    }

    private fun start(context: Context, model: File, backend: Backend): Engine {
        val config = EngineConfig(
            modelPath = model.absolutePath,
            backend = backend,
            visionBackend = backend,
            maxNumTokens = MAX_TOKENS,
            maxNumImages = MAX_IMAGES,
            cacheDir = context.cacheDir.absolutePath,
        )
        return Engine(config).apply { initialize() }
    }

    private fun send(engine: Engine, system: String, prompt: String, images: List<ByteArray?>): String {
        val parts = buildList {
            images.withIndex()
                .mapNotNull { (index, image) -> image?.let { index to it } }
                .take(MAX_IMAGES)
                .forEach { (index, image) ->
                    add(Content.Text("Picture of bubble ${index + 1}:"))
                    add(Content.ImageBytes(image))
                }
            add(Content.Text(prompt))
        }
        val config = ConversationConfig(
            systemInstruction = Contents.of(system),
            thinkingConfig = ThinkingConfig(enableThinking = false),
            maxOutputToken = MAX_OUTPUT_TOKENS,
        )
        return engine.createConversation(config).use { conversation ->
            val reply = conversation.sendMessage(Contents.of(parts))
            reply.contents.contents.filterIsInstance<Content.Text>().joinToString("") { it.text }
        }
    }
}
