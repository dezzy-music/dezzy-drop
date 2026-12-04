// Adapted from Flow by A-EDev (https://github.com/Flow-Tube/Flow), GPL-3.0
package com.mochyy.mochymusic.video.player.resolver

import androidx.media3.exoplayer.dash.manifest.DashManifest
import com.mochyy.mochymusic.video.player.quality.AdaptiveLadder
import com.mochyy.mochymusic.video.player.stream.model.ItagInfo
import com.mochyy.mochymusic.video.player.stream.model.Stream

object AdaptiveDashManifest {
    fun generate(videoStreams: List<Stream.VideoStream>, audioStreams: List<Stream.AudioStream>, durationMs: Long): String = ""
    fun build(rungs: List<AdaptiveLadder.Rung>, durationSeconds: Long): DashManifest? = null
}

object ManifestGenerator {
    fun generateDashManifest(videoStreams: List<Stream.VideoStream>, audioStreams: List<Stream.AudioStream>, durationMs: Long): String = ""
    fun generateProgressiveManifest(stream: Stream, itag: ItagInfo, durationSeconds: Long): String? = null
}
