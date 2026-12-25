// Adapted from Flow by A-EDev (https://github.com/Flow-Tube/Flow), GPL-3.0
package com.mochyy.mochymusic.video.utils.potoken

import android.util.Log
import com.mochyy.mochymusic.video.innertube.VideoAccountSession
import com.mochyy.mochymusic.video.innertube.YouTubeAccountCredentials
import com.mochyy.mochymusic.video.innertube.YouTubeAuthGuardInterceptor
import com.mochyy.mochymusic.video.innertube.YouTubeWebAuth
import com.mochyy.mochymusic.video.network.ProxyAwareClient
import com.mochyy.mochymusic.video.utils.cipher.CipherDeobfuscator
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * PO tokens minted from a YouTube home page's own attestation challenge ([PageBootstrap]), with the
 * visitor and client version that page was served for: youtube.com for WEB, m.youtube.com for MWEB.
 * GVS attests a SABR session of that client carrying one; a token from [PoTokenGenerator]'s jnn
 * challenge stays pending and is cut at a minute.
 *
 * Each keeps its own WebView rather than sharing [PoTokenGenerator]'s: the token is bound to the
 * page's visitor, not the session visitor that one mints for. The WebView and its page serve every
 * video until the integrity token expires or a mint is asked to be [fresh].
 */
class PagePoToken private constructor(
    private val surface: Surface,
    private val authenticated: Boolean = false,
) {
    enum class Surface(
        val clientName: String,
        val homeUrl: String,
        val cookie: String,
        val watchConfigId: String,
        val origin: String,
    ) {
        WEB(
            "WEB",
            "https://www.youtube.com/?app=desktop&persist_app=1",
            "PREF=hl=en&gl=US&app=desktop",
            "WEB_PLAYER_CONTEXT_CONFIG_ID_KEVLAR_WATCH",
            "https://www.youtube.com",
        ),
        MWEB(
            "MWEB",
            "https://m.youtube.com/?app=m&persist_app=1",
            "PREF=hl=en&gl=US&app=m",
            "WEB_PLAYER_CONTEXT_CONFIG_ID_MWEB_WATCH",
            "https://m.youtube.com",
        ),
    }

    data class Minted(
        val token: String,
        val visitorData: String,
        val clientVersion: String,
    )

    private val mutex = Mutex()
    private var webView: PoTokenWebView? = null
    private var page: PageBootstrap? = null

    @Volatile
    private var discarded = false

    @Volatile
    private var credentialGeneration = -1

    /**
     * A token for [videoId], or null when the page or the WebView could not produce one.
     *
     * @param fresh replace the page and its WebView first: a new visitor and a new attestation,
     *   which is what a session the server has stopped attesting needs.
     */
    suspend fun mint(
        videoId: String,
        fresh: Boolean = false,
    ): Minted? =
        mutex.withLock {
            try {
                val generation = VideoAccountSession.generation
                val credentials = if (authenticated) VideoAccountSession.activeCredentialsIfGeneration(generation) else null
                if (authenticated && credentials == null) return@withLock null
                val staleCredentials = credentials != null && generation != credentialGeneration
                val (minter, boot) = minter(fresh || staleCredentials, credentials, generation)
                val identifier =
                    when (boot.binding) {
                        PageBootstrap.Binding.CONTENT -> videoId
                        PageBootstrap.Binding.SESSION -> boot.visitorData
                        PageBootstrap.Binding.NONE -> throw PoTokenException("home page binds no PO token")
                    }
                Minted(minter.generatePoToken(identifier), boot.visitorData, boot.clientVersion)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                runCatching { Log.w(TAG, "${surface.clientName} page token unavailable: ${e.javaClass.simpleName}: ${e.message}") }
                null
            }
        }

    /** The next [mint] starts from a new page, for a visitor YouTube has walled at /player. */
    fun discard() {
        discarded = true
        credentialGeneration = -1
    }

    private suspend fun minter(
        fresh: Boolean,
        credentials: YouTubeAccountCredentials?,
        credGeneration: Int,
    ): Pair<PoTokenWebView, PageBootstrap> {
        val current = webView
        val boot = page
        val reusable = !fresh && !discarded && current != null && boot != null && !current.isDestroyed && !current.isExpired
        if (reusable) return current!! to boot!!
        discarded = false
        current?.let { withContext(NonCancellable + Dispatchers.Main) { it.close() } }
        webView = null
        page = null
        val context = CipherDeobfuscator.appContext
        val userAgent = withContext(Dispatchers.Main) { PoTokenWebView.webViewUserAgent(context) }
        val fetched = withContext(Dispatchers.IO) { fetchHomePage(userAgent, credentials) }
        credentialGeneration = if (credentials != null) credGeneration else -1
        runCatching { Log.i(TAG, "${surface.clientName} home page challenge: binding=${fetched.binding} client=${fetched.clientVersion} auth=${credentials != null}") }
        val created = PoTokenWebView.create(context, fetched)
        webView = created
        page = fetched
        return created to fetched
    }

    private fun fetchHomePage(
        userAgent: String,
        credentials: YouTubeAccountCredentials?,
    ): PageBootstrap {
        val builder =
            okhttp3.Request
                .Builder()
                .url(surface.homeUrl)
                .header("User-Agent", userAgent)
                .header("Accept-Language", "en-US")
                .header("Cookie", surface.cookie)
        if (credentials != null) {
            val authHeaders = YouTubeWebAuth.buildAuthHeaders(credentials, surface.origin)
            authHeaders.forEach { (name, value) -> builder.header(name, value) }
        }
        val request = builder.build()
        val callClient = if (credentials != null) authHttp else http.get()
        val html =
            callClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) throw PoTokenException("home page answered ${response.code}")
                response.body.string()
            }
        return PageBootstrap.parse(html, surface.clientName, surface.watchConfigId).copy(origin = surface.origin)
    }

    companion object {
        private const val TAG = "PagePoToken"
        private val http = ProxyAwareClient()
        private val authHttp by lazy {
            http
                .get()
                .newBuilder()
                .addNetworkInterceptor(YouTubeAuthGuardInterceptor())
                .build()
        }
        private val minters = Surface.entries.associateWith { PagePoToken(it, authenticated = false) }
        private val authenticatedMinters = Surface.entries.associateWith { PagePoToken(it, authenticated = true) }

        /** The page minter for [clientName], or null for a client no home page is served as. */
        fun forClient(clientName: String): PagePoToken? = minters.entries.firstOrNull { it.key.clientName == clientName }?.value

        /** The authenticated page minter for [clientName], strictly separate from anonymous [minters]. */
        fun forAuthenticatedClient(clientName: String): PagePoToken? =
            authenticatedMinters.entries.firstOrNull { it.key.clientName == clientName }?.value

        /** Every next mint starts from a new page, for a visitor YouTube has walled at /player. */
        fun discardAll() = minters.values.forEach { it.discard() }

        /** Drops any cached authenticated home-page attestation state without touching anonymous minters. */
        fun discardAuthenticated() = authenticatedMinters.values.forEach { it.discard() }
    }
}
