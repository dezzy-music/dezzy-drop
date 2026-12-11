package com.lagradost.cloudstream3.ui.player

import androidx.media3.common.Player
import java.lang.ref.WeakReference

/** Playback handoff for the host that embeds the CloudStream activity. Runs on the player looper. */
object CloudStreamPlayback {
    var onPlaybackStarted: (() -> Unit)? = null
    private var activePlayer: WeakReference<Player>? = null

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
}
