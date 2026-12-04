// ConnectRadarLayout.kt: where each device sits on the radar. Pure maths, no Compose state.

package com.mochyy.mochymusic.ui.screens.connect

import androidx.compose.ui.geometry.Rect
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** a device to place: its box (picture plus its name) in px */
internal class NodeSize(val id: String, val asleep: Boolean, val w: Float, val h: Float)

/** the same angle for the same device every time, so it does not jump around between searches */
internal fun stableAngle(id: String): Float = (((id.hashCode() % 360) + 360) % 360).toFloat()

private fun area(r: Rect): Float = if (r.width <= 0f || r.height <= 0f) 0f else r.width * r.height

private fun overlap(a: Rect, b: Rect): Float {
    val w = min(a.right, b.right) - max(a.left, b.left)
    val h = min(a.bottom, b.bottom) - max(a.top, b.top)
    return if (w <= 0f || h <= 0f) 0f else w * h
}

/**
 * Each device starts at its own angle and the one that is ready on an inner ring, the ones asleep near the edge.
 * If its box would hit the centre, a title, the screen edge or a device already placed, it turns a little
 * (and then tries other rings) until it fits. [unit] is the screen width, which the rings are fractions of.
 * Returns the box of each device, centred where it goes.
 */
internal fun placeNodes(
    nodes: List<NodeSize>,
    cx: Float,
    cy: Float,
    unit: Float,
    bounds: Rect,
    keepOut: List<Rect>,
    gap: Float,
): Map<String, Rect> {
    val taken = ArrayList(keepOut)
    val out = LinkedHashMap<String, Rect>()
    for (n in nodes.sortedWith(compareBy({ it.asleep }, { it.id }))) {
        val rings = if (n.asleep) floatArrayOf(0.62f, 0.7f, 0.54f, 0.46f) else floatArrayOf(0.36f, 0.44f, 0.3f, 0.52f, 0.6f)
        var best: Rect? = null
        var bestScore = Float.MAX_VALUE
        search@ for (ring in rings) {
            for (k in 0 until 40) {
                val turn = if (k % 2 == 0) k / 2 else -(k + 1) / 2
                val a = Math.toRadians((stableAngle(n.id) + turn * 9f).toDouble())
                val x = cx + ring * unit * sin(a).toFloat()
                val y = cy - ring * unit * cos(a).toFloat()
                val box = Rect(x - n.w / 2 - gap, y - n.h / 2 - gap, x + n.w / 2 + gap, y + n.h / 2 + gap)
                var score = area(box) - overlap(box, bounds)
                for (t in taken) score += overlap(box, t)
                if (score < bestScore) {
                    bestScore = score
                    best = box
                }
                if (score < 1f) break@search
            }
        }
        val box = best ?: continue
        taken += box
        out[n.id] = Rect(box.left + gap, box.top + gap, box.right - gap, box.bottom - gap)
    }
    return out
}
