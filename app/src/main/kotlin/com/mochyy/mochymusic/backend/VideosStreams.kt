// VideosStreams.kt

package com.mochyy.mochymusic.backend

import com.mochyy.mochymusic.module.catalog.BackendAudioStream
import com.mochyy.mochymusic.module.catalog.BackendVideoFormat
import com.mochyy.mochymusic.module.catalog.BackendVideoStreams
import com.mochyy.mochymusic.video.innertube.models.YouTubeClient
import com.mochyy.mochymusic.video.innertube.models.response.PlayerResponse
import com.mochyy.mochymusic.video.player.datasource.GoogleVideoRequestPolicy
import com.mochyy.mochymusic.video.player.error.StreamDenialClassifier
import com.mochyy.mochymusic.video.player.stream.ClientGateTracker
import com.mochyy.mochymusic.video.player.stream.InnerTubeVideoStreamExtractor
import com.mochyy.mochymusic.video.player.stream.PlaybackBlock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs

/** The files of a video as the Videos section reads them, in the catalog's own shape so the song player and the tv can use them too. */
internal object VideosStreams {
    private const val WaitMs = 20_000L
    private const val MediumBitrate = 128_000
    private const val MaxLinks = 64

    // the links given out as a song's sound, so a refused one can be blamed on the client that made it
    private val audioLinks = ConcurrentHashMap<String, String>()

    private suspend fun extract(videoId: String, audioOnly: Boolean) = try {
        withTimeoutOrNull(WaitMs) {
            InnerTubeVideoStreamExtractor.extract(videoId, audioOnly = audioOnly, sabrPlayable = false)
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        android.util.Log.w("VideosStreams", "Extraction failed: ${e.javaClass.simpleName}")
        null
    }

    /** Only the sound of a song, through the Videos section's BotGuard and its several clients: the way out when YouTube takes the pack for a bot. */
    suspend fun resolveAudio(videoId: String, quality: String, preferMp4: Boolean): BackendAudioStream? {
        val result = extract(videoId, audioOnly = true) ?: return null
        if (result.isLive) return null
        val playable = result.audioFormats.filter { !it.url.isNullOrBlank() && !it.mimeType.contains("ec-3") && !it.mimeType.contains("ac-3") }
        // the original language and not the version with its loudness flattened
        val original = playable.filter { it.isOriginal }.ifEmpty { playable }
        val natural = original.filterNot { it.isDynamicRangeCompressed }.ifEmpty { original }
        val sounds = if (preferMp4) natural.filter { it.mimeType.startsWith("audio/mp4") }.ifEmpty { natural } else natural
        val best = when (quality) {
            "LOW" -> sounds.minByOrNull { it.bitrate }
            "MEDIUM" -> sounds.minByOrNull { abs(it.bitrate - MediumBitrate) }
            else -> sounds.maxByOrNull { it.bitrate }
        } ?: return null
        val link = best.url ?: return null
        val client = StreamDenialClassifier.clientOf(link)
        val details = result.playerResponse.videoDetails
        val loudness = result.playerResponse.playerConfig?.audioConfig
        if (audioLinks.size > MaxLinks) audioLinks.clear()
        audioLinks[videoId] = link
        return BackendAudioStream(
            streamUrl = link,
            itag = best.itag,
            mimeType = best.mimeType,
            bitrate = best.bitrate,
            sampleRate = best.audioSampleRate,
            contentLength = best.contentLength,
            loudnessDb = loudness?.loudnessDb ?: best.loudnessDb,
            perceptualLoudnessDb = loudness?.perceptualLoudnessDb,
            durationSec = details?.lengthSeconds?.toIntOrNull()?.takeIf { it > 0 },
            expiresInSeconds = result.playerResponse.streamingData?.expiresInSeconds?.takeIf { it > 0 } ?: 21600,
            clientName = client ?: result.usedClient.clientName,
            headers = GoogleVideoRequestPolicy.headers(client) +
                ("User-Agent" to GoogleVideoRequestPolicy.userAgent(client, YouTubeClient.USER_AGENT_WEB)),
            title = details?.title,
            author = details?.author,
        )
    }

    /** YouTube refused [videoId]'s sound part way: the next try goes to another client. Does nothing for the pack's own links. */
    fun audioRefused(videoId: String) {
        audioLinks.remove(videoId)?.let { ClientGateTracker.reportDenied(it) }
    }

    /** Whether [videoId]'s last try here failed because of YouTube's bot check and not because of the song. [packWalled] settles it when this route never got an answer. */
    fun isWalled(videoId: String, packWalled: Boolean): Boolean = when (InnerTubeVideoStreamExtractor.blockOf(videoId)) {
        PlaybackBlock.BOT_WALL, PlaybackBlock.NETWORK_WALL, PlaybackBlock.RATE_LIMITED -> true
        null -> packWalled && !InnerTubeVideoStreamExtractor.isGone(videoId) && InnerTubeVideoStreamExtractor.refusalOf(videoId) == null
        else -> false
    }

    suspend fun resolve(videoId: String): BackendVideoStreams? {
        val result = extract(videoId, audioOnly = false) ?: return null
        if (result.isLive) return null
        val pictures = result.videoFormats.mapNotNull { it.toBackend(audioOnly = false) }
        if (pictures.isEmpty()) return null
        // the original language and not the version with its loudness flattened
        val sounds = result.audioFormats
            .sortedWith(compareBy({ !it.isOriginal }, { it.isDynamicRangeCompressed }))
            .mapNotNull { it.toBackend(audioOnly = true) }
            .distinctBy { it.itag }
        val client = StreamDenialClassifier.clientOf(pictures.first().url)
        return BackendVideoStreams(
            videoId = videoId,
            formats = pictures + sounds,
            audioFormat = null,
            headers = GoogleVideoRequestPolicy.headers(client) +
                ("User-Agent" to GoogleVideoRequestPolicy.userAgent(client, YouTubeClient.USER_AGENT_WEB)),
            clientName = client ?: result.usedClient.clientName,
            expiresInSeconds = result.playerResponse.streamingData?.expiresInSeconds?.takeIf { it > 0 } ?: 21600,
        )
    }

    private fun PlayerResponse.StreamingData.Format.toBackend(audioOnly: Boolean): BackendVideoFormat? {
        val link = url?.takeIf { it.isNotBlank() } ?: return null
        return BackendVideoFormat(
            url = link, itag = itag, mimeType = mimeType, width = width ?: 0, height = height ?: 0, fps = fps, bitrate = bitrate,
            contentLength = contentLength, initRangeStart = initRange?.start?.toLongOrNull(), initRangeEnd = initRange?.end?.toLongOrNull(),
            indexRangeStart = indexRange?.start?.toLongOrNull(), indexRangeEnd = indexRange?.end?.toLongOrNull(),
            durationMs = approxDurationMs?.toLongOrNull(), isAudioOnly = audioOnly,
        )
    }
}
