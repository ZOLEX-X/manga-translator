package eu.kanade.tachiyomi.network.interceptor

import android.content.Context
import eu.kanade.tachiyomi.network.AndroidCookieJar
import io.github.zolexx.rawi.desktop.Browser
import io.github.zolexx.rawi.desktop.Cookies
import io.github.zolexx.rawi.ui.Toasts
import okhttp3.HttpUrl
import okhttp3.Interceptor
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap

/**
 * Passes Cloudflare's "checking your browser" page in Edge or Chrome (see [Browser]), then repeats
 * the request with the clearance cookie and that browser's user agent, which the cookie is tied to.
 * Extensions check that the client has an interceptor with this class name, so keep the name.
 */
class CloudflareInterceptor(
    private val context: Context,
    private val cookieJar: AndroidCookieJar,
    private val userAgent: () -> String,
) : Interceptor {

    // Requests to one host wait for a single check instead of each opening a browser.
    private val hostLocks = ConcurrentHashMap<String, Any>()

    override fun intercept(chain: Interceptor.Chain): Response {
        val url = chain.request().url
        val before = clearance(url)
        val response = chain.proceed(chain.request().asBrowser())
        val challenge = response.code in setOf(403, 503) && response.header("Server").orEmpty().startsWith("cloudflare", true) &&
            response.header("cf-mitigated") == "challenge"
        if (!challenge) return response
        response.close()
        synchronized(hostLocks.computeIfAbsent(url.host) { Any() }) {
            // Another request may have passed the check while this one waited.
            val now = clearance(url)
            if (now == null || now == before) solve(url, now)
        }
        return chain.proceed(chain.request().asBrowser())
    }

    /** The request as the browser that passed this site's check, if one did. */
    private fun Request.asBrowser(): Request = Browser.agentFor(url.host)?.let { newBuilder().header("User-Agent", it).build() } ?: this

    private fun clearance(url: HttpUrl): String? = cookieJar.get(url).firstOrNull { it.name == "cf_clearance" }?.value

    private fun solve(url: HttpUrl, old: String?) {
        if (Browser.find() == null) {
            throw IOException("This site asks for a Cloudflare check. Install Microsoft Edge or Google Chrome and Rawi passes it there.")
        }
        Toasts.show("${url.host} asks for a Cloudflare check: pass it in the browser window that opens")
        val visit = try {
            Browser.visit(url) { cookies -> cookies.any { it.name == "cf_clearance" && it.value != old } }
        } catch (e: Exception) {
            throw IOException("Couldn't open the browser for the Cloudflare check: ${e.message}", e)
        }
        val clearance = visit.cookies.firstOrNull { it.name == "cf_clearance" && it.value != old }
            ?: throw IOException("The Cloudflare check for ${url.host} wasn't passed. Try again and finish it in the browser window.")
        cookieJar.saveFromResponse(url, visit.cookies)
        Cookies.save()
        if (visit.userAgent.isNotBlank()) Browser.rememberAgent(clearance.domain, visit.userAgent)
    }
}
