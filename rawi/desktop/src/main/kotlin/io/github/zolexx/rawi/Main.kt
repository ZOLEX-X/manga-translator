package io.github.zolexx.rawi

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.LocalScrollbarStyle
import androidx.compose.foundation.defaultScrollbarStyle
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import io.github.zolexx.rawi.data.UI_SCALES
import io.github.zolexx.rawi.ui.HistoryIcon
import io.github.zolexx.rawi.ui.LocalNav
import io.github.zolexx.rawi.ui.LocalScreenStore
import io.github.zolexx.rawi.ui.LocalToggleFullScreen
import io.github.zolexx.rawi.ui.Navigator
import io.github.zolexx.rawi.ui.Screen
import io.github.zolexx.rawi.ui.Toasts
import io.github.zolexx.rawi.desktop.Browser
import io.github.zolexx.rawi.desktop.Cookies
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import io.github.zolexx.rawi.ui.rawiMarkImage
import io.github.zolexx.rawi.ui.screens.BrowseScreen
import io.github.zolexx.rawi.ui.screens.GlobalSearchScreen
import io.github.zolexx.rawi.ui.screens.HistoryScreen
import io.github.zolexx.rawi.ui.screens.UpdatesScreen
import io.github.zolexx.rawi.ui.screens.SourceSettingsScreen
import io.github.zolexx.rawi.ui.screens.LibraryScreen
import io.github.zolexx.rawi.ui.screens.MangaScreen
import io.github.zolexx.rawi.ui.screens.ReaderScreen
import io.github.zolexx.rawi.ui.screens.SettingsScreen
import io.github.zolexx.rawi.ui.screens.SourceScreen
import io.github.zolexx.rawi.ui.theme.RawiTheme

fun main() {
    Rawi.init()
    SingletonImageLoader.setSafe { context ->
        ImageLoader.Builder(context)
            .components { add(OkHttpNetworkFetcherFactory(callFactory = { Rawi.network.client })) }
            .build()
    }
    application {
        val nav = remember { Navigator() }
        val windowState = rememberWindowState(width = 1280.dp, height = 860.dp)
        val toggleFullScreen = {
            windowState.placement = if (windowState.placement == WindowPlacement.Fullscreen) WindowPlacement.Floating else WindowPlacement.Fullscreen
        }
        Window(
            onCloseRequest = ::exitApplication,
            title = "Rawi",
            icon = remember { BitmapPainter(rawiMarkImage) },
            state = windowState,
            onPreviewKeyEvent = { e ->
                if (e.type == KeyEventType.KeyDown && e.isCtrlPressed && zoom(e.key)) return@Window true
                // Esc or Alt+Left goes back, like a browser.
                val back = e.type == KeyEventType.KeyDown && (e.key == Key.Escape || (e.isAltPressed && e.key == Key.DirectionLeft))
                if (back && nav.stack.size > 1) nav.pop()
                back && nav.stack.size > 1
            },
        ) {
            CompositionLocalProvider(LocalToggleFullScreen provides toggleFullScreen) {
                RawiTheme { App(nav) }
            }
        }
    }
}

/** Ctrl + and Ctrl - step through the interface sizes, Ctrl 0 resets, as in a browser. */
private fun zoom(key: Key): Boolean {
    val pref = Rawi.settings.uiScale
    val now = pref.get()
    val next = when (key) {
        Key.Equals, Key.Plus, Key.NumPadAdd -> UI_SCALES.firstOrNull { it > now + 0.01f } ?: UI_SCALES.last()
        Key.Minus, Key.NumPadSubtract -> UI_SCALES.lastOrNull { it < now - 0.01f } ?: UI_SCALES.first()
        Key.Zero, Key.NumPad0 -> 1f
        else -> return false
    }
    pref.set(next)
    return true
}

@Composable
private fun App(nav: Navigator) {
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(Unit) { Toasts.messages.collect { snackbar.showSnackbar(it) } }
    // The default scroll bar is a faint gray that disappears on dark themes.
    val bars = defaultScrollbarStyle().copy(
        unhoverColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.3f),
        hoverColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
        thickness = 10.dp,
    )
    CompositionLocalProvider(LocalNav provides nav, LocalScrollbarStyle provides bars) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Box {
                AnimatedContent(nav.stack.last(), transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "screen") { entry ->
                    CompositionLocalProvider(LocalScreenStore provides entry.store) {
                        when (val screen = entry.screen) {
                            Screen.Home -> HomeScreen()
                            is Screen.Source -> SourceScreen(screen.sourceId, screen.query)
                            is Screen.SourceSettings -> SourceSettingsScreen(screen.sourceId)
                            is Screen.Manga -> MangaScreen(screen.ref, screen.resume)
                            is Screen.Reader -> ReaderScreen(screen)
                            is Screen.GlobalSearch -> GlobalSearchScreen(screen.query)
                            // No WebView here: the page opens in a browser window.
                            is Screen.Web -> LaunchedEffect(screen) {
                                openInBrowser(screen.url)
                                nav.pop()
                            }
                        }
                    }
                }
                SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(16.dp))
            }
        }
    }
}

private enum class Tab(val label: String) { LIBRARY("Library"), UPDATES("Updates"), HISTORY("History"), BROWSE("Browse"), SETTINGS("Settings") }

private var lastTab = 0

@Composable
private fun HomeScreen() {
    var tab by remember { mutableIntStateOf(lastTab) }
    Row(Modifier.fillMaxSize()) {
        NavigationRail(
            header = {
                Image(BitmapPainter(rawiMarkImage), "Rawi", Modifier.padding(top = 12.dp).size(40.dp))
                Spacer(Modifier.height(12.dp))
            },
        ) {
            Tab.entries.forEachIndexed { i, t ->
                NavigationRailItem(
                    selected = tab == i,
                    onClick = {
                        tab = i
                        lastTab = i
                    },
                    icon = {
                        Icon(
                            when (t) {
                                Tab.LIBRARY -> Icons.Default.Home
                                Tab.UPDATES -> Icons.Default.Notifications
                                Tab.BROWSE -> Icons.Default.Search
                                Tab.HISTORY -> HistoryIcon
                                Tab.SETTINGS -> Icons.Default.Settings
                            },
                            null,
                        )
                    },
                    label = { Text(t.label) },
                )
            }
        }
        Box(Modifier.weight(1f)) {
            when (Tab.entries[tab]) {
                Tab.LIBRARY -> LibraryScreen {
                    tab = Tab.BROWSE.ordinal
                    lastTab = tab
                }
                Tab.BROWSE -> BrowseScreen()
                Tab.UPDATES -> UpdatesScreen()
                Tab.HISTORY -> HistoryScreen()
                Tab.SETTINGS -> SettingsScreen()
            }
        }
    }
}

/**
 * Opens [url] in Rawi's own Edge or Chrome profile, where the user can pass a site check or sign in;
 * the site's cookies come back to Rawi when the window closes. Without either, the default browser.
 */
private fun openInBrowser(url: String) {
    val httpUrl = url.toHttpUrlOrNull()
    if (httpUrl == null || Browser.find() == null) {
        runCatching { java.awt.Desktop.getDesktop().browse(java.net.URI(url)) }
        return
    }
    Toasts.show("Opened in a browser window. Close it when you're done and Rawi keeps the site's sign-in.")
    Rawi.scope.launch(Dispatchers.IO) {
        val visit = runCatching { Browser.visit(httpUrl, timeoutMs = 60 * 60_000L) { false } }
            .getOrElse { return@launch Toasts.show("Couldn't open the browser: ${it.message}") }
        if (visit.cookies.isEmpty()) return@launch
        Rawi.network.cookieJar.saveFromResponse(httpUrl, visit.cookies)
        Cookies.save()
        visit.cookies.firstOrNull { it.name == "cf_clearance" }?.let { Browser.rememberAgent(it.domain, visit.userAgent) }
        Toasts.show("Kept ${httpUrl.host}'s cookies")
    }
}
