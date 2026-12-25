// TorchBeat.kt: flashes the phone's flashlight on the beat of what is playing. It listens to the bass of the player's audio
// (android.media.audiofx.Visualizer, needs the microphone permission Android asks for that) and never flashes more than
// 3 times per second. The torch is always switched off in stop(), and the screen calls stop() when it closes or the music pauses.

package com.mochyy.mochymusic.extras.linterna

import android.content.Context
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.audiofx.Visualizer
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import timber.log.Timber
import kotlin.math.hypot

object TorchBeat {
    /** Safety limit: at most this many flashes per second. */
    const val MAX_FLASHES_PER_SECOND = 3
    private const val MIN_GAP_MS = 1000L / MAX_FLASHES_PER_SECOND + 1
    private const val FLASH_MS = 110L
    private const val PREFS = "dezzy_linterna"

    private val main = Handler(Looper.getMainLooper())
    private var visualizer: Visualizer? = null
    private var manager: CameraManager? = null
    private var cameraId: String? = null
    private var lastFlash = 0L
    private var average = 0.0

    private val _running = MutableStateFlow(false)
    val running: StateFlow<Boolean> = _running.asStateFlow()

    private val _lit = MutableStateFlow(false)
    val lit: StateFlow<Boolean> = _lit.asStateFlow()

    fun hasFlash(context: Context): Boolean = findCamera(context) != null

    fun warned(context: Context): Boolean = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("warned", false)

    fun setWarned(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("warned", true).apply()
    }

    private fun findCamera(context: Context): String? {
        val cm = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager ?: return null
        return runCatching {
            cm.cameraIdList.firstOrNull { id ->
                val ch = cm.getCameraCharacteristics(id)
                ch.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true &&
                    ch.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK
            }
        }.getOrNull()
    }

    /** False when there is no flash, the audio cannot be listened to or the permission is missing. */
    @Synchronized
    fun start(context: Context, audioSessionId: Int): Boolean {
        stop()
        val id = findCamera(context) ?: return false
        if (audioSessionId <= 0) return false
        val cm = context.applicationContext.getSystemService(Context.CAMERA_SERVICE) as CameraManager
        val v = runCatching {
            Visualizer(audioSessionId).apply {
                captureSize = Visualizer.getCaptureSizeRange()[0]
                setDataCaptureListener(
                    object : Visualizer.OnDataCaptureListener {
                        override fun onWaveFormDataCapture(vis: Visualizer?, waveform: ByteArray?, rate: Int) = Unit
                        override fun onFftDataCapture(vis: Visualizer?, fft: ByteArray?, rate: Int) {
                            if (fft != null) onBass(bass(fft))
                        }
                    },
                    Visualizer.getMaxCaptureRate() / 2, false, true,
                )
                enabled = true
            }
        }.onFailure { Timber.tag("Linterna").w("Visualizer did not start: ${it.javaClass.simpleName}") }.getOrNull() ?: return false
        manager = cm
        cameraId = id
        visualizer = v
        average = 0.0
        lastFlash = 0L
        _running.value = true
        return true
    }

    /** Switches the torch off and lets go of everything. Safe to call any time, as often as wanted. */
    @Synchronized
    fun stop() {
        runCatching { visualizer?.enabled = false }
        runCatching { visualizer?.release() }
        visualizer = null
        main.removeCallbacksAndMessages(null)
        torch(false)
        manager = null
        cameraId = null
        _running.value = false
    }

    private fun bass(fft: ByteArray): Double {
        var sum = 0.0
        for (k in 1..4) {
            val i = 2 * k
            if (i + 1 < fft.size) sum += hypot(fft[i].toDouble(), fft[i + 1].toDouble())
        }
        return sum
    }

    private fun onBass(energy: Double) {
        average = if (average == 0.0) energy else average * 0.9 + energy * 0.1
        val now = SystemClock.elapsedRealtime()
        if (energy > 40.0 && energy > average * 1.45 && now - lastFlash >= MIN_GAP_MS) {
            lastFlash = now
            main.post { torch(true) }
            main.postDelayed({ torch(false) }, FLASH_MS)
        }
    }

    private fun torch(on: Boolean) {
        val id = cameraId
        val cm = manager
        if (id != null && cm != null) runCatching { cm.setTorchMode(id, on) }
        _lit.value = on && id != null
    }
}
