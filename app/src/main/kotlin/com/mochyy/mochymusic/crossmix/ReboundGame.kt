package com.mochyy.mochymusic.crossmix

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * A ball falling and bouncing inside turning rings, each with an opening. The song decides how many rings there are.
 * Only the next [WINDOW] rings exist on screen; when one breaks the rest slide inwards and a new one comes in from
 * outside, so the cost per frame never grows. Ring turns come from a seed, not from a big list.
 *
 * Every ring goes because the ball found its opening; several can go in a row when their openings line up. Where the
 * song is decides the pace: the openings widen or narrow a little, so the ball is free near the end. The ball itself
 * never speeds up. Two games with the same seed that are given the same steps are the same game.
 * Measures are dp from the centre and seconds.
 */
internal class ReboundGame(half: Double, private val random: Random = Random.Default, durationMs: Long = 0L, positionMs: Long = 0L) {
    private val seed = random.nextLong()
    private val outer = half - 10
    private val inner = outer * 0.42
    private val spacing = (outer - inner) / (WINDOW - 1)

    /** every ring of the song */
    var total = 0
        private set
    private var durationMs = 0L
    private var releaseS = 0.0
    private var planBroken = 0
    private var planS = 0.0

    var x = 0.0
        private set
    var y = 0.0
        private set
    var broken = 0
        private set
    val free: Boolean get() = broken >= total

    /** 0 to 1: how strongly the ball just touched a ring */
    var hit = 0.0
        private set

    /** 1 while the ball is shut in, 0 while the song sounds as it is */
    var water = 1.0
        private set
    private var clear = 0.0
    private var stuck = 0.0
    private var clock = 0.0
    private var positionS = 0.0
    private var shift = 0.0
    private var factor = 1.0
    private var vx: Double
    private var vy: Double

    init {
        this.durationMs = durationMs
        positionS = max(0L, positionMs) / 1000.0
        plan()
        val way = random.nextDouble() * TWO_PI
        val v = speedAt(inner)
        vx = cos(way) * v
        vy = sin(way) * v
    }

    /** the song's real position, from the player; after a jump the rings left are the ones that fit in what is left of it */
    fun sync(positionMs: Long) {
        val next = max(0L, positionMs) / 1000.0
        val jumped = clock > 0 && abs(next - positionS) > JUMP_S
        positionS = next
        if (jumped) plan()
    }

    /** the length turned up after the game began with a guess */
    fun setDuration(durationMs: Long) {
        if (durationMs <= 0 || durationMs == this.durationMs) return
        this.durationMs = durationMs
        plan()
    }

    private fun plan() {
        if (total > 0 && free) return
        val d = if (durationMs > 0) durationMs / 1000.0 else DEFAULT_S
        releaseS = d * RELEASE
        planBroken = broken
        planS = positionS
        total = broken + max(MIN_RINGS, ((releaseS - positionS) * RINGS_PER_S).roundToInt())
    }

    /** the rings from the ball outwards: slot 0 is the one that holds it */
    val visible: Int get() = min(WINDOW + 1, total - broken)

    fun radius(slot: Int) = inner + spacing * (slot + shift)

    /** 0 to 1: a ring still coming in from outside is faint */
    fun fade(slot: Int): Double = (WINDOW - (slot + shift)).coerceIn(0.0, 1.0)

    fun gapCentre(slot: Int): Double {
        val i = broken + slot
        val spin = (0.5 + 0.5 * unit(i, 1)) * if (unit(i, 2) < 0.5) -1 else 1
        return (unit(i, 0) * TWO_PI + spin * clock) % TWO_PI
    }

    /**
     * the opening: wider when the song is ahead of the ball, narrower when behind, bigger when the ball has gone a while
     * without finding it. The last ring is shut until the song is about to end
     */
    fun gapWidth(slot: Int): Double = when {
        slot > 0 -> GAP
        positionS >= releaseS -> GAP_MAX
        total - broken == 1 -> 0.0
        // shut for the first moment: the sound of it was prepared before the game began
        else -> min(GAP_MAX, GAP * factor + ((stuck - 2.5) * 0.3).coerceIn(0.0, 1.5)) * ((clock - SHUT_S) / 0.4).coerceIn(0.0, 1.0)
    }

    private fun unit(i: Int, salt: Int): Double =
        (mix(seed + (i * 4L + salt) * GOLD) ushr 11).toDouble() / 9007199254740992.0

    private fun speedAt(r: Double) = SPEED * sqrt(r / outer)

    /** Moves the game on by [dt]; short steps, so the ball never jumps over a ring. */
    fun step(dt: Double) {
        var left = dt
        while (left > 0) {
            val s = minOf(left, STEP)
            left -= s
            tick(s)
        }
    }

    private fun tick(dt: Double) {
        clock += dt
        hit = max(0.0, hit - dt * 5)
        vy += GRAVITY * dt
        x += vx * dt
        y += vy * dt
        factor += ((1 + (expected() - broken) / 6).coerceIn(0.35, 4.0) - factor) * min(1.0, dt * 1.5)
        stuck += dt
        shift = max(0.0, shift - SHIFT_RATE * dt)
        clear = max(0.0, clear - dt)
        val before = broken
        touch()
        if (broken > before) {
            stuck = 0.0
            // each ring gives the song back for a moment, and another one going meanwhile starts that moment again
            clear = HOLD_S
        }
        water = if (free || clear > 0) max(0.0, water - dt / OPEN_S) else minOf(1.0, water + dt / DIVE_S)
    }

    /** the rings that should have gone by this point of the song */
    private fun expected(): Double =
        planBroken + (total - planBroken) * ((positionS - planS) / max(1.0, releaseS - planS)).coerceIn(0.0, 1.0)

    private fun touch() {
        while (!free) {
            val away = hypot(x, y)
            val r = radius(0)
            if (away + BALL < r) return
            val off = abs(wrap(atan2(y, x) - gapCentre(0)))
            if (off < gapWidth(0) / 2 - asin(BALL / r) * 0.6) {
                broken++
                shift = min(shift + 1, 2.0)
                continue
            }
            val nx = x / away
            val ny = y / away
            val out = vx * nx + vy * ny
            if (out > 0) {
                vx -= 2 * out * nx
                vy -= 2 * out * ny
                // no wall is perfect: a slightly different way out each time
                val a = random.nextDouble(-0.14, 0.14)
                val tx = vx * cos(a) - vy * sin(a)
                vy = vx * sin(a) + vy * cos(a)
                vx = tx
                if (vx * nx + vy * ny > -20) {
                    vx -= 60 * nx
                    vy -= 60 * ny
                }
                // it never tires: the same push at the same height, whatever the ring
                val base = speedAt(r).let { it * it }
                val scale = sqrt(max(base + 2 * GRAVITY * y, base * 0.12)) / hypot(vx, vy)
                vx *= scale
                vy *= scale
                hit = 1.0
            }
            x = nx * (r - BALL)
            y = ny * (r - BALL)
            return
        }
    }

    companion object {
        /** rings that exist at once, on screen and in the simulation */
        const val WINDOW = 16
        const val MIN_RINGS = 5
        const val DEFAULT_S = 180.0
        const val RINGS_PER_S = 0.8
        const val BALL = 8.0
        /** one step of the simulation */
        const val STEP = 1.0 / 240
        private const val RELEASE = 0.97
        private const val JUMP_S = 3.0
        private const val HOLD_S = 0.35
        private const val SHUT_S = 0.8
        private const val SHIFT_RATE = 3.0
        private const val GRAVITY = 240.0
        private const val SPEED = 290.0
        private const val GAP = 46 * PI / 180
        private const val GAP_MAX = 5.4
        private const val OPEN_S = 0.004
        private const val DIVE_S = 0.15
        private const val TWO_PI = 2 * PI
        private const val GOLD = -7046029254386353131L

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
