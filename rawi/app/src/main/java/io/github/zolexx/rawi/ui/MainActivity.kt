package io.github.zolexx.rawi.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.result.contract.ActivityResultContracts
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import eu.kanade.tachiyomi.source.model.SChapter
import io.github.zolexx.rawi.Rawi
import io.github.zolexx.rawi.data.MangaRef
import io.github.zolexx.rawi.ui.screens.GlobalSearchScreen
import io.github.zolexx.rawi.ui.screens.HomeScreen
import io.github.zolexx.rawi.ui.screens.MangaScreen
import io.github.zolexx.rawi.ui.screens.ReaderScreen
import io.github.zolexx.rawi.ui.screens.SourceScreen
import io.github.zolexx.rawi.ui.screens.WebViewScreen
import io.github.zolexx.rawi.ui.theme.RawiTheme

sealed interface Screen {
    data object Home : Screen
    data class Source(val sourceId: Long, val query: String? = null) : Screen
    data class Manga(val ref: MangaRef) : Screen
    class Reader(val ref: MangaRef, val chapters: List<SChapter>, val index: Int, val page: Int = 0) : Screen
    data class Web(val url: String) : Screen
    data class GlobalSearch(val query: String = "") : Screen
}

/** A tiny back stack: screens are pushed and popped, the system back button pops. */
class Navigator {
    /** A screen in the stack, with what it keeps while it stays there (see [rememberScreen]). */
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

private val LocalScreenStore = staticCompositionLocalOf<MutableMap<String, Any?>> { HashMap() }

/**
 * Like remember, but kept while the screen stays in the back stack, so coming back to a list
 * keeps its items and scroll position instead of loading again.
 */
@Suppress("UNCHECKED_CAST")
@Composable
fun <T> rememberScreen(key: String, init: () -> T): T {
    val store = LocalScreenStore.current
    return remember(store) { store.getOrPut(key, init) as T }
}

class MainActivity : ComponentActivity() {

    private val nav = Navigator()
    private val askNotifications = registerForActivityResult(ActivityResultContracts.RequestPermission()) {}

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // Download progress and new chapter alerts need this on Android 13 and newer.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        SingletonImageLoader.setSafe { context ->
            ImageLoader.Builder(context)
                .components { add(OkHttpNetworkFetcherFactory(callFactory = { Rawi.network.client })) }
                .build()
        }
        setContent {
            RawiTheme {
                CompositionLocalProvider(LocalNav provides nav) {
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        BackHandler(enabled = nav.stack.size > 1) { nav.pop() }
                        AnimatedContent(
                            targetState = nav.stack.last(),
                            transitionSpec = { fadeIn() togetherWith fadeOut() },
                            label = "screen",
                        ) { entry ->
                            CompositionLocalProvider(LocalScreenStore provides entry.store) {
                                when (val screen = entry.screen) {
                                    Screen.Home -> HomeScreen()
                                    is Screen.Source -> SourceScreen(screen.sourceId, screen.query)
                                    is Screen.Manga -> MangaScreen(screen.ref)
                                    is Screen.Reader -> ReaderScreen(screen)
                                    is Screen.Web -> WebViewScreen(screen.url)
                                    is Screen.GlobalSearch -> GlobalSearchScreen(screen.query)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
