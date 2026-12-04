// MusicRecognitionService.kt

package com.mochyy.mochymusic.recognition

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import androidx.core.content.ContextCompat
import com.music.shazamkit.Shazam
import com.music.shazamkit.models.RecognitionStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.nio.ByteOrder

object MusicRecognitionService {

    private const val RECORDING_SAMPLE_RATE = 44100
    private const val CHANNEL_CONFIG = AudioFormat.CHANNEL_IN_MONO
    private const val AUDIO_FORMAT = AudioFormat.ENCODING_PCM_16BIT

    private const val RECORDING_DURATION_MS = 10000L

    private val _recognitionStatus = MutableStateFlow<RecognitionStatus>(RecognitionStatus.Ready)
    val recognitionStatus: StateFlow<RecognitionStatus> = _recognitionStatus.asStateFlow()

    fun hasRecordPermission(context: Context): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
    }

    @SuppressLint("MissingPermission")
    suspend fun recognize(context: Context): RecognitionStatus = withContext(Dispatchers.IO) {
        if (!hasRecordPermission(context)) {
            return@withContext RecognitionStatus.Error("Microphone permission not granted")
        }

        _recognitionStatus.value = RecognitionStatus.Listening

        try {

            val audioData = recordAudio()

            _recognitionStatus.value = RecognitionStatus.Processing

            val decodedAudio = DecodedAudio(
                data = audioData,
                channelCount = 1,
                sampleRate = RECORDING_SAMPLE_RATE,
                pcmEncoding = AUDIO_FORMAT
            )

            _recognitionStatus.value = identify(decodedAudio)
            _recognitionStatus.value
        } catch (e: Exception) {
            _recognitionStatus.value = RecognitionStatus.Error(e.message ?: "Recognition failed")
            _recognitionStatus.value
        }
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
            return RecognitionStatus.Error("Failed to resample audio: ${error.message}")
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
            return RecognitionStatus.Error("Failed to generate fingerprint: ${e.message}")
        }

        val sampleDurationMs = (resampledAudio.data.size / 2) * 1000L / VibraSignature.REQUIRED_SAMPLE_RATE

        return Shazam.recognize(signature, sampleDurationMs).fold(
            onSuccess = { RecognitionStatus.Success(it) },
            onFailure = { error ->
                val message = error.message ?: "Unknown error"
                if (message.contains("No match", ignoreCase = true)) {
                    RecognitionStatus.NoMatch("No matches found. Try again with clearer audio.")
                } else {
                    RecognitionStatus.Error(message)
                }
            }
        )
    }

    @SuppressLint("MissingPermission")
    private suspend fun recordAudio(): ByteArray = withContext(Dispatchers.IO) {
        val bufferSize = AudioRecord.getMinBufferSize(
            RECORDING_SAMPLE_RATE,
            CHANNEL_CONFIG,
            AUDIO_FORMAT
        )

        val audioRecord = AudioRecord(
            MediaRecorder.AudioSource.MIC,
            RECORDING_SAMPLE_RATE,
            CHANNEL_CONFIG,
            AUDIO_FORMAT,
            bufferSize
        )

        val outputStream = ByteArrayOutputStream()
        val buffer = ByteArray(bufferSize)
        val startTime = System.currentTimeMillis()

        try {
            if (audioRecord.state != AudioRecord.STATE_INITIALIZED) {
                error("Microphone is unavailable")
            }
            audioRecord.startRecording()

            while (System.currentTimeMillis() - startTime < RECORDING_DURATION_MS && isActive) {
                val bytesRead = audioRecord.read(buffer, 0, bufferSize)
                if (bytesRead < 0) break
                if (bytesRead > 0) {
                    outputStream.write(buffer, 0, bytesRead)
                }
            }
        } finally {
            runCatching { audioRecord.stop() }
            audioRecord.release()
        }

        outputStream.toByteArray()
    }

    fun reset() {
        _recognitionStatus.value = RecognitionStatus.Ready
    }
}
