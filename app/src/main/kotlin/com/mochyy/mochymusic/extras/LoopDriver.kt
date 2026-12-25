package com.mochyy.mochymusic.extras

import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.SeekParameters
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlin.coroutines.coroutineContext

/**
 * Runs a [SegmentLooper] on the real player: watches the position every few milliseconds and makes the jumps.
 * It lives only as long as the coroutine that calls [run], so leaving the screen puts everything back as it was.
 * A jump is a seek with a dip of the volume of about a tenth of a second around it when [blend] is on, which hides
 * the click; the seek is exact. It is not a sample-perfect gapless loop: that is not something the player can do.
 * The volume is only touched during a dip, and put back right after it.
 * [forcePlay] false leaves a paused player paused; [allowed] turning false ends the run (casting started, a room opened...).
 */
class LoopDriver(
    private val player: ExoPlayer,
    private val looper: SegmentLooper,
    private val blend: () -> Boolean,
    private val onChange: () -> Unit,
    private val forcePlay: Boolean = true,
    private val allowed: () -> Boolean = { true },
) {
    suspend fun run() {
        val seekBefore = player.seekParameters
        var dippedFrom: Float? = null
        player.setSeekParameters(SeekParameters.EXACT)
        try {
            player.seekTo(looper.firstStartMs)
            if (forcePlay) player.play()
            onChange()
            while (coroutineContext.isActive) {
                delay(TickMs)
                if (!allowed()) return
                if (player.playbackState != Player.STATE_READY || !player.isPlaying) continue
                when (val move = looper.onPosition(player.currentPosition)) {
                    LoopMove.Stay -> Unit
                    LoopMove.Done -> {
                        onChange()
                        return
                    }
                    is LoopMove.Jump -> {
                        val dip = move.smooth && blend()
                        if (dip) {
                            val before = player.volume
                            dippedFrom = before
                            player.volume = before * 0.3f
                            player.seekTo(move.toMs)
                            onChange()
                            delay(45)
                            player.volume = before * 0.7f
                            delay(25)
                            player.volume = before
                            dippedFrom = null
                        } else {
                            player.seekTo(move.toMs)
                            onChange()
                            delay(30)
                        }
                    }
                }
            }
        } finally {
            dippedFrom?.let { player.volume = it }
            player.setSeekParameters(seekBefore)
        }
    }

    private companion object {
        const val TickMs = 12L
    }
}
