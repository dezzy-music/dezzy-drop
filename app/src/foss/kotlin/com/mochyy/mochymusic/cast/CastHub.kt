// CastHub.kt

package com.mochyy.mochymusic.cast

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import com.lagradost.cloudstream3.ui.player.FilmLinkType
import com.lagradost.cloudstream3.ui.player.FilmSnapshot
import com.mochyy.mochymusic.movies.FilmDevicesActivity
import com.mochyy.mochymusic.movies.LiveOnTv
import com.mochyy.mochymusic.movies.MoviesPlayback
import com.mochyy.mochymusic.playback.CastConnectionHandler
import com.mochyy.mochymusic.video.player.dlna.DlnaCastManager

/**
 * The meeting point of films and videos with the tv connection. The Dezzy Stream film player and the Videos player open the same
 * "Dispositivos" sheet (FilmDevicesActivity); choosing a tv there casts what was open. The google flavor has a same-named stand-in with
 * no tv of its own, so code in src/main only talks to this.
 */
object CastHub {
    private val main = Handler(Looper.getMainLooper())

    @Volatile private var context: Context? = null
    @Volatile private var handler: CastConnectionHandler? = null
    @Volatile private var videoRequest: (() -> VideoForCast)? = null

    // what was last sent: the same video or film playing on the phone again (the tv turned it down, or gave it back) isn't sent by itself twice
    @Volatile private var sentVideo: String? = null
    @Volatile private var fromStart: Pair<String, () -> VideoForCast>? = null
    @Volatile private var sentFilm: String? = null
    @Volatile private var sentChannel: String? = null
    @Volatile private var channelRequest: FilmSnapshot? = null

    /** open live channels can go to the tv */
    const val takesChannels = true

    /** call once when the app starts: the film player's button opens the sheet, which brings up the music service (and its handler) by itself */
    fun install() {
        MoviesPlayback.openDevices = { activity -> openSheet(activity) }
    }

    /** call once the connection handler exists (MusicService) */
    fun attach(context: Context, handler: CastConnectionHandler) {
        this.context = context.applicationContext
        this.handler = handler
    }

    /** call when the connection handler is released */
    fun detach() {
        videoRequest = null
        channelRequest = null
        handler = null
        context = null
    }

    /** true when a video of the Videos section can go to the tv through the Dezzy sheet (and its own dlna session is not the one in use) */
    fun takesVideoCasts(): Boolean = handler != null && !DlnaCastManager.isCasting

    /** a YouTube video of the Videos section; opens the sheet and casts it when a tv is chosen. False when nothing could be started. */
    fun castYouTubeVideo(
        activity: Activity,
        videoId: String,
        title: String,
        author: String,
        thumbnailUrl: String?,
        durationMs: Long,
        startMs: Long,
        onStarted: () -> Unit,
        onEnded: () -> Unit,
    ): Boolean {
        val ctx = context ?: return false
        val h = handler ?: return false
        sentVideo = videoId
        sentFilm = null
        val source = VideoForCast.Source.YouTube(videoId, title, author, thumbnailUrl, durationMs)
        fromStart = videoId to { VideoForCast(ctx, h, videoId, source, 0L, onStarted, again(onEnded)) }
        videoRequest = { VideoForCast(ctx, h, videoId, source, startMs, onStarted, again(onEnded)) }
        openSheet(activity)
        return true
    }

    /** a video file of the phone; same as [castYouTubeVideo] */
    fun castLocalVideo(
        activity: Activity,
        videoId: String,
        uri: String,
        title: String,
        author: String,
        thumbnailUrl: String?,
        startMs: Long,
        onStarted: () -> Unit,
        onEnded: () -> Unit,
        audioOrdinal: Int? = null,
    ): Boolean {
        val ctx = context ?: return false
        val h = handler ?: return false
        sentVideo = videoId
        sentFilm = null
        val source = VideoForCast.Source.Local(uri, title, author, thumbnailUrl, audioOrdinal)
        fromStart = videoId to { VideoForCast(ctx, h, videoId, source, 0L, onStarted, again(onEnded)) }
        videoRequest = { VideoForCast(ctx, h, videoId, source, startMs, onStarted, again(onEnded)) }
        openSheet(activity)
        return true
    }

    // played to its end on the tv: playing it once more sends it there again
    private fun again(onEnded: () -> Unit): () -> Unit = {
        sentVideo = null
        onEnded()
    }

    /** true when a video that is about to start must go to the tv and the phone must not start it: a tv is connected and it wasn't sent yet */
    fun tvTakesVideo(videoId: String?): Boolean = videoId != null && sentVideo != videoId && connected() != null

    /** true when a film that is about to start goes to the tv */
    fun tvTakesFilm(): Boolean = connected() != null && !MoviesPlayback.isCasting

    private fun connected(): CastConnectionHandler? =
        handler?.takeIf { it.isCasting.value && !it.isConnecting.value && !DlnaCastManager.isCasting }

    /**
     * A video of the Videos section began on the phone. With a tv connected it goes there by itself, like a song does; [localUri] is its
     * file when it is one of the phone's. Does nothing without a tv, or for the video that was sent last.
     */
    fun videoStarted(
        videoId: String,
        localUri: String?,
        title: String,
        author: String,
        thumbnailUrl: String?,
        durationMs: Long,
        startMs: Long,
        onStarted: () -> Unit,
        onEnded: () -> Unit,
        audioOrdinal: Int? = null,
    ) {
        val h = connected() ?: return
        val ctx = context ?: return
        if (sentVideo == videoId) return
        sentVideo = videoId
        sentFilm = null
        val source = if (localUri != null) {
            VideoForCast.Source.Local(localUri, title, author, thumbnailUrl, audioOrdinal)
        } else {
            VideoForCast.Source.YouTube(videoId, title, author, thumbnailUrl, durationMs)
        }
        fromStart = videoId to { VideoForCast(ctx, h, videoId, source, 0L, onStarted, again(onEnded)) }
        h.loadExternal(VideoForCast(ctx, h, videoId, source, startMs, onStarted, again(onEnded)))
    }

    /** a video on repeat ended on the tv: it goes there once more, from its start. False without a tv. */
    fun replayVideo(videoId: String): Boolean {
        val h = connected() ?: return false
        val made = fromStart?.takeIf { it.first == videoId } ?: return false
        sentVideo = videoId
        sentFilm = null
        h.loadExternal(made.second())
        return true
    }

    /** the Videos player was closed: opening the same video again sends it again */
    fun videoClosed() {
        sentVideo = null
        fromStart = null
    }

    /** A film began on the phone. With a tv connected it goes there by itself, once. */
    fun filmStarted() {
        main.post {
            val h = connected() ?: return@post
            val ctx = context ?: return@post
            if (MoviesPlayback.isCasting) return@post
            val film = MoviesPlayback.snapshot() ?: return@post
            val key = film.title + "|" + film.episodeSubtitle + "|" + film.episodeId
            if (sentFilm == key) return@post
            sentFilm = key
            sentVideo = null
            h.loadExternal(FilmForCast(ctx, h, film))
        }
    }

    /** a song of the queue took the tv: the same video or film played again afterwards must be sent again */
    fun songTookTv() {
        sentVideo = null
        sentFilm = null
        sentChannel = null
    }

    /** the film player was closed: the same film opened again is sent again */
    fun filmClosed() {
        sentFilm = null
    }

    /**
     * A live channel was opened. True when it is on the tv (it was there already, or a tv is connected and it goes there now), so the
     * phone must not play it. One that the tv gave back isn't sent by itself again until it is closed.
     */
    fun channelOpened(url: String, name: String, logo: String?): Boolean {
        if (LiveOnTv.url.value == url) return true
        if (sentChannel == url) return false
        val h = connected() ?: return false
        val ctx = context ?: return false
        sentVideo = null
        sentFilm = null
        sentChannel = url
        LiveOnTv.show(url) { h.disconnect(keepPlaying = true) }
        h.loadExternal(FilmForCast(ctx, h, channelSnapshot(url, name, logo), channel = true))
        return true
    }

    /** the tv couldn't open it and the person asks again; false when no tv is connected any more */
    fun channelAgain(url: String, name: String, logo: String?): Boolean {
        sentChannel = null
        return channelOpened(url, name, logo)
    }

    /** the channel's page was closed: opening it again sends it again */
    fun channelClosed(url: String) {
        if (sentChannel == url) sentChannel = null
    }

    /** the cast button of a live channel: opens the sheet, and choosing a tv there sends the channel */
    fun castChannel(activity: Activity, url: String, name: String, logo: String?) {
        channelRequest = channelSnapshot(url, name, logo)
        openSheet(activity)
    }

    private fun channelSnapshot(url: String, name: String, logo: String?) = FilmSnapshot(
        episodeId = null,
        title = name,
        episodeSubtitle = null,
        posterUrl = logo,
        url = url,
        type = FilmLinkType.M3U8,
        headers = LiveOnTv.headers,
        audioTracks = emptyList(),
        subtitles = emptyList(),
        selectedSubtitle = null,
        subtitleDelayMs = 0L,
        positionMs = 0L,
        durationMs = 0L,
        isLive = true,
        isDrm = false,
        isTorrent = false,
        localUri = null,
        sourceName = null,
        hasNextSource = false,
        hasNextEpisode = false,
    )

    private fun openSheet(activity: Activity) {
        activity.startActivity(Intent(activity, FilmDevicesActivity::class.java))
    }

    /** the sheet came up: what was open is made ready, so choosing a tv casts it */
    fun filmSheetOpened() {
        val h = handler ?: return
        val ctx = context ?: return
        channelRequest?.let { asked ->
            channelRequest = null
            // already on the tv: the sheet is only for its controls
            if (LiveOnTv.url.value == asked.url) return
            sentVideo = null
            sentFilm = null
            sentChannel = asked.url
            h.pendingExternal = FilmForCast(ctx, h, asked, channel = true)
            return
        }
        val request = videoRequest
        videoRequest = null
        val content: ExternalCast = request?.invoke()
            // a film already on the tv only gets its controls here, it isn't sent again
            ?: MoviesPlayback.takeUnless { it.isCasting }?.snapshot()?.let {
                sentFilm = it.title + "|" + it.episodeSubtitle + "|" + it.episodeId
                sentVideo = null
                FilmForCast(ctx, h, it)
            }
            ?: return
        h.pendingExternal = content
    }

    /** the sheet went away: if a tv is already connected the content goes now, else it waits a little for a connection that is starting */
    fun filmSheetClosed() {
        channelRequest = null
        val h = handler ?: return
        val waiting = h.pendingExternal ?: return
        if (h.isCasting.value && !h.isConnecting.value) {
            h.pendingExternal = null
            h.loadExternal(waiting)
            return
        }
        // a connection starts after the sheet closes; one that never starts must not leave the film waiting for some later tv
        main.postDelayed({
            if (h.pendingExternal === waiting && !h.isConnecting.value) h.pendingExternal = null
        }, PendingMs)
    }

    private const val PendingMs = 20_000L
}
