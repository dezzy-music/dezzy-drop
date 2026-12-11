package com.mochyy.mochymusic.movies

import com.lagradost.cloudstream3.ui.player.CloudStreamPlayback
import com.mochyy.mochymusic.playback.MusicService

internal object MoviesPlayback {
    fun initialize() {
        CloudStreamPlayback.onPlaybackStarted = { MusicService.pauseFromVideo(includeBuffering = true) }
    }

    fun pause() = CloudStreamPlayback.pause()
}
