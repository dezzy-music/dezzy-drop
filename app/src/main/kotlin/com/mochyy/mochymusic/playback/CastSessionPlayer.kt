package com.mochyy.mochymusic.playback

import androidx.media3.common.C
import androidx.media3.common.FlagSet
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.source.SinglePeriodTimeline
import com.mochyy.mochymusic.cast.CastNow
import java.util.concurrent.CopyOnWriteArrayList

/** Gives the media session the receiver's position and sends its transport commands there. */
@UnstableApi
internal class CastSessionPlayer(
    player: Player,
    private val cast: () -> CastConnectionHandler?,
) : ForwardingPlayer(player) {
    private val remote get() = cast()?.takeIf { it.isCasting.value }
    private val listeners = CopyOnWriteArrayList<Player.Listener>()
    private var previous: Snapshot? = null
    private data class Snapshot(val state: Int, val ready: Boolean, val playing: Boolean, val shown: CastNow?)

    // a film or video on the tv (or nothing queued on the phone) is shown to the session as one item, so the notification and its
    // controls exist for it: Media3 shows none for an empty or idle player
    private val shown: CastNow?
        get() {
            val tv = remote ?: return null
            if (!tv.externalActive.value && super.getMediaItemCount() != 0) return null
            return tv.castNow.value
        }
    private var builtFor: Pair<CastNow, Long>? = null
    private var builtItem: MediaItem? = null
    private var builtTimeline: Timeline? = null

    private fun shownItem(now: CastNow): MediaItem {
        val duration = remote?.castDuration?.value ?: 0L
        val key = now to duration
        val cached = builtItem
        if (builtFor == key && cached != null) return cached
        val item = MediaItem.Builder()
            .setMediaId("cast:external")
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(now.title)
                    .setArtist(now.subtitle)
                    .setArtworkUri(now.artworkUrl?.let(android.net.Uri::parse))
                    .build(),
            )
            .build()
        builtFor = key
        builtItem = item
        builtTimeline = SinglePeriodTimeline(
            if (duration > 0L && !now.live) duration * 1000L else C.TIME_UNSET,
            !now.live, now.live, false, null, item,
        )
        return item
    }

    override fun getMediaItemCount(): Int = if (shown != null) 1 else super.getMediaItemCount()
    override fun getCurrentMediaItem(): MediaItem? = shown?.let(::shownItem) ?: super.getCurrentMediaItem()
    override fun getMediaItemAt(index: Int): MediaItem = shown?.let(::shownItem) ?: super.getMediaItemAt(index)
    override fun getCurrentMediaItemIndex(): Int = if (shown != null) 0 else super.getCurrentMediaItemIndex()
    // every index has to belong to the one-item timeline above: Media3 closes the app when one still points into the phone's queue
    override fun getCurrentPeriodIndex(): Int = if (shown != null) 0 else super.getCurrentPeriodIndex()
    override fun getNextMediaItemIndex(): Int = if (shown != null) C.INDEX_UNSET else super.getNextMediaItemIndex()
    override fun getPreviousMediaItemIndex(): Int = if (shown != null) C.INDEX_UNSET else super.getPreviousMediaItemIndex()
    override fun hasNextMediaItem(): Boolean = if (shown != null) false else super.hasNextMediaItem()
    override fun hasPreviousMediaItem(): Boolean = if (shown != null) false else super.hasPreviousMediaItem()
    override fun isCurrentMediaItemLive(): Boolean = shown?.live ?: super.isCurrentMediaItemLive()
    override fun isCurrentMediaItemDynamic(): Boolean = shown?.live ?: super.isCurrentMediaItemDynamic()
    override fun isCurrentMediaItemSeekable(): Boolean = shown?.let { !it.live } ?: super.isCurrentMediaItemSeekable()
    override fun isPlayingAd(): Boolean = if (shown != null) false else super.isPlayingAd()
    override fun getCurrentAdGroupIndex(): Int = if (shown != null) C.INDEX_UNSET else super.getCurrentAdGroupIndex()
    override fun getCurrentAdIndexInAdGroup(): Int = if (shown != null) C.INDEX_UNSET else super.getCurrentAdIndexInAdGroup()
    override fun getMediaMetadata(): MediaMetadata = shown?.let { shownItem(it).mediaMetadata } ?: super.getMediaMetadata()
    override fun getCurrentTimeline(): Timeline {
        val now = shown ?: return super.getCurrentTimeline()
        shownItem(now)
        return builtTimeline ?: super.getCurrentTimeline()
    }

    override fun getAvailableCommands(): Player.Commands {
        val base = super.getAvailableCommands()
        if (shown == null) return base
        return base.buildUpon()
            .addAll(
                Player.COMMAND_PLAY_PAUSE, Player.COMMAND_GET_CURRENT_MEDIA_ITEM, Player.COMMAND_GET_TIMELINE,
                Player.COMMAND_GET_METADATA, Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM, Player.COMMAND_SEEK_BACK,
                Player.COMMAND_SEEK_FORWARD, Player.COMMAND_SEEK_TO_NEXT, Player.COMMAND_SEEK_TO_PREVIOUS,
                Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM, Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM,
            )
            .build()
    }

    override fun isCommandAvailable(command: Int): Boolean = availableCommands.contains(command)

    override fun addListener(listener: Player.Listener) {
        if (listeners.addIfAbsent(listener)) super.addListener(listener)
    }

    override fun removeListener(listener: Player.Listener) {
        if (listeners.remove(listener)) super.removeListener(listener)
    }

    fun refresh() {
        val snapshot = Snapshot(playbackState, playWhenReady, isPlaying, shown)
        val old = previous
        previous = snapshot
        val flags = FlagSet.Builder()
        if (old?.state != snapshot.state) flags.add(Player.EVENT_PLAYBACK_STATE_CHANGED)
        if (old?.ready != snapshot.ready) flags.add(Player.EVENT_PLAY_WHEN_READY_CHANGED)
        if (old?.playing != snapshot.playing) flags.add(Player.EVENT_IS_PLAYING_CHANGED)
        val shownChanged = old?.shown != snapshot.shown
        val toggled = (old?.shown == null) != (snapshot.shown == null)
        if (shownChanged) {
            flags.add(Player.EVENT_TIMELINE_CHANGED)
            flags.add(Player.EVENT_MEDIA_METADATA_CHANGED)
            if (toggled) flags.add(Player.EVENT_MEDIA_ITEM_TRANSITION)
        }
        val events = Player.Events(flags.build())
        if (events.size() == 0) return
        listeners.forEach { listener ->
            if (shownChanged) {
                listener.onTimelineChanged(
                    currentTimeline,
                    if (toggled) Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED else Player.TIMELINE_CHANGE_REASON_SOURCE_UPDATE,
                )
                if (toggled) {
                    listener.onMediaItemTransition(currentMediaItem, Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED)
                }
                listener.onMediaMetadataChanged(mediaMetadata)
            }
            if (old?.state != snapshot.state) listener.onPlaybackStateChanged(snapshot.state)
            if (old?.ready != snapshot.ready) {
                listener.onPlayWhenReadyChanged(snapshot.ready, Player.PLAY_WHEN_READY_CHANGE_REASON_REMOTE)
            }
            if (old?.playing != snapshot.playing) listener.onIsPlayingChanged(snapshot.playing)
            listener.onEvents(this, events)
        }
    }

    override fun getPlaybackState(): Int = remote?.let {
        when {
            currentMediaItem == null -> Player.STATE_IDLE
            it.castIsBuffering.value -> Player.STATE_BUFFERING
            else -> Player.STATE_READY
        }
    } ?: super.getPlaybackState()

    override fun getPlayWhenReady(): Boolean = remote?.castIsPlaying?.value ?: super.getPlayWhenReady()
    override fun isPlaying(): Boolean = remote?.let { it.castIsPlaying.value && !it.castIsBuffering.value } ?: super.isPlaying()
    override fun getPlaybackSuppressionReason(): Int =
        if (remote != null) Player.PLAYBACK_SUPPRESSION_REASON_NONE else super.getPlaybackSuppressionReason()

    override fun getCurrentPosition(): Long = remote?.currentPositionNow() ?: super.getCurrentPosition()
    override fun getContentPosition(): Long = remote?.currentPositionNow() ?: super.getContentPosition()
    override fun getDuration(): Long =
        remote?.let { it.castDuration.value.takeIf { duration -> duration > 0 } ?: C.TIME_UNSET } ?: super.getDuration()
    override fun getContentDuration(): Long = if (remote == null) super.getContentDuration() else duration
    override fun getBufferedPosition(): Long = remote?.currentPositionNow() ?: super.getBufferedPosition()
    override fun getContentBufferedPosition(): Long = remote?.currentPositionNow() ?: super.getContentBufferedPosition()
    override fun getTotalBufferedDuration(): Long = if (remote == null) super.getTotalBufferedDuration() else 0L

    override fun play() { remote?.play() ?: super.play() }
    override fun pause() { remote?.pause() ?: super.pause() }
    override fun setPlayWhenReady(playWhenReady: Boolean) {
        if (remote == null) super.setPlayWhenReady(playWhenReady) else if (playWhenReady) play() else pause()
    }

    override fun seekTo(positionMs: Long) { remote?.seekTo(positionMs) ?: super.seekTo(positionMs) }
    override fun seekTo(mediaItemIndex: Int, positionMs: Long) {
        val tv = remote
        if (tv != null && mediaItemIndex == currentMediaItemIndex) {
            seekTo(positionMs)
        } else {
            if (tv != null && tv.newCastEngineEnabled) super.pause()
            super.seekTo(mediaItemIndex, positionMs)
        }
    }

    override fun seekToDefaultPosition() { if (remote != null) seekTo(0L) else super.seekToDefaultPosition() }
    override fun seekToDefaultPosition(mediaItemIndex: Int) {
        val tv = remote
        if (tv != null && mediaItemIndex == currentMediaItemIndex) {
            seekTo(0L)
        } else {
            if (tv != null && tv.newCastEngineEnabled) super.pause()
            super.seekToDefaultPosition(mediaItemIndex)
        }
    }

    override fun seekBack() {
        if (remote == null) super.seekBack() else seekTo((currentPosition - seekBackIncrement).coerceAtLeast(0L))
    }

    override fun seekForward() {
        if (remote == null) {
            super.seekForward()
        } else {
            val next = currentPosition + seekForwardIncrement
            seekTo(if (duration == C.TIME_UNSET) next else next.coerceAtMost(duration))
        }
    }

    override fun seekToNext() { remote?.skipToNext() ?: super.seekToNext() }
    override fun seekToNextMediaItem() { remote?.skipToNext() ?: super.seekToNextMediaItem() }
    override fun seekToPrevious() { remote?.skipToPrevious() ?: super.seekToPrevious() }
    override fun seekToPreviousMediaItem() { remote?.skipToPrevious() ?: super.seekToPreviousMediaItem() }
    override fun stop() { remote?.disconnect() ?: super.stop() }
}
