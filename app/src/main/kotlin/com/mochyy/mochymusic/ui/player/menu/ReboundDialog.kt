package com.mochyy.mochymusic.ui.player.menu

import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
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
import androidx.media3.common.Player
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.crossmix.ReboundPlan
import com.mochyy.mochymusic.eq.AtmosphereSettings
import com.mochyy.mochymusic.models.MediaMetadata
import com.mochyy.mochymusic.playback.PlayerConnection
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withTimeoutOrNull
import java.text.NumberFormat
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

@Composable
internal fun ReboundDialog(connection: PlayerConnection, song: MediaMetadata, onClose: () -> Unit) {
    val player = connection.player
    val lab = connection.service.audioLab
    val density = LocalDensity.current.density
    var plan by remember { mutableStateOf<ReboundPlan?>(null) }
    var finished by remember { mutableStateOf(false) }
    var frame by remember { mutableLongStateOf(0L) }
    var remaining by remember { mutableIntStateOf(0) }
    var streak by remember { mutableIntStateOf(0) }
    var escapedShown by remember { mutableStateOf(false) }

    DisposableEffect(player, song.id) {
        val listener = object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: androidx.media3.common.MediaItem?, reason: Int) {
                if (mediaItem?.mediaId != song.id && reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO) {
                    finished = true
                    lab.setReboundAtmosphere(null)
                }
            }
        }
        player.addListener(listener)
        onDispose {
            player.removeListener(listener)
            lab.setReboundAtmosphere(null)
        }
    }
    LaunchedEffect(player, song.id) {
        val item = player.currentMediaItem?.takeIf { it.mediaId == song.id } ?: return@LaunchedEffect
        val duration = player.duration.takeIf { it > 0 } ?: song.duration.takeIf { it > 0 }?.times(1000L)
            ?: return@LaunchedEffect
        val cached = connection.cachedTrackAnalysis(song.id)
        var partial = cached
        val result = if (cached?.complete == true) cached else withTimeoutOrNull(7_000) {
            try {
                connection.analyzeTrackForMixIt(item) { partial = it }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
        }
        plan = ReboundPlan.from(duration, result ?: partial)
    }
    val sim = remember(plan, density) { plan?.let { ReboundSim(it, density) } }
    LaunchedEffect(sim, player, song.id) {
        val active = sim ?: return@LaunchedEffect
        val plan = active.plan
        remaining = plan.total
        var lastPos = player.currentPosition
        var lastNanos = 0L
        var soundOn = false
        var lastMuffled = 0f
        var lastMix = 0f
        while (isActive) {
            withFrameNanos { nanos ->
                val realDt = if (lastNanos == 0L) 0.0 else ((nanos - lastNanos) / 1e9).coerceIn(0.0, 0.05)
                lastNanos = nanos
                val live = player.currentMediaItem?.mediaId == song.id && !finished
                val pos = if (!live) plan.endMs
                    else if (player.playbackState == Player.STATE_ENDED) plan.endMs.coerceAtLeast(player.currentPosition)
                    else player.currentPosition
                if (active.w > 0f) {
                    val delta = pos - lastPos
                    var dt = 0.0
                    if (abs(delta) > 1_500L) {
                        active.jumpTo(pos)
                    } else if (!live) {
                        dt = if (active.escaped) realDt else 0.0
                    } else if (player.isPlaying) {
                        dt = (delta / 1000.0).coerceIn(0.0, 0.05)
                    } else if (pos >= plan.endMs) {
                        dt = realDt
                    }
                    lastPos = pos
                    if (dt > 0.0) active.advance(lastPosMs = pos - (dt * 1000).toLong(), posMs = pos, dt = dt)
                    else active.posMs = pos
                    val left = plan.total - active.broken
                    if (left != remaining) remaining = left
                    val s = active.streak
                    if (s != streak) streak = s
                    val shown = active.escaped && active.escT > 0.45
                    if (shown != escapedShown) escapedShown = shown
                } else lastPos = pos

                if (live && pos < plan.dropMs && active.w > 0f) {
                    val base = lab.atmosphere.value.let { if (it.enabled) it else AtmosphereSettings.Underwater }
                    val q = (active.broken.toFloat() / plan.brokenAt(plan.dropMs).coerceAtLeast(1)).coerceIn(0f, 1f)
                    val muffled = base.muffled * (1f - q)
                    val mix = base.mix * (1f - q) * (1f - q)
                    if (!soundOn || abs(muffled - lastMuffled) > 0.005f || abs(mix - lastMix) > 0.005f) {
                        soundOn = true
                        lastMuffled = muffled
                        lastMix = mix
                        lab.setReboundAtmosphere(base.copy(muffled = muffled, mix = mix))
                    }
                } else if (soundOn || !live) {
                    soundOn = false
                    lab.setReboundAtmosphere(null)
                }
                frame = nanos
            }
        }
    }
    val restart = {
        if (player.currentMediaItem?.mediaId == song.id) {
            player.seekTo(0L)
            player.play()
            sim?.reset()
            escapedShown = false
        }
    }
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Box(Modifier.fillMaxSize().background(Color.Black).systemBarsPadding()) {
            if (sim == null) {
                val id = if (player.duration > 0 || song.duration > 0) R.string.rebound_analyzing else R.string.rebound_unknown_duration
                Text(stringResource(id), color = Color.White, modifier = Modifier.align(Alignment.Center))
            } else {
                Canvas(
                    Modifier.fillMaxSize().onSizeChanged {
                        val first = sim.w == 0f
                        sim.w = it.width.toFloat()
                        sim.h = it.height.toFloat()
                        if (first) sim.reset()
                    },
                ) {
                    frame.let { }
                    sim.draw(drawContext.canvas.nativeCanvas)
                }
                if (remaining > 0) {
                    Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                        val text = remember(remaining) { NumberFormat.getIntegerInstance().format(remaining) }
                        Text(text, color = Color.White, fontSize = 44.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
                        if (streak >= 3) {
                            Text(
                                stringResource(R.string.rebound_streak, streak),
                                color = Color(hsl(hueAt((sim.total - remaining).toDouble() / sim.total), 0.9f, 0.75f)),
                                fontSize = 14.sp,
                                fontWeight = FontWeight.ExtraBold,
                            )
                        }
                    }
                }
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

@Composable
private fun ReboundButton(icon: Int, description: Int, onClick: () -> Unit) {
    Box(
        Modifier.size(44.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.12f)).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(painterResource(icon), stringResource(description), tint = Color.Unspecified, modifier = Modifier.size(22.dp))
    }
}

private const val TWO_PI = 2 * PI
private const val BS = 40
private const val MAX_PARTS = 500
private const val MAX_FLASH = 16
private const val OMEGA = 0.9
private const val GAP_WIDE = 2.1
private const val GAP_NARROW = 1.5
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

private fun hsh(n: Double): Double {
    val x = sin(n * 127.1 + 311.7) * 43758.5453
    return x - floor(x)
}

private fun wrap(a: Double): Double {
    var v = (a + PI) % TWO_PI
    if (v < 0) v += TWO_PI
    return v - PI
}

/** All the game state lives here (not in Compose state) so the draw loop allocates nothing. */
private class ReboundSim(val plan: ReboundPlan, val d: Float) {
    val total = plan.total
    private val sp = 4.2 * d
    private val rmin = 78.0 * d
    private val br = 6.0 * d
    private val gravity = 300.0 * d
    private val v0 = 760.0 * d
    private val rate = total / (plan.endMs.coerceAtLeast(1L) / 1000.0)

    var w = 0f
    var h = 0f
    var broken = 0
    var streak = 0
    var escaped = false
    var escT = 0.0
    var posMs = 0L
    private var err = 0.0
    private var off = 0.0
    private var clock = 0.0
    private var lastHit = -9.0
    private var bx = 0.0
    private var by = 0.0
    private var vx = 0.0
    private var vy = 0.0
    private val rotB = DoubleArray((total + BS - 1) / BS)
    private val trail = FloatArray(28)
    private var trailN = 0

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
    private val path = Path()
    private val rect = RectF()

    private val cx get() = w / 2.0
    private val cy get() = h / 2.0

    fun reset() {
        broken = 0
        placeBall()
        off = 0.0
        for (b in rotB.indices) rotB[b] = hsh(b * 7.0 + 3) * TWO_PI
        clock = 0.0
        pn = 0; fn = 0; trailN = 0
        streak = 0
        lastHit = -9.0
        escaped = false
        escT = 0.0
        err = 0.0
        posMs = 0L
    }

    /** The song position jumped (seek): rebuild the state from the plan. */
    fun jumpTo(pos: Long) {
        broken = plan.brokenAt(pos)
        off = broken.toDouble()
        placeBall()
        pn = 0; fn = 0; trailN = 0
        streak = 0
        escaped = broken >= total
        escT = if (escaped) 1.0 else 0.0
        posMs = pos
    }

    private fun placeBall() {
        bx = cx
        by = cy
        val a = Random.nextDouble() * TWO_PI
        vx = cos(a) * v0
        vy = sin(a) * v0
    }

    fun advance(lastPosMs: Long, posMs: Long, dt: Double) {
        for (k in 1..4) {
            this.posMs = lastPosMs + (posMs - lastPosMs) * k / 4
            err = (plan.brokenAt(this.posMs) - broken).toDouble()
            step(dt / 4)
        }
        this.posMs = posMs
        physics(dt)
    }

    private fun ringR(i: Int) = rmin + (i - off) * sp
    private fun omegaB(b: Int) =
        OMEGA * (1 + 0.9 * (broken.toDouble() / total)) * (if (b % 2 == 1) -1 else 1) * (0.75 + 0.5 * hsh(b.toDouble()))
    private fun jit(i: Int) = 0.22 * sin(0.16 * i + i / BS) + 0.09 * (2 * hsh(i.toDouble()) - 1)
    private fun gapAt(i: Int, t: Double): Double = rotB[i / BS] + omegaB(i / BS) * (t - clock) + jit(i)

    private fun gapWi(i: Int): Double {
        if (posMs >= plan.endMs) return TWO_PI
        val base = GAP_WIDE - (GAP_WIDE - GAP_NARROW) * (broken.toDouble() / total) + 0.14 * (2 * hsh(i + 9999.0) - 1)
        if (i < broken || i > broken + BS) return base
        if (err > 0.5 * rate) return TWO_PI
        if (err < -0.5 * rate) return 0.0
        return (base * exp(0.9 * err / max(1.0, 0.25 * rate))).coerceIn(0.18, TWO_PI)
    }

    private fun passes(i: Int, ang: Double, t: Double, r: Double): Boolean {
        val gw = gapWi(i)
        if (gw >= TWO_PI) return true
        return abs(wrap(ang - gapAt(i, t))) <= gw / 2 - asin(min(1.0, br / r))
    }

    private fun addPart(x: Double, y: Double, ax: Double, ay: Double, life: Float, color: Int, size: Float, conf: Boolean, rot: Float) {
        if (pn >= MAX_PARTS) return
        px[pn] = x.toFloat(); py[pn] = y.toFloat(); pvx[pn] = ax.toFloat(); pvy[pn] = ay.toFloat()
        pl[pn] = life; pc[pn] = color; ps[pn] = size; pconf[pn] = conf; pr[pn] = rot
        pn++
    }

    private fun exitRing(qx: Double, qy: Double, nx: Double, ny: Double) {
        val hue = hueAt(broken.toDouble() / total)
        broken++
        streak = if (clock - lastHit < 0.45) streak + 1 else 1
        lastHit = clock
        if (pn < MAX_PARTS - 8 && fn < MAX_FLASH) {
            fx[fn] = qx.toFloat(); fy[fn] = qy.toFloat(); ft[fn] = 0f; fn++
            val color = hsl(hue, 0.95f, 0.65f)
            for (k in 0 until 8) {
                val a = atan2(ny, nx) + (Random.nextDouble() - 0.5) * 2.2
                val v = (70 + Random.nextDouble() * 240) * d
                addPart(qx, qy, cos(a) * v, sin(a) * v, 1f, color, (1.4f + Random.nextFloat() * 1.6f) * d, false, 0f)
            }
        }
        if (broken >= total) escape()
    }

    private fun escape() {
        escaped = true
        escT = 0.0
        streak = 0
        if (pn > 200) pn = 200
        for (i in 0 until 260) {
            val a = Random.nextDouble() * TWO_PI
            val v = (150 + Random.nextDouble() * 650) * d
            addPart(bx, by, cos(a) * v, sin(a) * v - 200 * d, 1.6f, hsl(Random.nextFloat() * 360f, 0.95f, 0.62f),
                (3f + Random.nextFloat() * 3f) * d, true, Random.nextFloat() * 6f)
        }
    }

    private fun step(dt: Double) {
        if (escaped) { clock += dt; escT += dt; return }
        val cx = cx
        val cy = cy
        run {
            val rc = ringR(broken) - br
            val ox = bx - cx
            val oy = by - cy
            val dist = hypot(ox, oy)
            if (dist > rc) {
                val ux = ox / dist
                val uy = oy / dist
                val r = rc + br
                if (passes(broken, atan2(uy, ux), clock, r)) exitRing(cx + ux * r, cy + uy * r, ux, uy)
                else {
                    bx = cx + ux * rc; by = cy + uy * rc
                    val v = vx * ux + vy * uy
                    if (v > 0) { vx -= 2 * v * ux; vy -= 2 * v * uy }
                }
            }
        }
        vy += gravity * dt
        var rem = 1.0
        var guard = 0
        while (rem > 1e-9 && guard++ < 600 && !escaped) {
            val dx = vx * dt * rem
            val dy = vy * dt * rem
            val rc = ringR(broken) - br
            val ox = bx - cx
            val oy = by - cy
            val a = dx * dx + dy * dy
            val b = 2 * (ox * dx + oy * dy)
            val c = ox * ox + oy * oy - rc * rc
            val disc = b * b - 4 * a * c
            val sHit = if (a > 0 && disc >= 0) (-b + sqrt(disc)) / (2 * a) else 2.0
            if (sHit > 1) { bx += dx; by += dy; break }
            val s = max(0.0, sHit)
            bx += dx * s; by += dy * s; rem *= (1 - s)
            val r = rc + br
            val ux = (bx - cx) / rc
            val uy = (by - cy) / rc
            val ang = atan2(uy, ux)
            val tHit = clock + dt * (1 - rem)
            if (passes(broken, ang, tHit, r)) exitRing(cx + ux * r, cy + uy * r, ux, uy)
            else {
                val dd = vx * ux + vy * uy
                if (dd > 0) { vx -= 2 * dd * ux; vy -= 2 * dd * uy }
                bx -= ux * 1e-6; by -= uy * 1e-6
            }
        }
        for (b in rotB.indices) rotB[b] += omegaB(b) * dt
        off += (broken - off) * (1 - exp(-2.5 * dt))
        clock += dt
        if (trailN >= 14) { System.arraycopy(trail, 2, trail, 0, 26); trailN = 13 }
        trail[trailN * 2] = bx.toFloat(); trail[trailN * 2 + 1] = by.toFloat(); trailN++
    }

    private fun physics(dt: Double) {
        val f = dt.toFloat()
        var i = 0
        while (i < fn) {
            ft[i] += f
            if (ft[i] >= 0.25f) { fn--; fx[i] = fx[fn]; fy[i] = fy[fn]; ft[i] = ft[fn] } else i++
        }
        val damp = 0.97f
        i = 0
        while (i < pn) {
            px[i] += pvx[i] * f; py[i] += pvy[i] * f
            pvx[i] *= damp
            pvy[i] = pvy[i] * damp + (if (pconf[i]) 260f else 60f) * d * f
            pl[i] -= f * (if (pconf[i]) 0.45f else 1.6f)
            if (pconf[i]) pr[i] += f * 6f
            if (pl[i] <= 0f) {
                pn--
                px[i] = px[pn]; py[i] = py[pn]; pvx[i] = pvx[pn]; pvy[i] = pvy[pn]; pl[i] = pl[pn]
                ps[i] = ps[pn]; pr[i] = pr[pn]; pc[i] = pc[pn]; pconf[i] = pconf[pn]
            } else i++
        }
    }

    private fun arc(r: Double, gw: Double, g: Double, moveTo: Boolean): Boolean {
        if (gw >= TWO_PI) return false
        val start = g + gw / 2
        val cx = cx; val cy = cy
        if (moveTo) path.moveTo((cx + cos(start) * r).toFloat(), (cy + sin(start) * r).toFloat())
        rect.set((cx - r).toFloat(), (cy - r).toFloat(), (cx + r).toFloat(), (cy + r).toFloat())
        path.arcTo(rect, Math.toDegrees(start).toFloat(), Math.toDegrees(TWO_PI - gw).toFloat(), false)
        return true
    }

    fun draw(c: android.graphics.Canvas) {
        if (w <= 0f) return
        val cx = cx.toFloat()
        val cy = cy.toFloat()
        val rvis = hypot(w / 2.0, h / 2.0) + 6 * d
        val last = min(total, ceil(off + (rvis - rmin) / sp).toInt())
        paint.style = Paint.Style.STROKE
        paint.strokeCap = Paint.Cap.BUTT
        for (pass in 0..1) {
            paint.strokeWidth = if (pass == 1) 1.35f * d else 4f * d
            val alpha = if (pass == 1) 242 else 41
            var b0 = broken
            while (b0 < last) {
                val b = b0 / BS
                val b1 = min(last, (b + 1) * BS)
                paint.color = hsl(hueAt(b * BS.toDouble() / total) + (if (b % 2 == 1) 14f else -10f), 0.85f, if (b % 2 == 1) 0.52f else 0.62f)
                paint.alpha = alpha
                path.rewind()
                for (i in b0 until b1) {
                    val r = ringR(i)
                    if (r < rmin - 1) continue
                    arc(r, gapWi(i), gapAt(i, clock), true)
                }
                c.drawPath(path, paint)
                b0 = b1
            }
        }
        if (!escaped) {
            val gw = gapWi(broken)
            val color = hsl(hueAt(broken.toDouble() / total), 1f, 0.82f)
            for (pass in 0..1) {
                paint.color = color
                paint.alpha = if (pass == 0) 90 else 255
                paint.strokeWidth = (if (pass == 0) 6f else 1.8f) * d
                path.rewind()
                if (arc(ringR(broken), gw, gapAt(broken, clock), true)) c.drawPath(path, paint)
            }
            paint.style = Paint.Style.FILL
            paint.color = android.graphics.Color.BLACK
            c.drawCircle(cx, cy, 62f * d, paint)
        }
        paint.style = Paint.Style.FILL
        for (i in 0 until fn) {
            val a = 1f - ft[i] / 0.25f
            paint.color = android.graphics.Color.WHITE
            paint.alpha = (a * 60).toInt(); c.drawCircle(fx[i], fy[i], 26f * d, paint)
            paint.alpha = (a * 110).toInt(); c.drawCircle(fx[i], fy[i], 14f * d, paint)
            paint.alpha = (a * 200).toInt(); c.drawCircle(fx[i], fy[i], 6f * d, paint)
        }
        if (!escaped || escT < 0.2) {
            for (i in 0 until trailN) {
                val k = (i + 1f) / trailN
                paint.color = 0xFFD9CEFF.toInt()
                paint.alpha = (k * 0.45f * 255).toInt()
                c.drawCircle(trail[i * 2], trail[i * 2 + 1], br.toFloat() * k, paint)
            }
            paint.color = android.graphics.Color.WHITE
            paint.alpha = 60
            c.drawCircle(bx.toFloat(), by.toFloat(), br.toFloat() * 2.4f, paint)
            paint.alpha = 255
            c.drawCircle(bx.toFloat(), by.toFloat(), br.toFloat(), paint)
        }
        for (i in 0 until pn) {
            paint.color = pc[i]
            paint.alpha = (min(1f, pl[i]) * 255).toInt()
            if (pconf[i]) {
                val save = c.save()
                c.translate(px[i], py[i])
                c.rotate(Math.toDegrees(pr[i].toDouble()).toFloat())
                c.drawRect(-ps[i], -ps[i] * 0.45f, ps[i], ps[i] * 0.45f, paint)
                c.restoreToCount(save)
            } else c.drawCircle(px[i], py[i], ps[i], paint)
        }
    }
}
