// VoiceRecorder.kt: records a voice note (AAC in .m4a, mono, 32 kbps, 2 minutes at most) and plays voice notes without touching the music queue.
// The player asks for short audio focus: the music service pauses by itself and starts again when the note ends.

package com.mochyy.mochymusic.social

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Build
import android.os.SystemClock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import timber.log.Timber
import java.io.File

/** A finished recording. */
class VoiceClip(val file: File, val seconds: Int)

internal class VoiceRecorder(private val context: Context) {
    private var recorder: MediaRecorder? = null
    private var file: File? = null
    private var startedAt = 0L

    private val _since = MutableStateFlow<Long?>(null)

    /** [SystemClock.elapsedRealtime] when the recording began, or null when nothing is being recorded. */
    val since: StateFlow<Long?> = _since.asStateFlow()

    /** False when the microphone is busy or cannot start. */
    fun start(): Boolean {
        if (recorder != null) return false
        val target = VoiceFiles.newRecording(context)
        @Suppress("DEPRECATION")
        val r = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) MediaRecorder(context) else MediaRecorder()
        return runCatching {
            r.setAudioSource(MediaRecorder.AudioSource.MIC)
            r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            r.setAudioChannels(1)
            r.setAudioSamplingRate(44_100)
            r.setAudioEncodingBitRate(32_000)
            // a few seconds more than the limit: the screen stops and sends at 2:00 first, this is only a safety net
            r.setMaxDuration((ChatCodec.VOICE_MAX_SECONDS + 5) * 1000)
            r.setOutputFile(target.absolutePath)
            r.prepare()
            r.start()
        }.onSuccess {
            recorder = r
            file = target
            startedAt = SystemClock.elapsedRealtime()
            _since.value = startedAt
        }.onFailure {
            Timber.tag("Social").w("Voice recording did not start: ${it.javaClass.simpleName}")
            runCatching { r.release() }
            target.delete()
        }.isSuccess
    }

    /** Stops and returns the clip; null when it is shorter than one second or the recorder failed. */
    fun stop(): VoiceClip? {
        val r = recorder ?: return null
        val target = file
        val seconds = ((SystemClock.elapsedRealtime() - startedAt) / 1000L).toInt().coerceAtMost(ChatCodec.VOICE_MAX_SECONDS)
        recorder = null
        file = null
        _since.value = null
        val ok = runCatching { r.stop() }.isSuccess
        runCatching { r.release() }
        if (!ok || target == null || seconds < 1) {
            target?.delete()
            return null
        }
        return VoiceClip(target, seconds)
    }

    /** Throws the recording away. */
    fun cancel() {
        stop()?.file?.delete()
    }
}

internal class VoicePlayer(private val context: Context) {
    private var player: MediaPlayer? = null
    private var focus: AudioFocusRequest? = null
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    private val _playing = MutableStateFlow<String?>(null)

    /** The id of the message that is playing, or null. */
    val playing: StateFlow<String?> = _playing.asStateFlow()

    private val _position = MutableStateFlow(0f)

    /** How far the playing note is, 0 to 1. */
    val position: StateFlow<Float> = _position.asStateFlow()

    /** Plays [file] as the note [id]; the same note again stops it. */
    fun toggle(id: String, file: File) {
        if (_playing.value == id) {
            stop()
            return
        }
        stop()
        val mp = MediaPlayer()
        val ok = runCatching {
            mp.setAudioAttributes(
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build(),
            )
            mp.setDataSource(file.absolutePath)
            mp.setOnCompletionListener { stop() }
            mp.setOnErrorListener { _, _, _ -> stop(); true }
            mp.prepare()
            requestFocus()
            mp.start()
        }.isSuccess
        if (!ok) {
            runCatching { mp.release() }
            abandonFocus()
            return
        }
        player = mp
        _position.value = 0f
        _playing.value = id
    }

    /** Called about every 100 ms by the screen while a note plays. */
    fun refresh() {
        val mp = player ?: return
        val total = runCatching { mp.duration }.getOrDefault(0)
        if (total > 0) _position.value = (runCatching { mp.currentPosition }.getOrDefault(0).toFloat() / total).coerceIn(0f, 1f)
    }

    fun stop() {
        player?.let { mp ->
            runCatching { mp.stop() }
            runCatching { mp.release() }
        }
        player = null
        _playing.value = null
        _position.value = 0f
        abandonFocus()
    }

    private val onFocusChange = AudioManager.OnAudioFocusChangeListener { change ->
        if (change == AudioManager.AUDIOFOCUS_LOSS || change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) stop()
    }

    private fun requestFocus() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                .setOnAudioFocusChangeListener(onFocusChange)
                .build()
            focus = request
            audioManager.requestAudioFocus(request)
        } else {
            @Suppress("DEPRECATION")
            audioManager.requestAudioFocus(onFocusChange, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
        }
    }

    private fun abandonFocus() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            focus?.let { audioManager.abandonAudioFocusRequest(it) }
            focus = null
        } else {
            @Suppress("DEPRECATION")
            audioManager.abandonAudioFocus(onFocusChange)
        }
    }
}
