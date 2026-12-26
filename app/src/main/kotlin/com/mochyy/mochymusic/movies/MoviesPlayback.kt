package com.mochyy.mochymusic.movies

import android.app.Activity
import android.content.Context
import com.lagradost.cloudstream3.ui.player.CastBridge
import com.lagradost.cloudstream3.ui.player.CloudStreamPlayback
import com.lagradost.cloudstream3.ui.player.FilmSnapshot
import com.lagradost.cloudstream3.ui.player.TorrentCastPermission
import com.lagradost.cloudstream3.ui.player.TorrentCastProgress
import com.lagradost.cloudstream3.ui.player.TorrentCastStream
import com.mochyy.mochymusic.playback.MusicService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import okhttp3.OkHttpClient

/** The TV side of a film that is being cast. The film player's controls drive it through this. */
internal interface FilmRemote {
    fun play()
    fun pause()
    fun seekTo(positionMs: Long)
    fun positionMs(): Long
    fun durationMs(): Long
    fun isPlaying(): Boolean
}

/**
 * Host side of Dezzy Stream (films and series). The films module does not know the app, so
 * everything goes through [CloudStreamPlayback]. All commands must be called on the main thread.
 */
internal object MoviesPlayback {
    private val filmState = MutableStateFlow<FilmSnapshot?>(null)

    /** What the film player has loaded on the phone (null when it is closed). Not updated while casting. */
    val film: StateFlow<FilmSnapshot?> = filmState.asStateFlow()

    /**
     * Opens the "Dispositivos" sheet over the given Activity. The cast button of the film player
     * only exists while this is set.
     */
    var openDevices: ((Activity) -> Unit)? = null
        set(value) {
            field = value
            CloudStreamPlayback.castBridge = if (value != null) bridge else null
        }

    /** The TV currently receiving the film. The player's play/pause/seek/time use it while casting. */
    var remote: FilmRemote? = null

    /** The person pressed "next episode" on the phone while casting: load it with [nextEpisode]. */
    var onNextEpisodeRequested: (() -> Unit)? = null

    /** The person started another film on the phone: stop the TV session. */
    var onCastReplaced: (() -> Unit)? = null

    private val bridge = object : CastBridge {
        override fun openDevices(activity: Activity) {
            this@MoviesPlayback.openDevices?.invoke(activity)
        }

        override fun onSnapshot(snapshot: FilmSnapshot?) {
            filmState.value = snapshot
            if (snapshot == null) com.mochyy.mochymusic.cast.CastHub.filmClosed()
        }

        override fun onCastReplaced() {
            this@MoviesPlayback.onCastReplaced?.invoke()
        }

        override fun onNextEpisodeRequested() {
            this@MoviesPlayback.onNextEpisodeRequested?.invoke()
        }

        override fun castPlay() {
            remote?.play()
        }

        override fun castPause() {
            remote?.pause()
        }

        override fun castSeekTo(positionMs: Long) {
            remote?.seekTo(positionMs)
        }

        override fun castPositionMs(): Long = remote?.positionMs() ?: 0L
        override fun castDurationMs(): Long = remote?.durationMs() ?: 0L
        override fun castIsPlaying(): Boolean = remote?.isPlaying() == true
    }

    fun initialize() {
        CloudStreamPlayback.videoEnhancerBridge = MoviesVideoEnhancer
        com.lagradost.cloudstream3.ui.home.HomeExtensions.bridge = HomeExtensionsHost
        // the film's share button opens Dezzy's card: title, year, length, rating and poster, never the address or the source
        com.lagradost.cloudstream3.ui.result.ShareCardBridge.open = { context, info ->
            com.mochyy.mochymusic.ui.player.share.item.ItemShareActivity.open(
                context,
                com.mochyy.mochymusic.ui.player.share.item.ShareItem(
                    kind = com.mochyy.mochymusic.ui.player.share.item.ShareKind.MOVIE,
                    title = info.title,
                    subtitle = listOfNotNull(info.year, info.duration).filter { it.isNotBlank() }.joinToString(" · ").ifBlank { null },
                    detail = info.rating?.takeIf { it.isNotBlank() },
                    imageUrl = info.poster?.takeIf { it.startsWith("https://") },
                    text = info.title,
                ),
            )
            true
        }
        CloudStreamPlayback.onPlaybackStarted = {
            MusicService.pauseFromVideo(includeBuffering = true)
            com.mochyy.mochymusic.cast.CastHub.filmStarted()
        }
        com.mochyy.mochymusic.cast.CastHub.install()
    }

    fun pause() = CloudStreamPlayback.pause()

    /** Fresh snapshot of the film (position from the TV while casting), null if nothing is loaded. */
    fun snapshot(): FilmSnapshot? = CloudStreamPlayback.currentSnapshot()

    val isCasting: Boolean get() = CloudStreamPlayback.castActive

    val hasNextEpisode: Boolean get() = CloudStreamPlayback.hasNextEpisode

    /**
     * The film moved to the TV: the phone goes silent and shows the poster. Returns the snapshot
     * to send, or null when there is nothing to cast (also for DRM and torrents: check
     * [snapshot] first to tell the person why).
     */
    fun startCasting(): FilmSnapshot? = CloudStreamPlayback.beginCasting()

    /** The source failed on the TV: next mirror, null when none is left. */
    fun nextSource(): FilmSnapshot? = CloudStreamPlayback.nextSource()

    /** Loads the next episode without sound on the phone; [onReady] gets its snapshot or null. */
    fun nextEpisode(onReady: (FilmSnapshot?) -> Unit) = CloudStreamPlayback.nextEpisode(onReady)

    /** Saves the TV's position like local playback does ("continue watching"). */
    fun saveProgress(positionMs: Long, durationMs: Long) =
        CloudStreamPlayback.saveProgress(positionMs, durationMs)

    /** Back to the phone at the TV's second. */
    fun returnToPhone(positionMs: Long, play: Boolean) =
        CloudStreamPlayback.returnToPhone(positionMs, play)

    /** Same client and interceptor the film player uses for the current link, null if none. */
    fun httpClient(): OkHttpClient? = CloudStreamPlayback.httpClient()

    /** Downloads something through the player's client and the link's headers. Null on failure. */
    suspend fun fetch(url: String, extraHeaders: Map<String, String> = emptyMap()): ByteArray? =
        CloudStreamPlayback.fetch(url, extraHeaders)

    fun hasAttachedPlayer(): Boolean = CloudStreamPlayback.hasAttachedHost()

    fun setCastStatus(text: String?, cancelLabel: String? = null, onCancel: (() -> Unit)? = null) =
        CloudStreamPlayback.setCastStatus(text, cancelLabel, onCancel)

    fun canAutoUseTorrentOnFallback(context: Context): Boolean =
        CloudStreamPlayback.canAutoUseTorrentInCast(context)

    suspend fun ensureTorrentAllowedForCast(context: Context, isSourceFallback: Boolean): TorrentCastPermission =
        CloudStreamPlayback.ensureTorrentAllowedForCast(context, isSourceFallback)

    suspend fun openTorrentForCast(snapshot: FilmSnapshot): TorrentCastStream =
        CloudStreamPlayback.openTorrentForCast(snapshot)

    suspend fun pollTorrentProgress(hash: String): TorrentCastProgress? =
        CloudStreamPlayback.pollTorrentProgress(hash)

    suspend fun releaseCastTorrent(hash: String?, keepForPhone: Boolean) =
        CloudStreamPlayback.releaseCastTorrent(hash, keepForPhone)

    fun exportMoviesBackupJson(context: Context): String? =
        runCatching { com.lagradost.cloudstream3.utils.BackupUtils.exportJson(context) }.getOrNull()

    fun importMoviesBackupJson(context: Context, json: String): Boolean =
        runCatching {
            com.lagradost.cloudstream3.utils.BackupUtils.importJson(context, json)
            true
        }.getOrDefault(false)
}
