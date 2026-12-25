// MonoMark.kt: turns a detailed picture into a good white-on-transparent mark (plain numbers, no Android in here)

package com.mochyy.mochymusic.utils

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * A simple logo is best as a flat white silhouette. A detailed drawing isn't: it turns into a white blob. For those the
 * light parts stay white and the dark ones go see-through, so the drawing can still be read in one colour.
 */
internal object MonoMark {

    private const val MinRange = 48
    private const val DetailStep = 36
    private const val DetailShare = 0.01f

    /**
     * The opacity of each pixel of [src] (not premultiplied argb) keeping its light and shade, or null when the art is
     * plain and [flat], its silhouette, says it all. [background] is the colour behind the art, null when it has none.
     */
    fun tonal(src: IntArray, flat: IntArray, w: Int, h: Int, background: Boolean): IntArray? {
        val value = readable(src, flat) ?: return null
        if (!isDetailed(value, flat, w, h)) return null
        val cover = if (background) withoutBackdrop(src, flat, w, h) else IntArray(src.size) { src[it] ushr 24 }

        val histogram = IntArray(256)
        var total = 0
        for (i in value.indices) if (cover[i] >= 128) {
            histogram[value[i]]++
            total++
        }
        if (total == 0) return null
        val low = percentile(histogram, total, 0.03f)
        val high = max(percentile(histogram, total, 0.97f), low + 64)
        val tone = FloatArray(value.size) { ((value[it] - low).toFloat() / (high - low)).coerceIn(0f, 1f) }

        // a dark drawing is lifted until its middle tones can be seen
        var sum = 0.0
        for (i in tone.indices) if (cover[i] >= 128) sum += tone[i]
        val mean = (sum / total).toFloat().coerceIn(0.02f, 0.98f)
        val lift = (ln(0.55f) / ln(mean)).coerceIn(0.45f, 1.3f)
        for (i in tone.indices) tone[i] = tone[i].pow(lift)

        // each part is compared with what is around it, so lines and features stand out
        val around = blurred(tone, cover, w, h, max(2, max(w, h) / 16))
        return IntArray(value.size) { i ->
            val t = (tone[i] + 0.6f * (tone[i] - around[i])).coerceIn(0f, 1f)
            val curved = t + 0.4f * (t * t * (3 - 2 * t) - t)
            (cover[i] * (0.10f + 0.90f * curved)).toInt().coerceIn(0, 255)
        }
    }

    /** Makes an opacity map smaller averaging every pixel that falls in each new one: no jagged edges, no lost lines. */
    fun shrink(src: IntArray, w: Int, h: Int, outW: Int, outH: Int): IntArray {
        val rows = FloatArray(outW * h)
        for (x in 0 until outW) {
            val from = x.toFloat() * w / outW
            val to = (x + 1f) * w / outW
            for (sx in floor(from).toInt() until min(w, ceil(to).toInt())) {
                val part = (min(to, sx + 1f) - max(from, sx.toFloat())) / (to - from)
                if (part > 0f) for (y in 0 until h) rows[y * outW + x] += src[y * w + sx] * part
            }
        }
        val out = FloatArray(outW * outH)
        for (y in 0 until outH) {
            val from = y.toFloat() * h / outH
            val to = (y + 1f) * h / outH
            for (sy in floor(from).toInt() until min(h, ceil(to).toInt())) {
                val part = (min(to, sy + 1f) - max(from, sy.toFloat())) / (to - from)
                if (part > 0f) for (x in 0 until outW) out[y * outW + x] += rows[sy * outW + x] * part
            }
        }
        return IntArray(out.size) { (out[it] + 0.5f).toInt().coerceIn(0, 255) }
    }

    /** Gives back the crispness a small size takes away. */
    fun sharpen(src: IntArray, w: Int, h: Int, amount: Float): IntArray = IntArray(src.size) { i ->
        val x = i % w
        val y = i / w
        val l = src[if (x > 0) i - 1 else i]
        val r = src[if (x < w - 1) i + 1 else i]
        val u = src[if (y > 0) i - w else i]
        val d = src[if (y < h - 1) i + w else i]
        // see-through stays see-through, so no halo grows around the art
        if (src[i] == 0) 0 else (src[i] + amount * (src[i] - (l + r + u + d) / 4f)).toInt().coerceIn(0, 255)
    }

    /** How light each pixel is, or its red, green or blue when only the hue tells the parts apart; null when all is one tone. */
    private fun readable(src: IntArray, flat: IntArray): IntArray? {
        val ways = listOf<(Int) -> Int>(
            { (299 * ((it ushr 16) and 0xFF) + 587 * ((it ushr 8) and 0xFF) + 114 * (it and 0xFF)) / 1000 },
            { (it ushr 16) and 0xFF },
            { (it ushr 8) and 0xFF },
            { it and 0xFF },
        )
        for (way in ways) {
            val histogram = IntArray(256)
            var total = 0
            for (i in src.indices) if (flat[i] >= 230) {
                histogram[way(src[i])]++
                total++
            }
            if (total == 0) return null
            if (percentile(histogram, total, 0.97f) - percentile(histogram, total, 0.03f) >= MinRange) {
                return IntArray(src.size) { way(src[it]) }
            }
        }
        return null
    }

    /** Whether the inside has real edges; a soft gradient across a logo doesn't count. */
    private fun isDetailed(value: IntArray, flat: IntArray, w: Int, h: Int): Boolean {
        val step = max(2, max(w, h) / 128)
        var inside = 0
        var edges = 0
        for (y in 0 until h - step) {
            for (x in 0 until w - step) {
                val i = y * w + x
                val right = i + step
                val below = i + step * w
                if (flat[i] < 230 || flat[right] < 230 || flat[below] < 230) continue
                inside++
                if (max(abs(value[i] - value[right]), abs(value[i] - value[below])) > DetailStep) edges++
            }
        }
        return inside > 0 && edges.toFloat() / inside > DetailShare
    }

    /** Takes away only the backdrop that reaches the border: the same colour inside the drawing (eyes, teeth) stays. */
    private fun withoutBackdrop(src: IntArray, flat: IntArray, w: Int, h: Int): IntArray {
        val behind = BooleanArray(src.size)
        val queue = IntArray(src.size)
        var tail = 0
        fun visit(i: Int) {
            if (!behind[i] && (flat[i] < 96 || (src[i] ushr 24) < 24)) {
                behind[i] = true
                queue[tail++] = i
            }
        }
        for (x in 0 until w) {
            visit(x)
            visit((h - 1) * w + x)
        }
        for (y in 0 until h) {
            visit(y * w)
            visit(y * w + w - 1)
        }
        var head = 0
        while (head < tail) {
            val i = queue[head++]
            val x = i % w
            if (x > 0) visit(i - 1)
            if (x < w - 1) visit(i + 1)
            if (i >= w) visit(i - w)
            if (i < src.size - w) visit(i + w)
        }
        return IntArray(src.size) { if (behind[it]) min(flat[it], src[it] ushr 24) else src[it] ushr 24 }
    }

    private fun percentile(histogram: IntArray, total: Int, share: Float): Int {
        val target = total * share
        var seen = 0
        for (v in histogram.indices) {
            seen += histogram[v]
            if (seen > target) return v
        }
        return 255
    }

    /** The average of [tone] around each pixel, counting only where the art is. */
    private fun blurred(tone: FloatArray, cover: IntArray, w: Int, h: Int, radius: Int): FloatArray {
        val weight = FloatArray(tone.size) { cover[it] / 255f }
        val sum = box(FloatArray(tone.size) { tone[it] * weight[it] }, w, h, radius)
        val amount = box(weight, w, h, radius)
        return FloatArray(tone.size) { if (amount[it] > 0.01f) sum[it] / amount[it] else tone[it] }
    }

    private fun box(src: FloatArray, w: Int, h: Int, radius: Int): FloatArray {
        val size = 2 * radius + 1f
        val rows = FloatArray(src.size)
        for (y in 0 until h) {
            var sum = 0f
            for (x in 0..min(radius, w - 1)) sum += src[y * w + x]
            for (x in 0 until w) {
                rows[y * w + x] = sum / size
                if (x + radius + 1 < w) sum += src[y * w + x + radius + 1]
                if (x - radius >= 0) sum -= src[y * w + x - radius]
            }
        }
        val out = FloatArray(src.size)
        for (x in 0 until w) {
            var sum = 0f
            for (y in 0..min(radius, h - 1)) sum += rows[y * w + x]
            for (y in 0 until h) {
                out[y * w + x] = sum / size
                if (y + radius + 1 < h) sum += rows[(y + radius + 1) * w + x]
                if (y - radius >= 0) sum -= rows[(y - radius) * w + x]
            }
        }
        return out
    }
}
