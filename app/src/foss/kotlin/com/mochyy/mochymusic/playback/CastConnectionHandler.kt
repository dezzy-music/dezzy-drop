// CastConnectionHandler.kt

package com.mochyy.mochymusic.playback

import android.content.Context
import android.content.Intent
import android.media.MediaMetadataRetriever
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.Uri
import android.net.NetworkRequest
import android.os.SystemClock
import android.security.NetworkSecurityPolicy
import androidx.compose.runtime.Stable
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.Player
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.backend.CatalogBackend
import com.mochyy.mochymusic.cast.CastDeviceFormat
import com.mochyy.mochymusic.cast.CastDeviceKind
import com.mochyy.mochymusic.cast.CastDiscovery
import com.mochyy.mochymusic.cast.DeviceFormatProfile
import com.mochyy.mochymusic.cast.Fmp4HlsRoute
import com.mochyy.mochymusic.cast.YouTubeCastMode
import com.mochyy.mochymusic.cast.YouTubeRokuHls
import com.mochyy.mochymusic.cast.CastLocalFiles
import com.mochyy.mochymusic.cast.CastNow
import com.mochyy.mochymusic.cast.CastSource
import com.mochyy.mochymusic.cast.CastSourceInput
import com.mochyy.mochymusic.cast.ExternalCast
import com.mochyy.mochymusic.cast.LocalAudioForCast
import com.mochyy.mochymusic.cast.LocalAudioPlan
import com.mochyy.mochymusic.cast.LocalAudioRules
import com.mochyy.mochymusic.cast.LocalContainer
import com.mochyy.mochymusic.cast.RadioForCast
import com.mochyy.mochymusic.cast.RokuRenderer
import com.mochyy.mochymusic.cast.StallWatch
import com.mochyy.mochymusic.cast.deviceFormatProfile
import com.mochyy.mochymusic.cast.radioOpenerFor
import com.mochyy.mochymusic.cast.CastLocks
import com.mochyy.mochymusic.extensions.metadata
import com.mochyy.mochymusic.cast.CastMediaProxy
import com.mochyy.mochymusic.cast.ChromecastQueuePolicy
import com.mochyy.mochymusic.cast.ChromecastRenderer
import com.mochyy.mochymusic.cast.ComputerRenderer
import com.mochyy.mochymusic.cast.DlnaRenderer
import com.mochyy.mochymusic.cast.FoundReceiver
import com.mochyy.mochymusic.cast.RemoteMedia
import com.mochyy.mochymusic.cast.RemoteRenderer
import com.mochyy.mochymusic.cast.RemoteState
import com.mochyy.mochymusic.cast.TvLyrics
import com.mochyy.mochymusic.cast.TvStyle
import com.mochyy.mochymusic.cast.TvVideoSource
import com.mochyy.mochymusic.constants.CastTvStyleKey
import com.mochyy.mochymusic.constants.CastVideoSubtitlesKey
import com.mochyy.mochymusic.constants.NewCastEngineKey
import com.mochyy.mochymusic.db.entities.LyricsEntity
import com.mochyy.mochymusic.lyrics.LyricsHelper
import com.mochyy.mochymusic.lyrics.LyricsUtils
import com.mochyy.mochymusic.ui.component.TopToaster
import com.mochyy.mochymusic.utils.AppProxy
import com.mochyy.mochymusic.ui.player.VideoTimeline
import com.mochyy.mochymusic.ui.player.findOfficialVideoFor
import com.mochyy.mochymusic.ui.player.video.VideoDash
import com.mochyy.mochymusic.ui.player.videoTimelineFor
import com.mochyy.mochymusic.ui.utils.resize
import com.mochyy.mochymusic.utils.dataStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import timber.log.Timber
import java.io.File
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import java.util.concurrent.atomic.AtomicInteger
import com.mochyy.mochymusic.models.MediaMetadata as AppMediaMetadata

/** casting without google play services: chromecasts over the cast protocol and dlna renderers over upnp (docs/notes/cast.md) */
@Stable
class CastConnectionHandler(
    private val context: Context,
    parentScope: CoroutineScope,
    private val musicService: MusicService,
) {
    private val scope = CoroutineScope(
        parentScope.coroutineContext + SupervisorJob(parentScope.coroutineContext[Job]) +
            CoroutineExceptionHandler { _, failure ->
                Timber.tag("DezzyCast").w("Cast task ended: %s", failure.javaClass.simpleName)
                disconnect()
            },
    )
    private val locks = CastLocks(context, scope)
    private val connectivity = context.getSystemService(ConnectivityManager::class.java)
    private var networkCallback: ConnectivityManager.NetworkCallback? = null
    private val _isReconnecting = MutableStateFlow(false)
    val isReconnecting: StateFlow<Boolean> = _isReconnecting.asStateFlow()

    private val _isCasting = MutableStateFlow(false)
    val isCasting: StateFlow<Boolean> = _isCasting.asStateFlow()

    private val _isConnecting = MutableStateFlow(false)
    val isConnecting: StateFlow<Boolean> = _isConnecting.asStateFlow()

    private val _castDeviceName = MutableStateFlow<String?>(null)
    val castDeviceName: StateFlow<String?> = _castDeviceName.asStateFlow()

    private val _castPosition = MutableStateFlow(0L)
    val castPosition: StateFlow<Long> = _castPosition.asStateFlow()

    private val _castDuration = MutableStateFlow(0L)
    val castDuration: StateFlow<Long> = _castDuration.asStateFlow()

    private val _castIsPlaying = MutableStateFlow(false)
    val castIsPlaying: StateFlow<Boolean> = _castIsPlaying.asStateFlow()

    private val _castIsBuffering = MutableStateFlow(false)
    val castIsBuffering: StateFlow<Boolean> = _castIsBuffering.asStateFlow()

    private val _castFailed = MutableStateFlow(false)
    val castFailed: StateFlow<Boolean> = _castFailed.asStateFlow()

    private val _castVolume = MutableStateFlow(1.0f)
    val castVolume: StateFlow<Float> = _castVolume.asStateFlow()

    private val _canControlVolume = MutableStateFlow(true)
    val canControlVolume: StateFlow<Boolean> = _canControlVolume.asStateFlow()

    private val _isRelativeVolume = MutableStateFlow(false)
    val isRelativeVolume: StateFlow<Boolean> = _isRelativeVolume.asStateFlow()

    private val lastVolumeStepAtMs = java.util.concurrent.atomic.AtomicLong(0L)

    private val _tvScreens = MutableStateFlow(false)

    /** true only while connected to a Chromecast that opened Dezzy's own receiver page and answered its hello */
    val tvScreens: StateFlow<Boolean> = _tvScreens.asStateFlow()

    private val _castNow = MutableStateFlow<CastNow?>(null)

    /** what the tv plays now, for the phone's control card */
    val castNow: StateFlow<CastNow?> = _castNow.asStateFlow()

    // something that isn't in the phone's queue (a film, a video) is on the tv; its owner drives it through ExternalCast
    private val _externalActive = MutableStateFlow(false)
    val externalActive: StateFlow<Boolean> = _externalActive.asStateFlow()
    @Volatile private var external: ExternalCast? = null

    /** loaded instead of the current song when the next connection is made, then cleared */
    @Volatile var pendingExternal: ExternalCast? = null

    // what the current item is (song, radio, book...) and the item itself, so a reload (a retry, a screen change) loads the same thing
    @Volatile private var currentSource: CastSource? = null
    private var currentItem: MediaItem? = null

    // a plan that ended without a load and already told the person: skip on, or give the item back to the phone
    private enum class PlanOutcome { Skip, ToPhone }
    @Volatile private var planOutcome: PlanOutcome? = null

    // a station paused for long closes on the phone, and playing again goes back to live with a fresh load
    private var radioPausedAt = 0L
    private var lastSpokenSaveAt = 0L

    // the load whose book or episode was already marked as finished, so a later save doesn't take the mark away
    private var spokenDone = -1L

    // true while moving the phone's queue silently to match a Chromecast QUEUE_INSERT auto-advance (prevents duplicate LOAD)
    @Volatile var isSyncingFromCast: Boolean = false
        private set
    private var syncResetJob: Job? = null

    /** Safety switch from Settings -> Experimental ("Transmisión nueva"), default ON. */
    @Volatile var newCastEngineEnabled: Boolean = true
        private set

    private var queueState = ChromecastQueuePolicy.State()
    private var queuedServed: CastMediaProxy.ServedTrack? = null
    private var queuedCoverUrl: String? = null
    private var queuedMetadata: AppMediaMetadata? = null
    private var queuedItem: MediaItem? = null
    private var queueInsertJob: Job? = null
    private var queueCancelPendingItemId: Int = -1
    private var queueCancelPendingMediaId: String? = null

    /** a cast receiver on the network, as the player's device sheet lists it */
    data class CastTarget(val id: String, val name: String, val detail: String?)

    private val discovery = CastDiscovery(context)
    // defer proxy and http client setup until the user actually casts to a receiver
    @Volatile private var mediaProxyInit = false
    private val mediaProxy by lazy {
        mediaProxyInit = true
        // http sources only where the app's own network rule lets that host through, as everywhere else in the app
        CastMediaProxy(
            File(context.cacheDir, "cast"),
            maxEntries = ProxyEntries,
            cleartextAllowed = { host -> NetworkSecurityPolicy.getInstance().isCleartextTrafficPermitted(host) },
        ).apply {
            onClientActivity = { (renderer as? ChromecastRenderer)?.noteBridgeActivity() }
        }
    }

    val targets: StateFlow<List<CastTarget>> = discovery.found
        .map { found -> found.map { CastTarget(it.id, it.name, it.detail) } }
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000L), emptyList())

    @Volatile private var renderer: RemoteRenderer? = null
    private var connectJob: Job? = null
    private var prefetchJob: Job? = null
    private var prefetchId: String? = null
    private data class PreparedTrack(val track: CastMediaProxy.ServedTrack, val renewals: AtomicInteger)
    private var prefetched: PreparedTrack? = null
    private var activeRenewals = AtomicInteger()
    private var revision = 0L
    private val loadLock = Mutex()
    private var loadPending = false
    private var wantsPlayback = true
    private var failures = 0
    private var finishedLoad = -1L
    private val stallWatch = StallWatch()
    private var radioRetries = 0
    private var watchJob: Job? = null
    private var positionJob: Job? = null
    private var loadJob: Job? = null
    private var currentMediaId: String? = null

    // the song the tv was last told to play, which lags behind [currentMediaId] while the next one is got ready
    private var tvMediaId: String? = null

    // a film or video was on the tv when this song took it: the tv goes quiet while the song loads
    private var externalWasOn = false
    private var lastLoadedMetadata: AppMediaMetadata? = null
    private var triedWebm = false

    // the position a load starts from, in song time until the load is planned (a video's start is worked out then)
    private var lastLoadStartMs: Long = 0L

    // the tv screens the person chose (written by the appearance screen, read from the preferences and applied live)
    private var tvStyle = TvStyle.COVER
    private var tvSubtitles = true

    // what is loaded on the tv is the song's official video, whose own times the phone shows then
    @Volatile private var videoActive = false
    @Volatile private var videoTimeline: VideoTimeline? = null

    // the song that had no official video (or whose video failed), so it isn't tried again while it plays
    private var videoRejectedId: String? = null
    private var lyricsJob: Job? = null

    // what a load puts on the tv; a new kind of content (radio, audiobook, film) adds a plan in planFor with its own RemoteMedia
    private class LoadPlan(
        // what the bridge serves for it, kept and dropped as one
        val served: CastMediaProxy.ServedTrack,
        val media: RemoteMedia,
        val startMs: Long,
        // messages for Dezzy's page sent just before the load: key to json
        val tvMessages: List<Pair<String, String>> = emptyList(),
        val isVideo: Boolean = false,
        // lyrics and the like, once the load has been sent
        val followUp: (() -> Unit)? = null,
    )

    private class VideoSync(val timeline: VideoTimeline?, val rawLyrics: String?)

    fun initialize(): Boolean {
        // clear leftover cast temp files from earlier sessions so phone storage never stays bloated
        scope.launch(Dispatchers.IO) {
            runCatching {
                File(context.cacheDir, "cast").listFiles()?.forEach { file ->
                    if (file.name.startsWith("cast_raw_") || file.name.startsWith("cast_play_")) file.delete()
                }
            }
        }
        observeTvPreferences()
        return true
    }

    /** Live millisecond-accurate position on the active cast receiver (for smooth 60/120fps seekbars & lyrics). */
    fun currentPositionNow(): Long {
        val target = renderer ?: return _castPosition.value
        if (loadPending || (target.deviceFormatProfile().supportsTvScreens && target.state.value.loadId != revision)) {
            return _castPosition.value
        }
        return target.positionNow()
    }

    // only while the device sheet is open: searching keeps the wifi radio busy
    fun startDiscovery() = discovery.start()

    fun stopDiscovery() = discovery.stop()

    fun connectTo(id: String) {
        val receiver = discovery.found.value.firstOrNull { it.id == id } ?: return
        changeConnection {
            // a film keeps the phone's app in the background: the service is started for real so it isn't destroyed when the app lets go of it
            runCatching { context.startService(Intent(context, MusicService::class.java)) }
            // a tv that had a film or video on it, taken over by another tv: the new one gets no music the person wasn't playing
            val hadExternal = external != null
            if (renderer != null) endSession(stopReceiver = true)
            _isConnecting.value = true
            var suppressedConnectToast = false
            val next: RemoteRenderer = when (receiver) {
                is FoundReceiver.Chromecast -> ChromecastRenderer(receiver.host, receiver.port, findHost = {
                    discovery.rediscover(receiver.id)
                }, localVideoDeviceId = receiver.id, localVideoModel = receiver.detail)
                is FoundReceiver.Dlna -> DlnaRenderer(
                    avTransportUrl = receiver.avTransportUrl,
                    renderingControlUrl = receiver.renderingControlUrl,
                    connectionManagerUrl = receiver.connectionManagerUrl,
                )
                is FoundReceiver.Computer -> ComputerRenderer(receiver.id, receiver.formats)
                is FoundReceiver.Roku -> RokuRenderer(
                    initialHost = receiver.host,
                    ecpPort = receiver.ecpPort,
                    udpPort = receiver.udpPort,
                    onLimitedModeFallback = { reason ->
                        when (reason) {
                            RokuRenderer.LimitedFallbackReason.CHANNEL_NOT_INSTALLED -> {
                                suppressedConnectToast = true
                                TopToaster.error(context.getString(R.string.cast_roku_not_installed))
                            }
                            RokuRenderer.LimitedFallbackReason.LIMITED_MODE,
                            RokuRenderer.LimitedFallbackReason.ECP_UNAVAILABLE -> {
                                TopToaster.show(context.getString(R.string.cast_roku_open_channel))
                            }
                        }
                    },
                    onVolumeUnsupported = {
                        _isRelativeVolume.value = false
                        TopToaster.show(context.getString(R.string.cast_volume_unsupported))
                        musicService.onCastStateChanged()
                    },
                )
            }
            locks.keepAwake()
            try {
                Timber.tag("DezzyCast").i("Connecting to %s", next.javaClass.simpleName)
                next.connect()
            } catch (e: Exception) {
                withContext(NonCancellable) { runCatching { next.close(stopPlayback = false) } }
                locks.release()
                _isConnecting.value = false
                if (e is CancellationException) throw e
                Timber.tag("DezzyCast").w("Connection failed: %s", e.javaClass.simpleName)
                if (!suppressedConnectToast) {
                    TopToaster.error(context.getString(R.string.cast_couldnt_connect, receiver.name))
                }
                return@changeConnection
            }
            renderer = next
            // the bridge only answers the computer it was sent to
            if (next is ComputerRenderer) mediaProxy.onlyClient = next.host.takeIf { it.isNotBlank() }
            if (receiver is FoundReceiver.Chromecast) discovery.remember(receiver)
            if (next is ChromecastRenderer) {
                watchNetwork(next)
                bindChromecastQueueCallbacks(next)
            }
            if (newCastEngineEnabled) {
                musicService.player.playWhenReady = false
                musicService.player.volume = 0f
            }
            _castDeviceName.value = receiver.name
            _castVolume.value = next.state.value.volume
            _canControlVolume.value = next.deviceFormatProfile().supportsVolumeControl
            _isRelativeVolume.value = next.supportsRelativeVolume
            _tvScreens.value = next.state.value.tvScreens
            _isCasting.value = true
            musicService.onCastStateChanged()
            _isConnecting.value = false
            watch(next)
            val pending = pendingExternal
            pendingExternal = null
            if (pending != null) loadExternal(pending) else if (!hadExternal) loadCurrentMedia()
        }
    }

    /** Lets the tv go. The phone carries on at the same second: paused, or, with [keepPlaying], sounding if the tv was playing. */
    fun disconnect(keepPlaying: Boolean = false) = changeConnection { endSession(stopReceiver = true, keepPlaying = keepPlaying) }

    private fun changeConnection(action: suspend () -> Unit) {
        val previous = connectJob
        previous?.cancel()
        connectJob = scope.launch {
            previous?.join()
            action()
        }
    }

    private fun watchNetwork(target: ChromecastRenderer) {
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) = target.networkAvailable()
            override fun onLost(network: Network) = target.networkLost()
        }
        val request = NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI).build()
        runCatching { connectivity?.registerNetworkCallback(request, callback) }
            .onSuccess { networkCallback = callback }
    }

    private fun stopWatchingNetwork() {
        networkCallback?.let { runCatching { connectivity?.unregisterNetworkCallback(it) } }
        networkCallback = null
    }

    fun loadCurrentMedia() {
        val item = musicService.player.currentMediaItem ?: return
        loadItem(item)
    }

    /**
     * Puts whatever the phone has on the tv: a song, a file on the phone, a radio station, a podcast episode or an audiobook chapter.
     * Title, author and cover come from the item. [startMs] and [keepPlayState] are as in [loadMedia].
     */
    fun loadItem(item: MediaItem, startMs: Long? = null, keepPlayState: Boolean = false) {
        loadMedia(item.metadata ?: metadataOf(item), startMs, keepPlayState, item)
    }

    // an item with no song data (radio, podcast, audiobook) as the song data the rest of this class reads
    private fun metadataOf(item: MediaItem): AppMediaMetadata {
        val meta = item.mediaMetadata
        val artist = meta.artist?.toString()?.trim()?.takeIf { it.isNotEmpty() }
        return AppMediaMetadata(
            id = item.mediaId,
            title = meta.title?.toString().orEmpty(),
            artists = listOfNotNull(artist).map { AppMediaMetadata.Artist(id = null, name = it) },
            duration = ((meta.durationMs ?: 0L) / 1000L).toInt().coerceAtLeast(0),
            thumbnailUrl = meta.artworkUri?.toString(),
            localUri = item.localConfiguration?.uri?.toString(),
        )
    }

    /**
     * Puts a song on the tv. [startSongMs] is where in the song to begin; left out, it is the phone's own position when this
     * is the song the phone has, else 0. [keepPlayState] keeps the tv's pause as it is (a change of screens), else it plays.
     * [item] is what the phone has (its kind is read from it); left out, the phone's current item when it is this one, else a song.
     */
    fun loadMedia(
        metadata: AppMediaMetadata,
        startSongMs: Long? = null,
        keepPlayState: Boolean = false,
        item: MediaItem? = null,
    ) {
        val target = renderer ?: return
        val player = musicService.player
        val itemNow = item ?: player.currentMediaItem?.takeIf { it.mediaId == metadata.id }
        val source = itemNow?.let(musicService::castSourceOf)
            ?: CastSource.decide(CastSourceInput(metadata.id, uri = metadata.localUri, title = metadata.title))
        val start = startSongMs ?: when {
            source.live -> 0L
            player.currentMediaItem?.mediaId == metadata.id -> player.currentPosition.coerceAtLeast(0L)
            else -> 0L
        }
        // a song picked from the queue takes the tv from a film or video
        val videoOrFilmWasOn = stopExternal(replaced = true)
        externalWasOn = videoOrFilmWasOn
        com.mochyy.mochymusic.cast.CastHub.songTookTv()
        // the book or episode that was on keeps its place before the next one takes over
        if (metadata.id != currentMediaId) saveSpokenNow()
        player.pause()
        val ready = prefetched?.takeIf { prefetchId == metadata.id && source is CastSource.Song }
        clearPrefetch(ready?.track)
        cancelQueuedTrack(sendRemove = false)
        queueState = ChromecastQueuePolicy.onFreshLoad(queueState, metadata.id)
        activeRenewals = ready?.renewals ?: AtomicInteger()
        if (metadata.id != currentMediaId) videoRejectedId = null
        currentMediaId = metadata.id
        currentSource = source
        currentItem = itemNow
        lastLoadedMetadata = metadata
        lastLoadStartMs = start
        radioPausedAt = 0L
        if (!keepPlayState) wantsPlayback = true
        triedWebm = false
        planOutcome = null
        _castPosition.value = start
        _castDuration.value = if (source.live) 0L else metadata.duration.toLong().coerceAtLeast(0L) * 1000L
        _castFailed.value = false
        _castNow.value = CastNow(
            title = metadata.title,
            subtitle = metadata.artists.joinToString(", ") { it.name },
            artworkUrl = metadata.thumbnailUrl,
            live = source.live,
            canSkip = !source.live || player.hasNextMediaItem() || player.hasPreviousMediaItem(),
        )
        scheduleLoad(target, metadata, preferMp4 = true, ready = ready?.track)
    }

    /**
     * Puts something from outside the phone's queue (a film, a video) on the tv. Its owner [content] plans the load and is told how it goes.
     * [keepPlayState] keeps the tv's pause as it is (a reload of the same thing), else it plays.
     */
    fun loadExternal(content: ExternalCast, keepPlayState: Boolean = false) {
        val target = renderer ?: return
        val before = external
        // what the tv played before is let go of while this is got ready, as in scheduleLoad
        val somethingOn = tvMediaId != null || before != null
        if (before != null && before !== content) stopExternal(replaced = true)
        saveSpokenNow()
        musicService.player.pause()
        clearPrefetch()
        cancelQueuedTrack(sendRemove = false)
        queueState = ChromecastQueuePolicy.onFreshLoad(queueState, null)
        external = content
        _externalActive.value = true
        currentSource = null
        currentItem = null
        currentMediaId = null
        tvMediaId = null
        lastLoadedMetadata = null
        videoActive = false
        videoTimeline = null
        planOutcome = null
        if (!keepPlayState) wantsPlayback = true
        val load = ++revision
        loadPending = true
        loadJob?.cancel()
        lyricsJob?.cancel()
        locks.keepAwake()
        _castFailed.value = false
        _castIsBuffering.value = true
        // the new name is shown at once (as loadMedia does), not after the plan ends: until then the last thing's name stayed on
        content.initialNow?.let {
            _castPosition.value = 0L
            _castDuration.value = 0L
            _castNow.value = it
        }
        musicService.onCastStateChanged()
        loadJob = scope.launch {
            val hush = if (somethingOn && target.deviceFormatProfile().supportsTvScreens) {
                launch {
                    delay(HushAfterMs)
                    runCatching { target.pause() }
                }
            } else {
                null
            }
            val plan = try {
                content.plan(target, mediaProxy, load)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Timber.tag("DezzyCast").w("External plan failed: %s", e.javaClass.simpleName)
                TopToaster.error(context.getString(R.string.cast_tv_external_failed, _castDeviceName.value.orEmpty()))
                null
            }
            hush?.cancel()
            if (renderer !== target || revision != load || external !== content) {
                plan?.served?.let(mediaProxy::discard)
                return@launch
            }
            if (plan == null) {
                loadPending = false
                externalGaveUp(content, target)
                return@launch
            }
            try {
                loadLock.withLock {
                    if (renderer !== target || revision != load || external !== content) {
                        mediaProxy.discard(plan.served)
                        return@withLock
                    }
                    mediaProxy.activate(plan.served)
                    letPreviousGo(plan.served)
                    loadPending = false
                    _castPosition.value = plan.startMs
                    _castDuration.value = plan.media.durationMs
                    _castNow.value = plan.now
                    if (target.deviceFormatProfile().supportsTvScreens) {
                        plan.tvMessages.forEach { (key, json) -> target.tvMessage(key, json) }
                    }
                    target.load(plan.media.copy(autoplay = wantsPlayback, loadId = load), plan.startMs)
                    if (target is ChromecastRenderer && plan.tvMessages.none { (_, json) -> "\"marca\":" in json }) sendBrandMark(target)
                    musicService.onCastStateChanged()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Timber.tag("DezzyCast").w("External load failed: %s", e.javaClass.simpleName)
                if (renderer === target && revision == load && external === content) externalFailed(content, target)
            }
        }
    }

    /** A film retry must not replace a different load that won while the retry was queued. */
    internal fun reloadExternal(content: ExternalCast, keepPlayState: Boolean): Boolean {
        if (renderer == null || external !== content) return false
        loadExternal(content, keepPlayState)
        return true
    }

    internal fun abandonExternalReload(content: ExternalCast) {
        val target = renderer ?: return
        if (external === content) {
            loadPending = false
            externalGaveUp(content, target)
        }
    }

    // what the tv played before is let go of now: a station's relay and a converted file stop costing the phone anything
    private var activeServed: CastMediaProxy.ServedTrack? = null

    private fun letPreviousGo(now: CastMediaProxy.ServedTrack) {
        activeServed?.takeIf { it != now }?.let(mediaProxy::discard)
        activeServed = now
    }

    // the tv turned the external content down: its owner may have another source ready, else the person is told and it is let go
    private fun externalFailed(content: ExternalCast, target: RemoteRenderer) {
        loadPending = false
        if (content.onFailed(_castPosition.value)) return
        externalGaveUp(content, target)
    }

    private fun externalGaveUp(content: ExternalCast, target: RemoteRenderer) {
        _castIsPlaying.value = false
        _castIsBuffering.value = false
        _castFailed.value = true
        // its owner has already told the person why. A song the tv may still have on from before is paused, as nothing here drives it now
        command { it.pause() }
        if (external === content) {
            external = null
            _externalActive.value = false
            _castNow.value = null
        }
        content.onStopped(_castPosition.value, _castDuration.value, false, false)
        musicService.onCastStateChanged()
    }

    // lets the external content go (a queue song replaced it); true when there was one
    private fun stopExternal(replaced: Boolean): Boolean {
        val content = external ?: return false
        val position = _castPosition.value
        val duration = _castDuration.value
        val wasPlaying = _castIsPlaying.value && !_castIsBuffering.value
        external = null
        _externalActive.value = false
        videoActive = false
        content.onStopped(position, duration, wasPlaying, replaced)
        return true
    }

    // the place of the book or episode on the tv goes to its library (the phone's own player sits at an old second while casting)
    private fun saveSpokenNow() {
        val source = currentSource
        if (source !is CastSource.Audiobook && source !is CastSource.Podcast) return
        if (loadPending || renderer == null || spokenDone == revision) return
        val position = currentPositionNow()
        if (position <= 0L) return
        lastSpokenSaveAt = SystemClock.elapsedRealtime()
        musicService.saveSpokenProgressFromCast(source.info.mediaId, position, _castDuration.value)
    }

    /** The person changed the speed of a book or podcast on the phone: the tv follows it live. */
    fun onSpokenSpeedChanged(speed: Float) {
        val source = currentSource ?: return
        if (source !is CastSource.Audiobook && source !is CastSource.Podcast) return
        val rate = source.playbackRate(speed)
        command { it.setPlaybackRate(rate) }
    }

    private fun scheduleLoad(
        target: RemoteRenderer,
        metadata: AppMediaMetadata,
        preferMp4: Boolean,
        ready: CastMediaProxy.ServedTrack? = null,
    ) {
        val hushForExternal = externalWasOn
        externalWasOn = false
        val load = ++revision
        val renewals = activeRenewals
        loadPending = true
        loadJob?.cancel()
        lyricsJob?.cancel()
        videoTimeline = null
        locks.keepAwake()
        _castFailed.value = false
        _castIsBuffering.value = true
        musicService.onCastStateChanged()
        loadJob = scope.launch {
            // the song before doesn't keep playing on the tv while this one is got ready
            val hush = if (target.deviceFormatProfile().supportsTvScreens && (hushForExternal || (tvMediaId != null && tvMediaId != metadata.id))) {
                launch {
                    delay(HushAfterMs)
                    runCatching { target.pause() }
                }
            } else {
                null
            }
            val plan = try {
                planFor(target, metadata, preferMp4, ready, renewals, load)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Timber.tag("DezzyCast").w("Load plan failed: %s", e.javaClass.simpleName)
                null
            }
            hush?.cancel()
            if (renderer !== target || revision != load) {
                plan?.served?.let(mediaProxy::discard)
                return@launch
            }
            if (plan == null) {
                loadPending = false
                videoActive = false
                handleFailure(target)
                return@launch
            }
            try {
                loadLock.withLock {
                    if (renderer !== target || revision != load) {
                        mediaProxy.discard(plan.served)
                        return@withLock
                    }
                    mediaProxy.activate(plan.served)
                    letPreviousGo(plan.served)
                    loadPending = false
                    videoActive = plan.isVideo
                    _castPosition.value = plan.startMs
                    _castDuration.value = plan.media.durationMs
                    if (target.deviceFormatProfile().supportsTvScreens) {
                        plan.tvMessages.forEach { (key, json) -> target.tvMessage(key, json) }
                    }
                    target.load(plan.media.copy(autoplay = wantsPlayback), plan.startMs)
                    if (target is ChromecastRenderer && plan.tvMessages.none { (_, json) -> "\"marca\":" in json }) sendBrandMark(target)
                    tvMediaId = metadata.id
                    plan.followUp?.invoke()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Timber.tag("DezzyCast").w("Load command failed: %s", e.javaClass.simpleName)
                if (renderer === target && revision == load) handleFailure(target)
            }
        }
    }

    // decides what goes on the tv: the official video when that is the chosen screen and it can be had, else the song
    private suspend fun planFor(
        target: RemoteRenderer,
        metadata: AppMediaMetadata,
        preferMp4: Boolean,
        ready: CastMediaProxy.ServedTrack?,
        renewals: AtomicInteger,
        load: Long,
    ): LoadPlan? {
        val profile = target.deviceFormatProfile()
        val tv = target.takeIf { profile.supportsTvScreens && it.state.value.tvScreens }
        val source = currentSource ?: CastSource.decide(CastSourceInput(metadata.id))
        when (source) {
            is CastSource.Radio -> return planRadio(target, tv, metadata, source, load)
            is CastSource.Podcast, is CastSource.Audiobook, is CastSource.LocalFile -> {
                val host = hostOf(target) ?: return null
                return planFile(target, host, tv, metadata, source, load)
            }
            // a saved or fully played song is read from the phone's cache, no internet; if the tv turns that down the online way is tried
            // the roku ends the phone's saved copy at once (webm or pieces it can't read), so it takes the online way that is joined first
            is CastSource.CachedSong -> if (profile.supportsTvScreens && profile.kind != CastDeviceKind.ROKU && !triedWebm &&
                !(tv != null && tvStyle == TvStyle.VIDEO && videoRejectedId != metadata.id)
            ) {
                val host = hostOf(target) ?: return null
                serveCached(host, metadata.id)?.let { track -> return planSong(target, tv, metadata, preferMp4, track, renewals, load) }
            }
            else -> Unit
        }
        if (tv != null && tvStyle == TvStyle.VIDEO && videoRejectedId != metadata.id) {
            val video = planVideo(tv, metadata, lastLoadStartMs, load)
            if (video != null) {
                ready?.let(mediaProxy::discard)
                return video
            }
            videoRejectedId = metadata.id
            TopToaster.show(context.getString(R.string.cast_tv_no_video))
        }
        return planSong(target, tv, metadata, preferMp4, ready, renewals, load)
    }

    private fun hostOf(target: RemoteRenderer): String? = when (target) {
        is DlnaRenderer -> target.host
        is ChromecastRenderer -> target.host
        is RokuRenderer -> target.host
        is ComputerRenderer -> target.host.takeIf { it.isNotBlank() }
        else -> null
    }

    // what Dezzy's page reads from the LOAD to pick its screen: the kind of content and whether it is live
    private fun dezzyData(source: CastSource): String =
        "{\"dezzy\":{\"tipo\":\"${source.tvType}\",\"vivo\":${source.live},\"sub\":$tvSubtitles}}"

    // the plan for everything that is not a song from the internet: radio, podcast, audiobook, a file on the phone
    private fun planWith(
        served0: CastMediaProxy.ServedTrack,
        tv: RemoteRenderer?,
        metadata: AppMediaMetadata,
        source: CastSource,
        mime: String,
        durationMs: Long,
        load: Long,
        startMs: Long,
        cover: PreparedCover?,
        hlsFormat: String? = null,
    ): LoadPlan {
        val served = if (cover != null) served0.copy(children = served0.children + cover.track) else served0
        val artist = metadata.artists.joinToString(", ") { it.name }
        val media = RemoteMedia(
            url = served.url,
            mimeType = mime,
            title = metadata.title,
            artist = artist,
            album = metadata.album?.title,
            // only pictures the tv can fetch itself; a cover on the phone goes through the bridge for the page
            artworkUrl = metadata.thumbnailUrl?.takeIf { it.startsWith("http", ignoreCase = true) }?.resize(720, 720),
            durationMs = durationMs,
            contentLength = if (source.live) -1L else served.contentLength,
            dlnaFeatures = served.dlnaFeatures,
            loadId = load,
            streamType = source.streamType,
            playbackRate = source.playbackRate(musicService.spokenSpeed()),
            customData = if (tv != null) dezzyData(source) else null,
            hlsSegmentFormat = hlsFormat,
        )
        if (tv == null) return LoadPlan(served, media, startMs)
        val song = TvLyrics.Song(
            id = metadata.id,
            title = metadata.title,
            artist = artist,
            durationMs = durationMs,
            coverUrl = coverUrlFor(tv, cover?.track?.url, metadata),
            kind = source.tvType,
            live = source.live,
            tinyCoverUrl = cover?.tinyUrl,
        )
        val view = if (tvStyle == TvStyle.VIDEO) TvStyle.COVER else tvStyle
        return LoadPlan(
            served = served,
            media = media,
            startMs = startMs,
            tvMessages = listOf(
                "cancion" to TvLyrics.songMessage(song),
                "v" to "{\"v\":${view.wire}}",
                "sub" to "{\"sub\":$tvSubtitles}",
            ),
        )
    }

    // a podcast episode, an audiobook chapter or a file on the phone: from the phone's storage with ranges, or from the internet through the bridge
    private suspend fun planFile(
        target: RemoteRenderer,
        host: String,
        tv: RemoteRenderer?,
        metadata: AppMediaMetadata,
        source: CastSource,
        load: Long,
    ): LoadPlan? {
        val uri = source.info.uri ?: metadata.localUri ?: return null
        val durationMs = metadata.duration.toLong().coerceAtLeast(0L) * 1000L
        if (CastSource.isLocal(source.info.mediaId, uri)) return planLocal(host, tv, metadata, source, uri, load, durationMs)
        val mime = audioMimeOf(uri, currentItem?.localConfiguration?.mimeType)
        val (offered, features) = if (target is DlnaRenderer) target.negotiateProfile(mime) else mime to CastMediaProxy.DefaultDlnaFeatures
        // redirects and cookies are handled by the bridge, which never passes the source's headers to another host
        val served = mediaProxy.prepare(
            receiverHost = host, upstreamUrl = uri, mimeType = offered, headers = emptyMap(),
            contentLength = -1L, dlnaFeatures = features, remuxMp4 = false,
        ) ?: return null
        val cover = tv?.let { prepareCover(it, metadata, null) }
        return planWith(served, tv, metadata, source, offered, durationMs, load, lastLoadStartMs, cover)
    }

    private suspend fun planLocal(
        host: String,
        tv: RemoteRenderer?,
        metadata: AppMediaMetadata,
        source: CastSource,
        uri: String,
        load: Long,
        knownDurationMs: Long,
    ): LoadPlan? {
        var durationMs = knownDurationMs
        val mime: String
        val served: CastMediaProxy.ServedTrack
        when (val inspected = withContext(Dispatchers.IO) { LocalAudioForCast.inspect(context, uri) }) {
            is LocalAudioPlan.AsIs -> {
                val length = withContext(Dispatchers.IO) { CastLocalFiles.lengthOf(context, uri) }
                served = mediaProxy.serveOpener(
                    receiverHost = host, mimeType = inspected.mime, length = length,
                    open = { offset -> CastLocalFiles.openAt(context, uri, offset) },
                ) ?: return null
                mime = inspected.mime
            }
            is LocalAudioPlan.Convert -> {
                TopToaster.show(context.getString(R.string.cast_tv_preparing))
                val made = LocalAudioForCast.convert(context, uri, File(context.cacheDir, "cast"))
                if (made == null) {
                    planOutcome = PlanOutcome.Skip
                    TopToaster.error(context.getString(R.string.cast_tv_unsupported))
                    return null
                }
                // the converted file is the bridge's now and is deleted when the entry is let go
                served = mediaProxy.serveOwnedFile(host, made.file, made.mime) ?: return null
                mime = made.mime
                if (made.durationMs > 0L) durationMs = made.durationMs
            }
            is LocalAudioPlan.Unsupported -> {
                planOutcome = PlanOutcome.Skip
                TopToaster.error(context.getString(R.string.cast_tv_unsupported))
                return null
            }
        }
        val cover = tv?.let { prepareCover(it, metadata, uri) }
        return planWith(served, tv, metadata, source, mime, durationMs, load, lastLoadStartMs, cover)
    }

    // a song held whole in the downloads or the player's cache, served from there (no internet); null when it can't be
    private suspend fun serveCached(host: String, id: String): CastMediaProxy.ServedTrack? {
        val length = withContext(Dispatchers.IO) { musicService.cachedSongLength(id) }
        if (length <= 0L) return null
        val head = withContext(Dispatchers.IO) {
            musicService.openCachedSong(id, 0L)?.use { stream ->
                val bytes = ByteArray(16)
                var got = 0
                while (got < bytes.size) {
                    val n = stream.read(bytes, got, bytes.size - got)
                    if (n < 0) break
                    got += n
                }
                bytes.copyOf(got)
            }
        } ?: return null
        val mime = when (LocalAudioRules.sniff(head)) {
            LocalContainer.MP4 -> "audio/mp4"
            LocalContainer.WEBM -> "audio/webm"
            LocalContainer.MP3 -> "audio/mpeg"
            LocalContainer.AAC_ADTS -> "audio/aac"
            LocalContainer.FLAC -> "audio/flac"
            else -> return null
        }
        return mediaProxy.serveOpener(
            receiverHost = host, mimeType = mime, length = length,
            open = { offset -> musicService.openCachedSong(id, offset) },
        )
    }

    private fun audioMimeOf(uri: String, declared: String?): String {
        if (declared != null && declared.startsWith("audio/", ignoreCase = true)) return declared.substringBefore(';').trim()
        return when (uri.substringBefore('?').substringBefore('#').substringAfterLast('.', "").lowercase()) {
            "m4a", "m4b", "mp4" -> "audio/mp4"
            "aac" -> "audio/aac"
            "ogg", "oga", "opus" -> "audio/ogg"
            "flac" -> "audio/flac"
            "wav" -> "audio/wav"
            else -> "audio/mpeg"
        }
    }

    // a station: made into live HLS on the phone for a chromecast/roku; a dlna renderer gets the plain stream through the bridge
    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    private suspend fun planRadio(
        target: RemoteRenderer,
        tv: RemoteRenderer?,
        metadata: AppMediaMetadata,
        source: CastSource,
        load: Long,
    ): LoadPlan? {
        val url = source.info.uri ?: return null
        val host = hostOf(target) ?: return null
        if (!target.deviceFormatProfile().supportsTvScreens) {
            val dlna = target as? DlnaRenderer ?: return null
            val (offered, features) = dlna.negotiateProfile("audio/mpeg")
            val served = mediaProxy.prepare(
                receiverHost = host, upstreamUrl = url, mimeType = offered, headers = emptyMap(),
                contentLength = -1L, dlnaFeatures = features, remuxMp4 = false,
            )
            if (served == null) {
                planOutcome = PlanOutcome.ToPhone
                TopToaster.error(context.getString(R.string.cast_tv_radio_codec))
                return null
            }
            return planWith(served, null, metadata, source, offered, 0L, load, 0L, null)
        }
        val knownHls = currentItem?.localConfiguration?.mimeType == MimeTypes.APPLICATION_M3U8 ||
            url.substringBefore('?').endsWith(".m3u8", ignoreCase = true)
        val route = RadioForCast(
            stationUrl = url,
            knownHls = knownHls,
            opener = radioOpenerFor(musicService.radioDataSourceFactory()),
            scope = scope,
            onTitle = { title -> radioTitle(load, title) },
            onGaveUp = { radioGaveUp(load) },
        )
        val format = when (val started = route.start()) {
            is RadioForCast.Start.Ready -> started.segmentFormat
            RadioForCast.Start.Unsupported -> {
                route.close()
                planOutcome = PlanOutcome.ToPhone
                TopToaster.error(context.getString(R.string.cast_tv_radio_codec))
                return null
            }
            RadioForCast.Start.Failed -> {
                // handleFailure tries it again before giving it to the phone
                route.close()
                return null
            }
        }
        // the bridge closes the route if it can't take it
        val served = mediaProxy.serveRoute(host, route, RadioForCast.MainPath, RadioForCast.PlaylistType) ?: return null
        val cover = tv?.let { prepareCover(it, metadata, null) }
        return planWith(served, tv, metadata, source, RadioForCast.PlaylistType, 0L, load, 0L, cover, hlsFormat = format)
    }

    // the song name the station sends along with its sound, for the phone's card and the tv page
    private fun radioTitle(load: Long, title: String) {
        if (revision != load) return
        _castNow.value = _castNow.value?.copy(subtitle = title)
        val tv = renderer?.takeIf { it.deviceFormatProfile().supportsTvScreens } ?: return
        scope.launch {
            try {
                tv.tvMessage("ahora", "{\"ahora\":${TvLyrics.quote(title)}}")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Timber.tag("DezzyCast").d("Radio title failed: %s", e.javaClass.simpleName)
            }
        }
    }

    // five reopenings in a row failed: the station plays on the phone again
    private fun radioGaveUp(load: Long) {
        if (revision != load || renderer == null || radioAgain()) return
        TopToaster.error(context.getString(R.string.cast_tv_radio_dropped))
        returnToPhone()
    }

    // a station that dropped is put on the tv again a few times, with a wait in between; false once that was tried enough
    private fun radioAgain(): Boolean {
        val item = currentItem ?: return false
        if (radioRetries >= MaxRadioRetries) return false
        radioRetries++
        val load = revision
        castLog("station again, try $radioRetries")
        _castIsBuffering.value = true
        scope.launch {
            delay(RadioRetryMs)
            if (renderer != null && revision == load && external == null && wantsPlayback) loadItem(item, keepPlayState = true)
        }
        return true
    }

    private fun returnToPhone() = changeConnection { endSession(stopReceiver = true, keepPlaying = true, forcePlay = true) }

    private suspend fun planSong(
        target: RemoteRenderer,
        tv: RemoteRenderer?,
        metadata: AppMediaMetadata,
        preferMp4: Boolean,
        ready: CastMediaProxy.ServedTrack?,
        renewals: AtomicInteger,
        load: Long,
    ): LoadPlan? {
        val began = SystemClock.elapsedRealtime()
        val coverJob = tv?.let { scope.async { prepareCover(it, metadata) } }
        // the beat map and the brand mark are made while the song is got ready, and never hold its start back
        val durationMs = metadata.duration.toLong().coerceAtLeast(0L) * 1000L
        val beatJob = tv?.let { scope.async { prepareBeatMap(it, metadata.id, durationMs) } }
        val markJob = tv?.let { scope.async { prepareBrandMark(it) } }
        val track = ready ?: try {
            prepareTrack(target, metadata.id, preferMp4, renewals)
        } catch (e: CancellationException) {
            coverJob?.cancel()
            beatJob?.cancel()
            markJob?.cancel()
            throw e
        }
        // the picture is worth a short wait, never the song's start
        val cover = coverJob?.let { job -> withTimeoutOrNull(CoverWaitMs) { job.await() } }
        if (cover == null) coverJob?.cancel()
        if (track == null) {
            cover?.track?.let(mediaProxy::discard)
            beatJob?.cancel()
            markJob?.cancel()
            return null
        }
        castLog("song ready=${ready != null} in ${SystemClock.elapsedRealtime() - began} ms, ${track.mimeType}")
        // whatever is not ready by now is left out: the song starts first
        val beatMapTrack = beatJob?.let { job -> withTimeoutOrNull(CoverWaitMs) { job.await() }.also { if (it == null) job.cancel() } }
        val markTrack = markJob?.let { job -> withTimeoutOrNull(CoverWaitMs) { job.await() }.also { if (it == null) job.cancel() } }
        val extraChildren = listOfNotNull(cover?.track, beatMapTrack, markTrack)
        val served = if (extraChildren.isNotEmpty()) track.copy(children = track.children + extraChildren) else track
        val media = RemoteMedia(
            url = served.url,
            mimeType = served.mimeType,
            title = metadata.title,
            artist = metadata.artists.joinToString(", ") { it.name },
            album = metadata.album?.title,
            artworkUrl = metadata.thumbnailUrl?.resize(720, 720),
            durationMs = durationMs,
            contentLength = served.contentLength,
            dlnaFeatures = served.dlnaFeatures,
            loadId = load,
        )
        if (tv == null) return LoadPlan(served, media, lastLoadStartMs)
        val offset = songOffsetMs(metadata.id)
        val raw = lyricsRaw(metadata, fetch = false)
        val lines = linesFor(raw, VideoTimeline.same(offset))
        // a style that shows video falls back to the cover while there is no video for this song
        val view = if (tvStyle == TvStyle.VIDEO) TvStyle.COVER else tvStyle
        val lyricBlurTrack = if (tv is RokuRenderer && lines.isNotEmpty()) {
            prepareLyricBlur(tv, "${metadata.id}-$load", lines, view)
        } else {
            null
        }
        val servedWithBlur = if (lyricBlurTrack != null) {
            served.copy(children = served.children + lyricBlurTrack)
        } else {
            served
        }
        val coverUrl = coverUrlFor(tv, cover?.track?.url, metadata)
        val blurBaseUrl = lyricBlurTrack?.url?.removeSuffix("/letra/ok.txt").orEmpty()
        val messages = buildList {
            addAll(tvMessagesFor(metadata, coverUrl, cover?.tinyUrl, durationMs, lines, view.wire, beatMapTrack?.url, markTrack?.url))
            if (tv is RokuRenderer) add("letra_blur" to "{\"url\":${TvLyrics.quote(blurBaseUrl)}}")
        }
        return LoadPlan(
            served = servedWithBlur,
            media = media,
            startMs = lastLoadStartMs,
            tvMessages = messages,
            followUp = if (raw == null) {
                { lateLyrics(tv, metadata, coverUrl, cover?.tinyUrl, durationMs, offset, load) }
            } else {
                null
            },
        )
    }

    // the official video, as the tv's player takes it: 2-track DASH for Chromecast, H.264/AAC MP4 <=720p for Roku
    private suspend fun planVideo(tv: RemoteRenderer, metadata: AppMediaMetadata, songStartMs: Long, load: Long): LoadPlan? {
        val host = hostOf(tv) ?: return null
        val profile = tv.deviceFormatProfile()
        val artist = metadata.artists.joinToString(", ") { it.name }
        // the video open on the phone may belong to something else, so only the song's own lookup is used
        val videoId = findOfficialVideoFor(metadata.id, metadata.title, artist, metadata.isVideoSong)
        castLog("official video found=${videoId != null}")
        if (videoId == null) return null

        val preparedMedia: Pair<CastMediaProxy.ServedTrack, Long>?
        val mime: String
        var hlsSegmentFormat: String? = null
        when (profile.youTubeMode) {
            YouTubeCastMode.DASH_TWO_TRACK -> {
                val found = TvVideoSource.find(
                    videoId = videoId,
                    fresh = false,
                    maxLongSide = profile.maxWidth,
                    maxShortSide = profile.maxHeight,
                    maxFps = profile.maxFps.toInt(),
                ) ?: return null
                val pick = found.pick
                val dur = pick.durationMs.takeIf { it > 0L } ?: (metadata.duration.toLong().coerceAtLeast(0L) * 1000L)
                if (dur <= 0L) return null
                val picture = mediaProxy.prepare(
                    receiverHost = host, upstreamUrl = pick.video.url, mimeType = "video/mp4", headers = found.headers,
                    contentLength = pick.video.contentLength ?: -1L, dlnaFeatures = "*", remuxMp4 = false,
                    refresh = { refreshVideoUpstream(videoId, sound = false, profile = profile) },
                    readAhead = true,
                ) ?: return null
                val sound = mediaProxy.prepare(
                    receiverHost = host, upstreamUrl = pick.soundUrl, mimeType = "audio/mp4", headers = found.soundHeaders,
                    contentLength = pick.soundLength ?: -1L, dlnaFeatures = "*", remuxMp4 = false,
                    refresh = { refreshVideoUpstream(videoId, sound = true, profile = profile) },
                    readAhead = true,
                )
                if (sound == null) {
                    mediaProxy.discard(picture)
                    return null
                }
                val xml = VideoDash.twoTrackManifest(pick.video, picture.url, pick.sound, sound.url, dur)
                val manifest = xml?.let {
                    mediaProxy.serveBytes(host, it.toByteArray(Charsets.UTF_8), "application/dash+xml", listOf(picture, sound))
                }
                if (manifest == null) {
                    mediaProxy.discard(picture)
                    mediaProxy.discard(sound)
                    return null
                }
                preparedMedia = manifest to dur
                mime = "application/dash+xml"
            }

            YouTubeCastMode.HLS_SPLIT_AUDIO -> {
                val fallbackDur = metadata.duration.toLong().coerceAtLeast(0L) * 1000L
                val hls = YouTubeRokuHls.build(
                    videoId = videoId,
                    fallbackDurationMs = fallbackDur,
                    profile = profile,
                    host = host,
                    proxy = mediaProxy,
                    refreshVideo = { refreshVideoUpstream(videoId, sound = false, profile = profile) },
                    refreshAudio = { refreshVideoUpstream(videoId, sound = true, profile = profile) },
                )
                if (hls != null) {
                    preparedMedia = hls.served to hls.durationMs
                    mime = Fmp4HlsRoute.PlaylistMime
                    hlsSegmentFormat = hls.hlsSegmentFormat
                } else {
                    val streams = CatalogBackend.resolveVideoStreams(videoId).getOrNull() ?: return null
                    val muxed = CastDeviceFormat.pickYouTubeMp4Format(streams.formats, profile) ?: return null
                    val dur = muxed.durationMs?.takeIf { it > 0L } ?: fallbackDur
                    val direct = mediaProxy.prepare(
                        receiverHost = host, upstreamUrl = muxed.url, mimeType = "video/mp4", headers = streams.headers,
                        contentLength = muxed.contentLength ?: -1L, dlnaFeatures = "*", remuxMp4 = false,
                    ) ?: return null
                    preparedMedia = direct to dur
                    mime = "video/mp4"
                }
            }

            YouTubeCastMode.MUXED_MP4 -> {
                val streams = CatalogBackend.resolveVideoStreams(videoId).getOrNull() ?: return null
                val muxed = CastDeviceFormat.pickYouTubeMp4Format(streams.formats, profile) ?: return null
                val dur = muxed.durationMs?.takeIf { it > 0L } ?: (metadata.duration.toLong().coerceAtLeast(0L) * 1000L)
                val direct = mediaProxy.prepare(
                    receiverHost = host, upstreamUrl = muxed.url, mimeType = "video/mp4", headers = streams.headers,
                    contentLength = muxed.contentLength ?: -1L, dlnaFeatures = "*", remuxMp4 = false,
                ) ?: return null
                preparedMedia = direct to dur
                mime = "video/mp4"
            }
        }

        val (mediaServed, durationMs) = preparedMedia
        val cover = prepareCover(tv, metadata)
        val served = if (cover != null) mediaServed.copy(children = mediaServed.children + cover.track) else mediaServed
        val sync = scope.async(Dispatchers.Default) { videoSync(metadata, videoId) }
        lyricsJob = sync
        // a song begun from its start plays the video from its start; further in, the video goes to the same moment of the song
        val startMs = if (songStartMs <= IntroSlackMs) {
            0L
        } else {
            withTimeoutOrNull(TimelineWaitMs) { sync.await() }?.timeline?.videoMsAtSong(songStartMs) ?: 0L
        }
        val media = RemoteMedia(
            url = served.url,
            mimeType = mime,
            title = metadata.title,
            artist = artist,
            album = metadata.album?.title,
            artworkUrl = metadata.thumbnailUrl?.resize(720, 720),
            durationMs = durationMs,
            contentLength = served.contentLength,
            dlnaFeatures = "*",
            loadId = load,
            hlsSegmentFormat = hlsSegmentFormat,
            hlsVideoSegmentFormat = hlsSegmentFormat,
            customData = "{\"dezzy\":{\"sub\":$tvSubtitles}}",
        )
        return LoadPlan(
            served = served,
            media = media,
            startMs = startMs,
            tvMessages = tvMessagesFor(metadata, cover?.track?.url, cover?.tinyUrl, durationMs, emptyList(), TvStyle.VIDEO.wire),
            isVideo = true,
            followUp = { subtitlesWhenReady(tv, metadata, cover?.track?.url, cover?.tinyUrl, durationMs, sync, load) },
        )
    }

    private fun tvMessagesFor(
        metadata: AppMediaMetadata,
        coverUrl: String?,
        tinyCoverUrl: String?,
        durationMs: Long,
        lines: List<TvLyrics.Line>,
        view: Int,
        beatMapUrl: String? = null,
        markUrl: String? = null,
    ): List<Pair<String, String>> = listOf(
        "cancion" to songJson(metadata, coverUrl, tinyCoverUrl, durationMs, lines, beatMapUrl, markUrl),
        "v" to "{\"v\":$view}",
        "sub" to "{\"sub\":$tvSubtitles}",
    )

    // a cover that wasn't ready in time is fetched by the page itself, or the song before would leave the screen bare
    private fun coverUrlFor(tv: RemoteRenderer, served: String?, metadata: AppMediaMetadata): String? =
        served ?: metadata.thumbnailUrl?.takeIf { tv is ChromecastRenderer && it.startsWith("https://", ignoreCase = true) }?.resize(720, 720)

    // the icon picked in the app: whatever is loaded without it (a station, a film, a channel, a song that couldn't wait) gets it here
    private fun sendBrandMark(target: RemoteRenderer) {
        scope.launch {
            try {
                val mark = prepareBrandMark(target) ?: return@launch
                if (renderer !== target) return@launch
                mediaProxy.keepActiveAlso(mark)
                target.tvMessage("marca", "{\"marca\":${TvLyrics.quote(mark.url)}}")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Timber.tag("DezzyCast").d("Brand mark failed: %s", e.javaClass.simpleName)
            }
        }
    }

    private fun songJson(
        metadata: AppMediaMetadata,
        coverUrl: String?,
        tinyCoverUrl: String?,
        durationMs: Long,
        lines: List<TvLyrics.Line>,
        beatMapUrl: String? = null,
        markUrl: String? = null,
    ): String =
        TvLyrics.songMessage(
            TvLyrics.Song(
                id = metadata.id,
                title = metadata.title,
                artist = metadata.artists.joinToString(", ") { it.name },
                durationMs = durationMs,
                coverUrl = coverUrl,
                lines = lines,
                tinyCoverUrl = tinyCoverUrl,
                beatMapUrl = beatMapUrl,
                markUrl = markUrl,
            ),
        )

    private suspend fun prepareBeatMap(
        tv: RemoteRenderer,
        mediaId: String,
        durationMs: Long,
    ): CastMediaProxy.ServedTrack? {
        val host = hostOf(tv) ?: return null
        return runCatching {
            val analysis = withContext(Dispatchers.IO) { musicService.cachedTrackAnalysis(mediaId) } ?: return null
            val bytes = withContext(Dispatchers.Default) {
                com.mochyy.mochymusic.cast.TvBeatMap.toJson(analysis, durationMs)
            } ?: return null
            mediaProxy.serveBeatMap(host, bytes)
        }.getOrNull()
    }

    private suspend fun prepareBrandMark(tv: RemoteRenderer): CastMediaProxy.ServedTrack? {
        val host = hostOf(tv) ?: return null
        return runCatching {
            val (png, version) = withContext(Dispatchers.IO) {
                com.mochyy.mochymusic.utils.AppIcons.activeMarkPngBytes(context, sizePx = 192)
            } ?: return null
            mediaProxy.serveBrandMark(host, png, version)
        }.getOrNull()
    }

    private fun linesFor(raw: String?, timeline: VideoTimeline): List<TvLyrics.Line> {
        if (raw == null) return emptyList()
        val entries = LyricsUtils.parseLyricsCached(raw)
        if (entries.isEmpty() || LyricsUtils.isUnsynced(entries)) return emptyList()
        return TvLyrics.lines(entries, timeline::videoMsAtLyric)
    }

    private suspend fun prepareLyricBlur(
        tv: RemoteRenderer,
        songKey: String,
        lines: List<TvLyrics.Line>,
        view: TvStyle,
    ): CastMediaProxy.ServedTrack? {
        val host = hostOf(tv) ?: return null
        val blurEnabled = runCatching {
            context.dataStore.data.first()[com.mochyy.mochymusic.constants.AppleMusicLyricsBlurKey] ?: true
        }.getOrDefault(true)
        if (!blurEnabled) return null
        val viewKey = when (view) {
            TvStyle.POLAROID -> "v3"
            TvStyle.PULSE -> "v6"
            else -> "v1"
        }
        return runCatching {
            val route = com.mochyy.mochymusic.cast.TvLyricBlurRenderer.LyricBlurRoute(
                songKey = songKey,
                lines = lines.map { it.text },
                preferredViewKey = viewKey,
            )
            val served = mediaProxy.serveRoute(host, route, "letra/ok.txt", "text/plain") ?: return null
            route.startWarmUp()
            served
        }.getOrNull()
    }

    // the song's lyrics weren't kept yet: they are fetched now and the page gets them when they come
    private fun lateLyrics(tv: RemoteRenderer, metadata: AppMediaMetadata, coverUrl: String?, tinyCoverUrl: String?, durationMs: Long, offset: Long, load: Long) {
        lyricsJob = scope.launch {
            try {
                val raw = lyricsRaw(metadata, fetch = true) ?: return@launch
                val lines = withContext(Dispatchers.Default) { linesFor(raw, VideoTimeline.same(offset)) }
                if (lines.isEmpty() || renderer !== tv || revision != load) return@launch
                if (tv is RokuRenderer) {
                    val blurTrack = prepareLyricBlur(tv, "${metadata.id}-$load", lines, tvStyle)
                    if (blurTrack != null) {
                        mediaProxy.keepActiveAlso(blurTrack)
                        val baseUrl = blurTrack.url.removeSuffix("/letra/ok.txt")
                        tv.tvMessage("letra_blur", "{\"url\":${TvLyrics.quote(baseUrl)}}")
                    }
                }
                tv.tvMessage("cancion", songJson(metadata, coverUrl, tinyCoverUrl, durationMs, lines))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Timber.tag("DezzyCast").d("Late lyrics failed: %s", e.javaClass.simpleName)
            }
        }
    }

    // the video starts at once; its subtitles join when the song has been lined up with it
    private fun subtitlesWhenReady(
        tv: RemoteRenderer,
        metadata: AppMediaMetadata,
        coverUrl: String?,
        tinyCoverUrl: String?,
        durationMs: Long,
        sync: Deferred<VideoSync>,
        load: Long,
    ) {
        scope.launch {
            try {
                val result = sync.await()
                if (renderer !== tv || revision != load) return@launch
                videoTimeline = result.timeline
                val timeline = result.timeline
                if (timeline == null) {
                    if (result.rawLyrics != null) TopToaster.error(context.getString(R.string.cast_tv_no_sync))
                    return@launch
                }
                val lines = withContext(Dispatchers.Default) { linesFor(result.rawLyrics, timeline) }
                if (lines.isNotEmpty() && renderer === tv && revision == load) {
                    tv.tvMessage("cancion", songJson(metadata, coverUrl, tinyCoverUrl, durationMs, lines))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Timber.tag("DezzyCast").d("Subtitles failed: %s", e.javaClass.simpleName)
            }
        }
    }

    // lines the song's lyrics up with the video: the lyrics (fetched if need be) and the match of the song against the video
    private suspend fun videoSync(metadata: AppMediaMetadata, videoId: String): VideoSync {
        val raw = lyricsRaw(metadata, fetch = true)
        val offset = songOffsetMs(metadata.id)
        val timeline = try {
            videoTimelineFor(metadata.id, videoId, raw, offset) { songId, id -> musicService.matchSongToVideo(songId, id) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Timber.tag("DezzyCast").d("Video match failed: %s", e.javaClass.simpleName)
            null
        }
        return VideoSync(timeline, raw)
    }

    private suspend fun songOffsetMs(id: String): Long = withContext(Dispatchers.IO) {
        try {
            (musicService.database.song(id).first()?.song?.lyricsOffset ?: 0).toLong()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            0L
        }
    }

    // the stored lyrics of a song, else (when [fetch]) the ones a provider has; null when there are none
    private suspend fun lyricsRaw(metadata: AppMediaMetadata, fetch: Boolean): String? = withContext(Dispatchers.IO) {
        val stored = try {
            musicService.database.lyrics(metadata.id).first()?.lyrics
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
        if (stored != null && stored != LyricsEntity.LYRICS_NOT_FOUND && stored.isNotBlank()) return@withContext stored
        if (!fetch) return@withContext null
        try {
            val found = withTimeoutOrNull(LyricsWaitMs) { musicService.lyricsHelper.getLyrics(metadata) } ?: return@withContext null
            if (found.provider == LyricsHelper.NoConnectionProvider) return@withContext null
            found.lyrics.takeUnless { it == LyricsEntity.LYRICS_NOT_FOUND || it.isBlank() }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    private class PreparedCover(
        val track: CastMediaProxy.ServedTrack,
        val tinyUrl: String? = null,
    )

    // the cover, served by the bridge: the page asks the phone for it and keeps it as its own picture
    private suspend fun prepareCover(
        tv: RemoteRenderer,
        metadata: AppMediaMetadata,
        localSource: String? = null,
    ): PreparedCover? {
        val host = hostOf(tv) ?: return null
        val thumb = metadata.thumbnailUrl
        if (localSource != null || (thumb != null && !thumb.startsWith("http", ignoreCase = true))) {
            return try {
                val bytes = withContext(Dispatchers.IO) { localCoverBytes(localSource, thumb) } ?: return null
                val cover = mediaProxy.serveBytes(host, bytes, imageMimeOf(bytes)) ?: return null
                val tiny = if (tv is RokuRenderer) mediaProxy.serveAmbientBackground(host, bytes) else null
                PreparedCover(if (tiny != null) cover.copy(children = cover.children + tiny) else cover, tiny?.url)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
        }
        val url = thumb?.resize(720, 720) ?: return null
        if (tv is RokuRenderer) {
            return try {
                val bytes = withContext(Dispatchers.IO) {
                    val req = okhttp3.Request.Builder().url(url).build()
                    AppProxy.sharedClient.newCall(req).execute().use { resp ->
                        if (!resp.isSuccessful) null else resp.body.bytes().takeIf { it.size in 1..MaxCoverBytes }
                    }
                } ?: return null
                val cover = mediaProxy.serveBytes(host, bytes, imageMimeOf(bytes)) ?: return null
                val tiny = mediaProxy.serveAmbientBackground(host, bytes)
                PreparedCover(if (tiny != null) cover.copy(children = cover.children + tiny) else cover, tiny?.url)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
        }
        return try {
            val prepared = mediaProxy.prepare(
                receiverHost = host, upstreamUrl = url, mimeType = "image/jpeg", headers = emptyMap(),
                contentLength = -1L, dlnaFeatures = "*", remuxMp4 = false,
            ) ?: return null
            PreparedCover(prepared, null)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    // the picture of a file on the phone: the one inside the file, else the one its item points at (content://, file:// or a path)
    private fun localCoverBytes(source: String?, thumb: String?): ByteArray? {
        if (source != null) {
            val retriever = MediaMetadataRetriever()
            try {
                when {
                    source.startsWith("content://", ignoreCase = true) -> retriever.setDataSource(context, Uri.parse(source))
                    source.startsWith("file://", ignoreCase = true) -> retriever.setDataSource(Uri.parse(source).path)
                    else -> retriever.setDataSource(source)
                }
                retriever.embeddedPicture?.takeIf { it.size in 1..MaxCoverBytes }?.let { return it }
            } catch (_: Exception) {
                // no picture inside: the item's own is tried
            } finally {
                runCatching { retriever.release() }
            }
        }
        val picture = thumb?.takeIf {
            it.startsWith("content://", ignoreCase = true) || it.startsWith("file://", ignoreCase = true) || it.startsWith("/")
        } ?: return null
        val stream = CastLocalFiles.openAt(context, picture, 0L) ?: return null
        return stream.use { input ->
            val out = java.io.ByteArrayOutputStream()
            val buffer = ByteArray(16 * 1024)
            while (out.size() <= MaxCoverBytes) {
                val n = input.read(buffer)
                if (n < 0) break
                out.write(buffer, 0, n)
            }
            out.toByteArray().takeIf { it.size in 1..MaxCoverBytes }
        }
    }

    private fun imageMimeOf(bytes: ByteArray): String = when {
        bytes.size > 4 && bytes[0] == 0x89.toByte() && bytes[1] == 'P'.code.toByte() -> "image/png"
        bytes.size > 12 && bytes[0] == 'R'.code.toByte() && bytes[8] == 'W'.code.toByte() -> "image/webp"
        else -> "image/jpeg"
    }

    // a video's link expired while the tv was reading it: a new one is asked for here, on the bridge's own thread
    private fun refreshVideoUpstream(videoId: String, sound: Boolean, profile: DeviceFormatProfile): CastMediaProxy.Upstream? {
        val result = CompletableFuture<CastMediaProxy.Upstream?>()
        val job = scope.launch(Dispatchers.IO) {
            val found = TvVideoSource.find(
                videoId = videoId,
                fresh = true,
                maxLongSide = profile.maxWidth,
                maxShortSide = profile.maxHeight,
                maxFps = profile.maxFps.toInt(),
            )
            result.complete(found?.let { CastMediaProxy.Upstream(if (sound) it.pick.soundUrl else it.pick.video.url, if (sound) it.soundHeaders else it.headers) })
        }
        job.invokeOnCompletion { result.complete(null) }
        return try {
            result.get(25, TimeUnit.SECONDS)
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
            null
        } catch (_: TimeoutException) {
            null
        } finally {
            job.cancel()
        }
    }

    // where the current song is, in song time, whichever of the song or its video the tv plays
    private fun currentSongPositionMs(): Long {
        val raw = currentPositionNow()
        if (!videoActive) return raw
        // no match with the video: the song began at 0 of it, so its own time is as near as can be told
        val songLength = lastLoadedMetadata?.duration?.toLong()?.times(1000L) ?: Long.MAX_VALUE
        return videoTimeline?.songMsAtVideo(raw) ?: raw.coerceAtMost(songLength)
    }

    private suspend fun prepareTrack(
        target: RemoteRenderer,
        id: String,
        preferMp4: Boolean,
        renewals: AtomicInteger,
    ): CastMediaProxy.ServedTrack? {
        val began = SystemClock.elapsedRealtime()
        val stream = musicService.getCastStream(id, preferMp4) ?: return null
        castLog("prepareTrack: link resolved in ${SystemClock.elapsedRealtime() - began} ms (${stream.mimeType}, ${stream.contentLength} bytes)")
        val host = hostOf(target) ?: return null
        val profile = target.deviceFormatProfile()
        val negotiateStart = SystemClock.elapsedRealtime()
        val (mime, features) = if (target is DlnaRenderer) {
            target.negotiateProfile(stream.mimeType)
        } else {
            stream.mimeType to CastMediaProxy.DefaultDlnaFeatures
        }
        castLog("prepareTrack: format agreed in ${SystemClock.elapsedRealtime() - negotiateStart} ms")
        val proxyStart = SystemClock.elapsedRealtime()
        return mediaProxy.prepare(
            receiverHost = host,
            upstreamUrl = stream.url,
            mimeType = mime,
            headers = stream.headers,
            contentLength = stream.contentLength,
            dlnaFeatures = features,
            // a dlna tv only takes a plain m4a, which means having the whole song first; chromecast and roku read it as it arrives
            remuxMp4 = profile.remuxAudioMp4,
            refresh = {
                if (renewals.getAndIncrement() < 2) refreshUpstream(id, preferMp4) else null
            },
        ).also { castLog("prepareTrack: served in ${SystemClock.elapsedRealtime() - proxyStart} ms (all steps ${SystemClock.elapsedRealtime() - began} ms)") }
    }

    // The bridge HTTP worker waits for a new URL on its own thread.
    private fun refreshUpstream(id: String, preferMp4: Boolean): CastMediaProxy.Upstream? {
        val result = CompletableFuture<CastMediaProxy.Upstream?>()
        val job = scope.launch(Dispatchers.IO) {
            result.complete(musicService.getCastStream(id, preferMp4)?.let {
                CastMediaProxy.Upstream(it.url, it.headers)
            })
        }
        job.invokeOnCompletion { result.complete(null) }
        return try {
            result.get(25, TimeUnit.SECONDS)
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
            null
        } catch (_: TimeoutException) {
            null
        } finally {
            job.cancel()
        }
    }

    private fun handleFailure(target: RemoteRenderer) {
        val outcome = planOutcome
        planOutcome = null
        external?.let { content ->
            externalFailed(content, target)
            return
        }
        if (outcome == PlanOutcome.ToPhone) {
            returnToPhone()
            return
        }
        val metadata = lastLoadedMetadata ?: return
        if (outcome == PlanOutcome.Skip) {
            skipFailedItem(told = true)
            return
        }
        if (currentSource is CastSource.Radio) {
            if (radioAgain()) return
            // a station the tv won't play: it goes on at the phone
            TopToaster.error(context.getString(R.string.cast_tv_radio_dropped))
            returnToPhone()
            return
        }
        if (videoActive) {
            // the video didn't play: the song goes on from the same moment, on the cover screen, and the chosen screen stays chosen
            videoRejectedId = metadata.id
            TopToaster.show(context.getString(R.string.cast_tv_no_video))
            loadMedia(metadata, startSongMs = currentSongPositionMs(), keepPlayState = true)
            return
        }
        if (target.deviceFormatProfile().allowVp9Webm && !triedWebm) {
            triedWebm = true
            scheduleLoad(target, metadata, preferMp4 = false)
            return
        }
        skipFailedItem(told = false)
    }

    // an item the tv can't play: on to the next one, or stop there after a few in a row. The tv is let go only by the person.
    // Nothing is saved as finished.
    private fun skipFailedItem(told: Boolean) {
        _castIsPlaying.value = false
        _castIsBuffering.value = false
        failures++
        if (!told) TopToaster.error(context.getString(R.string.cast_song_failed, _castDeviceName.value.orEmpty()))
        if (failures < 3 && musicService.player.hasNextMediaItem()) {
            skipToNext()
        } else {
            _castFailed.value = true
            wantsPlayback = false
            command { it.pause() }
            musicService.onCastStateChanged()
        }
    }

    private fun prepareNext(target: RemoteRenderer, position: Long) {
        // a film or video has no next song, and only a song from the internet is prepared ahead (the others are read as they come)
        if (external != null) return
        val player = musicService.player
        val next = if (player.repeatMode != Player.REPEAT_MODE_ONE && player.hasNextMediaItem()) {
            player.getMediaItemAt(player.nextMediaItemIndex).takeIf { musicService.castSourceOf(it) is CastSource.Song }?.metadata?.id
        } else {
            null
        }
        if (next != prefetchId) clearPrefetch()
        val isChromecast = target is ChromecastRenderer
        val remainingMs = if (_castDuration.value > 0L) _castDuration.value - position else -1L
        val nextItemForQueue = next?.let { nextId ->
            (0 until player.mediaItemCount)
                .asSequence()
                .map { player.getMediaItemAt(it) }
                .firstOrNull { it.mediaId == nextId }
        }
        val wantsQueueInsert = isChromecast &&
            newCastEngineEnabled &&
            next != null &&
            ChromecastQueuePolicy.canQueueNext(
                isChromecast = true,
                newEngineEnabled = true,
                hasExternal = external != null,
                tvStyleIsVideo = tvStyle == TvStyle.VIDEO && _tvScreens.value,
                currentSource = currentSource?.toQueueSourceKind(),
                nextSource = nextItemForQueue?.let(musicService::castSourceOf)?.toQueueSourceKind(),
                repeatMode = player.repeatMode,
                durationMs = _castDuration.value,
                positionMs = position,
                nextMediaId = next,
                state = queueState,
            )
        // the next one is got ready as soon as this one plays, so a skip is quick too; a dlna tv needs the whole file, so there it waits for the end
        // (the roku joins its song in a few seconds, so it starts early like the others; only a dlna tv waits for the end)
        val soon = if (target.deviceFormatProfile().kind == CastDeviceKind.DLNA) _castDuration.value - position in 1L..30_000L else position >= PrefetchAfterMs
        if (next == null || !_castIsPlaying.value || _castIsBuffering.value) return
        if (wantsQueueInsert && target is ChromecastRenderer) {
            val readyTrack = prefetched?.takeIf { prefetchId == next }?.track
            if (readyTrack != null) {
                if (queueInsertJob?.isActive != true) {
                    val nextItem = (0 until player.mediaItemCount)
                        .asSequence()
                        .map { player.getMediaItemAt(it) }
                        .firstOrNull { it.mediaId == next }
                    val nextMeta = nextItem?.metadata
                    if (nextItem != null && nextMeta != null) {
                        enqueueNextOnChromecast(target, nextItem, nextMeta, readyTrack)
                    }
                }
                return
            }
        }
        if (prefetchId == next || (!soon && remainingMs !in 1L..ChromecastQueuePolicy.PRELOAD_WINDOW_MS)) return
        prefetchId = next
        prefetchJob = scope.launch {
            if (tvStyle == TvStyle.VIDEO && _tvScreens.value) {
                // finding the video and its files is the slow part; both answers are kept for when its turn comes
                val song = player.currentTimelineItem(next) ?: return@launch
                val videoId = findOfficialVideoFor(next, song.title, song.artists.joinToString(", ") { it.name }, song.isVideoSong)
                val found = videoId?.let { TvVideoSource.find(it) }
                castLog("next video ready=${found != null}")
                if (found != null) return@launch
            }
            val renewals = AtomicInteger()
            val prefetchStart = SystemClock.elapsedRealtime()
            val served = prepareTrack(target, next, preferMp4 = true, renewals = renewals)
            castLog("next song ready=${served != null} in ${SystemClock.elapsedRealtime() - prefetchStart} ms")
            if (served == null) {
                if (isChromecast && newCastEngineEnabled) {
                    Timber.tag("DezzyCast").w("Next prefetch failed, will fall back to LOAD at end")
                    queueState = ChromecastQueuePolicy.markQueueInsertFailed(queueState, next)
                }
                return@launch
            }
            if (renderer === target && prefetchId == next) {
                prefetched = PreparedTrack(served, renewals)
                if (isChromecast && newCastEngineEnabled && external == null &&
                    !(tvStyle == TvStyle.VIDEO && _tvScreens.value) &&
                    player.repeatMode != Player.REPEAT_MODE_ONE
                ) {
                    val nowRemaining = if (_castDuration.value > 0L) _castDuration.value - currentPositionNow() else -1L
                    if (nowRemaining in 1L..ChromecastQueuePolicy.PRELOAD_WINDOW_MS) {
                        val nextItem = (0 until player.mediaItemCount)
                            .asSequence()
                            .map { player.getMediaItemAt(it) }
                            .firstOrNull { it.mediaId == next }
                        val nextMeta = nextItem?.metadata
                        if (nextItem != null && nextMeta != null) {
                            enqueueNextOnChromecast(target, nextItem, nextMeta, served)
                        }
                    }
                }
            } else {
                mediaProxy.discard(served)
            }
        }
    }

    private fun CastSource.toQueueSourceKind(): ChromecastQueuePolicy.SourceKind? = when (this) {
        is CastSource.Song -> ChromecastQueuePolicy.SourceKind.SONG
        is CastSource.CachedSong -> ChromecastQueuePolicy.SourceKind.CACHED_SONG
        is CastSource.LocalFile -> ChromecastQueuePolicy.SourceKind.LOCAL_FILE
        is CastSource.Radio -> ChromecastQueuePolicy.SourceKind.RADIO
        is CastSource.Podcast -> ChromecastQueuePolicy.SourceKind.PODCAST
        is CastSource.Audiobook -> ChromecastQueuePolicy.SourceKind.AUDIOBOOK
        is CastSource.Video, is CastSource.Film -> null
    }

    private fun bindChromecastQueueCallbacks(target: ChromecastRenderer) {
        target.onQueueStatus = { tvItemId, tvMediaId, items ->
            scope.launch {
                if (renderer !== target || !newCastEngineEnabled) return@launch
                val cancelPending = queueCancelPendingMediaId
                if (cancelPending != null && tvItemId >= 0) {
                    val stale = items.firstOrNull { (id, mId) -> id >= 0 && mId == cancelPending && id != tvItemId }
                    if (stale != null) {
                        queueCancelPendingItemId = -1
                        queueCancelPendingMediaId = null
                        target.queueRemove(listOf(stale.first))
                    }
                }
                val (updated, action) = ChromecastQueuePolicy.onMediaStatus(queueState, tvItemId, tvMediaId, items)
                queueState = updated
                if (action is ChromecastQueuePolicy.QueueAction.AdvancePhoneSilently) {
                    onTvAdvancedToQueued(target, action.itemId, action.mediaId)
                }
            }
        }
        target.onQueueInsertFailed = { failedMediaId ->
            scope.launch {
                if (renderer !== target) return@launch
                Timber.tag("DezzyCast").w("Queued insert failed, falling back to LOAD at end")
                discardQueuedServed()
                queueState = ChromecastQueuePolicy.markQueueInsertFailed(queueState, failedMediaId)
            }
        }
    }

    private fun enqueueNextOnChromecast(
        target: ChromecastRenderer,
        nextItem: MediaItem,
        nextMeta: AppMediaMetadata,
        served: CastMediaProxy.ServedTrack,
    ) {
        if (!ChromecastQueuePolicy.canQueueNext(
                isChromecast = true,
                newEngineEnabled = newCastEngineEnabled,
                hasExternal = external != null,
                tvStyleIsVideo = tvStyle == TvStyle.VIDEO && _tvScreens.value,
                currentSource = currentSource?.toQueueSourceKind(),
                nextSource = musicService.castSourceOf(nextItem).toQueueSourceKind(),
                repeatMode = musicService.player.repeatMode,
                durationMs = _castDuration.value,
                positionMs = currentPositionNow(),
                nextMediaId = nextMeta.id,
                state = queueState,
            )
        ) return
        queueInsertJob?.cancel()
        queueState = ChromecastQueuePolicy.markQueueInsertSent(queueState, nextMeta.id)
        queueInsertJob = scope.launch {
            try {
                if (renderer !== target || !newCastEngineEnabled) return@launch
                val tv = target.takeIf { it.state.value.tvScreens }
                val cover = tv?.let { withTimeoutOrNull(CoverWaitMs) { prepareCover(it, nextMeta) } }
                val fullServed = if (cover != null) served.copy(children = served.children + cover.track) else served
                val durationMs = nextMeta.duration.toLong().coerceAtLeast(0L) * 1000L
                val source = musicService.castSourceOf(nextItem)
                val media = RemoteMedia(
                    url = fullServed.url,
                    mimeType = fullServed.mimeType,
                    title = nextMeta.title,
                    artist = nextMeta.artists.joinToString(", ") { it.name },
                    album = nextMeta.album?.title,
                    artworkUrl = nextMeta.thumbnailUrl?.resize(720, 720),
                    durationMs = durationMs,
                    contentLength = fullServed.contentLength,
                    dlnaFeatures = fullServed.dlnaFeatures,
                    loadId = revision + 1L,
                    autoplay = true,
                    customData = if (tv != null) {
                        "{\"dezzy\":{\"tipo\":\"${source.tvType}\",\"vivo\":false,\"sub\":$tvSubtitles},\"mediaId\":${TvLyrics.quote(nextMeta.id)}}"
                    } else {
                        "{\"mediaId\":${TvLyrics.quote(nextMeta.id)}}"
                    },
                )
                // Protect the queued song from eviction without dropping the currently playing song's token.
                mediaProxy.keepActiveAlso(fullServed)
                val inserted = target.queueInsert(media, nextMeta.id, ChromecastQueuePolicy.PRELOAD_TIME_SEC)
                if (inserted && renderer === target && queueState.queuedMediaId == nextMeta.id) {
                    // Detach from prefetched so clearPrefetch won't discard a track now held by the TV queue.
                    if (prefetched?.track === served) prefetched = null
                    queuedServed = fullServed
                    queuedCoverUrl = cover?.track?.url
                    queuedMetadata = nextMeta
                    queuedItem = nextItem
                } else {
                    if (renderer === target) {
                        Timber.tag("DezzyCast").w("QUEUE_INSERT skipped or failed, will LOAD at end")
                        queueState = ChromecastQueuePolicy.markQueueInsertFailed(queueState, nextMeta.id)
                    }
                    // Keep `served` intact if still held by prefetched; only discard the extra cover track.
                    cover?.track?.let(mediaProxy::discard)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Timber.tag("DezzyCast").w("Queue insert error: %s", e.javaClass.simpleName)
                if (renderer === target) {
                    queueState = ChromecastQueuePolicy.markQueueInsertFailed(queueState, nextMeta.id)
                }
            }
        }
    }

    private fun onTvAdvancedToQueued(target: ChromecastRenderer, itemId: Int, advancedMediaId: String) {
        val nextMeta = queuedMetadata?.takeIf { it.id == advancedMediaId } ?: return
        val nextItem = queuedItem ?: return
        val nextServed = queuedServed
        val coverUrl = coverUrlFor(target, queuedCoverUrl.takeIf { nextServed != null }, nextMeta)
        queuedServed = null
        queuedMetadata = null
        queuedItem = null
        Timber.tag("DezzyCast").w("TV auto-advanced to queued item=%d rev=%d (no LOAD sent)", itemId, revision + 1L)
        if (nextServed != null) {
            mediaProxy.activate(nextServed)
            letPreviousGo(nextServed)
        }
        val newRev = ++revision
        finishedLoad = -1L
        failures = 0
        currentMediaId = nextMeta.id
        tvMediaId = nextMeta.id
        currentItem = nextItem
        currentSource = musicService.castSourceOf(nextItem)
        lastLoadedMetadata = nextMeta
        lastLoadStartMs = 0L
        videoActive = false
        videoTimeline = null
        val durationMs = nextMeta.duration.toLong().coerceAtLeast(0L) * 1000L
        _castPosition.value = 0L
        _castDuration.value = durationMs
        _castFailed.value = false
        _castIsBuffering.value = false
        _castIsPlaying.value = true
        _castNow.value = CastNow(
            title = nextMeta.title,
            subtitle = nextMeta.artists.joinToString(", ") { it.name },
            artworkUrl = nextMeta.thumbnailUrl,
            live = false,
            canSkip = true,
        )
        target.adoptQueuedItem(newRev, durationMs, itemId)
        // Silently advance phone queue so UI/lyrics match the TV without firing another LOAD.
        val player = musicService.player
        val targetIndex = (0 until player.mediaItemCount).firstOrNull { player.getMediaItemAt(it).mediaId == advancedMediaId }
        if (targetIndex != null && targetIndex != player.currentMediaItemIndex) {
            syncResetJob?.cancel()
            isSyncingFromCast = true
            player.playWhenReady = false
            player.seekTo(targetIndex, 0L)
            player.playWhenReady = false
            syncResetJob = scope.launch {
                delay(300L)
                isSyncingFromCast = false
            }
        }
        // Push lyrics/screen update to Dezzy receiver page for the newly active song.
        if (target.state.value.tvScreens) {
            scope.launch {
                val offset = songOffsetMs(nextMeta.id)
                val raw = lyricsRaw(nextMeta, fetch = false)
                val lines = linesFor(raw, VideoTimeline.same(offset))
                val view = if (tvStyle == TvStyle.VIDEO) TvStyle.COVER else tvStyle
                // another song may have gone to the tv while this one's lyrics were read
                if (renderer !== target || revision != newRev) return@launch
                tvMessagesFor(nextMeta, coverUrl, null, durationMs, lines, view.wire).forEach { (key, json) ->
                    runCatching { target.tvMessage(key, json) }
                }
                if (raw == null) lateLyrics(target, nextMeta, coverUrl, null, durationMs, offset, newRev)
            }
        }
        musicService.onCastStateChanged()
    }

    /** Called by MusicService when queue order, repeat mode, or shuffle mode changes while casting. */
    fun onQueueOrModeChanged() {
        val target = renderer as? ChromecastRenderer ?: return
        if (!newCastEngineEnabled || external != null) return
        val player = musicService.player
        val nextId = if (player.repeatMode != Player.REPEAT_MODE_ONE && player.hasNextMediaItem()) {
            player.getMediaItemAt(player.nextMediaItemIndex).mediaId
        } else {
            null
        }
        val (updated, action) = ChromecastQueuePolicy.onQueueOrModeChanged(
            state = queueState,
            nextMediaId = nextId,
            repeatMode = player.repeatMode,
            tvStyleIsVideo = tvStyle == TvStyle.VIDEO && _tvScreens.value,
        )
        queueState = updated
        if (action is ChromecastQueuePolicy.QueueAction.CancelQueued) {
            Timber.tag("DezzyCast").w("Cancelling queued track due to queue/mode change itemId=%d", action.itemId)
            cancelQueuedTrack(sendRemove = true, itemIdOverride = action.itemId, mediaIdOverride = action.mediaId)
            clearPrefetch()
        }
    }

    private fun cancelQueuedTrack(sendRemove: Boolean, itemIdOverride: Int = queueState.queuedItemId, mediaIdOverride: String? = queueState.queuedMediaId) {
        queueInsertJob?.cancel()
        queueInsertJob = null
        val target = renderer as? ChromecastRenderer
        if (sendRemove && target != null) {
            if (itemIdOverride >= 0) {
                scope.launch { target.queueRemove(listOf(itemIdOverride)) }
            } else if (mediaIdOverride != null) {
                queueCancelPendingItemId = -1
                queueCancelPendingMediaId = mediaIdOverride
            }
        } else {
            queueCancelPendingItemId = -1
            queueCancelPendingMediaId = null
        }
        discardQueuedServed()
    }

    private fun discardQueuedServed() {
        val old = queuedServed
        queuedServed = null
        queuedMetadata = null
        queuedItem = null
        if (old != null && old !== activeServed) {
            mediaProxy.discard(old)
        }
    }

    private fun Player.currentTimelineItem(id: String): AppMediaMetadata? =
        (0 until mediaItemCount).firstNotNullOfOrNull { index -> getMediaItemAt(index).metadata?.takeIf { it.id == id } }

    // unlike Timber's, these lines are also there in the app people install, so a fault can be read from the phone
    private fun castLog(message: String) {
        android.util.Log.w("DezzyCast", message)
    }

    private fun clearPrefetch(keep: CastMediaProxy.ServedTrack? = null) {
        prefetchJob?.cancel()
        prefetchJob = null
        prefetchId = null
        prefetched?.track?.takeIf { it != keep }?.let(mediaProxy::discard)
        prefetched = null
    }

    fun play() {
        wantsPlayback = true
        _castFailed.value = false
        // a station held paused for long was let go: playing again is a fresh load, back at the live moment
        val pausedFor = if (radioPausedAt > 0L) SystemClock.elapsedRealtime() - radioPausedAt else 0L
        val radioItem = currentItem
        if (currentSource is CastSource.Radio && pausedFor > RadioPauseLimitMs && radioItem != null && !loadPending) {
            radioPausedAt = 0L
            loadItem(radioItem)
            return
        }
        radioPausedAt = 0L
        // a film that couldn't be had left nothing of ours on the tv: playing puts the phone's own music there
        if (external == null && currentMediaId == null && !loadPending) {
            loadCurrentMedia()
            return
        }
        spokenDone = -1L
        if (!loadPending) command { it.play() }
    }

    fun pause() {
        wantsPlayback = false
        if (currentSource is CastSource.Radio && radioPausedAt == 0L) radioPausedAt = SystemClock.elapsedRealtime()
        saveSpokenNow()
        command { it.pause() }
    }

    fun seekTo(position: Long) {
        val clamped = position.coerceAtLeast(0L)
        spokenDone = -1L
        _castPosition.value = clamped
        if (loadPending) {
            lastLoadStartMs = clamped
            return
        }
        command { it.seek(clamped) }
    }

    fun setVolume(volume: Float) {
        _castVolume.value = volume.coerceIn(0f, 1f)
        command { it.setVolume(volume) }
    }

    // the queue ran out: it is topped up with what plays on after a song (similar songs), and the tv steps on once there is one
    private fun stepToNextWhenQueued(target: RemoteRenderer) {
        scope.launch {
            try {
                musicService.requestMoreQueueForCast()
                var waited = 0L
                while (isActive && renderer === target && !musicService.player.hasNextMediaItem() && waited < QueueWaitMs) {
                    delay(500L)
                    waited += 500L
                }
                if (renderer === target && musicService.player.hasNextMediaItem()) skipToNext()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Timber.tag("DezzyCast").d("Queue top-up failed: %s", e.javaClass.simpleName)
            }
        }
    }

    // there's no queue on the receiver, the phone keeps it: stepping the phone's queue makes the service load the new song here
    fun skipToNext() {
        // a film or video: its owner decides what comes next
        Timber.tag("DezzyCast").w(
            "skipToNext rev=%d hasNext=%s external=%s",
            revision, musicService.player.hasNextMediaItem(), external != null,
        )
        external?.let { it.onNext(); return }
        val player = musicService.player
        if (player.hasNextMediaItem()) {
            syncResetJob?.cancel()
            isSyncingFromCast = false
            player.pause()
            player.seekToNextMediaItem()
        } else {
            renderer?.let(::stepToNextWhenQueued)
        }
    }

    fun skipToPrevious() {
        external?.let { it.onPrevious(); return }
        val player = musicService.player
        if (player.hasPreviousMediaItem()) {
            syncResetJob?.cancel()
            isSyncingFromCast = false
            player.pause()
            player.seekToPreviousMediaItem()
        }
    }

    fun navigateToMediaIfInQueue(mediaId: String): Boolean = false

    fun release() {
        scope.cancel()
        locks.release()
        stopWatchingNetwork()
        discovery.release()
        loadJob?.cancel()
        watchJob?.cancel()
        positionJob?.cancel()
        if (mediaProxyInit) mediaProxy.stop()
        val last = renderer ?: return
        renderer = null
        // the service is going away with its scope, so the receiver is let go of on a scope of its own
        CoroutineScope(Dispatchers.IO).launch { runCatching { last.close() } }
    }

    private fun command(action: suspend (RemoteRenderer) -> Unit) {
        val target = renderer ?: return
        locks.keepAwake()
        scope.launch {
            try {
                action(target)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Timber.tag("DezzyCast").d("Cast command failed: %s", e.javaClass.simpleName)
            } finally {
                if (!_castIsPlaying.value && !_castIsBuffering.value && !_isReconnecting.value) locks.letSleepIfPaused()
            }
        }
    }

    // what is on the receiver played to its end: the phone steps on, and the service loads the next one there
    private fun playedToEnd(target: RemoteRenderer) {
        if (finishedLoad == revision) return
        finishedLoad = revision
        failures = 0
        Timber.tag("DezzyCast").w(
            "playedToEnd rev=%d source=%s external=%s",
            revision, currentSource?.javaClass?.simpleName ?: "none", external != null,
        )
        if (renderer is ChromecastRenderer && newCastEngineEnabled) {
            val (cleared, _) = ChromecastQueuePolicy.onTrackFinished(queueState)
            queueState = cleared
            discardQueuedServed()
        }
        val player = musicService.player
        val ending = external
        val source = currentSource
        if (ending == null && (source is CastSource.Audiobook || source is CastSource.Podcast)) {
            val length = _castDuration.value
            musicService.saveSpokenProgressFromCast(source.info.mediaId, length, length, ended = true)
            spokenDone = revision
        }
        when {
            // a film or video ended: its owner decides, the phone's queue is left alone
            ending != null -> ending.onFinished()
            source is CastSource.Radio -> Unit
            player.repeatMode == Player.REPEAT_MODE_ONE && source !is CastSource.Podcast && source !is CastSource.Audiobook -> {
                player.seekTo(0L)
                currentItem?.let { loadItem(it) } ?: lastLoadedMetadata?.let { loadMedia(it) }
            }
            player.hasNextMediaItem() -> skipToNext()
            // a book or episode that ends the queue doesn't pull in similar songs
            source is CastSource.Podcast || source is CastSource.Audiobook -> Unit
            else -> stepToNextWhenQueued(target)
        }
    }

    // a tv that stands still while it says it plays: at the very end it is taken as finished, in the middle it is loaded again
    private fun checkStall(target: ChromecastRenderer) {
        val state = target.state.value
        if (state.reconnecting || state.lost || state.finished || state.failed || finishedLoad == revision) return
        val action = stallWatch.look(
            SystemClock.elapsedRealtime(), revision, state.positionMs, state.durationMs, state.playing, wantsPlayback,
        )
        if (action == StallWatch.Action.NONE) return
        castLog("tv still at ${state.positionMs / 1000L} s of ${state.durationMs / 1000L}: $action")
        when (action) {
            StallWatch.Action.ENDED -> playedToEnd(target)
            StallWatch.Action.RELOAD -> command { target.loadAgain() }
            StallWatch.Action.GIVE_UP -> {
                finishedLoad = revision
                handleFailure(target)
            }
            StallWatch.Action.NONE -> Unit
        }
    }

    private fun watch(target: RemoteRenderer) {
        watchJob?.cancel()
        finishedLoad = -1L
        watchJob = scope.launch {
            var failedLoad = -1L
            target.state.collect { state: RemoteState ->
                if (renderer !== target) return@collect
                _isReconnecting.value = state.reconnecting
                _castVolume.value = state.volume
                _tvScreens.value = state.tvScreens
                if (state.lost) {
                    TopToaster.error(context.getString(R.string.cast_lost, _castDeviceName.value.orEmpty()))
                    changeConnection {
                        if (renderer === target) endSession(stopReceiver = false, keepPlaying = newCastEngineEnabled)
                    }
                    return@collect
                }
                if (state.playing || state.buffering || state.reconnecting || loadPending) {
                    locks.keepAwake()
                } else {
                    locks.letSleepIfPaused()
                }
                if (loadPending || state.reconnecting || (target.deviceFormatProfile().supportsTvScreens && state.loadId != revision)) {
                    return@collect
                }
                if (state.confirmed) {
                    failures = 0
                    radioRetries = 0
                    _castFailed.value = false
                }
                val changed = _castIsPlaying.value != state.playing || _castIsBuffering.value != state.buffering
                _castIsPlaying.value = state.playing
                _castIsBuffering.value = state.buffering
                if (state.playing && !state.buffering && !state.failed) _castFailed.value = false
                if (state.durationMs > 0) _castDuration.value = state.durationMs
                if (changed) musicService.onCastStateChanged()
                if (state.failed && failedLoad != revision) {
                    failedLoad = revision
                    handleFailure(target)
                }
                if (state.finished) playedToEnd(target)
            }
        }
        positionJob?.cancel()
        positionJob = scope.launch {
            while (isActive && renderer === target) {
                if (!loadPending && (!target.deviceFormatProfile().supportsTvScreens || target.state.value.loadId == revision)) {
                    val position = target.positionNow()
                    _castPosition.value = position
                    external?.onPosition(position, _castDuration.value, _castIsPlaying.value && !_castIsBuffering.value)
                    if (_castIsPlaying.value && SystemClock.elapsedRealtime() - lastSpokenSaveAt >= SpokenSaveEveryMs) saveSpokenNow()
                    prepareNext(target, position)
                    if (target is ChromecastRenderer) checkStall(target)
                }
                delay(PositionTickMs)
            }
        }
    }

    private suspend fun endSession(stopReceiver: Boolean, keepPlaying: Boolean = false, forcePlay: Boolean = false) {
        val last = renderer ?: return
        // where the song is and whether it sounds, worked out while the tv's own state is still known
        val position = currentSongPositionMs()
        val duration = _castDuration.value
        val wasPlaying = _castIsPlaying.value && !_castIsBuffering.value
        // the book or episode keeps the place the tv reached
        saveSpokenNow()
        val leaving = external
        external = null
        _externalActive.value = false
        val live = currentSource?.live == true
        radioPausedAt = 0L
        renderer = null
        mediaProxy.onlyClient = null
        loadJob?.cancel()
        lyricsJob?.cancel()
        clearPrefetch()
        cancelQueuedTrack(sendRemove = false)
        syncResetJob?.cancel()
        syncResetJob = null
        isSyncingFromCast = false
        queueState = ChromecastQueuePolicy.State()
        watchJob?.cancel()
        positionJob?.cancel()
        locks.release()
        stopWatchingNetwork()
        loadPending = false
        failures = 0
        activeServed = null
        tvMediaId = null
        withContext(NonCancellable) {
            runCatching { last.close(stopPlayback = stopReceiver) }
            if (mediaProxyInit) mediaProxy.stop()
        }
        _isCasting.value = false
        _isConnecting.value = false
        _isReconnecting.value = false
        _castDeviceName.value = null
        _castIsPlaying.value = false
        _castIsBuffering.value = false
        _castFailed.value = false
        _tvScreens.value = false
        _canControlVolume.value = true
        _isRelativeVolume.value = false
        _castNow.value = null
        videoActive = false
        videoTimeline = null
        currentSource = null
        currentItem = null
        if (leaving != null) {
            // a film or video isn't the phone's: its owner is told, and the phone's music is neither moved nor started
            leaving.onStopped(position, duration, wasPlaying, false)
            musicService.onCastStateChanged()
            return
        }
        // the phone carries on from where the receiver was: paused, or sounding when asked to and the tv was playing (a station has no place to go back to)
        val player = musicService.player
        if (!live && position > 0 && player.currentMediaItem?.mediaId == currentMediaId) player.seekTo(position)
        musicService.onCastStateChanged()
        if (forcePlay || (keepPlaying && wasPlaying)) player.play() else player.pause()
    }

    // the tv screens and safety switch are read from the preferences and applied live
    /** Steps Roku volume up or down via ECP, rate-limited to ~8 steps/sec while holding keys. */
    fun volumeStep(up: Boolean) {
        val target = renderer?.takeIf { it.supportsRelativeVolume } ?: return
        val now = SystemClock.elapsedRealtime()
        val prev = lastVolumeStepAtMs.get()
        if (now - prev < MinVolumeStepGapMs) return
        if (!lastVolumeStepAtMs.compareAndSet(prev, now)) return
        scope.launch {
            runCatching { target.volumeStep(up) }
        }
    }

    /** Toggles Roku mute via ECP. */
    fun toggleMute() {
        val target = renderer?.takeIf { it.supportsRelativeVolume } ?: return
        val now = SystemClock.elapsedRealtime()
        val prev = lastVolumeStepAtMs.get()
        if (now - prev < MinVolumeStepGapMs) return
        if (!lastVolumeStepAtMs.compareAndSet(prev, now)) return
        scope.launch {
            runCatching { target.toggleMute() }
        }
    }

    private fun observeTvPreferences() {
        scope.launch {
            try {
                context.dataStore.data
                    .map { Triple(TvStyle.of(it[CastTvStyleKey]), it[CastVideoSubtitlesKey] ?: true, it[NewCastEngineKey] ?: true) }
                    .distinctUntilChanged()
                    .collect { (style, subtitles, newEngine) ->
                        val engineChanged = newCastEngineEnabled != newEngine
                        newCastEngineEnabled = newEngine
                        if (engineChanged) {
                            if (!newEngine) cancelQueuedTrack(sendRemove = true)
                            musicService.onCastStateChanged()
                        }
                        applyTvPreferences(style, subtitles)
                    }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Timber.tag("DezzyCast").w("Tv preferences ended: %s", e.javaClass.simpleName)
            }
        }
        scope.launch {
            try {
                com.mochyy.mochymusic.utils.AppIcons.markChangeFlow(context).collect {
                    val target = renderer?.takeIf { it.deviceFormatProfile().supportsTvScreens } ?: return@collect
                    sendBrandMark(target)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Timber.tag("DezzyCast").d("Brand mark sync ended: %s", e.javaClass.simpleName)
            }
        }
    }

    private fun applyTvPreferences(style: TvStyle, subtitles: Boolean) {
        val styleChanged = style != tvStyle
        val subtitlesChanged = subtitles != tvSubtitles
        tvStyle = style
        tvSubtitles = subtitles
        val target = renderer?.takeIf { it.deviceFormatProfile().supportsTvScreens } ?: return
        // a film or video has its own screen
        if (external != null) return
        if (!_tvScreens.value) return
        // a station, a book or a file on the phone has no official video: a change of screens only changes what the page draws
        val songScreens = currentSource.let { it == null || it is CastSource.Song || it is CastSource.CachedSong }
        if (!songScreens) {
            scope.launch {
                try {
                    if (styleChanged && style != TvStyle.VIDEO) target.tvMessage("v", "{\"v\":${style.wire}}")
                    if (subtitlesChanged) target.tvMessage("sub", "{\"sub\":$subtitles}")
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Timber.tag("DezzyCast").d("Tv preference change failed: %s", e.javaClass.simpleName)
                }
            }
            return
        }
        val metadata = lastLoadedMetadata ?: return
        if (styleChanged && style == TvStyle.VIDEO) {
            videoRejectedId = null
            onQueueOrModeChanged()
        }
        scope.launch {
            try {
                if (styleChanged) {
                    val wantsVideo = style == TvStyle.VIDEO && videoRejectedId != metadata.id
                    if (wantsVideo != videoActive) {
                        // song <-> video reloads, from the same moment; the other screens just change what the page draws
                        loadMedia(metadata, startSongMs = currentSongPositionMs(), keepPlayState = true)
                    } else if (!videoActive) {
                        val view = if (style == TvStyle.VIDEO) TvStyle.COVER else style
                        target.tvMessage("v", "{\"v\":${view.wire}}")
                    }
                }
                if (subtitlesChanged) target.tvMessage("sub", "{\"sub\":$subtitles}")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Timber.tag("DezzyCast").d("Tv preference change failed: %s", e.javaClass.simpleName)
            }
        }
    }

    private companion object {
        const val PositionTickMs = 500L
        const val MaxRadioRetries = 4
        const val RadioRetryMs = 8_000L
        // a song begun this near its start plays the video from its start, with no wait to line them up
        const val IntroSlackMs = 2_000L
        const val CoverWaitMs = 700L
        const val HushAfterMs = 600L
        const val PrefetchAfterMs = 5_000L
        const val TimelineWaitMs = 8_000L
        const val LyricsWaitMs = 10_000L
        const val QueueWaitMs = 12_000L
        // a video holds its manifest, picture, sound and cover, and the song before it is still being read
        const val ProxyEntries = 12
        const val MaxCoverBytes = 6 * 1024 * 1024
        // a station paused longer than this is let go; playing again goes back to live
        const val RadioPauseLimitMs = 60_000L
        const val SpokenSaveEveryMs = 10_000L
        // cap hardware volume repeat to ~8 steps/sec while holding keys against Roku ECP
        const val MinVolumeStepGapMs = 125L
    }
}
