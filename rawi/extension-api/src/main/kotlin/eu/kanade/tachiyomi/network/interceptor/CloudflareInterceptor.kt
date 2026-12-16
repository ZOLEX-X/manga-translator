package eu.kanade.tachiyomi.network.interceptor

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.webkit.JavascriptInterface
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import eu.kanade.tachiyomi.network.AndroidCookieJar
import okhttp3.HttpUrl
import okhttp3.Interceptor
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.locks.ReentrantReadWriteLock
import kotlin.concurrent.read
import kotlin.concurrent.write

/**
 * Passes Cloudflare's automatic "checking your browser" page in a hidden WebView, then repeats
 * the request with the clearance cookie. Extensions check that the app's client has an
 * interceptor with this class name, so keep the name. Adapted from Mihon (Apache-2.0).
 */
class CloudflareInterceptor(
    private val context: Context,
    private val cookieJar: AndroidCookieJar,
    private val userAgent: () -> String,
) : Interceptor {

    private val main = Handler(Looper.getMainLooper())

    // Requests to one host wait for a single WebView instead of each opening their own.
    private val hostLocks = ConcurrentHashMap<String, ReentrantReadWriteLock>()

    private val listenerScript = """
        addEventListener("message", ({data}) => {
            if (data?.source === "cloudflare-challenge") { rawi?.postMessage(data.event); }
        })
    """.trimIndent()

    private fun isChallenge(response: Response) =
        response.header("cf-mitigated") == "challenge" && response.header("Server") in SERVER_CHECK

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val lock = hostLocks.computeIfAbsent(request.url.host) { ReentrantReadWriteLock() }
        val (response, clearance) = lock.read {
            val response = chain.proceed(request)
            if (!isChallenge(response)) return response
            response to clearance(request.url)
        }
        lock.write {
            if (isCleared(request.url, clearance)) {
                response.close()
            } else {
                response.close()
                cookieJar.remove(request.url, COOKIE_NAMES, 0)
                try {
                    solve(request.url, request.header("User-Agent") ?: userAgent(), request.method, clearance)
                } catch (e: IOException) {
                    throw e
                } catch (e: Exception) {
                    throw IOException(e)
                }
            }
        }
        return chain.proceed(request)
    }

    private fun clearance(url: HttpUrl): String? = cookieJar.get(url).firstOrNull { it.name == "cf_clearance" }?.value

    private fun isCleared(url: HttpUrl, previous: String?): Boolean {
        val now = clearance(url)
        return !now.isNullOrBlank() && now != previous
    }

    @SuppressLint("SetJavaScriptEnabled", "JavascriptInterface")
    private fun solve(url: HttpUrl, agent: String, method: String, previous: String?) {
        // OkHttp interceptors are synchronous, so this thread waits for the WebView.
        val latch = CountDownLatch(1)
        var webView: WebView? = null
        var challengeFound = false
        var bypassed = false
        var failed = false
        var rendererGone = false
        // A WebView only loads with GET; the clearance covers the whole site, so other methods use the root page.
        val challengeUrl = if (method == "GET") url.toString() else url.newBuilder().encodedPath("/").query(null).build().toString()

        main.post {
            val view = WebView(context)
            webView = view
            view.settings.javaScriptEnabled = true
            view.settings.domStorageEnabled = true
            view.settings.userAgentString = agent
            view.addJavascriptInterface(
                object {
                    @Suppress("unused")
                    @JavascriptInterface
                    fun postMessage(event: String) {
                        main.post {
                            if (event == "interactiveBegin") latch.countDown()
                            if (event == "fail") {
                                failed = true
                                latch.countDown()
                            }
                        }
                    }
                },
                "rawi",
            )
            view.webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView, loaded: String) {
                    if (!failed && isCleared(url, previous)) {
                        bypassed = true
                        latch.countDown()
                    }
                    if (loaded == challengeUrl) {
                        if (!challengeFound) latch.countDown() else view.evaluateJavascript(listenerScript, null)
                    }
                }

                override fun onReceivedHttpError(view: WebView?, request: WebResourceRequest?, error: WebResourceResponse?) {
                    if (request?.isForMainFrame == true) {
                        if (error?.responseHeaders?.get("cf-mitigated") == "challenge") challengeFound = true else latch.countDown()
                    }
                }

                override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                    rendererGone = true
                    latch.countDown()
                    return true
                }
            }
            view.loadUrl(challengeUrl)
        }

        latch.await(30, TimeUnit.SECONDS)
        main.post {
            webView?.run {
                if (!rendererGone) {
                    removeJavascriptInterface("rawi")
                    stopLoading()
                }
                destroy()
            }
        }
        if (!bypassed) {
            cookieJar.remove(url, COOKIE_NAMES, 0)
            throw IOException("This site's Cloudflare check needs you: open it in WebView, pass the check, then retry")
        }
    }

    private companion object {
        val SERVER_CHECK = arrayOf("cloudflare-nginx", "cloudflare")
        val COOKIE_NAMES = listOf("cf_clearance")
    }
}
