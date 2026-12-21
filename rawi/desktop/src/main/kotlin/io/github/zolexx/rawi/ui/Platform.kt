package io.github.zolexx.rawi.ui

import android.content.Context
import androidx.compose.foundation.HorizontalScrollbar
import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.foundation.layout.width
import io.github.zolexx.rawi.data.COVER_SIZES
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.toComposeImageBitmap
import io.github.zolexx.rawi.Rawi
import io.github.zolexx.rawi.data.SeriesNews
import io.github.zolexx.rawi.data.checkLibraryUpdates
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
    Rawi.scope.launch(Dispatchers.IO) { Toasts.show(newsText(checkLibraryUpdates(pauseMs = 0)) ?: "No new chapters") }
}

/** What a library check found, for a toast; null when nothing is new. */
internal fun newsText(news: List<SeriesNews>): String? {
    val count = news.sumOf { it.chapters.size }
    if (count == 0) return null
    val downloading = if (Rawi.settings.autoDownload.get()) ", downloading them" else ""
    return if (news.size == 1) "${news[0].title}: $count new chapter(s)$downloading" else "$count new chapters in ${news.size} series$downloading"
}

@Composable
fun ScrollBox(state: LazyListState, modifier: Modifier = Modifier, content: @Composable () -> Unit) = Box(modifier) {
    content()
    // matchParentSize: the bar is as tall as the list, so a short list in a dialog stays short.
    Box(Modifier.matchParentSize()) {
        VerticalScrollbar(rememberScrollbarAdapter(state), Modifier.align(Alignment.CenterEnd).fillMaxHeight())
    }
}

@Composable
fun ScrollBox(state: LazyGridState, modifier: Modifier = Modifier, content: @Composable () -> Unit) = Box(modifier) {
    content()
    // matchParentSize: the bar is as tall as the list, so a short list in a dialog stays short.
    Box(Modifier.matchParentSize()) {
        VerticalScrollbar(rememberScrollbarAdapter(state), Modifier.align(Alignment.CenterEnd).fillMaxHeight())
    }
}

/** A sideways list with a scroll bar under it; the mouse wheel turns it too, which a mouse can't do by itself. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun SideRow(
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    spacing: Dp = 8.dp,
    content: LazyListScope.() -> Unit,
) {
    val state = rememberLazyListState()
    val scope = rememberCoroutineScope()
    Column(modifier) {
        LazyRow(
            Modifier.onPointerEvent(PointerEventType.Scroll) { event ->
                val change = event.changes.firstOrNull() ?: return@onPointerEvent
                if (change.isConsumed) return@onPointerEvent
                val delta = change.scrollDelta.let { if (it.x != 0f) it.x else it.y } * 80.dp.toPx()
                // At either end the wheel goes back to scrolling the page.
                if (delta > 0 && state.canScrollForward || delta < 0 && state.canScrollBackward) {
                    scope.launch { state.scrollBy(delta) }
                    change.consume()
                }
            },
            state = state,
            contentPadding = contentPadding,
            horizontalArrangement = Arrangement.spacedBy(spacing),
            content = content,
        )
        if (state.canScrollForward || state.canScrollBackward) {
            HorizontalScrollbar(rememberScrollbarAdapter(state), Modifier.fillMaxWidth().padding(horizontal = 12.dp))
        }
    }
}

/** A small slider in the top bar: drag left for small covers (more on screen), right for big ones. */
@Composable
fun CoverSizeControl() {
    val size by Rawi.settings.coverSize.state.collectAsState()
    androidx.compose.foundation.layout.Row(verticalAlignment = Alignment.CenterVertically) {
        androidx.compose.material3.Text("Cover size", style = androidx.compose.material3.MaterialTheme.typography.labelMedium)
        androidx.compose.material3.Slider(
            value = size,
            onValueChange = { Rawi.settings.coverSize.set(it) },
            modifier = Modifier.width(160.dp).padding(horizontal = 8.dp),
            valueRange = COVER_SIZES,
        )
    }
}

/** A source's settings screen, filled in by its extension; values go to the source's own preferences. */
fun sourcePreferenceScreen(context: Context, source: eu.kanade.tachiyomi.source.ConfigurableSource): androidx.preference.PreferenceScreen =
    androidx.preference.PreferenceScreen(context, source.getSourcePreferences()).also(source::setupPreferenceScreen)

/** This computer's name, shown on the other device after a sync. */
fun deviceName(): String = System.getenv("COMPUTERNAME") ?: runCatching { java.net.InetAddress.getLocalHost().hostName }.getOrNull() ?: "PC"
