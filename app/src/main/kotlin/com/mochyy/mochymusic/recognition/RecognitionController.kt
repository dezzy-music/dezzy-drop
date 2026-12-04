// RecognitionController.kt

package com.mochyy.mochymusic.recognition

import android.content.Context
import com.music.shazamkit.models.RecognitionResult
import com.music.shazamkit.models.RecognitionStatus
import com.mochyy.mochymusic.db.MusicDatabase
import com.mochyy.mochymusic.db.entities.RecognitionHistory
import com.mochyy.mochymusic.utils.isInternetAvailable
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

// what every screen, the notification and the bubble show about a recognition
sealed interface RecognizeUi {
    data object Idle : RecognizeUi
    data class Listening(val secondsLeft: Int) : RecognizeUi
    data object Processing : RecognizeUi
    data class Found(val historyId: Long, val title: String, val artist: String, val coverUrl: String?) : RecognizeUi
    data object NotFound : RecognizeUi
    data object Offline : RecognizeUi
    data class Error(val message: String) : RecognizeUi
    data object NeedsPermission : RecognizeUi
}

// the one place a recognition is started, followed and cancelled, so the app, the quick settings button and the bubble never disagree
@Singleton
class RecognitionController @Inject constructor(
    @ApplicationContext private val context: Context,
    private val database: MusicDatabase,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val _state = MutableStateFlow<RecognizeUi>(RecognizeUi.Idle)
    val state: StateFlow<RecognizeUi> = _state.asStateFlow()

    private var job: Job? = null

    // the last match with its lyrics, kept only in memory: the history table has no lyrics column
    @Volatile
    var lastResult: RecognitionResult? = null
        private set

    @Volatile
    private var lastHistoryId: Long = -1L

    val isBusy: Boolean
        get() = state.value.let { it is RecognizeUi.Listening || it is RecognizeUi.Processing }

    fun lyricsFor(historyId: Long): List<String>? =
        if (historyId == lastHistoryId) lastResult?.lyrics?.takeIf { it.isNotEmpty() } else null

    // false when nothing started: already listening, or the state says why (no connection, no microphone permission); the state is set before this returns
    @Synchronized
    fun start(): Boolean {
        if (job?.isActive == true) return false
        if (!isInternetAvailable(context)) {
            _state.value = RecognizeUi.Offline
            return false
        }
        if (!MusicRecognitionService.hasRecordPermission(context)) {
            _state.value = RecognizeUi.NeedsPermission
            return false
        }
        MusicRecognitionService.reset()
        _state.value = RecognizeUi.Listening(RecordingSeconds)
        job = scope.launch { run() }
        return true
    }

    // stops for real: the recording loop ends and lets go of the microphone
    @Synchronized
    fun cancel() {
        job?.cancel()
        job = null
        _state.value = RecognizeUi.Idle
    }

    // a screen that has shown the outcome clears it, unless a new listen already started
    fun dismiss() {
        if (!isBusy) _state.value = RecognizeUi.Idle
    }

    private suspend fun run() = coroutineScope {
        // the engine records a fixed 10 seconds; this count is only for the ring
        val ticker = launch {
            for (left in RecordingSeconds downTo 1) {
                _state.update { if (it is RecognizeUi.Listening) RecognizeUi.Listening(left) else it }
                delay(1000)
            }
            _state.update { if (it is RecognizeUi.Listening) RecognizeUi.Processing else it }
        }
        val outcome: RecognizeUi = try {
            when (val status = MusicRecognitionService.recognize(context)) {
                is RecognitionStatus.Success -> save(status.result)
                is RecognitionStatus.NoMatch -> RecognizeUi.NotFound
                is RecognitionStatus.Error -> when {
                    !MusicRecognitionService.hasRecordPermission(context) -> RecognizeUi.NeedsPermission
                    !isInternetAvailable(context) -> RecognizeUi.Offline
                    else -> RecognizeUi.Error(status.message)
                }
                else -> RecognizeUi.Error("Unexpected state")
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            RecognizeUi.Error(e.message ?: "Recognition failed")
        }
        ensureActive()
        ticker.cancel()
        _state.value = outcome
    }

    private suspend fun save(result: RecognitionResult): RecognizeUi {
        val id = withContext(Dispatchers.IO) {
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
        lastResult = result
        lastHistoryId = id
        return RecognizeUi.Found(id, result.title, result.artist, result.coverArtHqUrl ?: result.coverArtUrl)
    }

    private companion object {
        const val RecordingSeconds = 10
    }
}
