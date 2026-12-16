package io.github.zolexx.rawi

import android.app.Application
import android.content.Context
import android.webkit.WebSettings
import eu.kanade.tachiyomi.network.JavaScriptEngine
import eu.kanade.tachiyomi.network.NetworkHelper
import io.github.zolexx.rawi.data.Downloads
import io.github.zolexx.rawi.data.Library
import io.github.zolexx.rawi.work.Notifications
import io.github.zolexx.rawi.work.UpdateWorker
import io.github.zolexx.rawi.data.Settings
import io.github.zolexx.rawi.ext.ExtensionManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.serialization.json.Json
import kotlinx.serialization.protobuf.ProtoBuf
import nl.adaptivity.xmlutil.serialization.XML
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.InjektRegistrar
import uy.kohesive.injekt.api.InjektScope
import uy.kohesive.injekt.registry.default.DefaultRegistrar
import uy.kohesive.injekt.api.addSingleton
import uy.kohesive.injekt.api.addSingletonFactory

class App : Application() {

    override fun onCreate() {
        super.onCreate()
        Rawi.init(this)
    }
}

/** The app's few long-lived objects. */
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

    fun init(app: Application) {
        this.app = app
        settings = Settings(app)
        val defaultAgent = runCatching { WebSettings.getDefaultUserAgent(app) }.getOrNull()
            ?: "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0 Mobile Safari/537.36"
        network = NetworkHelper(app) { defaultAgent }
        registerForExtensions(app)
        library = Library(app)
        extensions = ExtensionManager(app)
        extensions.start()
        downloads = Downloads(app)
        Notifications.createChannels(app)
        UpdateWorker.schedule(app, settings.updateInterval.get(), changed = false)
        // A queue left over from a stopped download carries on.
        if (downloads.queue.value.isNotEmpty()) downloads.start()
    }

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
