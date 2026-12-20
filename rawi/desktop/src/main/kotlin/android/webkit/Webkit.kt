// Stand-in for the Android class of the same name, for extension code running on a desktop.
package android.webkit

import android.content.Context
import android.net.Uri
import io.github.zolexx.rawi.desktop.Cookies

/** Shares one cookie store with Rawi's HTTP client, like Android's WebView cookie manager. */
class CookieManager private constructor() {
    fun setCookie(url: String, value: String) = Cookies.set(url, value)
    fun setCookie(url: String, value: String, callback: ValueCallback<Boolean>?) {
        Cookies.set(url, value)
        callback?.onReceiveValue(true)
    }
    fun getCookie(url: String): String? = Cookies.header(url)
    fun removeAllCookies(callback: ValueCallback<Boolean>?) {
        Cookies.clear()
        callback?.onReceiveValue(true)
    }
    fun removeSessionCookies(callback: ValueCallback<Boolean>?) = callback?.onReceiveValue(true)
    fun setAcceptCookie(accept: Boolean) {}
    fun setAcceptThirdPartyCookies(webview: WebView?, accept: Boolean) {}
    fun acceptCookie(): Boolean = true
    fun hasCookies(): Boolean = true
    fun flush() = Cookies.save()

    companion object {
        private val instance = CookieManager()
        @JvmStatic fun getInstance(): CookieManager = instance
    }
}

fun interface ValueCallback<T> {
    fun onReceiveValue(value: T)
}

@Retention(AnnotationRetention.RUNTIME)
@Target(AnnotationTarget.FUNCTION)
annotation class JavascriptInterface

// shortcut: no browser engine yet, so the few extensions that run pages in a WebView fail with a clear message; add one (e.g. JCEF) if many sources need it.
open class WebView(context: Context?) : android.view.ViewGroup(context) {
    init {
        throw UnsupportedOperationException("This source needs a web browser view, which Rawi for Windows doesn't have yet")
    }

    open val settings: WebSettings get() = error("unreachable")
    open fun loadUrl(url: String) {}
    open fun loadUrl(url: String, headers: Map<String, String>) {}
    open fun loadDataWithBaseURL(baseUrl: String?, data: String, mimeType: String?, encoding: String?, historyUrl: String?) {}
    open fun evaluateJavascript(script: String, callback: ValueCallback<String>?) {}
    open fun addJavascriptInterface(obj: Any, name: String) {}
    open fun setWebViewClient(client: WebViewClient) {}
    open fun setWebChromeClient(client: WebChromeClient?) {}
    open fun stopLoading() {}
    open fun destroy() {}

    companion object {
        @JvmStatic fun getWebViewClassLoader(): ClassLoader = WebView::class.java.classLoader
        @JvmStatic fun setWebContentsDebuggingEnabled(enabled: Boolean) {}
    }
}

abstract class WebSettings {
    abstract var javaScriptEnabled: Boolean
    abstract var domStorageEnabled: Boolean
    abstract var blockNetworkImage: Boolean
    abstract var loadWithOverviewMode: Boolean
    abstract var useWideViewPort: Boolean
    abstract var userAgentString: String?
    abstract var mixedContentMode: Int
    abstract var databaseEnabled: Boolean
    abstract var cacheMode: Int

    companion object {
        const val MIXED_CONTENT_ALWAYS_ALLOW = 0
        const val LOAD_DEFAULT = -1
        const val LOAD_NO_CACHE = 2

        @JvmStatic fun getDefaultUserAgent(context: Context?): String = io.github.zolexx.rawi.desktop.DEFAULT_USER_AGENT
    }
}

open class WebViewClient {
    open fun onPageFinished(view: WebView?, url: String?) {}
    open fun onPageStarted(view: WebView?, url: String?, favicon: android.graphics.Bitmap?) {}
    open fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean = false
    open fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? = null
    open fun onReceivedError(view: WebView?, request: WebResourceRequest?, error: WebResourceError?) {}
    open fun onRenderProcessGone(view: WebView?, detail: RenderProcessGoneDetail?): Boolean = false
}

open class WebChromeClient {
    open fun onConsoleMessage(consoleMessage: ConsoleMessage?): Boolean = false
    open fun onProgressChanged(view: WebView?, newProgress: Int) {}
}

class ConsoleMessage(private val message: String, private val sourceId: String, private val lineNumber: Int, private val level: MessageLevel) {
    fun message() = message
    fun sourceId() = sourceId
    fun lineNumber() = lineNumber
    fun messageLevel() = level

    enum class MessageLevel { TIP, LOG, WARNING, ERROR, DEBUG }
}

interface WebResourceRequest {
    val url: Uri
    val requestHeaders: Map<String, String>
    val method: String
    fun isForMainFrame(): Boolean
}

open class WebResourceResponse(var mimeType: String?, var encoding: String?, var data: java.io.InputStream?) {
    constructor(
        mimeType: String?,
        encoding: String?,
        statusCode: Int,
        reasonPhrase: String,
        responseHeaders: Map<String, String>?,
        data: java.io.InputStream?,
    ) : this(mimeType, encoding, data)
}

abstract class WebResourceError {
    abstract val errorCode: Int
    abstract val description: CharSequence
}

abstract class RenderProcessGoneDetail {
    abstract fun didCrash(): Boolean
}

object URLUtil {
    @JvmStatic fun isValidUrl(url: String?): Boolean = url != null && (url.startsWith("http://") || url.startsWith("https://"))
    @JvmStatic fun isHttpsUrl(url: String?): Boolean = url?.startsWith("https://") == true
    @JvmStatic fun isNetworkUrl(url: String?): Boolean = isValidUrl(url)
}
