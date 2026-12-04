// ClipsRecognizer.kt: "Completa". Finds the song in a clip with Dezzy's own music recognition, using the clip's
// sound (read from the video stream, first seconds only) instead of the microphone. Nothing is saved but the result.

package com.mochyy.mochymusic.clips

import android.content.Context
import android.media.AudioFormat
import androidx.annotation.OptIn
import androidx.core.net.toUri
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.okhttp.OkHttpDataSource
import com.mochyy.mochymusic.clips.loops.LoopsHttp
import com.mochyy.mochymusic.playback.audio.StreamPcmDecoder
import com.mochyy.mochymusic.recognition.DecodedAudio
import com.mochyy.mochymusic.recognition.MusicRecognitionService
import com.mochyy.mochymusic.utils.isInternetAvailable
import com.music.shazamkit.models.RecognitionStatus
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.inject.Inject
import javax.inject.Singleton

sealed interface ClipRecognition {
    data class Found(val song: ClipSong) : ClipRecognition
    data object NotFound : ClipRecognition
    data object Offline : ClipRecognition
    data object Failed : ClipRecognition
}

@Singleton
class ClipsRecognizer @Inject constructor(@ApplicationContext private val context: Context) {

    @OptIn(UnstableApi::class)
    suspend fun identify(videoUrl: String): ClipRecognition = withContext(Dispatchers.IO) {
        if (!isInternetAvailable(context)) return@withContext ClipRecognition.Offline
        try {
            val audio = readAudio(videoUrl) ?: return@withContext ClipRecognition.NotFound
            when (val status = MusicRecognitionService.identify(audio)) {
                is RecognitionStatus.Success -> {
                    val r = status.result
                    ClipRecognition.Found(ClipSong(r.title, r.artist, r.coverArtHqUrl ?: r.coverArtUrl, r.youtubeVideoId?.takeIf { it.isNotBlank() }))
                }
                is RecognitionStatus.NoMatch -> ClipRecognition.NotFound
                else -> ClipRecognition.Failed
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            ClipRecognition.Offline
        } catch (e: Exception) {
            Timber.tag("Clips").d("Clip recognition failed: ${e.javaClass.simpleName}")
            ClipRecognition.Failed
        }
    }

    /** the first seconds of the clip's sound as mono 16-bit PCM; null when the clip has no sound */
    @OptIn(UnstableApi::class)
    private suspend fun readAudio(videoUrl: String): DecodedAudio? {
        val out = java.io.ByteArrayOutputStream()
        var rate = 0
        var frames = 0L
        val factory = OkHttpDataSource.Factory(LoopsHttp.client)
        try {
            StreamPcmDecoder.decode(factory, videoUrl.toUri(), videoUrl, ListenSeconds * 1_000_000L) { pcm, channels, sampleRate, _ ->
                if (rate == 0) rate = sampleRate
                if (sampleRate != rate || channels <= 0) return@decode
                val count = pcm.remaining() / channels
                val bytes = ByteBuffer.allocate(count * 2).order(ByteOrder.LITTLE_ENDIAN)
                for (i in 0 until count) {
                    var sum = 0
                    for (c in 0 until channels) sum += pcm.get()
                    bytes.putShort((sum / channels).toShort())
                }
                out.write(bytes.array())
                frames += count
            }
        } catch (e: IllegalStateException) {
            // "no audio track in the stream"
            if (e.message?.contains("no audio") == true) return null
            throw e
        }
        // under three seconds of sound is not enough to match
        if (rate == 0 || frames < rate * 3L) return null
        return DecodedAudio(out.toByteArray(), 1, rate, AudioFormat.ENCODING_PCM_16BIT)
    }

    private companion object {
        const val ListenSeconds = 12L
    }
}
