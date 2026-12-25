package com.mochyy.mochymusic.ui.player.menu

import android.graphics.Paint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.crossmix.ReboundGame
import com.mochyy.mochymusic.eq.AtmosphereSettings
import com.mochyy.mochymusic.eq.ReboundTimeline
import com.mochyy.mochymusic.playback.PlayerConnection
import kotlinx.coroutines.isActive
import java.text.NumberFormat
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

/** A ball shut in by rings: the song sounds under water until it breaks one, and stays as it is once the ball is out. */
@Composable
internal fun ReboundDialog(connection: PlayerConnection, onClose: () -> Unit) {
    val player = connection.player
    val lab = connection.service.audioLab
    val density = LocalDensity.current.density
    var frame by remember { mutableLongStateOf(0L) }
    var remaining by remember { mutableIntStateOf(0) }
    var escapedShown by remember { mutableStateOf(false) }
    var half by remember { mutableDoubleStateOf(0.0) }
    var round by remember { mutableIntStateOf(0) }
    var songId by remember { mutableStateOf(player.currentMediaItem?.mediaId) }
    var length by remember { mutableLongStateOf(player.duration.coerceAtLeast(0L)) }
    // what the headphones add, set by ear: the picture waits for the sound
    var syncMs by com.mochyy.mochymusic.utils.rememberPreference(com.mochyy.mochymusic.constants.ReboundSyncKey, 0)
    val sim = remember(round, half, length) {
        if (half > 0.0) {
            ReboundSim(half, length, songId?.let(connection.service::reboundBeats) ?: LongArray(0), player.currentPosition, density)
        } else null
    }

    DisposableEffect(lab) { onDispose { lab.setReboundAtmosphere(null) } }
    LaunchedEffect(sim) {
        val active = sim ?: return@LaunchedEffect
        escapedShown = false
        var lastNanos = 0L
        var lastSent = 0L
        while (isActive) {
            withFrameNanos { nanos ->
                val dt = if (lastNanos == 0L) 0.0 else ((nanos - lastNanos) / 1e9).coerceAtLeast(0.0)
                lastNanos = nanos
                // a new song starts the game again
                val now = player.currentMediaItem?.mediaId
                if (now != songId) { songId = now; round++ }
                // the song's real place sets the pace, and the ball rests while the song is paused
                val at = player.currentPosition
                val speed = player.playbackParameters.speed.toDouble()
                // the length can turn up after the game began
                player.duration.coerceAtLeast(0L).let { if (it > 0L && abs(it - length) > 500L) length = it }
                active.look(at, speed, syncMs)
                if (active.update(dt, player.isPlaying)) frame = nanos
                val left = active.total - active.broken
                if (left != remaining) remaining = left
                val shown = active.escaped && active.escT > 0.45
                if (shown != escapedShown) escapedShown = shown

                if (active.escaped) {
                    lab.setReboundAtmosphere(null)
                } else if (nanos - lastSent > 200_000_000L) {
                    // the sound is prepared before it is heard: the game goes ahead of the picture and says what is coming
                    lastSent = nanos
                    lab.setReboundAtmosphere(
                        lab.atmosphere.value.let { if (it.enabled) it else AtmosphereSettings.Underwater },
                        active.timeline(speed),
                    )
                }
            }
        }
    }
    val restart = {
        player.seekTo(0L)
        player.play()
        round++
    }
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Box(
            Modifier.fillMaxSize().background(Color.Black).systemBarsPadding()
                .onSizeChanged { half = min(it.width, it.height) / 2.0 / density },
        ) {
            Canvas(Modifier.fillMaxSize()) {
                if (frame >= 0L) sim?.draw(drawContext.canvas.nativeCanvas, size.width, size.height)
            }
            ReboundCounter({ remaining }, Modifier.align(Alignment.Center))
            ReboundSync(syncMs, { syncMs = it }, Modifier.align(Alignment.BottomCenter).padding(bottom = 18.dp))
            if (escapedShown) {
                Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        stringResource(R.string.rebound_escaped),
                        style = TextStyle(
                            brush = Brush.horizontalGradient(
                                listOf(Color(0xFF7AD7FF), Color(0xFFB9A8FF), Color(0xFFFF7AD1), Color(0xFFFFB36B), Color(0xFF7DFFA8)),
                            ),
                            fontSize = 46.sp,
                            fontWeight = FontWeight.Black,
                        ),
                    )
                    Spacer(Modifier.height(18.dp))
                    Row(
                        Modifier.height(50.dp).clip(CircleShape).background(Color(0xFFB9A8FF))
                            .clickable { restart() }.padding(horizontal = 22.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(painterResource(R.drawable.ic_rebound_restart), null, tint = Color(0xFF16123A), modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(9.dp))
                        Text(stringResource(R.string.rebound_again), color = Color(0xFF16123A), fontWeight = FontWeight.ExtraBold)
                    }
                }
            }
            Row(
                Modifier.fillMaxWidth().padding(16.dp).align(Alignment.TopCenter),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                ReboundButton(R.drawable.ic_rebound_back, R.string.rebound_back, onClose)
                ReboundButton(R.drawable.ic_rebound_restart, R.string.rebound_restart) { restart() }
            }
        }
    }
}

/** For wireless headphones: they play the sound late, and how late only the ear can tell. */
@Composable
private fun ReboundSync(ms: Int, change: (Int) -> Unit, modifier: Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ReboundButton(R.drawable.remove, R.string.rebound_sync_less) { change((ms - 20).coerceAtLeast(-200)) }
            Text(
                stringResource(R.string.rebound_sync, ms), color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 14.dp),
            )
            ReboundButton(R.drawable.add, R.string.rebound_sync_more) { change((ms + 20).coerceAtMost(500)) }
        }
        Spacer(Modifier.height(6.dp))
        Text(stringResource(R.string.rebound_sync_hint), color = Color.White.copy(alpha = 0.6f), fontSize = 12.sp)
    }
}

/** Reads the numbers itself, so a ring breaking redraws one text and not the whole screen. */
@Composable
private fun ReboundCounter(remaining: () -> Int, modifier: Modifier) {
    val left = remaining()
    if (left <= 0) return
    val format = remember { NumberFormat.getIntegerInstance() }
    Text(format.format(left), modifier, color = Color.White, fontSize = 44.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
}

@Composable
private fun ReboundButton(icon: Int, description: Int, onClick: () -> Unit) {
    Box(
        Modifier.size(44.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.12f)).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(painterResource(icon), stringResource(description), tint = Color.White, modifier = Modifier.size(22.dp))
    }
}

private const val TWO_PI = 2 * PI
private const val MAX_PARTS = 400
private const val MAX_FLASH = 6

/** the filter takes about this long to open, so it starts that much earlier and is open when the ring goes */
private const val OPENING_MS = 14.0

/** a frame is seen about this long after it is drawn, so it is drawn for that moment of the song */
private const val SCREEN_MS = 25.0

/** further than this from where the song should be, someone moved the song */
private const val MOVED_MS = 400.0

/** how long the waves of a ring take to open and fade */
private const val WAVE_S = 1.1f
private val STOPS = floatArrayOf(220f, 185f, 275f, 310f, 335f, 360f, 390f, 480f)

private fun hueAt(p: Double): Float {
    val q = p.coerceIn(0.0, 0.9999) * (STOPS.size - 1)
    val i = q.toInt()
    return (STOPS[i] + (STOPS[i + 1] - STOPS[i]) * (q - i).toFloat()) % 360f
}

private fun hslChannel(p: Float, q: Float, t0: Float): Float {
    var t = t0
    if (t < 0f) t += 1f
    if (t > 1f) t -= 1f
    return when {
        t < 1f / 6f -> p + (q - p) * 6f * t
        t < 0.5f -> q
        t < 2f / 3f -> p + (q - p) * (2f / 3f - t) * 6f
        else -> p
    }
}

private fun hsl(hue: Float, s: Float, l: Float): Int {
    val h = (((hue % 360f) + 360f) % 360f) / 360f
    val q = if (l < 0.5f) l * (1f + s) else l + s - l * s
    val p = 2f * l - q
    val r = (hslChannel(p, q, h + 1f / 3f) * 255f + 0.5f).toInt()
    val g = (hslChannel(p, q, h) * 255f + 0.5f).toInt()
    val b = (hslChannel(p, q, h - 1f / 3f) * 255f + 0.5f).toInt()
    return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
}

/**
 * Draws the [game]. The sparks, the trail and the confetti have a life of their own.
 * Where the ball is comes only from the place of the song the picture is showing, the same clock the sound follows, so a
 * slow frame can't pull them apart.
 */
private class ReboundSim(half: Double, durationMs: Long, beatsMs: LongArray, positionMs: Long, val d: Float) {
    val game = ReboundGame(half, Random.nextLong(), durationMs, beatsMs)
    private var place = positionMs.toDouble()
    private var songAt = positionMs
    private var songSpeed = 1.0
    private var syncMs = 0

    init {
        game.seek(place)
    }

    fun look(positionMs: Long, speed: Double, syncMs: Int) {
        songAt = positionMs
        songSpeed = speed.coerceAtLeast(0.1)
        this.syncMs = syncMs
    }

    /** takes the picture to where the song is after [dt] */
    private fun advance(dt: Double) {
        val target = songAt + (SCREEN_MS - syncMs) * songSpeed
        val on = dt * 1000 * songSpeed
        val off = target - (place + on)
        // the player says its position in small jumps, so the picture leans towards it and never goes back
        place = if (abs(off) > MOVED_MS) target else place + (on + off * min(1.0, dt * 6)).coerceAtLeast(0.0)
        game.seek(place.coerceAtLeast(0.0))
    }

    /** where the effect lifts, a touch early because the filter takes a moment to open */
    fun timeline(speed: Double): ReboundTimeline {
        val (from, to) = game.openings()
        val early = OPENING_MS * speed
        for (i in from.indices) { from[i] -= early; to[i] -= early }
        return ReboundTimeline(from, to, game.freeAtMs - early)
    }

    val total: Int get() = game.total
    val broken: Int get() = game.broken
    var escaped = false
    var escT = 0.0
    private var started = false
    private val trail = FloatArray(28)
    private var trailN = 0

    // sparks and confetti, in dp from the centre
    private val px = FloatArray(MAX_PARTS)
    private val py = FloatArray(MAX_PARTS)
    private val pvx = FloatArray(MAX_PARTS)
    private val pvy = FloatArray(MAX_PARTS)
    private val pl = FloatArray(MAX_PARTS)
    private val ps = FloatArray(MAX_PARTS)
    private val pr = FloatArray(MAX_PARTS)
    private val pc = IntArray(MAX_PARTS)
    private val pconf = BooleanArray(MAX_PARTS)
    private var pn = 0
    private val fx = FloatArray(MAX_FLASH)
    private val fy = FloatArray(MAX_FLASH)
    private val ft = FloatArray(MAX_FLASH)
    private var fn = 0
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    /** false when nothing on screen changed */
    fun update(dt: Double, moving: Boolean): Boolean {
        if (started && !moving && pn == 0 && fn == 0) return false
        started = true
        physics(min(dt, 0.1))
        if (escaped) {
            escT += min(dt, 0.1)
            return true
        }
        if (!moving) return true
        val before = broken
        advance(dt)
        val x = game.x.toFloat()
        val y = game.y.toFloat()
        // more than one at once is only the song being moved
        if (broken - before == 1) exitRing(before, x, y)
        if (game.free) escape()
        if (trailN >= 14) { System.arraycopy(trail, 2, trail, 0, 26); trailN = 13 }
        trail[trailN * 2] = x; trail[trailN * 2 + 1] = y; trailN++
        return true
    }

    private fun addPart(x: Float, y: Float, vx: Double, vy: Double, life: Float, color: Int, size: Float, conf: Boolean, rot: Float) {
        if (pn >= MAX_PARTS) return
        px[pn] = x; py[pn] = y; pvx[pn] = vx.toFloat(); pvy[pn] = vy.toFloat()
        pl[pn] = life; pc[pn] = color; ps[pn] = size; pconf[pn] = conf; pr[pn] = rot
        pn++
    }

    private fun exitRing(i: Int, x: Float, y: Float) {
        val out = atan2(y, x)
        val color = hsl(hueAt(i.toDouble() / total), 0.95f, 0.65f)
        for (k in 0 until 16) {
            val a = out + (Random.nextDouble() - 0.5) * 2.2
            val v = 60 + Random.nextDouble() * 200
            // half sparks of the ring's colour, half bubbles
            addPart(x, y, cos(a) * v, sin(a) * v, 1.4f, if (k % 2 == 0) color else 0xFFBFEFFF.toInt(), 1.6f + Random.nextFloat() * 2.4f, false, 0f)
        }
        if (fn < MAX_FLASH) { fx[fn] = x; fy[fn] = y; ft[fn] = 0f; fn++ }
    }

    private fun escape() {
        escaped = true
        escT = 0.0
        if (pn > 140) pn = 140
        for (i in 0 until 260) {
            val a = Random.nextDouble() * TWO_PI
            val v = 150 + Random.nextDouble() * 650
            addPart(game.x.toFloat(), game.y.toFloat(), cos(a) * v, sin(a) * v - 200, 1.6f,
                hsl(Random.nextFloat() * 360f, 0.95f, 0.62f), 3f + Random.nextFloat() * 3f, true, Random.nextFloat() * 6f)
        }
    }

    private fun physics(dt: Double) {
        val f = dt.toFloat()
        var i = 0
        while (i < fn) {
            ft[i] += f
            if (ft[i] >= WAVE_S) { fn--; fx[i] = fx[fn]; fy[i] = fy[fn]; ft[i] = ft[fn] } else i++
        }
        val damp = 0.97.pow(dt * 60).toFloat()
        i = 0
        while (i < pn) {
            px[i] += pvx[i] * f; py[i] += pvy[i] * f
            pvx[i] *= damp
            pvy[i] = pvy[i] * damp + (if (pconf[i]) 260f else 60f) * f
            pl[i] -= f * (if (pconf[i]) 0.45f else 1.6f)
            if (pconf[i]) pr[i] += f * 6f
            if (pl[i] <= 0f) {
                pn--
                px[i] = px[pn]; py[i] = py[pn]; pvx[i] = pvx[pn]; pvy[i] = pvy[pn]; pl[i] = pl[pn]
                ps[i] = ps[pn]; pr[i] = pr[pn]; pc[i] = pc[pn]; pconf[i] = pconf[pn]
            } else i++
        }
    }

    private fun ring(c: android.graphics.Canvas, slot: Int) {
        val r = game.radius(slot).toFloat()
        val gap = game.gapWidth(slot)
        val start = game.gapCentre(slot) + gap / 2
        c.drawArc(-r, -r, r, r, Math.toDegrees(start % TWO_PI).toFloat(), Math.toDegrees(TWO_PI - gap).toFloat(), false, paint)
    }

    fun draw(c: android.graphics.Canvas, w: Float, h: Float) {
        if (!started) return
        val save = c.save()
        c.translate(w / 2, h / 2)
        c.scale(d, d)
        if (game.water > 0.01) {
            paint.style = Paint.Style.FILL
            paint.color = 0xFF0B4A78.toInt()
            paint.alpha = (game.water * 95).toInt()
            c.drawRect(-w / d / 2, -h / d / 2, w / d / 2, h / d / 2, paint)
        }
        paint.style = Paint.Style.STROKE
        paint.strokeCap = Paint.Cap.ROUND
        for (k in 0 until game.visible) {
            // the ring that holds the ball is brighter, and flares when it is touched; one coming in from outside is faint
            val next = k == 0
            val fade = game.fade(k).toFloat()
            val flare = if (next) game.hit.toFloat() else 0f
            paint.color = hsl(hueAt((broken + k).toDouble() / total), 0.9f, if (next) 0.68f + 0.22f * flare else 0.56f)
            paint.alpha = ((if (next) 80 + (90 * flare).toInt() else 36) * fade).toInt()
            paint.strokeWidth = if (next) 10f + 5f * flare else 7f
            ring(c, k)
            paint.alpha = ((if (next) 255 else 215) * fade).toInt()
            paint.strokeWidth = if (next) 3.6f else 2.4f
            ring(c, k)
        }
        paint.style = Paint.Style.FILL
        for (i in 0 until fn) {
            // the ring going: three waves that open from the way out
            val t = ft[i] / WAVE_S
            paint.style = Paint.Style.STROKE
            paint.color = 0xFF9FE4FF.toInt()
            for (wave in 0 until 3) {
                val u = (t - wave * 0.14f) / (1f - wave * 0.14f)
                if (u <= 0f) continue
                val left = (1f - u) * (1f - u)
                paint.alpha = (left * (190 - wave * 50)).toInt()
                paint.strokeWidth = 1f + 5f * left
                c.drawCircle(fx[i], fy[i], 12f + 250f * (1f - left), paint)
            }
            paint.style = Paint.Style.FILL
        }
        if (!escaped || escT < 0.2) {
            val x = game.x.toFloat()
            val y = game.y.toFloat()
            val ball = ReboundGame.BALL.toFloat()
            for (i in 0 until trailN) {
                val k = (i + 1f) / trailN
                paint.color = 0xFFD9CEFF.toInt()
                paint.alpha = (k * 0.45f * 255).toInt()
                c.drawCircle(trail[i * 2], trail[i * 2 + 1], ball * k, paint)
            }
            paint.color = android.graphics.Color.WHITE
            paint.alpha = 60
            c.drawCircle(x, y, ball * 2.4f, paint)
            paint.alpha = 255
            c.drawCircle(x, y, ball, paint)
        }
        for (i in 0 until pn) {
            paint.color = pc[i]
            paint.alpha = (min(1f, pl[i]) * 255).toInt()
            if (pconf[i]) {
                val turned = c.save()
                c.translate(px[i], py[i])
                c.rotate(Math.toDegrees(pr[i].toDouble()).toFloat())
                c.drawRect(-ps[i], -ps[i] * 0.45f, ps[i], ps[i] * 0.45f, paint)
                c.restoreToCount(turned)
            } else c.drawCircle(px[i], py[i], ps[i], paint)
        }
        c.restoreToCount(save)
    }
}
