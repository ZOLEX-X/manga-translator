package io.github.zolexx.rawi.ui

import android.Manifest
import android.content.Intent
import android.widget.Toast
import io.github.zolexx.rawi.data.Sync
import io.github.zolexx.rawi.data.Tracking
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.result.contract.ActivityResultContracts
import android.os.Bundle
import io.github.zolexx.rawi.R
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.Alignment
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.material3.Text
import androidx.compose.material3.Button
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.Image
import android.os.SystemClock
import androidx.fragment.app.FragmentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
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
import io.github.zolexx.rawi.ui.screens.SourceSettingsScreen
import io.github.zolexx.rawi.ui.screens.ReaderScreen
import io.github.zolexx.rawi.ui.screens.SourceScreen
import io.github.zolexx.rawi.ui.screens.WebViewScreen
import io.github.zolexx.rawi.ui.theme.RawiTheme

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

class MainActivity : FragmentActivity() {

    private val nav = Navigator()
    private val askNotifications = registerForActivityResult(ActivityResultContracts.RequestPermission()) {}
    private var locked by mutableStateOf(false)
    private var leftAt = 0L

    override fun onStart() {
        super.onStart()
        val away = SystemClock.elapsedRealtime() - leftAt
        if (Rawi.settings.appLock.get() && leftAt > 0 && away >= Rawi.settings.lockAfter.get().ms) locked = true
    }

    override fun onStop() {
        super.onStop()
        // The PIN screen of the unlock prompt is another activity; going to it isn't leaving Rawi.
        if (!Auth.inProgress) {
            leftAt = SystemClock.elapsedRealtime()
            Rawi.library.showHidden.value = false
        }
        val app = applicationContext
        Rawi.scope.launch(Dispatchers.IO) { RawiWidget.refresh(app) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        finishSignIn(intent)
        openFromWidget(intent)
    }

    /** A series tapped on the home-screen widget opens where it was left. */
    private fun openFromWidget(intent: Intent?) {
        RawiWidget.seriesFrom(intent)?.let { nav.push(Screen.Manga(it, resume = true)) }
    }

    /** AniList and MyAnimeList send the browser back to rawi://…-auth after sign-in. */
    private fun finishSignIn(intent: Intent?) {
        val uri = intent?.data?.takeIf { it.scheme == "rawi" } ?: return
        val app = applicationContext
        Rawi.scope.launch(Dispatchers.Main) {
            val message = runCatching { withContext(Dispatchers.IO) { Tracking.handleRedirect(uri) } }
                .fold({ it?.let { service -> "Connected to ${service.label}" } }, { "Sign-in failed: ${it.message}" })
            message?.let { Toast.makeText(app, it, Toast.LENGTH_LONG).show() }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) {
            finishSignIn(intent)
            openFromWidget(intent)
        }
        locked = Rawi.settings.appLock.get()
        // Paired devices sync when the app opens (not when a background job wakes it).
        Sync.start()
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
                        if (locked) {
                            LockScreen { Auth.authenticate(this@MainActivity, "Unlock Rawi") { locked = false } }
                            return@Surface
                        }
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
                                    is Screen.Manga -> MangaScreen(screen.ref, screen.resume)
                                    is Screen.Reader -> ReaderScreen(screen)
                                    is Screen.Web -> WebViewScreen(screen.url)
                                    is Screen.SourceSettings -> SourceSettingsScreen(screen.sourceId)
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

@Composable
private fun LockScreen(unlock: () -> Unit) {
    LaunchedEffect(Unit) { unlock() }
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Image(painterResource(R.drawable.ic_rawi_mark), null, Modifier.size(72.dp))
        Text("Rawi is locked", style = MaterialTheme.typography.titleLarge)
        Button(unlock) { Text("Unlock") }
    }
}
