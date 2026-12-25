// MusicRecognitionService.kt

package com.mochyy.mochymusic.recognition

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import androidx.core.content.ContextCompat
import com.music.shazamkit.Shazam
import com.music.shazamkit.models.RecognitionStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.nio.ByteOrder
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.i18n.appText

object MusicRecognitionService {

    private val _recognitionStatus = MutableStateFlow<RecognitionStatus>(RecognitionStatus.Ready)
    val recognitionStatus: StateFlow<RecognitionStatus> = _recognitionStatus.asStateFlow()

    fun hasRecordPermission(context: Context): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
    }

    /**
     * Finds the song in audio that is already in memory (a clip's sound, not the microphone).
     * Mono 16-bit PCM at any sample rate. It does not touch [recognitionStatus].
     */
    suspend fun identify(decodedAudio: DecodedAudio): RecognitionStatus {
        val resampledAudio = AudioResampler.resample(
            decodedAudio,
            VibraSignature.REQUIRED_SAMPLE_RATE
        ).getOrElse { error ->
            return RecognitionStatus.Error(appText(R.string.txt_b_resample_failed, error.message))
        }

        require(
            resampledAudio.channelCount == 1 &&
            resampledAudio.sampleRate == VibraSignature.REQUIRED_SAMPLE_RATE &&
            resampledAudio.pcmEncoding == AudioFormat.ENCODING_PCM_16BIT &&
            ByteOrder.nativeOrder() == ByteOrder.LITTLE_ENDIAN &&
            resampledAudio.data.isNotEmpty() &&
            resampledAudio.data.size % 2 == 0
        ) { "Invalid audio format for fingerprint generation" }

        val signature = try {
            VibraSignature.fromI16(resampledAudio.data)
        } catch (e: Exception) {
            return RecognitionStatus.Error(appText(R.string.txt_b_fingerprint_failed, e.message))
        }

        val sampleDurationMs = (resampledAudio.data.size / 2) * 1000L / VibraSignature.REQUIRED_SAMPLE_RATE

        return Shazam.recognize(signature, sampleDurationMs).fold(
            onSuccess = { RecognitionStatus.Success(it) },
            onFailure = { error ->
                val message = error.message ?: appText(R.string.txt_b_unknown_error)
                if (message.contains("No match", ignoreCase = true)) {
                    RecognitionStatus.NoMatch(appText(R.string.txt_no_matches_found_try_again))
                } else {
                    RecognitionStatus.Error(message)
                }
            }
        )
    }

    fun reset() {
        _recognitionStatus.value = RecognitionStatus.Ready
    }
}
