// Adapted from Flow by A-EDev (https://github.com/Flow-Tube/Flow), GPL-3.0
package com.mochyy.mochymusic.video.player.error

import com.mochyy.mochymusic.video.player.stream.StreamProcessor
import com.mochyy.mochymusic.video.player.stream.model.AudioStream
import com.mochyy.mochymusic.video.player.stream.model.MediaFormat

/**
 * The stream to retry after an audio decoder failure: another format of the track that failed,
 * the other codec first, so a broken AAC decoder moves to Opus and the reverse. Every dub shares
 * one itag and bitrate, so a pick across tracks lands on an arbitrary language; none is made.
 */
internal object AudioRecoveryPick {
    fun pick(
        streams: List<AudioStream>,
        failed: AudioStream,
        failedUrls: Set<String>,
    ): AudioStream? {
        val failedIsOpus = failed.isOpus()
        // With the failed stream in the pool, streamsOfTrack always finds its track and never falls back to another.
        return StreamProcessor
            .streamsOfTrack(streams + failed, failed)
            .filter { it.content != failed.content && it.content !in failedUrls }
            .sortedWith(compareBy<AudioStream> { it.isOpus() == failedIsOpus }.thenByDescending { it.averageBitrate })
            .firstOrNull()
    }

    private fun AudioStream.isOpus(): Boolean =
        when (format) {
            MediaFormat.WEBMA_OPUS, MediaFormat.WEBMA -> true
            else -> codec?.contains("opus", ignoreCase = true) == true
        }
}
