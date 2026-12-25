package com.mochyy.mochymusic.cast

import com.mochyy.mochymusic.crossmix.TrackAnalysis
import kotlin.math.roundToInt

/**
 * Compact beat & energy map ("mapa de ritmo") served to Chromecast and Roku
 * for the RING (5) and PULSE (6) visualizers.
 *
 * JSON shape:
 *   {"bpm":120,"step":50,"b":[...beatsMs],"g":[...bass 0..255],"m":[...mid 0..255],"a":[...high 0..255]}
 */
object TvBeatMap {
    const val StepMs = 50
    private const val MaxSamples = 9_600 // ~8 minutes at 50 ms

    fun toJson(analysis: TrackAnalysis, durationMs: Long): ByteArray? {
        if (analysis.energy.isEmpty() && analysis.bass.isEmpty() && analysis.beatsMs.isEmpty()) return null
        val totalMs = if (durationMs > 0L) durationMs else analysis.analyzedMs
        if (totalMs <= 0L) return null

        val sampleCount = ((totalMs / StepMs).toInt() + 1).coerceIn(1, MaxSamples)
        val bpm = analysis.bpm?.roundToInt()?.coerceIn(40, 240) ?: 120

        val sb = StringBuilder(sampleCount * 10 + analysis.beatsMs.size * 6 + 64)
        sb.append("{\"bpm\":").append(bpm)
        sb.append(",\"step\":").append(StepMs)

        sb.append(",\"b\":[")
        analysis.beatsMs.take(2_000).forEachIndexed { idx, ms ->
            if (idx > 0) sb.append(',')
            sb.append(ms.coerceAtLeast(0L))
        }
        sb.append("]")

        sb.append(",\"g\":[")
        for (i in 0 until sampleCount) {
            if (i > 0) sb.append(',')
            val ms = i * StepMs.toLong()
            val wf = analysis.waveformAt(ms)
            val base = if (analysis.bass.isNotEmpty()) interpolate(analysis.bass, ms, 1f) else wf
            val v = if (analysis.waveform.isNotEmpty()) (base * 0.55f + wf * 0.45f) else base
            sb.append(toByte(v))
        }
        sb.append("]")

        sb.append(",\"m\":[")
        for (i in 0 until sampleCount) {
            if (i > 0) sb.append(',')
            val ms = i * StepMs.toLong()
            val wf = analysis.waveformAt(ms)
            val base = if (analysis.energy.isNotEmpty()) interpolate(analysis.energy, ms, 1f) else wf
            val v = if (analysis.waveform.isNotEmpty()) (base * 0.4f + wf * 0.6f) else base
            sb.append(toByte(v))
        }
        sb.append("]")

        sb.append(",\"a\":[")
        for (i in 0 until sampleCount) {
            if (i > 0) sb.append(',')
            val ms = i * StepMs.toLong()
            val wf = analysis.waveformAt(ms)
            val base = if (analysis.brightness.isNotEmpty()) interpolate(analysis.brightness, ms, 1f) else wf
            val v = if (analysis.waveform.isNotEmpty()) (base * 0.65f + wf * 0.35f) else base
            sb.append(toByte(v))
        }
        sb.append("]}")

        return sb.toString().toByteArray(Charsets.UTF_8)
    }

    private fun interpolate(arr: FloatArray, ms: Long, rateHz: Float): Float {
        val pos = ((ms / 1_000f) * rateHz).coerceIn(0f, arr.lastIndex.toFloat())
        val idx = pos.toInt()
        if (idx >= arr.lastIndex) return arr.last().coerceIn(0f, 1f)
        val frac = pos - idx
        return (arr[idx] + (arr[idx + 1] - arr[idx]) * frac).coerceIn(0f, 1f)
    }

    private fun toByte(value: Float): Int = (value.coerceIn(0f, 1f) * 255f).roundToInt()
}
