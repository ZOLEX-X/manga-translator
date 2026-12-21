package io.github.zolexx.rawi.translate

import io.github.zolexx.rawi.Rawi
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first

/** Why read aloud can't go on, worded for the reader. */
class SpeechException(message: String) : Exception(message)

/**
 * Reads the translated lines of the open chapter aloud with the platform's voice ([Speech]),
 * from page [start] on, page after page while the setting is on. [onPage] moves the reader to
 * the page being read. Returns at the end of the chapter; cancel it to stop.
 */
suspend fun readAloud(translator: ChapterTranslator, start: Int, count: Int, onPage: (Int) -> Unit) {
    val s = Rawi.settings
    var page = start
    while (page in 0 until count) {
        onPage(page)
        translator.focus = page
        // Waits for the page's translation; a page that couldn't be translated is skipped.
        combine(translator.ready, translator.status) { ready, _ -> page in ready || translator.hasFailed(page) }.first { it }
        val lines = translator.lines(page).orEmpty().map { it.translation.trim() }.filter { it.isNotEmpty() }
        if (lines.isNotEmpty()) Speech.speak(lines, s.translateTarget.get().code, s.readAloudSpeed.get())
        if (!s.readAloudNext.get()) return
        page++
    }
}
