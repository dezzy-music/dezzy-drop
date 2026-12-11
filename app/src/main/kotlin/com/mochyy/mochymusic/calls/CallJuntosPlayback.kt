// CallJuntosPlayback.kt: the player side of "Listen together in the call". The host sends where its music is, the guest's player follows.
// Everything here runs on the main thread. Nothing is logged.

package com.mochyy.mochymusic.calls

import android.os.SystemClock
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import com.mochyy.mochymusic.extensions.currentMetadata
import com.mochyy.mochymusic.link.LinkPlayer
import com.mochyy.mochymusic.playback.queues.ListQueue
import com.mochyy.mochymusic.playback.queues.YouTubeQueue
import com.mochyy.mochymusic.module.catalog.WatchEndpoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

internal class JuntosPlayback(
    private val scope: CoroutineScope,
    private val isHost: Boolean,
    private val sendState: (JuntosMessage.State) -> Unit,
    private val sendRequest: (String) -> Unit,
    /** The song and whether it plays, for the screens. */
    private val onTrack: (JuntosTrack?, Boolean) -> Unit,
    private val rttMs: () -> Double?,
) : Player.Listener {
    private var player: Player? = null
    private var seq = 0L
    private var tick: Job? = null

    // guest side
    private var target: JuntosMessage.State? = null
    private var receivedAt = 0L
    private var latencyMs = 0L
    private var loadingId: String? = null
    private var loadStartedAt = 0L
    private var suppressUntil = 0L
    private var savedItems: List<MediaItem> = emptyList()
    private var savedIndex = 0
    private var savedPosition = 0L

    /** Starts: lowers the volume, and the host begins to tell the guest where its music is. */
    fun begin() {
        val p = LinkPlayer.current()?.player ?: return
        player = p
        p.addListener(this)
        duckVolume()
        if (isHost) {
            // the call had paused the music: the host's song goes on for both
            if (p.currentMediaItem != null && !p.playWhenReady) p.play()
            sendNow()
            tick = scope.launch {
                while (isActive) {
                    delay(TICK_MS)
                    sendNow()
                }
            }
        }
    }

    /** Stops: the volume comes back. The guest gets its own queue back ([resume]: and plays it); the host keeps its music. */
    fun end(resume: Boolean, hostPause: Boolean) {
        tick?.cancel()
        tick = null
        val p = player
        player = null
        if (p == null) return
        p.removeListener(this)
        restoreVolume()
        if (isHost) {
            if (hostPause) p.pause()
            return
        }
        val c = LinkPlayer.current()
        when {
            savedItems.isNotEmpty() && c != null -> {
                val queue = ListQueue(items = savedItems, startIndex = savedIndex, position = savedPosition)
                if (resume) c.playQueue(queue) else c.service.playQueue(queue, playWhenReady = false)
            }
            else -> p.pause()
        }
        savedItems = emptyList()
        target = null
    }

    // Lowered with the service's temporary duck (the same one the DJ voice uses), never the user's saved volume,
    // so a killed app can never leave the music stuck low. The service fades on the main thread.
    private fun duckVolume() {
        val service = LinkPlayer.current()?.service ?: return
        android.os.Handler(android.os.Looper.getMainLooper()).post { service.setDjDucked(true) }
    }

    private fun restoreVolume() {
        val service = LinkPlayer.current()?.service ?: return
        android.os.Handler(android.os.Looper.getMainLooper()).post { service.setDjDucked(false) }
    }

    // ---------------------------------------------------------------- host

    private fun sendNow() {
        val p = player ?: return
        val md = p.currentMetadata ?: return
        if (md.localUri != null) return // a file on this phone cannot be played by the other one
        val playing = p.playWhenReady && p.playbackState != Player.STATE_ENDED
        val state = JuntosMessage.State(
            videoId = md.id,
            title = md.title,
            artist = md.artists.joinToString(", ") { it.name },
            cover = md.thumbnailUrl,
            playing = playing,
            positionMs = p.currentPosition.coerceAtLeast(0L),
            sentAt = System.currentTimeMillis(),
            seq = ++seq,
        )
        onTrack(JuntosTrack(state.videoId, state.title, state.artist, state.cover), playing)
        sendState(state)
    }

    /** A guest asked for play, pause or next. */
    fun applyRequest(action: String) {
        val p = player ?: return
        when (action) {
            "play" -> p.play()
            "pause" -> p.pause()
            "next" -> if (p.hasNextMediaItem()) p.seekToNextMediaItem()
        }
    }

    /** The mini card's buttons: the host does it, the guest only asks. */
    fun control(action: String) {
        if (isHost) applyRequest(action) else sendRequest(action)
    }

    // ---------------------------------------------------------------- guest

    /** The host's state arrived. */
    fun follow(state: JuntosMessage.State) {
        target = state
        receivedAt = SystemClock.elapsedRealtime()
        latencyMs = JuntosSync.latencyMs(System.currentTimeMillis(), state.sentAt, rttMs())
        onTrack(JuntosTrack(state.videoId, state.title, state.artist, state.cover), state.playing)
        reconcile()
    }

    private fun reconcile() {
        val t = target ?: return
        val c = LinkPlayer.current() ?: return
        val p = c.player
        if (p !== player) {
            // the song was handed to another player (crossfade): follow it
            player?.removeListener(this)
            player = p
            p.addListener(this)
        }
        val now = SystemClock.elapsedRealtime()
        val pos = JuntosSync.targetPosition(t, latencyMs + (now - receivedAt))
        if (p.currentMediaItem?.mediaId != t.videoId) {
            if (loadingId == t.videoId && now - loadStartedAt < LOAD_RETRY_MS) return
            if (savedItems.isEmpty() && p.mediaItemCount > 0) {
                // my own queue, to give back when this ends (the same idea as the music of a Clip)
                savedItems = (0 until p.mediaItemCount).map { p.getMediaItemAt(it) }
                savedIndex = p.currentMediaItemIndex.coerceAtLeast(0)
                savedPosition = p.currentPosition.coerceAtLeast(0L)
            }
            loadingId = t.videoId
            loadStartedAt = now
            suppress(LOAD_SUPPRESS_MS)
            c.playQueue(YouTubeQueue(WatchEndpoint(videoId = t.videoId)))
            return
        }
        if (p.playbackState == Player.STATE_READY && JuntosSync.needsSeek(p.currentPosition, pos)) {
            suppress(SUPPRESS_MS)
            p.seekTo(pos)
        }
        if (p.playWhenReady != t.playing) {
            suppress(SUPPRESS_MS)
            p.playWhenReady = t.playing
        }
    }

    private fun suppress(ms: Long) {
        suppressUntil = maxOf(suppressUntil, SystemClock.elapsedRealtime() + ms)
    }

    private fun ours() = SystemClock.elapsedRealtime() < suppressUntil

    // ---------------------------------------------------------------- the player's own changes

    override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
        if (isHost) {
            sendNow()
        } else if (!ours() && reason == Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST) {
            // a tap on the guest's own controls: it becomes a request, and the player goes back to what the host does
            sendRequest(if (playWhenReady) "play" else "pause")
            reconcile()
        }
    }

    override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
        if (isHost) sendNow() else if (!ours() && target != null) reconcile()
    }

    override fun onPositionDiscontinuity(oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int) {
        if (isHost && reason == Player.DISCONTINUITY_REASON_SEEK) sendNow()
    }

    override fun onPlaybackStateChanged(playbackState: Int) {
        if (playbackState != Player.STATE_READY) return
        if (isHost) sendNow() else reconcile()
    }

    private companion object {
        const val TICK_MS = 5_000L
        const val SUPPRESS_MS = 1_000L
        const val LOAD_SUPPRESS_MS = 3_000L
        const val LOAD_RETRY_MS = 6_000L
    }
}
