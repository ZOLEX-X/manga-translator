package io.github.zolexx.rawi.ui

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
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import eu.kanade.tachiyomi.source.model.SChapter
import io.github.zolexx.rawi.Rawi
import io.github.zolexx.rawi.data.MangaRef
import io.github.zolexx.rawi.ui.screens.HomeScreen
import io.github.zolexx.rawi.ui.screens.MangaScreen
import io.github.zolexx.rawi.ui.screens.ReaderScreen
import io.github.zolexx.rawi.ui.screens.SourceScreen
import io.github.zolexx.rawi.ui.screens.WebViewScreen
import io.github.zolexx.rawi.ui.theme.RawiTheme

sealed interface Screen {
    data object Home : Screen
    data class Source(val sourceId: Long) : Screen
    data class Manga(val ref: MangaRef) : Screen
    class Reader(val ref: MangaRef, val chapters: List<SChapter>, val index: Int, val page: Int = 0) : Screen
    data class Web(val url: String) : Screen
}

/** A tiny back stack: screens are pushed and popped, the system back button pops. */
class Navigator {
    val stack = mutableStateListOf<Screen>(Screen.Home)
    fun push(screen: Screen) = stack.add(screen)
    fun pop() {
        if (stack.size > 1) stack.removeAt(stack.lastIndex)
    }
    fun replace(screen: Screen) {
        stack[stack.lastIndex] = screen
    }
}

val LocalNav = staticCompositionLocalOf<Navigator> { error("No navigator") }

class MainActivity : ComponentActivity() {

    private val nav = Navigator()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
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
                        ) { screen ->
                            when (screen) {
                                Screen.Home -> HomeScreen()
                                is Screen.Source -> SourceScreen(screen.sourceId)
                                is Screen.Manga -> MangaScreen(screen.ref)
                                is Screen.Reader -> ReaderScreen(screen)
                                is Screen.Web -> WebViewScreen(screen.url)
                            }
                        }
                    }
                }
            }
        }
    }
}
