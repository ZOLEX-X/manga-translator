package io.github.zolexx.rawi

import android.app.Application
import android.content.Context
import eu.kanade.tachiyomi.network.JavaScriptEngine
import eu.kanade.tachiyomi.network.NetworkHelper
import io.github.zolexx.rawi.data.Downloads
import io.github.zolexx.rawi.data.Library
import io.github.zolexx.rawi.data.Settings
import io.github.zolexx.rawi.data.Sync
import io.github.zolexx.rawi.desktop.DEFAULT_USER_AGENT
import io.github.zolexx.rawi.desktop.dataDir
import io.github.zolexx.rawi.ext.ExtensionManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import io.github.zolexx.rawi.data.checkLibraryUpdates
import io.github.zolexx.rawi.ui.newsText
import io.github.zolexx.rawi.ui.Toasts
import kotlinx.serialization.json.Json
import kotlinx.serialization.protobuf.ProtoBuf
import nl.adaptivity.xmlutil.serialization.XML
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.InjektScope
import uy.kohesive.injekt.api.addSingleton
import uy.kohesive.injekt.api.addSingletonFactory
import uy.kohesive.injekt.registry.default.DefaultRegistrar

/** The app's few long-lived objects: the desktop counterpart of the Android app's Rawi object. */
object Rawi {
    lateinit var app: Application
        private set
    lateinit var settings: Settings
        private set
    lateinit var network: NetworkHelper
        private set
    lateinit var library: Library
        private set
    lateinit var extensions: ExtensionManager
        private set
    lateinit var downloads: Downloads
        private set

    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val json = Json { ignoreUnknownKeys = true; explicitNulls = false }

    fun init() {
        // Android sets this; some extensions send it as their User-Agent.
        if (System.getProperty("http.agent") == null) System.setProperty("http.agent", DEFAULT_USER_AGENT)
        app = Application(dataDir)
        settings = Settings(app)
        network = NetworkHelper(app) { DEFAULT_USER_AGENT }
        registerForExtensions(app)
        library = Library(app)
        extensions = ExtensionManager(app)
        extensions.start()
        downloads = Downloads(app)
        if (downloads.queue.value.isNotEmpty()) downloads.start()
        checkLibraryWhileOpen()
        Sync.start()
    }

    // No background service on the PC: the library is checked while Rawi is open, soon after start.
    private fun checkLibraryWhileOpen() = scope.launch(Dispatchers.IO) {
        extensions.loading.first { !it }
        while (true) {
            delay(UPDATE_START_DELAY_MS)
            if (library.saved.isNotEmpty()) newsText(checkLibraryUpdates())?.let(Toasts::show)
            delay(UPDATE_EVERY_MS - UPDATE_START_DELAY_MS)
        }
    }

    private const val UPDATE_START_DELAY_MS = 60_000L
    private const val UPDATE_EVERY_MS = 6 * 60 * 60_000L

    // Extensions look these up by type through Injekt, as in other compatible readers.
    private fun registerForExtensions(app: Application) {
        Injekt = InjektScope(DefaultRegistrar())
        Injekt.addSingleton<Application>(app)
        Injekt.addSingleton<Context>(app)
        Injekt.addSingleton(network)
        Injekt.addSingletonFactory { JavaScriptEngine(app) }
        Injekt.addSingleton(Json { ignoreUnknownKeys = true; explicitNulls = false })
        Injekt.addSingleton(ProtoBuf)
        Injekt.addSingletonFactory { XML { defaultPolicy { ignoreUnknownChildren() } } }
    }
}
