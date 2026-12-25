// SongSearch.kt: takes a recording and says which song it is: first among the songs saved on this phone, then asking the server.
// Used by the recognizer, the party mode and the sounds that were waiting for internet.

package com.mochyy.mochymusic.recognition

import android.content.Context
import android.media.AudioFormat
import android.os.SystemClock
import com.mochyy.mochymusic.db.MusicDatabase
import com.mochyy.mochymusic.db.entities.RecognitionHistory
import com.mochyy.mochymusic.utils.OfflineMode
import com.mochyy.mochymusic.utils.isInternetAvailable
import com.music.shazamkit.models.RecognitionResult
import com.music.shazamkit.models.RecognitionStatus
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.inject.Inject
import javax.inject.Singleton

/** The moment of the song that was sounding: at [heardAt] ([SystemClock.elapsedRealtime]) it was at [startMs], moving [rate] times as fast as the original. */
data class SongMoment(val startMs: Long, val heardAt: Long, val rate: Double = 1.0) {
    /** Where the song outside goes right now. */
    fun nowMs(now: Long = SystemClock.elapsedRealtime()): Long = (startMs + (now - heardAt) * rate).toLong().coerceAtLeast(0)
}

/** One way of preparing a recording before asking: its last [lastMs], cleaned or not, brought back from [speed] times the normal speed. */
internal data class Treatment(val lastMs: Long, val clean: Boolean = false, val speed: Double = 1.0)

internal sealed interface SearchAnswer {
    class Found(val result: RecognitionResult, val moment: SongMoment?) : SearchAnswer
    data object NoMatch : SearchAnswer

    /** Nobody could be asked: no internet, or the server isn't answering. */
    data object Unreachable : SearchAnswer
}

@Singleton
internal class SongSearch @Inject constructor(
    @ApplicationContext private val context: Context,
    private val database: MusicDatabase,
) {
    fun online(): Boolean = !OfflineMode.isOn && isInternetAvailable(context)

    /** Among the songs saved on this phone. */
    suspend fun onPhone(sound: HeardSound): SearchAnswer.Found? = withContext(Dispatchers.Default) {
        val hit = SongPrints.find(context, sound.samples) ?: return@withContext null
        val song = withContext(Dispatchers.IO) { database.getSongsByIds(listOf(hit.songId)) }.firstOrNull() ?: return@withContext null
        SearchAnswer.Found(
            RecognitionResult(
                trackId = "$PhonePrefix${song.id}",
                title = song.song.title,
                artist = song.artists.joinToString { it.name },
                album = song.song.albumName,
                coverArtUrl = song.song.thumbnailUrl,
                coverArtHqUrl = null,
                genre = null,
                releaseDate = null,
                label = null,
                lyrics = null,
                shazamUrl = null,
                appleMusicUrl = null,
                spotifyUrl = null,
                isrc = null,
                youtubeVideoId = song.id,
            ),
            SongMoment(hit.startMs, sound.startedAt),
        )
    }

    /** Asks the server about [sound] prepared as [treatment] says. */
    suspend fun onServer(sound: HeardSound, treatment: Treatment): SearchAnswer = withContext(Dispatchers.Default) {
        if (!online()) return@withContext SearchAnswer.Unreachable
        val rate = SoundTap.SampleRate
        val skip = (sound.samples.size - (treatment.lastMs * rate / 1000).toInt()).coerceAtLeast(0)
        val part = sound.samples.copyOfRange(skip, sound.samples.size)
        val ready = SoundCleaner.speed(if (treatment.clean) SoundCleaner.clean(part, rate) else SoundCleaner.boost(part, rate), 1 / treatment.speed)
        val bytes = ByteBuffer.allocate(ready.size * 2).order(ByteOrder.LITTLE_ENDIAN).also { it.asShortBuffer().put(ready) }.array()
        val status = withTimeoutOrNull(ServerMs) {
            MusicRecognitionService.identify(DecodedAudio(bytes, 1, rate, AudioFormat.ENCODING_PCM_16BIT))
        }
        when (status) {
            is RecognitionStatus.Success -> SearchAnswer.Found(
                status.result,
                status.result.offsetSeconds?.let { SongMoment((it * 1000).toLong(), sound.startedAt + skip * 1000L / rate, treatment.speed) },
            )
            is RecognitionStatus.NoMatch -> SearchAnswer.NoMatch
            else -> SearchAnswer.Unreachable
        }
    }

    /** Writes a found song down in the history and gives its number there. */
    suspend fun remember(result: RecognitionResult): Long = withContext(Dispatchers.IO) {
        database.insert(
            RecognitionHistory(
                trackId = result.trackId,
                title = result.title,
                artist = result.artist,
                album = result.album,
                coverArtUrl = result.coverArtUrl,
                coverArtHqUrl = result.coverArtHqUrl,
                genre = result.genre,
                releaseDate = result.releaseDate,
                label = result.label,
                shazamUrl = result.shazamUrl,
                appleMusicUrl = result.appleMusicUrl,
                spotifyUrl = result.spotifyUrl,
                isrc = result.isrc,
                youtubeVideoId = result.youtubeVideoId,
            ),
        )
    }

    companion object {
        /** Marks a history entry found among the phone's own songs: what follows is the song's id. */
        const val PhonePrefix = "phone:"
        private const val ServerMs = 9_000L
    }
}
