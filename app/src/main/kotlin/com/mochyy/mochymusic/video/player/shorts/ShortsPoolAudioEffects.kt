// Adapted from Flow by A-EDev (https://github.com/Flow-Tube/Flow), GPL-3.0
package com.mochyy.mochymusic.video.player.shorts

import android.content.Context
import android.media.audiofx.AudioEffect
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import dagger.hilt.android.EntryPointAccessors
import com.mochyy.mochymusic.video.player.audio.AudioEffectsEntryPoint
import com.mochyy.mochymusic.video.player.audio.AudioSessionAnnouncer

/**
 * Announces each pooled player's audio session to the system effects.
 */
@UnstableApi
internal class ShortsPoolAudioEffects(
    appContext: Context,
    size: Int,
) {
    private val effects = EntryPointAccessors.fromApplication(appContext, AudioEffectsEntryPoint::class.java)
    private val announcers = arrayOfNulls<AudioSessionAnnouncer>(size)

    fun announce(
        slot: Int,
        player: ExoPlayer,
    ) {
        announcers[slot] = AudioSessionAnnouncer(effects.audioSessionRegistry(), AudioEffect.CONTENT_TYPE_MOVIE).apply { attach(player) }
    }

    fun release() {
        announcers.forEach { it?.detach() }
        announcers.fill(null)
    }
}
