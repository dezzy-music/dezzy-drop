// Adapted from Flow by A-EDev (https://github.com/Flow-Tube/Flow), GPL-3.0
package com.mochyy.mochymusic.video.data.video

import com.mochyy.mochymusic.video.data.model.Video
import com.mochyy.mochymusic.video.data.video.downloader.resolve.RecentExtractions
import com.mochyy.mochymusic.video.innertube.models.response.PlayerResponse
import com.mochyy.mochymusic.video.player.state.SubtitleOption
import com.mochyy.mochymusic.video.player.stream.CaptionTrackResolver
import com.mochyy.mochymusic.video.player.stream.InnerTubeVideoStreamExtractor
import com.mochyy.mochymusic.video.player.stream.StreamProcessor
import com.mochyy.mochymusic.video.player.stream.StreamSizeEstimator
import com.mochyy.mochymusic.video.player.stream.durationMs
import com.mochyy.mochymusic.video.player.stream.playableAudioFormats
import com.mochyy.mochymusic.video.player.stream.playableVideoFormats
import com.mochyy.mochymusic.video.utils.PerformanceDispatcher
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject

private const val EXTRACT_TIMEOUT_MS = 8_000L

/** Everything the download dialogs need to offer one video: its formats and each choice's size. */
data class VideoDownloadOptions(
    val video: Video,
    val videoFormats: List<PlayerResponse.StreamingData.Format>,
    val audioFormats: List<PlayerResponse.StreamingData.Format>,
    val streamSizes: Map<String, Long>,
    val subtitles: List<SubtitleOption> = emptyList(),
)

/**
 * Loads the formats for a video that is not playing, so a card can open the same download dialog
 * the player and Shorts open, with the same quality, codec and style settings applied.
 */
class VideoDownloadOptionsLoader
    @Inject
    constructor(
        private val recent: RecentExtractions,
    ) {
        suspend fun load(video: Video): VideoDownloadOptions? =
            withContext(PerformanceDispatcher.networkIO) {
                val result =
                    withTimeoutOrNull(EXTRACT_TIMEOUT_MS) {
                        runCatching { InnerTubeVideoStreamExtractor.extract(video.id, sabrPlayable = false) }.getOrNull()
                    } ?: return@withContext null
                recent.remember(video.id, result)
                val videoFormats = result.playableVideoFormats()
                if (videoFormats.isEmpty()) return@withContext null
                val audioFormats = result.playableAudioFormats()
                VideoDownloadOptions(
                    video = result.playerResponse.videoDetails?.let { details ->
                        video.copy(
                            title = details.title ?: video.title,
                            channelName = details.author ?: video.channelName,
                            channelId = details.channelId,
                            duration = details.lengthSeconds.toIntOrNull() ?: video.duration,
                        )
                    } ?: video,
                    videoFormats = videoFormats,
                    audioFormats = audioFormats,
                    streamSizes = StreamSizeEstimator.fromInnerTubeFormats(videoFormats, audioFormats, result.durationMs() ?: 0L),
                    subtitles =
                        StreamProcessor.toSubtitleOptions(
                            StreamProcessor.processCaptions(CaptionTrackResolver.resolve(result.playerResponse)),
                        ),
                )
            }
    }
