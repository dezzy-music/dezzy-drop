// Ported from OpenTune (Listen Together), reworked for the Rust listen-together server.
// Links the room to the player: the host relays what it does, a guest follows the room.

package com.mochyy.mochymusic.listentogether

import android.os.SystemClock
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.exoplayer.ExoPlayer
import com.mochyy.mochymusic.extensions.currentMetadata
import com.mochyy.mochymusic.extensions.metadata
import com.mochyy.mochymusic.extensions.toMediaItem
import com.mochyy.mochymusic.models.MediaMetadata
import com.mochyy.mochymusic.playback.queues.ListQueue
import com.mochyy.mochymusic.playback.queues.Queue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * Created by MusicService when it starts and released when it dies. While nobody is in a room
 * every callback returns on its first line and no job runs.
 *
 * Server rules this follows (listen-together src/spirc/room.rs):
 *  - every action is broadcast back to everybody, the sender included (so the host must ignore its
 *    own echoes);
 *  - a guest action is applied and broadcast only if the room allows it, else the server answers
 *    "permission_denied" (nothing reaches the host);
 *  - CHANGE_TRACK pauses the room and waits for BUFFER_READY from every client (1.8 s cap), then
 *    sends PLAY at position 0 with play_at (a server-clock instant);
 *  - repeat/shuffle sent with ANY action overwrite the room's, so only the host sends them.
 */
class ListenTogetherPlaybackBridge(
    private val client: ListenTogetherClient,
    private val playerFlow: StateFlow<ExoPlayer?>,
    private val queueTitle: String,
    /** Loads a queue into the player: (queue, playWhenReady). MusicService passes playQueue. */
    private val loadQueue: (Queue, Boolean) -> Unit,
) : Player.Listener {

    private enum class Mode { OFF, HOST, GUEST }

    /** Where the room says playback should be. [ts] is a local elapsedRealtime instant. */
    private data class Target(val track: TrackInfo, val playing: Boolean, val positionMs: Long, val ts: Long)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var player: ExoPlayer? = null
    private var started = false
    private var lastMode = Mode.OFF

    private var target: Target? = null
    private var lastSeq = 0L
    private var awaitingReadyFor: String? = null
    private var loadingTrackId: String? = null
    private var loadStartedAt = 0L

    /** Player changes made by us are not user actions: ignored until this elapsedRealtime. */
    private var suppressUntil = 0L

    // host side
    private val sentAt = HashMap<String, Long>()
    private var lastRelayedTrackId: String? = null
    private var gateTrackId: String? = null
    private var gateUntil = 0L
    private var hostReadyFor: String? = null
    private var expectTransitionTo: String? = null
    private var lastQueueSent: List<String>? = null

    private var startJob: Job? = null
    private var tickJob: Job? = null
    private var queueJob: Job? = null

    fun start() {
        if (started) return
        started = true
        scope.launch { playerFlow.collect { swapPlayer(it) } }
        scope.launch { client.events.collect { onEvent(it) } }
        scope.launch {
            combine(client.role, client.roomState.map { it != null }.distinctUntilChanged()) { r, inRoom -> r to inRoom }
                .distinctUntilChanged()
                .collect { onModeMaybeChanged() }
        }
    }

    fun release() {
        started = false
        scope.cancel()
        player?.removeListener(this)
        player = null
        target = null
    }

    // ---------------------------------------------------------------- mode

    private fun mode(): Mode {
        if (!client.isInRoom) return Mode.OFF
        return when (client.role.value) {
            RoomRole.HOST -> Mode.HOST
            RoomRole.GUEST -> Mode.GUEST
            RoomRole.NONE -> Mode.OFF
        }
    }

    private fun onModeMaybeChanged() {
        val m = mode()
        if (m == lastMode) return
        lastMode = m
        lastSeq = 0L // every room counts its messages from the start
        tickJob?.cancel(); tickJob = null
        startJob?.cancel(); queueJob?.cancel()
        target = null
        awaitingReadyFor = null
        gateTrackId = null
        lastQueueSent = null
        when (m) {
            Mode.OFF -> Unit
            Mode.GUEST -> {
                client.roomState.value?.let { applySnapshot(it.currentTrack, it.isPlaying, it.position, it.seqNbr, it.repeatMode, it.shuffleEnabled) }
                client.requestSync()
                // The only loop of this class: drift check (and listener report) every 5 s, guest in a room only.
                tickJob = scope.launch {
                    while (isActive) {
                        delay(TICK_MS)
                        tick()
                    }
                }
            }
            Mode.HOST -> publishAsHost()
        }
    }

    private fun swapPlayer(np: ExoPlayer?) {
        if (np === player) return
        player?.removeListener(this)
        player = np
        np?.addListener(this)
        if (np == null) return
        // A crossfade/crossmix hands the song over to another ExoPlayer that never fired a transition for us.
        when (mode()) {
            Mode.HOST -> if (np.currentMediaItem?.mediaId != lastRelayedTrackId) relayTrackChange()
            Mode.GUEST -> reconcile(READY_THRESHOLD_MS)
            Mode.OFF -> Unit
        }
    }

    // ---------------------------------------------------------------- events from the room

    private fun onEvent(e: ListenTogetherEvent) {
        val m = mode()
        if (m == Mode.OFF) return
        when (e) {
            is ListenTogetherEvent.PlaybackSync -> onPlaybackSync(e.action, m)
            is ListenTogetherEvent.JoinApproved -> if (m == Mode.GUEST) snapshotOf(e.state)
            is ListenTogetherEvent.Reconnected -> {
                if (m == Mode.GUEST) snapshotOf(e.state)
                else if (m == Mode.HOST) {
                    lastSeq = e.state.seqNbr
                    publishAsHost()
                }
            }
            is ListenTogetherEvent.SyncStateReceived -> if (m == Mode.GUEST) {
                val s = e.state
                applySnapshot(s.currentTrack, s.isPlaying, s.position, s.seqNbr, null, null)
            }
            is ListenTogetherEvent.ServerError -> if (m == Mode.GUEST && e.code == "permission_denied") {
                // The room does not let guests control playback: put the player back.
                reconcile(READY_THRESHOLD_MS)
            }
            else -> Unit
        }
    }

    private fun snapshotOf(s: RoomState) =
        applySnapshot(s.currentTrack, s.isPlaying, s.position, s.seqNbr, s.repeatMode, s.shuffleEnabled)

    /** Full room state (join, reconnect, request_sync). The position is already live on the server. */
    private fun applySnapshot(track: TrackInfo?, isPlaying: Boolean, position: Long, seq: Long, repeat: Int?, shuffle: Boolean?) {
        if (seq > 0L) lastSeq = seq
        applyModes(repeat, shuffle)
        track ?: return
        target = Target(track, isPlaying, position.coerceAtLeast(0L), SystemClock.elapsedRealtime())
        reconcile(READY_THRESHOLD_MS)
    }

    private fun onPlaybackSync(a: PlaybackActionPayload, m: Mode) {
        val seq = a.seqNbr ?: 0L
        if (seq in 1 until lastSeq) return // an older message that arrived late
        if (seq > 0L) lastSeq = seq
        if (m == Mode.HOST) {
            onHostRemote(a)
            return
        }
        applyModes(a.repeatMode, a.shuffleEnabled)
        val now = SystemClock.elapsedRealtime()
        val at = instantOf(a, now)
        val t = target
        when (a.action) {
            PlaybackActions.CHANGE_TRACK -> {
                val info = a.trackInfo ?: return
                target = Target(info, false, (a.position ?: 0L).coerceAtLeast(0L), now)
                awaitingReadyFor = info.id
                reconcile(READY_THRESHOLD_MS)
            }
            PlaybackActions.PLAY -> {
                if (t == null || (a.trackId != null && a.trackId != t.track.id)) {
                    client.requestSync() // we do not know that track yet
                    return
                }
                target = t.copy(playing = true, positionMs = a.position ?: livePosition(t, now), ts = at)
                reconcile(PLAY_THRESHOLD_MS)
            }
            PlaybackActions.PAUSE -> {
                t ?: return
                target = t.copy(playing = false, positionMs = a.position ?: livePosition(t, now), ts = now)
                reconcile(PLAY_THRESHOLD_MS)
            }
            PlaybackActions.SEEK -> {
                t ?: return
                target = t.copy(positionMs = (a.position ?: return).coerceAtLeast(0L), ts = at)
                reconcile(SEEK_THRESHOLD_MS)
            }
            else -> Unit // queue actions and repeat/shuffle: the room state keeps the queue, modes applied above
        }
    }

    /** Local instant (elapsedRealtime) at which the message's position is valid. */
    private fun instantOf(a: PlaybackActionPayload, now: Long): Long {
        val serverInstant = a.playAt ?: a.serverTime ?: return now
        val offset = client.serverClockOffsetMs ?: return now
        val serverNow = System.currentTimeMillis() + offset
        return (now + (serverInstant - serverNow)).coerceIn(now - MAX_AGE_MS, now + MAX_LEAD_MS)
    }

    private fun livePosition(t: Target, now: Long): Long =
        if (t.playing && now > t.ts) t.positionMs + (now - t.ts) else t.positionMs

    // ---------------------------------------------------------------- following the room (guest, or host obeying a permitted guest)

    private fun reconcile(threshold: Long) {
        val t = target ?: return
        val p = player ?: return
        if (mode() == Mode.OFF) return
        if (p.currentMediaItem?.mediaId != t.track.id) {
            ensureLoaded(t, p)
            return
        }
        if (p.playbackState == Player.STATE_IDLE) p.prepare()
        val now = SystemClock.elapsedRealtime()
        val wantsToPlay = t.playing && now >= t.ts
        var pos = if (wantsToPlay) livePosition(t, now) else t.positionMs
        if (p.duration > 0) pos = pos.coerceAtMost(p.duration)

        if (p.playbackState == Player.STATE_READY && awaitingReadyFor == t.track.id) {
            awaitingReadyFor = null
            client.sendBufferReady(t.track.id)
        }
        val canSeek = p.playbackState == Player.STATE_READY || p.playbackState == Player.STATE_ENDED
        if (canSeek && abs(p.currentPosition - pos) > threshold) {
            markOurs()
            p.seekTo(pos)
        }
        if (p.playWhenReady != wantsToPlay) {
            markOurs()
            p.playWhenReady = wantsToPlay
        }
        startJob?.cancel()
        if (t.playing && now < t.ts) {
            // The room says "start at ts": wait, then come back here.
            startJob = scope.launch {
                delay(t.ts - now)
                reconcile(PLAY_THRESHOLD_MS)
            }
        } else if (mode() == Mode.HOST && p.playbackState == Player.STATE_READY) {
            target = null // the host obeyed a guest once; from now on the host leads
        }
    }

    private fun ensureLoaded(t: Target, p: ExoPlayer) {
        val now = SystemClock.elapsedRealtime()
        if (loadingTrackId == t.track.id && now - loadStartedAt < LOAD_RETRY_MS) return
        loadingTrackId = t.track.id
        loadStartedAt = now
        markOurs(LOAD_SUPPRESS_MS)
        if (mode() == Mode.HOST) expectTransitionTo = t.track.id
        if (!t.playing && p.playWhenReady) p.playWhenReady = false
        val pos = if (t.playing && now >= t.ts) livePosition(t, now) else t.positionMs
        // playQueue keeps B's persistent queue and transitions; the room's song is a one-item queue.
        loadQueue(ListQueue(title = queueTitle, items = listOf(t.track.toMediaItem()), startIndex = 0, position = pos), false)
    }

    private fun applyModes(repeat: Int?, shuffle: Boolean?) {
        val p = player ?: return
        repeat?.let {
            val safe = if (it == Player.REPEAT_MODE_ONE || it == Player.REPEAT_MODE_ALL) it else Player.REPEAT_MODE_OFF
            if (p.repeatMode != safe) p.repeatMode = safe
        }
        shuffle?.let { if (p.shuffleModeEnabled != it) p.shuffleModeEnabled = it }
    }

    private fun markOurs(ms: Long = SUPPRESS_MS) {
        suppressUntil = maxOf(suppressUntil, SystemClock.elapsedRealtime() + ms)
    }

    private fun isOurs() = SystemClock.elapsedRealtime() < suppressUntil

    /** Every 5 s while a guest is in a room: drift correction and, if the server wants it, the report. */
    private fun tick() {
        if (mode() != Mode.GUEST) return
        reconcile(DRIFT_THRESHOLD_MS)
        if (!SEND_LISTENER_REPORT) return
        val p = player ?: return
        val item = p.currentMediaItem ?: return
        val buffering = p.playbackState == Player.STATE_BUFFERING
        client.sendListenerReport(item.mediaId, p.currentPosition, p.playWhenReady && !buffering, buffering, "")
    }

    // ---------------------------------------------------------------- host: what to do with an action that came back

    private fun onHostRemote(a: PlaybackActionPayload) {
        val p = player ?: return
        val now = SystemClock.elapsedRealtime()
        fun mine(action: String) = now - (sentAt[action] ?: Long.MIN_VALUE / 2) < ECHO_MS
        val cur = p.currentMetadata ?: return
        val at = instantOf(a, now)
        when (a.action) {
            PlaybackActions.PLAY -> {
                if (a.playAt != null && a.trackId != null && a.trackId == gateTrackId) {
                    resolveGate(p) // the gate for my own track change opened
                } else if (a.playAt != null && a.trackId == target?.track?.id) {
                    target = target?.copy(playing = true, positionMs = a.position ?: 0L, ts = at)
                    reconcile(PLAY_THRESHOLD_MS)
                } else if (!mine(PlaybackActions.PLAY)) {
                    target = Target(cur.toTrackInfo(), true, a.position ?: p.currentPosition, at)
                    reconcile(PLAY_THRESHOLD_MS)
                }
            }
            PlaybackActions.PAUSE -> if (!mine(PlaybackActions.PAUSE)) {
                target = Target(cur.toTrackInfo(), false, a.position ?: p.currentPosition, now)
                reconcile(PLAY_THRESHOLD_MS)
            }
            PlaybackActions.SEEK -> if (!mine(PlaybackActions.SEEK)) {
                target = Target(cur.toTrackInfo(), p.playWhenReady, a.position ?: return, now)
                reconcile(SEEK_THRESHOLD_MS)
            }
            PlaybackActions.CHANGE_TRACK -> {
                val info = a.trackInfo ?: return
                if (info.id == cur.id) return // my own change, or the same song
                target = Target(info, false, 0L, now)
                awaitingReadyFor = info.id
                reconcile(READY_THRESHOLD_MS)
            }
            PlaybackActions.QUEUE_ADD -> {
                val info = a.trackInfo ?: return // a guest's add or an approved suggestion
                val item = info.toMediaMetadata().toMediaItem()
                if (a.insertNext == true && p.mediaItemCount > 0) p.addMediaItem(p.currentMediaItemIndex + 1, item) else p.addMediaItem(item)
            }
            else -> Unit
        }
    }

    // ---------------------------------------------------------------- host: relaying the player

    private fun publishAsHost() {
        val p = player ?: return
        val cur = p.currentMetadata ?: return
        val room = client.roomState.value
        if (room?.currentTrack?.id == cur.id) {
            relayPlayState(p) // the room already has this song: only say where it is
        } else {
            relayTrackChange()
        }
        scheduleQueueSync()
    }

    private fun relayTrackChange() {
        val p = player ?: return
        if (mode() != Mode.HOST) return
        val md = p.currentMetadata ?: return
        lastRelayedTrackId = md.id
        if (md.localUri != null) return // a file on this phone cannot be played by the others
        gateTrackId = md.id
        gateUntil = SystemClock.elapsedRealtime() + GATE_MS
        send(PlaybackActions.CHANGE_TRACK, trackId = md.id, position = 0L, trackInfo = md.toTrackInfo())
        // The host is the room's source: tell the server our song is ready (now, or once it is).
        if (p.playbackState == Player.STATE_READY) client.sendBufferReady(md.id) else hostReadyFor = md.id
        scheduleQueueSync()
    }

    /** The room restarted the song at 0 for everyone; bring the room to where the host really is. */
    private fun resolveGate(p: ExoPlayer) {
        gateTrackId = null
        gateUntil = 0L
        relayPlayState(p, ifPlayingUse = PlaybackActions.SEEK)
    }

    private fun relayPlayState(p: Player, ifPlayingUse: String = PlaybackActions.PLAY) {
        if (p.playWhenReady) send(ifPlayingUse, position = p.currentPosition)
        else send(PlaybackActions.PAUSE, position = p.currentPosition)
    }

    private fun send(
        action: String,
        trackId: String? = null,
        position: Long? = null,
        trackInfo: TrackInfo? = null,
        queue: List<TrackInfo>? = null,
        repeatMode: Int? = null,
        shuffleEnabled: Boolean? = null,
    ) {
        sentAt[action] = SystemClock.elapsedRealtime()
        client.sendPlaybackAction(
            action = action,
            trackId = trackId,
            position = position,
            trackInfo = trackInfo,
            queue = queue,
            repeatMode = repeatMode,
            shuffleEnabled = shuffleEnabled,
        )
    }

    private fun scheduleQueueSync() {
        if (mode() != Mode.HOST) return
        queueJob?.cancel()
        queueJob = scope.launch {
            delay(QUEUE_DEBOUNCE_MS)
            val p = player ?: return@launch
            val ids = ArrayList<TrackInfo>()
            val tl = p.currentTimeline
            if (!tl.isEmpty && p.currentMediaItemIndex != C.INDEX_UNSET) {
                val w = Timeline.Window()
                var i = tl.getNextWindowIndex(p.currentMediaItemIndex, Player.REPEAT_MODE_OFF, p.shuffleModeEnabled)
                while (i != C.INDEX_UNSET && ids.size < MAX_QUEUE) {
                    tl.getWindow(i, w).mediaItem.metadata?.takeIf { it.localUri == null }?.let { ids += it.toTrackInfo() }
                    i = tl.getNextWindowIndex(i, Player.REPEAT_MODE_OFF, p.shuffleModeEnabled)
                }
            }
            val keys = ids.map { it.id }
            if (keys == lastQueueSent) return@launch
            lastQueueSent = keys
            send(PlaybackActions.SYNC_QUEUE, queue = ids)
        }
    }

    // ---------------------------------------------------------------- Player.Listener (only the current player)

    override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
        val m = mode()
        if (m == Mode.OFF || isOurs()) return
        val p = player ?: return
        when (m) {
            Mode.HOST -> {
                if (reason == Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM) return
                // Right after a track change the room's gate starts the song; the PLAY/PAUSE is sent when it opens.
                if (gateTrackId != null && SystemClock.elapsedRealtime() < gateUntil) return
                send(if (playWhenReady) PlaybackActions.PLAY else PlaybackActions.PAUSE, position = p.currentPosition)
            }
            Mode.GUEST -> {
                if (reason != Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST) return // a call or noisy audio: leave it
                val t = target ?: return
                val roomWants = t.playing && SystemClock.elapsedRealtime() >= t.ts
                if (playWhenReady == roomWants) return
                if (canControl()) {
                    send(if (playWhenReady) PlaybackActions.PLAY else PlaybackActions.PAUSE, position = p.currentPosition)
                } else {
                    reconcile(READY_THRESHOLD_MS) // not allowed: back to what the room does
                    client.requestSync()
                }
            }
            Mode.OFF -> Unit
        }
    }

    override fun onPositionDiscontinuity(
        oldPosition: Player.PositionInfo,
        newPosition: Player.PositionInfo,
        reason: Int,
    ) {
        if (reason != Player.DISCONTINUITY_REASON_SEEK) return
        val m = mode()
        if (m == Mode.OFF || isOurs()) return
        if (oldPosition.mediaItemIndex != newPosition.mediaItemIndex) return // a skip, handled as a track change
        when (m) {
            Mode.HOST -> send(PlaybackActions.SEEK, position = newPosition.positionMs)
            Mode.GUEST -> if (canControl()) {
                send(PlaybackActions.SEEK, position = newPosition.positionMs)
            } else {
                reconcile(SEEK_THRESHOLD_MS)
            }
            Mode.OFF -> Unit
        }
    }

    override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
        val m = mode()
        if (m == Mode.OFF || mediaItem == null) return
        when (m) {
            Mode.HOST -> {
                if (mediaItem.mediaId == expectTransitionTo) {
                    expectTransitionTo = null
                    lastRelayedTrackId = mediaItem.mediaId
                    return
                }
                if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT) {
                    send(PlaybackActions.SEEK, position = 0L)
                } else {
                    relayTrackChange()
                }
            }
            Mode.GUEST -> {
                // Either the room's song arrived, or the guest wandered off it: reconcile loads it again.
                if (target != null) reconcile(READY_THRESHOLD_MS)
            }
            Mode.OFF -> Unit
        }
    }

    override fun onPlaybackStateChanged(playbackState: Int) {
        val m = mode()
        if (m == Mode.OFF || playbackState != Player.STATE_READY) return
        when (m) {
            Mode.HOST -> {
                hostReadyFor?.let { id ->
                    if (player?.currentMediaItem?.mediaId == id) {
                        hostReadyFor = null
                        client.sendBufferReady(id)
                    }
                }
                if (target != null) reconcile(READY_THRESHOLD_MS)
            }
            Mode.GUEST -> reconcile(READY_THRESHOLD_MS)
            Mode.OFF -> Unit
        }
    }

    override fun onTimelineChanged(timeline: Timeline, reason: Int) {
        when (mode()) {
            Mode.HOST -> scheduleQueueSync()
            Mode.GUEST -> {
                // The room's song is the only item: B's queue top-up must not make the guest wander off.
                val p = player ?: return
                if (target != null && p.mediaItemCount > 1 && p.currentMediaItem?.mediaId == target?.track?.id) {
                    scope.launch { trimToCurrent() }
                }
            }
            Mode.OFF -> Unit
        }
    }

    private fun trimToCurrent() {
        val p = player ?: return
        if (mode() != Mode.GUEST || p.mediaItemCount <= 1) return
        val idx = p.currentMediaItemIndex
        markOurs()
        if (idx + 1 < p.mediaItemCount) p.removeMediaItems(idx + 1, p.mediaItemCount)
        if (idx > 0) p.removeMediaItems(0, idx)
    }

    override fun onRepeatModeChanged(repeatMode: Int) {
        if (mode() != Mode.HOST) return
        send(PlaybackActions.SET_REPEAT_MODE, repeatMode = repeatMode)
    }

    override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
        if (mode() != Mode.HOST) return
        send(PlaybackActions.SET_SHUFFLE, shuffleEnabled = shuffleModeEnabled)
        scheduleQueueSync()
    }

    private fun canControl(): Boolean =
        client.roomState.value?.settings?.allowGuestsToControlPlayback == true

    // ---------------------------------------------------------------- track <-> media

    private fun MediaMetadata.toTrackInfo() = TrackInfo(
        id = id,
        title = title,
        artist = artists.joinToString(", ") { it.name },
        album = album?.title,
        duration = duration * 1000L,
        thumbnail = thumbnailUrl,
    )

    private fun TrackInfo.toMediaMetadata() = MediaMetadata(
        id = id,
        title = title,
        artists = listOf(MediaMetadata.Artist(id = null, name = artist)),
        duration = (duration / 1000L).toInt(),
        thumbnailUrl = thumbnail,
    )

    private fun TrackInfo.toMediaItem(): MediaItem = toMediaMetadata().toMediaItem()

    companion object {
        private const val TICK_MS = 5_000L
        private const val PLAY_THRESHOLD_MS = 1_500L
        private const val SEEK_THRESHOLD_MS = 800L
        private const val DRIFT_THRESHOLD_MS = 2_000L
        private const val READY_THRESHOLD_MS = 800L
        private const val SUPPRESS_MS = 1_000L
        private const val LOAD_SUPPRESS_MS = 3_000L
        private const val LOAD_RETRY_MS = 6_000L
        private const val ECHO_MS = 2_000L
        private const val GATE_MS = 2_500L
        private const val QUEUE_DEBOUNCE_MS = 500L
        private const val MAX_QUEUE = 50
        private const val MAX_AGE_MS = 5_000L
        private const val MAX_LEAD_MS = 5_000L

        // The server in listen-together ignores LISTENER_REPORT (no handler in src/ws.rs); turn on if it learns it.
        private const val SEND_LISTENER_REPORT = false
    }
}
