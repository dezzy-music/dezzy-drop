package com.mochyy.mochymusic.crossmix

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * A ball falling and bouncing inside turning rings, each with an opening.
 *
 * The moments the rings break are settled first, on the song's beats when they are known, and the ball's way is worked
 * out afterwards so that it reaches each opening at that very moment. So nothing is chased: the picture and the sound
 * read the same list, and where everything is depends only on the place of the song ([seek]). One ring at a time, each
 * after its own chance wait of [MIN_GAP_MS] to [MAX_GAP_MS].
 * Measures are dp from the centre and ms of the song.
 */
internal class ReboundGame(half: Double, private val seed: Long, durationMs: Long = 0L, beatsMs: LongArray = LongArray(0)) {
    private val outer = half - 10
    private val inner = outer * 0.46
    private val spacing = (outer - inner) / (WINDOW - 1)
    // a bigger screen is the same game seen larger
    private val size = outer / 170
    private val gravity = GRAVITY * size
    private val breaks = plan(if (durationMs > 0) durationMs.toDouble() else DEFAULT_MS, beatsMs)
    private val parts = HashMap<Int, Part>()
    private var place = 0.0

    /** every ring of the song */
    val total: Int get() = breaks.size
    var broken = 0
        private set
    val free: Boolean get() = broken >= total
    var x = 0.0
        private set
    var y = 0.0
        private set

    /** 0 to 1: how strongly the ball just touched a ring */
    var hit = 0.0
        private set

    /** 1 while the ball is shut in, 0 for [EFFECT_MS] after it breaks a ring and once it is out */
    var water = 1.0
        private set
    private var shift = 0.0

    init {
        seek(0.0)
    }

    /** when the ring [i] breaks */
    fun breakAt(i: Int): Double = breaks[i]

    private fun startOf(i: Int) = if (i == 0) 0.0 else breaks[i - 1]

    private fun plan(length: Double, beats: LongArray): DoubleArray {
        val end = length * RELEASE
        val out = ArrayList<Double>()
        var last = 0.0
        var before = 0.0
        while (end - last > MAX_GAP_MS) {
            // what is left always has room for one more whole wait
            val left = end - last
            val most = min(MAX_GAP_MS, left - MIN_GAP_MS)
            var wait = MIN_GAP_MS
            for (draw in 0 until DRAWS) {
                wait = onBeat(last, MIN_GAP_MS + (most - MIN_GAP_MS) * unit(out.size, draw), most, beats)
                val rest = left - wait
                // no two waits in a row feel the same, and the last ones aren't squeezed into being equal
                val next = if (rest <= MAX_GAP_MS) abs(rest - wait) >= UNLIKE_MS else rest > MAX_GAP_MS + 2 * UNLIKE_MS
                if (next && abs(wait - before) >= UNLIKE_MS) break
            }
            last += wait
            before = wait
            out += last
        }
        out += end
        return out.toDoubleArray()
    }

    /** [wait] moved to the song's nearest beat, when there is one close by */
    private fun onBeat(last: Double, wait: Double, most: Double, beats: LongArray): Double {
        if (beats.isEmpty()) return wait
        val at = beats.binarySearch((last + wait).toLong()).let { if (it >= 0) it else -it - 1 }
        val near = listOf(at - 1, at).filter { it in beats.indices }.map { beats[it] - last }
            .filter { it in MIN_GAP_MS..most }.minByOrNull { abs(it - wait) }
        return if (near != null && abs(near - wait) < 450) near else wait
    }

    /** puts everything where it is at this place of the song */
    fun seek(songMs: Double) {
        place = songMs
        broken = breaks.binarySearch(songMs).let { if (it >= 0) it + 1 else -it - 1 }
        if (free) {
            val part = parts[total - 1] ?: Part(total - 1, null).also { parts[total - 1] = it }
            val s = (songMs - breaks.last()) / 1000
            x = part.x + part.vx * s
            y = part.y + part.vy * s
            hit = 0.0
            water = 0.0
            shift = 1.0
            return
        }
        // each part of the way starts where the one before ended; after a jump the ball is simply put down again
        if (parts[broken] == null) {
            val before = parts[broken - 1]
            if (before == null) parts.clear()
            parts[broken] = Part(broken, before)
        }
        // the next one is made ready in the middle of a part, not in the frame where a ring breaks
        val ready = broken + WINDOW + if (songMs - startOf(broken) > 500) 2 else 1
        for (i in broken + 1 until min(total, ready)) if (parts[i] == null) parts[i] = Part(i, parts[i - 1])
        if (parts.size > WINDOW + 6) parts.keys.retainAll { it >= broken - 1 }
        val part = parts.getValue(broken)
        val n = part.time(songMs)
        shift = part.shift(n)
        part.put(n)
        water = if (broken > 0 && songMs < startOf(broken) + EFFECT_MS) 0.0 else 1.0
    }

    /** the next places of the song where a ring breaks and the song is heard as it is: where each starts, and where it ends */
    fun openings(): Pair<DoubleArray, DoubleArray> {
        val first = max(0, broken - 1)
        val from = DoubleArray(total - 1 - first) { breaks[first + it] }
        return from to DoubleArray(from.size) { from[it] + EFFECT_MS }
    }

    /** from here on the ball is out */
    val freeAtMs: Double get() = breaks.last()

    /** the rings from the ball outwards: slot 0 is the one that holds it */
    val visible: Int get() = min(WINDOW + 1, total - broken)

    fun radius(slot: Int) = inner + spacing * (slot + shift)

    /** 0 to 1: a ring still coming in from outside is faint */
    fun fade(slot: Int): Double = (WINDOW - (slot + shift)).coerceIn(0.0, 1.0)

    fun gapCentre(slot: Int): Double {
        val part = parts.getValue(broken + slot)
        return (part.out + part.spin * (place - breaks[part.index]) / 1000) % TWO_PI
    }

    fun gapWidth(slot: Int): Double = parts.getValue(broken + slot).gap

    /** the ball's way from one break to the next. Its own clock runs a little faster or slower so that it arrives on time */
    private inner class Part(val index: Int, before: Part?) {
        private val from = startOf(index)
        private val length = (breaks[index] - from) / 1000
        private val sliding = if (index > 0) 1.0 else 0.0
        private var xs = FloatArray(0)
        private var ys = FloatArray(0)
        private var hits = DoubleArray(0)
        private var rate = 1.0

        // where and how the ball leaves
        var x = 0.0
        var y = 0.0
        var vx = 0.0
        var vy = 0.0

        /** where the opening is when the ball goes through it, how fast it turns and how wide it is */
        var out = 0.0
        var spin = 0.0
        var gap = GAP

        fun time(songMs: Double) = (songMs - from) / 1000 * rate

        fun shift(n: Double) = max(0.0, sliding - SHIFT_RATE * n)

        private fun wall(n: Double) = inner + spacing * shift(n)

        init {
            val random = Random(mix(seed + index * GOLD))
            val way = random.nextDouble() * TWO_PI
            val startX = before?.x ?: 0.0
            val startY = before?.y ?: 0.0
            val startVx = before?.vx ?: (cos(way) * speedAt(inner))
            val startVy = before?.vy ?: (sin(way) * speedAt(inner))
            val most = ((length * 1.1 + 1.5) / STEP).toInt()
            var tryX = FloatArray(most + 1)
            var tryY = FloatArray(most + 1)
            var bestX = FloatArray(most + 1)
            var bestY = FloatArray(most + 1)
            var best = Double.MAX_VALUE
            var bestN = 0
            var touches = DoubleArray(0)
            var angles = DoubleArray(0)
            var tries = 0
            while (tries < TRIES && best > GOOD) {
                val turn = 0.10 + 0.012 * tries++
                var px = startX
                var py = startY
                var ux = startVx
                var uy = startVy
                val at = ArrayList<Double>()
                val where = ArrayList<Double>()
                tryX[0] = px.toFloat()
                tryY[0] = py.toFloat()
                var improved = false
                for (i in 1..most) {
                    val n = i * STEP
                    // good already, and from here on it only gets later
                    if (best <= GOOD && n > length) break
                    uy += gravity * STEP
                    px += ux * STEP
                    py += uy * STEP
                    val r = wall(n)
                    val away = dist(px, py)
                    if (away + BALL >= r) {
                        val nx = px / away
                        val ny = py / away
                        val go = ux * nx + uy * ny
                        val angle = atan2(py, px)
                        px = nx * (r - BALL)
                        py = ny * (r - BALL)
                        // a good way out: at about the right moment, and straight enough to go through
                        if (go > 0.35 * dist(ux, uy)) {
                            val off = abs(ln(n / length))
                            if (off < best) {
                                best = off
                                bestN = i
                                improved = true
                                x = px; y = py; vx = ux; vy = uy
                                out = angle
                                touches = at.toDoubleArray()
                                angles = where.toDoubleArray()
                            }
                        }
                        at += n
                        where += angle
                        if (go > 0) {
                            ux -= 2 * go * nx
                            uy -= 2 * go * ny
                            // no wall is perfect: a slightly different way out each time
                            val a = random.nextDouble(-turn, turn)
                            val tx = ux * cos(a) - uy * sin(a)
                            uy = ux * sin(a) + uy * cos(a)
                            ux = tx
                            if (ux * nx + uy * ny > -12) {
                                ux -= 35 * nx
                                uy -= 35 * ny
                            }
                            // it never tires: the same push at the same height, whatever the ring
                            val base = speedAt(r).let { it * it }
                            val scale = sqrt(max(base + 2 * gravity * py, base * 0.12)) / dist(ux, uy)
                            ux *= scale
                            uy *= scale
                        }
                    }
                    tryX[i] = px.toFloat()
                    tryY[i] = py.toFloat()
                }
                if (improved) {
                    val sx = bestX; bestX = tryX; tryX = sx
                    val sy = bestY; bestY = tryY; tryY = sy
                }
            }
            if (bestN == 0) {
                // never seen, but the ball has to leave somewhere
                bestN = most
                bestX = tryX
                bestY = tryY
                x = bestX[most].toDouble()
                y = bestY[most].toDouble()
                out = atan2(y, x)
                vx = cos(out) * speedAt(inner)
                vy = sin(out) * speedAt(inner)
            }
            xs = bestX.copyOf(bestN + 1)
            ys = bestY.copyOf(bestN + 1)
            hits = touches
            rate = bestN * STEP / length
            // the opening turns so that it is never in front of the ball before its moment
            val margin = BALL / inner + 0.06
            var room = -1.0
            for (k in 0 until 40) {
                val s = random.nextDouble(0.35, 1.1) * if (random.nextBoolean()) 1 else -1
                var clear = PI
                for (j in touches.indices) {
                    val song = touches[j] / rate - length
                    clear = min(clear, abs(wrap(angles[j] - (out + s * song))))
                }
                if (clear > room) { room = clear; spin = s }
                if (room > GAP / 2 + margin) break
            }
            gap = (2 * (room - margin)).coerceIn(GAP_MIN, GAP)
        }

        fun put(n: Double) {
            val at = (n / STEP).coerceIn(0.0, (xs.size - 1).toDouble())
            val i = min(at.toInt(), xs.size - 2)
            val f = at - i
            this@ReboundGame.x = xs[i] + (xs[i + 1] - xs[i]) * f
            this@ReboundGame.y = ys[i] + (ys[i + 1] - ys[i]) * f
            var last = -1.0
            for (h in hits) if (h <= n) last = h else break
            hit = if (last < 0) 0.0 else max(0.0, 1 - (n - last) * 5)
        }
    }

    private fun speedAt(r: Double) = SPEED * size * sqrt(r / outer)

    private fun unit(i: Int, salt: Int): Double =
        (mix(seed + (i * 64L + salt) * GOLD) ushr 11).toDouble() / 9007199254740992.0

    companion object {
        /** rings that exist at once on screen */
        const val WINDOW = 9
        const val BALL = 9.0
        const val MIN_GAP_MS = 5_000.0
        const val MAX_GAP_MS = 10_000.0

        /** how long each broken ring is heard */
        const val EFFECT_MS = 1_500.0
        private const val UNLIKE_MS = 700.0
        private const val DRAWS = 48
        private const val DEFAULT_MS = 180_000.0
        private const val STEP = 1.0 / 240
        private const val RELEASE = 0.97
        private const val TRIES = 30

        /** 3 %: a difference in pace nobody can see */
        private const val GOOD = 0.03
        private const val SHIFT_RATE = 1.6
        private const val GRAVITY = 86.0
        private const val SPEED = 174.0
        private const val GAP = 46 * PI / 180
        private const val GAP_MIN = 18 * PI / 180
        private const val TWO_PI = 2 * PI
        private const val GOLD = -7046029254386353131L

        private fun dist(x: Double, y: Double) = sqrt(x * x + y * y)

        private fun mix(a: Long): Long {
            var z = a + GOLD
            z = (z xor (z ushr 30)) * -4658895280553007687L
            z = (z xor (z ushr 27)) * -7723592293110705685L
            return z xor (z ushr 31)
        }

        fun wrap(a: Double): Double {
            val b = (a + PI) % TWO_PI
            return (if (b < 0) b + TWO_PI else b) - PI
        }
    }
}
