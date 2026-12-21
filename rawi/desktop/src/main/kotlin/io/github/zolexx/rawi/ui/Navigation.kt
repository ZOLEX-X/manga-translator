package io.github.zolexx.rawi.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import eu.kanade.tachiyomi.source.model.SChapter
import io.github.zolexx.rawi.data.MangaRef
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow

// The same screens and back stack as the Android app (see its MainActivity), so shared screens work here.

sealed interface Screen {
    data object Home : Screen
    data class Source(val sourceId: Long, val query: String? = null) : Screen
    /** [resume] opens the reader at the saved place as soon as the chapters load. */
    data class Manga(val ref: MangaRef, val resume: Boolean = false) : Screen
    class Reader(val ref: MangaRef, val chapters: List<SChapter>, val index: Int, val page: Int = 0) : Screen
    data class Web(val url: String) : Screen
    data class SourceSettings(val sourceId: Long) : Screen
    data class GlobalSearch(val query: String = "") : Screen
}

class Navigator {
    class Entry(val screen: Screen) {
        val store = HashMap<String, Any?>()
    }

    val stack = mutableStateListOf(Entry(Screen.Home))
    fun push(screen: Screen) = stack.add(Entry(screen))
    fun pop() {
        if (stack.size > 1) stack.removeAt(stack.lastIndex)
    }
    fun replace(screen: Screen) {
        stack[stack.lastIndex] = Entry(screen)
    }
}

val LocalNav = staticCompositionLocalOf<Navigator> { error("No navigator") }

/** Switches the window between full screen and a normal window. */
val LocalToggleFullScreen = staticCompositionLocalOf<() -> Unit> { {} }

internal val LocalScreenStore = staticCompositionLocalOf<MutableMap<String, Any?>> { HashMap() }

/** Like remember, but kept while the screen stays in the back stack. */
@Suppress("UNCHECKED_CAST")
@Composable
fun <T> rememberScreen(key: String, init: () -> T): T {
    val store = LocalScreenStore.current
    return remember(store) { store.getOrPut(key, init) as T }
}

/** Short messages shown at the bottom of the window; Android's Toasts end up here. */
object Toasts {
    private val flow = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val messages: SharedFlow<String> get() = flow
    fun show(text: String) {
        if (text.isNotBlank()) flow.tryEmit(text)
    }
}
