// Adapted from Flow by A-EDev (https://github.com/Flow-Tube/Flow), GPL-3.0
package com.mochyy.mochymusic.video.innertube

import com.mochyy.mochymusic.module.catalog.hasYouTubeAuthCookie
import com.mochyy.mochymusic.video.innertube.models.YouTubeClient
import com.mochyy.mochymusic.video.innertube.utils.parseCookieString
import com.mochyy.mochymusic.video.innertube.utils.sha1
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Interceptor
import okhttp3.Response
import java.util.Locale
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger

/**
 * Snapshot of the signed-in Google/YouTube account credentials observed from the app's single
 * encrypted session store. Never logged or copied to a second preferences file.
 */
data class YouTubeAccountCredentials(
    val cookie: String,
    val visitorData: String? = null,
    val dataSyncId: String? = null,
    val authUser: String? = null,
    val pageId: String? = null,
) {
    fun hasAuthCookie(): Boolean = hasYouTubeAuthCookie(cookie)
}

/**
 * In-memory view of the single YouTube account session for the Videos section.
 *
 * Music keeps using `CatalogBackend`; Videos observes the exact same underlying DataStore keys
 * through this holder and clears all cached extractions/tokens whenever the session signs in,
 * switches account/channel, turns off, or signs out.
 */
object VideoAccountSession {
    private val lock = Any()
    private val generationCounter = AtomicInteger(0)
    private val listeners = CopyOnWriteArrayList<() -> Unit>()

    @Volatile
    private var credentials: YouTubeAccountCredentials? = null

    @Volatile
    var useAccountForVideos: Boolean = true
        private set

    val generation: Int
        get() = generationCounter.get()

    fun addInvalidationListener(listener: () -> Unit) {
        listeners += listener
    }

    fun updateCredentials(next: YouTubeAccountCredentials?) {
        val normalized =
            next
                ?.takeIf { it.hasAuthCookie() }
                ?.let {
                    it.copy(
                        visitorData = it.visitorData?.trim()?.takeIf { v -> v.isNotEmpty() && v != "null" },
                        dataSyncId = it.dataSyncId?.trim()?.takeIf { v -> v.isNotEmpty() && v != "null" },
                        authUser = it.authUser?.trim()?.takeIf { v -> v.isNotEmpty() && v.all(Char::isDigit) },
                        pageId = it.pageId?.trim()?.takeIf { v -> v.isNotEmpty() && v != "null" },
                    )
                }
        val changed =
            synchronized(lock) {
                if (credentials == normalized) {
                    false
                } else {
                    credentials = normalized
                    generationCounter.incrementAndGet()
                    true
                }
            }
        if (changed) notifyInvalidated()
    }

    fun setEnabled(enabled: Boolean) {
        val changed =
            synchronized(lock) {
                if (useAccountForVideos == enabled) {
                    false
                } else {
                    useAccountForVideos = enabled
                    generationCounter.incrementAndGet()
                    true
                }
            }
        if (changed) notifyInvalidated()
    }

    fun clear() {
        synchronized(lock) {
            credentials = null
            generationCounter.incrementAndGet()
        }
        notifyInvalidated()
    }

    fun hasCredentials(): Boolean = credentials != null

    fun hasAccount(): Boolean = hasCredentials()

    fun isEnabledAndSignedIn(): Boolean = activeCredentials() != null

    fun updateCredentials(
        cookie: String?,
        visitorData: String? = null,
        dataSyncId: String? = null,
        pageId: String? = null,
        authUser: String? = null,
    ) {
        updateCredentials(
            cookie?.takeIf { it.isNotBlank() }?.let {
                YouTubeAccountCredentials(
                    cookie = it,
                    visitorData = visitorData,
                    dataSyncId = dataSyncId,
                    authUser = authUser,
                    pageId = pageId,
                )
            },
        )
    }

    fun activeCredentials(): YouTubeAccountCredentials? = if (useAccountForVideos) credentials else null

    /** Snapshot only when [expectedGeneration] still matches [generation]. */
    fun activeCredentialsIfGeneration(expectedGeneration: Int): YouTubeAccountCredentials? =
        if (generation == expectedGeneration) activeCredentials() else null

    private fun notifyInvalidated() {
        listeners.forEach { runCatching { it() } }
    }
}

/**
 * Auth header construction and strict HTTPS `*.youtube.com` boundary checks for Videos requests.
 */
object YouTubeWebAuth {
    private val AUTH_HEADER_NAMES =
        listOf(
            "Cookie",
            "cookie",
            "Authorization",
            "X-Goog-AuthUser",
            "X-Goog-PageId",
        )

    fun isTrustedYouTubeAuthUrl(url: HttpUrl): Boolean {
        if (!url.isHttps) return false
        val host = url.host.lowercase(Locale.US)
        return host == "youtube.com" || host.endsWith(".youtube.com")
    }

    fun isTrustedYouTubeAuthUrl(urlString: String): Boolean =
        urlString.toHttpUrlOrNull()?.let(::isTrustedYouTubeAuthUrl) == true

    fun buildAuthHeaders(
        credentials: YouTubeAccountCredentials,
        origin: String = YouTubeClient.ORIGIN_YOUTUBE,
        nowEpochSeconds: Long = System.currentTimeMillis() / 1000L,
    ): Map<String, String> {
        if (credentials.cookie.isBlank()) return emptyMap()
        val cookieMap = parseCookieString(credentials.cookie)
        val sapisid =
            cookieMap["SAPISID"]?.takeIf { it.isNotBlank() }
                ?: cookieMap["__Secure-3PAPISID"]?.takeIf { it.isNotBlank() }
                ?: cookieMap["__Secure-1PAPISID"]?.takeIf { it.isNotBlank() }
                ?: return emptyMap()
        val hash = sha1("$nowEpochSeconds $sapisid $origin")
        return buildMap {
            put("Cookie", credentials.cookie)
            put("Authorization", "SAPISIDHASH ${nowEpochSeconds}_$hash")
            put("X-Goog-AuthUser", credentials.authUser?.takeIf { it.isNotBlank() } ?: "0")
            credentials.pageId?.takeIf { it.isNotBlank() }?.let { put("X-Goog-PageId", it) }
        }
    }

    internal fun stripAuthHeaders(request: okhttp3.Request): okhttp3.Request {
        val builder = request.newBuilder()
        AUTH_HEADER_NAMES.forEach { builder.removeHeader(it) }
        return builder.build()
    }
}

/**
 * Network-level guard that inspects every HTTP hop (including redirects) and strips YouTube
 * account headers whenever the destination is not a trusted HTTPS youtube.com host.
 */
internal class YouTubeAuthGuardInterceptor(
    private val isTrustedTarget: () -> ((HttpUrl) -> Boolean) = { YouTubeWebAuth::isTrustedYouTubeAuthUrl },
) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val allowed = isTrustedTarget()(request.url)
        val outgoing = if (allowed) request else YouTubeWebAuth.stripAuthHeaders(request)
        return chain.proceed(outgoing)
    }
}
