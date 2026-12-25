// RecognitionController.kt

package com.mochyy.mochymusic.recognition

import android.content.Context
import android.media.projection.MediaProjection
import com.music.shazamkit.models.RecognitionResult
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.i18n.appText

// what every screen, the notification and the bubble show about a recognition
sealed interface RecognizeUi {
    data object Idle : RecognizeUi

    /** [attempt] goes from 1 to [RecognitionController.Attempts]; [noisy] says the noise is being taken out; [phone] that it hears the other apps, not the microphone. */
    data class Listening(val attempt: Int = 1, val noisy: Boolean = false, val phone: Boolean = false) : RecognizeUi

    /** The recording ended and the last search is on its way. */
    data object Processing : RecognizeUi

    /** [seconds] is how long it took; [moment] where in the song it was heard, when that is known. */
    data class Found(
        val historyId: Long,
        val title: String,
        val artist: String,
        val coverUrl: String?,
        val seconds: Int = 0,
        val moment: SongMoment? = null,
    ) : RecognizeUi
    data object NotFound : RecognizeUi

    /** No internet and not among the saved songs: the sound was kept and will be searched by itself. */
    data object Offline : RecognizeUi

    /** The other app doesn't let its sound be heard. */
    data object Blocked : RecognizeUi
    data class Error(val message: String) : RecognizeUi
    data object NeedsPermission : RecognizeUi
}

// the one place a recognition is started, followed and cancelled, so the app, the quick settings button and the bubble never disagree
@Singleton
class RecognitionController @Inject internal constructor(
    @ApplicationContext private val context: Context,
    private val search: SongSearch,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val _state = MutableStateFlow<RecognizeUi>(RecognizeUi.Idle)
    val state: StateFlow<RecognizeUi> = _state.asStateFlow()

    private val _level = MutableStateFlow(0f)

    /** How loud what is being heard is, from 0 to 1, for the drawing. */
    val level: StateFlow<Float> = _level.asStateFlow()

    private var job: Job? = null

    // the last match with its lyrics, kept only in memory: the history table has no lyrics column
    @Volatile
    var lastResult: RecognitionResult? = null
        private set

    @Volatile
    private var lastFound: RecognizeUi.Found? = null

    // the last sound nobody knew, for "keep it waiting"
    @Volatile
    private var lastSound: ShortArray? = null

    val isBusy: Boolean
        get() = state.value.let { it is RecognizeUi.Listening || it is RecognizeUi.Processing }

    fun lyricsFor(historyId: Long): List<String>? =
        if (historyId == lastFound?.historyId) lastResult?.lyrics?.takeIf { it.isNotEmpty() } else null

    /** The recognition that led to a history entry, while the app remembers it: how long it took and where in the song it was. */
    fun foundFor(historyId: Long): RecognizeUi.Found? = lastFound?.takeIf { it.historyId == historyId }

    // false when nothing started: already listening, or the state says why (no microphone permission); the state is set before this returns
    @Synchronized
    fun start(projection: MediaProjection? = null): Boolean {
        if (job?.isActive == true) return false
        if (!MusicRecognitionService.hasRecordPermission(context)) {
            _state.value = RecognizeUi.NeedsPermission
            return false
        }
        MusicRecognitionService.reset()
        lastSound = null
        _level.value = 0f
        _state.value = RecognizeUi.Listening(phone = projection != null)
        job = scope.launch { run(projection) }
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

    /** Keeps the sound nobody knew, to ask again in a few hours. False when there is none. */
    suspend fun keepWaiting(): Boolean {
        val samples = lastSound ?: return false
        lastSound = null
        WaitingSounds.add(context, samples, later = true)
        return true
    }

    private suspend fun run(projection: MediaProjection?) {
        val outcome: RecognizeUi = try {
            attempts(projection)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!MusicRecognitionService.hasRecordPermission(context)) RecognizeUi.NeedsPermission
            else RecognizeUi.Error(e.message ?: appText(R.string.vid_recognition_error))
        }
        kotlinx.coroutines.currentCoroutineContext().ensureActive()
        _level.value = 0f
        _state.value = outcome
    }

    // listens without stopping while it searches: the first try goes out after three seconds and each one after it hears more, or hears it another way
    private suspend fun attempts(projection: MediaProjection?): RecognizeUi = coroutineScope {
        val tap = SoundTap()
        val listening = async { tap.listen(projection, Plan.last().atMs) { _level.value = it } }
        var refused = 0
        var noisy = false
        try {
            for ((index, step) in Plan.withIndex()) {
                while (tap.heardMs < step.atMs && listening.isActive) delay(80)
                // a microphone that failed says so here
                if (listening.isCompleted) listening.await()
                val sound = tap.take(LongestMs)
                if (index > 0 && !noisy) noisy = SoundCleaner.noise(sound.samples) > NoisyFrom
                val last = index == Plan.lastIndex
                _state.value = if (last) RecognizeUi.Processing else RecognizeUi.Listening(index + 1, noisy, projection != null)
                if (SoundCleaner.isSilent(sound.samples)) {
                    if (last && projection != null) return@coroutineScope RecognizeUi.Blocked
                    continue
                }
                val server = async { onServer(sound, step.treatments(noisy)) }
                val found = search.onPhone(sound)?.also { server.cancel() } ?: when (val answer = server.await()) {
                    is SearchAnswer.Found -> answer
                    SearchAnswer.NoMatch -> { refused++; null }
                    SearchAnswer.Unreachable -> null
                }
                if (found != null) return@coroutineScope found(found, tap.heardMs)
            }
        } finally {
            listening.cancel()
        }
        val heard = tap.take(LongestMs).samples
        if (SoundCleaner.isSilent(heard)) return@coroutineScope RecognizeUi.NotFound
        if (refused == 0) {
            // nobody could be asked even once: the sound waits for the internet to come back
            WaitingSounds.add(context, heard, later = false)
            return@coroutineScope RecognizeUi.Offline
        }
        lastSound = heard
        RecognizeUi.NotFound
    }

    private suspend fun onServer(sound: HeardSound, treatments: List<Treatment>): SearchAnswer {
        var answer: SearchAnswer = SearchAnswer.Unreachable
        for (treatment in treatments) {
            answer = search.onServer(sound, treatment)
            if (answer !is SearchAnswer.NoMatch) break
        }
        return answer
    }

    private suspend fun found(answer: SearchAnswer.Found, heardMs: Long): RecognizeUi {
        val result = answer.result
        val id = search.remember(result)
        lastResult = result
        return RecognizeUi.Found(
            historyId = id,
            title = result.title,
            artist = result.artist,
            coverUrl = result.coverArtHqUrl ?: result.coverArtUrl,
            seconds = (heardMs / 1000).toInt().coerceAtLeast(1),
            moment = answer.moment,
        ).also { lastFound = it }
    }

    private class Step(val atMs: Long, val treatments: (noisy: Boolean) -> List<Treatment>)

    companion object {
        const val Attempts = 5

        /** All it listens for when nothing matches, in seconds. */
        const val TotalSeconds = 20

        private const val LongestMs = 20_000L

        // music alone stays well under this, a busy street or a fan goes over
        private const val NoisyFrom = 0.36f

        private val Plan = listOf(
            Step(3_000) { listOf(Treatment(3_000)) },
            Step(6_000) { noisy -> listOf(Treatment(6_000, clean = noisy)) },
            Step(10_000) { noisy -> listOf(Treatment(10_000, clean = true)) + if (noisy) listOf(Treatment(10_000)) else emptyList() },
            // sped-up and slowed-down versions, brought back to their speed
            Step(15_000) { listOf(Treatment(9_000), Treatment(11_000, speed = 1.25)) },
            Step(TotalSeconds * 1000L) { listOf(Treatment(12_000, clean = true), Treatment(12_000, speed = 0.85), Treatment(12_000, speed = 1.15)) },
        )
    }
}
