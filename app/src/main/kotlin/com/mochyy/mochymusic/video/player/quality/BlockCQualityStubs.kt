// Adapted from Flow by A-EDev (https://github.com/Flow-Tube/Flow), GPL-3.0
package com.mochyy.mochymusic.video.player.quality

import android.content.Context
import com.mochyy.mochymusic.video.innertube.models.response.PlayerResponse
import com.mochyy.mochymusic.video.player.stream.model.Stream

object AdaptiveLadder {
    data class Rung(val height: Int, val stream: Stream.VideoStream)
    fun pick(heights: List<Int>, target: Int): Int? = heights.firstOrNull()
    fun build(streams: List<Stream.VideoStream>): List<Rung> = emptyList()
    fun rungs(anchor: Stream.VideoStream, candidates: List<Stream.VideoStream>): List<Rung> = emptyList()
    fun forAuto(rungs: List<Rung>): Rung? = rungs.firstOrNull()
}

enum class FrameRateLimit(val maxFps: Int) {
    UNLIMITED(Int.MAX_VALUE), FPS_30(30), FPS_60(60);
    companion object {
        fun formats(list: List<PlayerResponse.StreamingData.Format>): List<PlayerResponse.StreamingData.Format> = list
    }
}

object VideoDecoderSupport {
    fun attach(context: Context) = Unit
    fun supportsAv1(): Boolean = false
    fun supportsVp9(): Boolean = true
    fun supportsHevc(): Boolean = true
    fun supportsHdr(): Boolean = false
    fun canDecode(codecs: String? = null, width: Int = 0, height: Int = 0, fps: Int = 0): Boolean = true
    fun forAuto(streams: List<Stream.VideoStream>): List<Stream.VideoStream> = streams
}
