package io.github.zolexx.rawi.ui

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.toComposeImageBitmap
import io.github.zolexx.rawi.Rawi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.jetbrains.skia.Image

// The desktop side of the Android app's ui/Platform.kt.

val rawiMarkImage by lazy {
    Image.makeFromEncoded(Rawi::class.java.getResourceAsStream("/rawi-mark.png")!!.readBytes()).toComposeImageBitmap()
}

@Composable
fun rawiMark(): Painter = remember { BitmapPainter(rawiMarkImage) }

/** There is no fingerprint check on the desktop: hidden lists just show. */
fun unlockHiddenLists(context: Context) {
    Rawi.library.showHidden.value = true
}

/** Looks for new chapters of every series in the library; unread counts update as it goes. */
fun checkForNewChapters(context: Context) {
    Rawi.scope.launch(Dispatchers.IO) {
        var found = 0
        for (manga in Rawi.library.saved) {
            val source = Rawi.extensions.source(manga.sourceId) ?: continue
            runCatching {
                val chapters = source.getMangaUpdate(manga.toSManga(), emptyList(), fetchDetails = false, fetchChapters = true).chapters()
                val known = Rawi.library.knownChapters(manga)?.toSet()
                if (known != null) found += chapters.count { it.url !in known }
                Rawi.library.setChapters(manga, chapters.map { it.url })
            }
        }
        Toasts.show(if (found > 0) "$found new chapter(s) in your library" else "No new chapters")
    }
}
