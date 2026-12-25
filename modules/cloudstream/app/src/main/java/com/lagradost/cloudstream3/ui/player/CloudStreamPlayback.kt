package com.lagradost.cloudstream3.ui.player

import android.app.Activity
import android.content.Context
import android.content.DialogInterface
import android.os.Handler
import android.os.Looper
import androidx.appcompat.app.AlertDialog
import androidx.media3.common.C
import androidx.media3.common.Effect
import androidx.media3.common.Player
import androidx.preference.PreferenceManager
import com.lagradost.cloudstream3.APIHolder.getApiFromNameNull
import com.lagradost.cloudstream3.CommonActivity
import com.lagradost.cloudstream3.R
import com.lagradost.cloudstream3.TvType
import com.lagradost.cloudstream3.USER_AGENT
import com.lagradost.cloudstream3.app
import com.lagradost.cloudstream3.isLiveStream
import com.lagradost.cloudstream3.isMovieType
import com.lagradost.cloudstream3.mvvm.Resource
import com.lagradost.cloudstream3.mvvm.logError
import com.lagradost.cloudstream3.ui.result.ResultEpisode
import com.lagradost.cloudstream3.utils.AppContextUtils.setDefaultFocus
import com.lagradost.cloudstream3.utils.DataStoreHelper
import com.lagradost.cloudstream3.utils.DrmExtractorLink
import com.lagradost.cloudstream3.utils.ExtractorLink
import com.lagradost.cloudstream3.utils.ExtractorLinkType
import com.lagradost.cloudstream3.utils.newExtractorLink
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.lang.ref.WeakReference

enum class FilmLinkType { VIDEO, M3U8, DASH, OTHER }

/** A separate audio file that goes with the video. */
data class FilmAudioTrack(val url: String, val headers: Map<String, String>)

data class FilmSubtitle(
    val url: String,
    val name: String,
    /** IETF tag when known ("es", "en-US"), otherwise the raw language text, or null. */
    val language: String?,
    val mime: String,
    val headers: Map<String, String>,
)

/**
 * Immutable picture of what the film player is showing right now. Safe to keep: it holds no
 * Activity, View or Fragment.
 */
data class FilmSnapshot(
    /** The app's own id of the episode or film (used for "continue watching"), may be null. */
    val episodeId: Int?,
    val title: String,
    /** "S1:E2 name" for series, null for films. */
    val episodeSubtitle: String?,
    val posterUrl: String?,
    /** Link of the video. Empty when the film is a local download (see [localUri]). */
    val url: String,
    val type: FilmLinkType,
    /** The headers the phone really sends: User-Agent, referer and the provider's own. */
    val headers: Map<String, String>,
    val audioTracks: List<FilmAudioTrack>,
    /** Only subtitles that live at a web address (not the ones inside the video file). */
    val subtitles: List<FilmSubtitle>,
    val selectedSubtitle: FilmSubtitle?,
    /** Subtitle timing adjustment the person set, in ms. */
    val subtitleDelayMs: Long,
    val positionMs: Long,
    val durationMs: Long,
    val isLive: Boolean,
    /** DRM link: it can not be cast. */
    val isDrm: Boolean,
    /** Torrent or magnet: it can not be cast without a server. */
    val isTorrent: Boolean,
    /** content:// or file:// address of a downloaded film, null for online films. */
    val localUri: String?,
    /** Name of the source (provider) of the current link. */
    val sourceName: String?,
    val hasNextSource: Boolean,
    val hasNextEpisode: Boolean,
    val selectedLocalAudioOrdinal: Int? = null,
)

/**
 * Set by the host app (the module does not know the app). Every method is called on the main
 * thread. When [CloudStreamPlayback.castBridge] is null the cast button is hidden.
 */
interface CastBridge {
    /** The cast button was pressed: open the "Dispositivos" sheet over [activity]. */
    fun openDevices(activity: Activity)

    /** The phone loaded another link/episode, or the player closed (null). Not called while casting. */
    fun onSnapshot(snapshot: FilmSnapshot?) {}

    /** The person started another film on the phone while this one was on the TV. The TV is no longer in use by the player. */
    fun onCastReplaced() {}

    /** The person pressed "next episode" on the phone while casting: the host should call [CloudStreamPlayback.nextEpisode]. */
    fun onNextEpisodeRequested() {}

    // The player controls drive the TV through these while casting.
    fun castPlay()
    fun castPause()
    fun castSeekTo(positionMs: Long)
    fun castPositionMs(): Long
    fun castDurationMs(): Long
    fun castIsPlaying(): Boolean
}

data class TorrentCastPermission(val allowed: Boolean, val denialMessage: String? = null)

data class TorrentCastStream(
    val hash: String,
    val streamUrl: String,
    val fileLength: Long,
    val peers: Int,
    val seeders: Int,
    val downloadSpeedBytesPerSec: Long,
)

data class TorrentCastProgress(
    val hash: String,
    val peers: Int,
    val seeders: Int,
    val downloadSpeedBytesPerSec: Long,
    val loadedBytes: Long,
)

/** Host-provided Media3 video enhancer bridge so cloudstream needs no extra Gradle dependency. */
interface VideoEnhancerBridge {
    fun isSupported(context: Context): Boolean
    fun createEffects(preset: VideoEnhancePreset): List<Effect>
    fun updateActivePreset(preset: VideoEnhancePreset)
}

/** What the film player (Fragment) offers while it is alive. Implemented by [GeneratorPlayer]. */
interface CastPlayerHost {
    fun castFilm(): CastFilm?
    fun castNextSource(): FilmSnapshot?
    fun castNextEpisode()
    /**
     * [active] true: release the local player and show the poster.
     * false: [positionMs] >= 0 resumes locally there, < 0 only tears the cast screen down.
     */
    fun castSetActive(active: Boolean, positionMs: Long, play: Boolean)
    fun castSetStatus(text: String?, cancelLabel: String?, onCancel: (() -> Unit)?) {}
}

/** Copy of everything needed to keep casting after the player screen is closed. No Views. */
data class CastFilm(
    val generator: VideoGenerator<*>?,
    val index: Int,
    val state: VideoState,
    val profile: Int,
    val link: VideoLink?,
    val sub: SubtitleData?,
    val subOffset: Long,
    val positionMs: Long,
    val durationMs: Long,
)

/** Playback handoff for the host that embeds the CloudStream activity. Runs on the player looper. */
object CloudStreamPlayback {
    var onPlaybackStarted: (() -> Unit)? = null
    private var activePlayer: WeakReference<Player>? = null

    /** Set by the host to supply Media3 video enhancement shader effects. */
    @Volatile
    var videoEnhancerBridge: VideoEnhancerBridge? = null

    /** Set by the host. Null (default) means no cast button and no behaviour change. */
    @Volatile
    var castBridge: CastBridge? = null

    /** True while the film is on the TV: the phone player is silent and its controls drive the TV. */
    @Volatile
    var castActive: Boolean = false
        private set

    private val main = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(
        SupervisorJob() + Dispatchers.Default + CoroutineExceptionHandler { _, t -> logError(t) }
    )

    private var host: WeakReference<CastPlayerHost>? = null
    private var detached: CastFilm? = null
    private var castId: Int? = null
    private var episodeJob: Job? = null
    private var pendingEpisode: Runnable? = null
    private var episodeWaiter: ((FilmSnapshot?) -> Unit)? = null
    private var pendingCastStatus: Triple<String?, String?, (() -> Unit)?>? = null

    fun hasAttachedHost(): Boolean = host?.get() != null

    fun setCastStatus(text: String?, cancelLabel: String? = null, onCancel: (() -> Unit)? = null) {
        val status = if (text.isNullOrBlank()) null else Triple(text, cancelLabel, onCancel)
        pendingCastStatus = status
        main.post {
            host?.get()?.castSetStatus(status?.first, status?.second, status?.third)
        }
    }

    internal fun started(player: Player) {
        activePlayer = WeakReference(player)
        onPlaybackStarted?.invoke()
    }

    internal fun released(player: Player?) {
        if (activePlayer?.get() === player) activePlayer = null
    }

    fun pause() {
        activePlayer?.get()?.takeIf { it.playWhenReady }?.pause()
    }

    // region Host commands (main thread)

    /** Snapshot of what plays now (position comes from the TV while casting), null if nothing. */
    fun currentSnapshot(): FilmSnapshot? = try {
        currentFilm()?.let { buildSnapshot(it) }
    } catch (t: Throwable) {
        logError(t)
        null
    }

    val hasNextEpisode: Boolean
        get() = try {
            currentFilm()?.let { it.generator?.hasNext(it.index) == true } == true
        } catch (t: Throwable) {
            false
        }

    /**
     * The film moved to the TV: the phone player is released (silent) and shows the poster.
     * Returns the snapshot to send, or null when there is nothing to cast.
     */
    fun beginCasting(): FilmSnapshot? {
        if (!onMain()) return null
        return try {
            val film = currentFilm() ?: return null
            val snapshot = buildSnapshot(film)
            if (film.link == null || snapshot.isDrm) return null
            detached = film
            castId = film.state.generatorState?.id
            castActive = true
            host?.get()?.castSetActive(true, -1L, false)
            snapshot
        } catch (t: Throwable) {
            logError(t)
            null
        }
    }

    /** True only if torrent media type is enabled in settings AND already accepted this session. */
    fun canAutoUseTorrentInCast(context: Context): Boolean =
        isTorrentEnabledInSettings(context) && Torrent.hasAcceptedTorrentForThisSession == true

    private fun isTorrentEnabledInSettings(context: Context): Boolean {
        val default = TvType.entries.toTypedArray()
            .sorted()
            .filter { it != TvType.NSFW }
            .map { it.ordinal }
        val defaultSet = default.map { it.toString() }.toSet()
        val currentPrefMedia = try {
            PreferenceManager.getDefaultSharedPreferences(context)
                .getStringSet(context.getString(R.string.prefer_media_type_key), defaultSet)
                ?.mapNotNull { it.toIntOrNull() ?: return@mapNotNull null }
        } catch (_: Throwable) {
            null
        } ?: default
        return currentPrefMedia.contains(TvType.Torrent.ordinal)
    }

    /**
     * Checks torrent settings & session consent before touching TorrServer.
     * On manual cast (`isSourceFallback == false`) with undecided consent (`null`), shows the exact same
     * dialog as local playback. Source failover (`isSourceFallback == true`) never pops or starts unaccepted torrents.
     */
    suspend fun ensureTorrentAllowedForCast(
        context: Context,
        isSourceFallback: Boolean,
    ): TorrentCastPermission {
        if (!isTorrentEnabledInSettings(context)) {
            return TorrentCastPermission(false, context.getString(R.string.torrent_preferred_media))
        }
        when (Torrent.hasAcceptedTorrentForThisSession) {
            true -> return TorrentCastPermission(true)
            false -> return TorrentCastPermission(false, context.getString(R.string.torrent_not_accepted))
            null -> {
                if (isSourceFallback) {
                    return TorrentCastPermission(false, context.getString(R.string.torrent_not_accepted))
                }
                val result = CompletableDeferred<TorrentCastPermission>()
                main.post {
                    val act = CommonActivity.activity
                    if (act == null || act.isFinishing || act.isDestroyed) {
                        result.complete(TorrentCastPermission(false, act?.getString(R.string.torrent_not_accepted)))
                        return@post
                    }
                    try {
                        val listener = DialogInterface.OnClickListener { _, which ->
                            when (which) {
                                DialogInterface.BUTTON_POSITIVE -> {
                                    Torrent.hasAcceptedTorrentForThisSession = true
                                    result.complete(TorrentCastPermission(true))
                                }
                                else -> {
                                    Torrent.hasAcceptedTorrentForThisSession = false
                                    result.complete(TorrentCastPermission(false, act.getString(R.string.torrent_not_accepted)))
                                }
                            }
                        }
                        AlertDialog.Builder(act)
                            .setTitle(R.string.play_torrent_button)
                            .setMessage(R.string.torrent_info)
                            .setCancelable(false)
                            .setOnCancelListener {
                                if (!result.isCompleted) {
                                    result.complete(TorrentCastPermission(false, act.getString(R.string.torrent_not_accepted)))
                                }
                            }
                            .setPositiveButton(R.string.ok, listener)
                            .setNegativeButton(R.string.go_back, listener)
                            .show()
                            .setDefaultFocus()
                    } catch (t: Throwable) {
                        logError(t)
                        if (!result.isCompleted) {
                            result.complete(TorrentCastPermission(false, act.getString(R.string.torrent_not_accepted)))
                        }
                    }
                }
                return result.await()
            }
        }
    }

    suspend fun openTorrentForCast(snapshot: FilmSnapshot): TorrentCastStream = withContext(Dispatchers.IO) {
        val rawLink = newExtractorLink(
            source = snapshot.sourceName.orEmpty(),
            name = snapshot.title,
            url = snapshot.url,
            type = ExtractorLinkType.TORRENT
        ) {
            this.referer = ""
        }
        val (streamLink, status) = Torrent.transformLink(rawLink, forCast = true)
        val hash = status.hash?.takeIf { it.isNotBlank() } ?: throw IllegalStateException("Missing torrent hash")
        val selected = Torrent.selectTorrentFile(snapshot.url, status.fileStats)
        val length = selected?.length?.takeIf { it > 0L } ?: status.torrentSize ?: -1L
        TorrentCastStream(
            hash = hash,
            streamUrl = streamLink.url,
            fileLength = length,
            peers = status.activePeers ?: status.totalPeers ?: 0,
            seeders = status.connectedSeeders ?: 0,
            downloadSpeedBytesPerSec = status.downloadSpeed?.toLong() ?: 0L,
        )
    }

    suspend fun pollTorrentProgress(hash: String): TorrentCastProgress? = withContext(Dispatchers.IO) {
        runCatching {
            val status = Torrent.get(hash)
            TorrentCastProgress(
                hash = hash,
                peers = status.activePeers ?: status.totalPeers ?: 0,
                seeders = status.connectedSeeders ?: 0,
                downloadSpeedBytesPerSec = status.downloadSpeed?.toLong() ?: 0L,
                loadedBytes = status.bytesReadUsefulData ?: status.bytesRead ?: status.preloadedBytes ?: status.loadedSize ?: 0L,
            )
        }.getOrNull()
    }

    suspend fun releaseCastTorrent(hash: String?, keepForPhone: Boolean) {
        Torrent.releaseCastHash(hash, keepForPhone = keepForPhone)
    }

    /** The source failed on the TV: switch to the next mirror. Returns its snapshot or null if none left. */
    fun nextSource(): FilmSnapshot? {
        if (!onMain()) return null
        return try {
            host?.get()?.let { return it.castNextSource() }
            val film = detached ?: return null
            val next = nextLink(film) ?: return null
            val state = film.link?.let { film.state.addError(it) } ?: film.state
            val updated = film.copy(state = state, link = next.link, sub = null, positionMs = 0L)
            detached = updated
            buildSnapshot(updated)
        } catch (t: Throwable) {
            logError(t)
            null
        }
    }

    /**
     * Loads the next episode WITHOUT sound on the phone and calls [onReady] (main thread) with its
     * snapshot, or null when there is none or no source answered in time.
     */
    fun nextEpisode(onReady: (FilmSnapshot?) -> Unit) {
        main.post {
            try {
                cancelPendingEpisode(null)
                val h = host?.get()
                if (h != null) {
                    if (!hasNextEpisode) {
                        onReady(null)
                        return@post
                    }
                    episodeWaiter = onReady
                    val timeout = Runnable { cancelPendingEpisode(null) }
                    pendingEpisode = timeout
                    main.postDelayed(timeout, EPISODE_TIMEOUT_MS)
                    h.castNextEpisode()
                } else {
                    detachedNextEpisode(onReady)
                }
            } catch (t: Throwable) {
                logError(t)
                onReady(null)
            }
        }
    }

    /** Saves the TV's position the same way local playback does, so "continue watching" is right. */
    fun saveProgress(positionMs: Long, durationMs: Long) {
        try {
            if (durationMs <= 0L || positionMs < 0L) return
            val gs = currentFilm()?.state?.generatorState ?: return
            val tvType = (gs.meta as? ResultEpisode)?.tvType
            if (tvType?.isLiveStream() == true || tvType == TvType.NSFW) return
            DataStoreHelper.setViewPosAndResume(
                gs.id,
                positionMs.coerceAtMost(durationMs),
                durationMs,
                gs.meta,
                gs.nextMeta
            )
        } catch (t: Throwable) {
            logError(t)
        }
    }

    /** The TV is done (or the person wants the phone back): resume locally at [positionMs]. */
    fun returnToPhone(positionMs: Long, play: Boolean) {
        main.post {
            try {
                pendingCastStatus = null
                if (!castActive) return@post
                castActive = false
                castId = null
                cancelPendingEpisode(null)
                episodeJob?.cancel()
                host?.get()?.apply {
                    castSetStatus(null, null, null)
                    castSetActive(false, positionMs.coerceAtLeast(0L), play)
                }
                detached = null
            } catch (t: Throwable) {
                logError(t)
            }
        }
    }

    /** Same OkHttp client (with the provider's interceptor) the player uses for the current link. */
    fun httpClient(): OkHttpClient? = try {
        val link = currentFilm()?.link?.first
        val interceptor = link?.let { getApiFromNameNull(it.source)?.getVideoInterceptor(it) }
        if (link == null) null else app.baseClient.newBuilder().apply {
            if (interceptor != null) addInterceptor(interceptor)
        }.build()
    } catch (t: Throwable) {
        logError(t)
        null
    }

    /**
     * Downloads [url] through the player's client and the link's headers (plus [extraHeaders]).
     * Returns null on any failure or when the body is bigger than [maxBytes].
     */
    suspend fun fetch(
        url: String,
        extraHeaders: Map<String, String> = emptyMap(),
        maxBytes: Long = 64L * 1024 * 1024,
    ): ByteArray? = withContext(Dispatchers.IO) {
        try {
            val film = currentFilm()
            val client = httpClient() ?: return@withContext null
            val base = film?.link?.first?.let(::realHeaders) ?: emptyMap()
            val request = Request.Builder().url(url).apply {
                (base + extraHeaders).forEach { (k, v) -> header(k, v) }
            }.build()
            client.newCall(request).execute().use { response ->
                val body = response.body ?: return@use null
                if (!response.isSuccessful || (body.contentLength() > maxBytes)) {
                    null
                } else {
                    body.bytes().takeIf { it.size <= maxBytes }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            logError(t)
            null
        }
    }

    // endregion

    // region Player side (internal)

    internal fun attach(player: CastPlayerHost) {
        host = WeakReference(player)
        if (castActive) {
            player.castSetActive(true, -1L, false)
            pendingCastStatus?.let { player.castSetStatus(it.first, it.second, it.third) }
        }
    }

    /** The player screen is going away. While casting, keep a copy of the data so the TV keeps going. */
    internal fun detach(player: CastPlayerHost) {
        if (host?.get() !== player) return
        try {
            if (castActive) {
                player.castFilm()?.let { detached = it }
            } else {
                castBridge?.onSnapshot(null)
            }
        } catch (t: Throwable) {
            logError(t)
        }
        host = null
    }

    /** The player starts a link. Detects "another film started while one is on the TV". */
    internal fun linkLoading(player: CastPlayerHost, episodeId: Int?) {
        try {
            if (castActive) {
                val waiter = episodeWaiter
                if (waiter != null) {
                    castId = episodeId
                    val snapshot = snapshotOf(player.castFilm(), startAtZero = true)
                    cancelPendingEpisode(snapshot)
                } else if (castId != null && episodeId != castId) {
                    castActive = false
                    castId = null
                    detached = null
                    player.castSetActive(false, -1L, false)
                    castBridge?.onCastReplaced()
                }
            } else {
                castBridge?.let { bridge ->
                    main.post { bridge.onSnapshot(snapshotOf(player.castFilm())) }
                }
            }
        } catch (t: Throwable) {
            logError(t)
        }
    }

    internal fun castPlayPause(play: Boolean) {
        val bridge = castBridge ?: return
        try {
            if (play) bridge.castPlay() else bridge.castPause()
        } catch (t: Throwable) {
            logError(t)
        }
    }

    internal fun castSeekTo(positionMs: Long) {
        try {
            castBridge?.castSeekTo(positionMs.coerceAtLeast(0L))
        } catch (t: Throwable) {
            logError(t)
        }
    }

    internal fun castPosition(): Long = try {
        castBridge?.castPositionMs() ?: 0L
    } catch (t: Throwable) {
        0L
    }

    internal fun castDuration(): Long = try {
        castBridge?.castDurationMs() ?: 0L
    } catch (t: Throwable) {
        0L
    }

    internal fun castIsPlaying(): Boolean = try {
        castBridge?.castIsPlaying() == true
    } catch (t: Throwable) {
        false
    }

    // endregion

    private fun onMain() = Looper.myLooper() == Looper.getMainLooper()

    private fun currentFilm(): CastFilm? = host?.get()?.castFilm() ?: detached

    private fun cancelPendingEpisode(snapshot: FilmSnapshot?) {
        pendingEpisode?.let { main.removeCallbacks(it) }
        pendingEpisode = null
        val waiter = episodeWaiter
        episodeWaiter = null
        waiter?.invoke(snapshot)
    }

    private fun nextLink(film: CastFilm): DisplayLink? {
        val state = film.state
        return state.sortLinks(film.profile).firstOrNull {
            it.shouldUseLink && it.link != film.link && it.link !in state.erroredLinks
        }
    }

    private fun detachedNextEpisode(onReady: (FilmSnapshot?) -> Unit) {
        val film = detached
        val gen = film?.generator
        if (film == null || gen == null || !gen.hasNext(film.index)) {
            onReady(null)
            return
        }
        episodeJob?.cancel()
        val index = film.index + 1
        val lock = Any()
        var state = VideoState(
            loading = Resource.Loading(),
            generatorState = GeneratorState(
                meta = gen.videos.getOrNull(index),
                nextMeta = gen.videos.getOrNull(index + 1),
                allMeta = gen.videos,
                response = (gen as? RepoLinkGenerator)?.page,
                index = index,
                id = gen.getId(index),
            ),
            instance = film.state.instance + 1
        )
        castId = state.generatorState?.id
        episodeJob = scope.launch {
            val loader = launch {
                try {
                    gen.generateLinks(
                        clearCache = false,
                        sourceTypes = LOADTYPE_CHROMECAST,
                        callback = { link -> synchronized(lock) { state = state.add(link) } },
                        subtitleCallback = { sub -> synchronized(lock) { state = state.add(sub) } },
                        offset = index,
                        isCasting = false
                    )
                } catch (e: CancellationException) {
                    throw e
                } catch (t: Throwable) {
                    logError(t)
                }
            }
            var waited = 0L
            var first: DisplayLink? = null
            while (waited < EPISODE_TIMEOUT_MS && first == null) {
                delay(200)
                waited += 200
                val s = synchronized(lock) { state }
                first = s.sortLinks(film.profile).firstOrNull { it.shouldUseLink }
            }
            val s = synchronized(lock) { state }
            val updated = film.copy(
                index = index, state = s, link = first?.link, sub = null, subOffset = 0L,
                positionMs = 0L, durationMs = 0L
            )
            withContext(Dispatchers.Main) {
                if (first == null) {
                    onReady(null)
                } else {
                    detached = updated
                    onReady(buildSnapshot(updated, startAtZero = true))
                }
            }
            // Keep collecting so the next source works, then store the full list.
            loader.join()
            val full = synchronized(lock) { state }
            withContext(Dispatchers.Main) {
                if (detached?.state?.generatorState?.id == full.generatorState?.id) {
                    detached = detached?.copy(state = full)
                }
            }
        }
    }

    private fun realHeaders(link: ExtractorLink): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        if (link.headers.keys.none { it.equals("User-Agent", ignoreCase = true) }) {
            out["User-Agent"] = USER_AGENT
        }
        if (link.referer.isNotBlank()) out["referer"] = link.referer
        out.putAll(link.headers)
        return out
    }

    internal fun snapshotOf(film: CastFilm?, startAtZero: Boolean = false): FilmSnapshot? =
        film?.let { buildSnapshot(it, startAtZero) }

    private fun buildSnapshot(film: CastFilm, startAtZero: Boolean = false): FilmSnapshot {
        val gs = film.state.generatorState
        val meta = gs?.meta
        val link = film.link?.first
        val localUri = if (link == null) film.link?.second?.uri?.toString() else null

        val title: String
        var episodeSubtitle: String? = null
        var tvType: TvType? = null
        when (meta) {
            is ResultEpisode -> {
                title = meta.headerName
                tvType = meta.tvType
                if (!meta.tvType.isMovieType()) {
                    val prefix = listOfNotNull(meta.season?.let { "S$it" }, "E${meta.episode}")
                        .joinToString(":")
                    episodeSubtitle = listOfNotNull(prefix, meta.name?.takeIf { it.isNotBlank() })
                        .joinToString(" ")
                }
            }

            is ExtractorUri -> {
                title = meta.headerName ?: meta.displayName ?: meta.name
                tvType = meta.tvType
            }

            else -> title = link?.name.orEmpty()
        }

        val subtitles = film.state.subtitles
            .filter { it.origin == SubtitleOrigin.URL && it.getFixedUrl().startsWith("http") }
            .map {
                FilmSubtitle(
                    url = it.getFixedUrl(),
                    name = it.name,
                    language = it.getIETF_tag() ?: it.languageCode,
                    mime = it.mimeType,
                    headers = it.headers
                )
            }
        val selected = film.sub
            ?.takeIf { it.origin == SubtitleOrigin.URL }
            ?.let { sub -> subtitles.firstOrNull { it.url == sub.getFixedUrl() && it.name == sub.name } }

        val position = if (startAtZero) 0L else if (castActive) castPosition() else film.positionMs
        val duration = if (startAtZero) 0L else if (castActive) castDuration() else film.durationMs

        return FilmSnapshot(
            episodeId = gs?.id,
            title = title,
            episodeSubtitle = episodeSubtitle,
            posterUrl = gs?.response?.posterUrl ?: (meta as? ResultEpisode)?.poster,
            url = link?.url.orEmpty(),
            type = when (link?.type) {
                ExtractorLinkType.VIDEO -> FilmLinkType.VIDEO
                ExtractorLinkType.M3U8 -> FilmLinkType.M3U8
                ExtractorLinkType.DASH -> FilmLinkType.DASH
                else -> FilmLinkType.OTHER
            },
            headers = link?.let(::realHeaders).orEmpty(),
            audioTracks = link?.audioTracks.orEmpty().map { FilmAudioTrack(it.url, it.headers.orEmpty()) },
            subtitles = subtitles,
            selectedSubtitle = selected,
            subtitleDelayMs = film.subOffset,
            positionMs = position.coerceAtLeast(0L),
            durationMs = duration.coerceAtLeast(0L),
            isLive = tvType?.isLiveStream() == true,
            isDrm = link is DrmExtractorLink,
            isTorrent = link?.type == ExtractorLinkType.TORRENT || link?.type == ExtractorLinkType.MAGNET,
            localUri = localUri,
            sourceName = link?.source,
            hasNextSource = nextLink(film) != null,
            hasNextEpisode = film.generator?.hasNext(film.index) == true,
            selectedLocalAudioOrdinal = if (localUri != null) selectedLocalAudioOrdinal() else null,
        )
    }

    private fun selectedLocalAudioOrdinal(): Int? {
        val player = activePlayer?.get() ?: return null
        val overrides = player.trackSelectionParameters.overrides
        var ordinal = 0
        for (group in player.currentTracks.groups) {
            if (group.type != C.TRACK_TYPE_AUDIO) continue
            for (track in 0 until group.length) {
                if (overrides[group.mediaTrackGroup] != null && group.isTrackSelected(track)) return ordinal
                ordinal++
            }
        }
        return null
    }

    private const val EPISODE_TIMEOUT_MS = 25_000L
}
