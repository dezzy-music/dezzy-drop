// Adapted from Flow by A-EDev (https://github.com/Flow-Tube/Flow), GPL-3.0
package com.mochyy.mochymusic.video.player.sabr.integration

import java.util.concurrent.atomic.AtomicLong

class SabrDownloadEngine {
    val downloadedVideoBytes = AtomicLong(0L)
    val downloadedAudioBytes = AtomicLong(0L)

    fun cancel() = Unit

    suspend fun download(
        streamingUrl: String,
        videoId: String,
        audioItag: Int? = null,
        audioLmt: Long? = null,
        videoItag: Int? = null,
        videoLmt: Long? = null,
        audioXtags: String? = null,
        videoXtags: String? = null,
        audioTrackId: String? = null,
        poToken: String? = null,
        visitorId: String? = null,
        ustreamerConfig: String? = null,
        durationMs: Long? = null,
        videoOutputPath: String = "",
        audioOutputPath: String = "",
        audioOnly: Boolean = false,
        onProgress: ((Long, Long) -> Unit)? = null,
    ): Boolean = false
}
