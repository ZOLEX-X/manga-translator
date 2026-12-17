package eu.kanade.tachiyomi.network.interceptor

import android.content.Context
import eu.kanade.tachiyomi.network.AndroidCookieJar
import okhttp3.Interceptor
import okhttp3.Response
import java.io.IOException

/**
 * Extensions check that the client has an interceptor with this name. The Android version passes
 * the site check in a hidden WebView; the desktop has none, so it explains why the page failed.
 */
// shortcut: no browser engine to solve Cloudflare checks; add one (e.g. JCEF) if many sources need it.
class CloudflareInterceptor(
    private val context: Context,
    private val cookieJar: AndroidCookieJar,
    private val userAgent: () -> String,
) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val response = chain.proceed(chain.request())
        val challenge = response.code in setOf(403, 503) && response.header("Server").orEmpty().startsWith("cloudflare", true) &&
            response.header("cf-mitigated") == "challenge"
        if (challenge) {
            response.close()
            throw IOException("This site asks for a Cloudflare browser check, which Rawi for Windows can't pass yet")
        }
        return response
    }
}
