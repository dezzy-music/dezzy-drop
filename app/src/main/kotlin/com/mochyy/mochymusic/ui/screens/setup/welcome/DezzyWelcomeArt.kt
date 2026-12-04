// the welcome page's art: Dezzy's character over the graffiti, stars orbiting her, all drawn by hand on one canvas at ~30 fps

package com.mochyy.mochymusic.ui.screens.setup.welcome

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Shader
import android.provider.Settings
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.statusBars
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.mochyy.mochymusic.LocalAppContentObscured
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.ui.utils.AppMotion
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

private const val CanvasW = 896f
private const val CanvasH = 1200f
private const val SplitX = 645
// the left piece reads 2px past the split so the two columns never leave a hairline where they meet
private const val LeftW = SplitX + 2
private const val Rows = 40
private const val ArmCols = 8
private const val EyesX = 362f
private const val EyesY = 194f
private const val MouthX = 403f
private const val MouthY = 265f
private const val HeadTop = 70f
private const val Levels = 16

private class DezzyBits(
    val baseLeft: Bitmap,
    val composed: Bitmap,
    val right: Bitmap,
    val eyes: Bitmap,
    val mouth: Bitmap,
    val graffiti: Bitmap,
)

private suspend fun loadDezzy(resources: android.content.res.Resources): DezzyBits = withContext(Dispatchers.IO) {
    val options = BitmapFactory.Options().apply { inScaled = false }
    fun load(res: Int) = BitmapFactory.decodeResource(resources, res, options)
    val base = load(R.drawable.dezzy_girl_base)
    val baseLeft = Bitmap.createBitmap(base, 0, 0, LeftW, base.height)
    val right = Bitmap.createBitmap(base, SplitX, 0, base.width - SplitX, base.height)
    base.recycle()
    val composed = Bitmap.createBitmap(baseLeft.width, baseLeft.height, Bitmap.Config.ARGB_8888)
    Canvas(composed).drawBitmap(baseLeft, 0f, 0f, null)
    val bits = DezzyBits(baseLeft, composed, right, load(R.drawable.dezzy_girl_eyes_closed), load(R.drawable.dezzy_girl_mouth_open), load(R.drawable.dezzy_graffiti))
    composed.prepareToDraw()
    right.prepareToDraw()
    bits.graffiti.prepareToDraw()
    bits
}

// Dezzy and her graffiti, sized from the screen; decorative, only the graffiti reads as the app's name
@Composable
internal fun DezzyWelcomeArt(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val bits by produceState<DezzyBits?>(null) { value = loadDezzy(context.resources) }
    val clock = remember { mutableFloatStateOf(0f) }
    val painter = remember { DezzyPainter() }
    val statusTop = WindowInsets.statusBars.getTop(LocalDensity.current)
    val density = LocalDensity.current.density
    val animate = AppMotion.enabled && remember {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) != 0f
    }
    val obscured = LocalAppContentObscured.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(animate, obscured, lifecycle) {
        if (!animate) {
            clock.floatValue = 0f
            return@LaunchedEffect
        }
        combine(snapshotFlow { !obscured.value }, lifecycle.currentStateFlow) { free, state ->
            free && state == Lifecycle.State.RESUMED
        }
            .distinctUntilChanged()
            .collectLatest { run ->
                if (!run) return@collectLatest
                var last = -1L
                var t = clock.floatValue
                while (true) {
                    withFrameNanos { now ->
                        if (last < 0L) {
                            last = now
                        } else if (now - last >= 30_000_000L) {
                            // a stall counts as a short step, so nothing leaps after a hitch
                            t += ((now - last) / 1_000_000_000f).coerceAtMost(0.1f)
                            last = now
                            clock.floatValue = t
                        }
                    }
                }
            }
    }
    val name = stringResource(R.string.app_name)
    Spacer(
        modifier
            .fillMaxSize()
            .semantics { contentDescription = name }
            .drawBehind {
                // the clock is read here and only here: a new frame redraws, it never recomposes
                val t = clock.floatValue
                val loaded = bits ?: return@drawBehind
                drawIntoCanvas { painter.draw(it.nativeCanvas, size.width, size.height, density, statusTop, t, loaded) }
            },
    )
}

private fun smooth(a: Float, b: Float, x: Float): Float {
    val k = ((x - a) / (b - a)).coerceIn(0f, 1f)
    return k * k * (3f - 2f * k)
}

private class DezzyPainter {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val srcPaint = Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC) }
    private val patchPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val starPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val gradient = Paint()
    private var gradientH = -1f
    private var composeCanvas: Canvas? = null
    private val leftVerts = FloatArray((Rows + 1) * 2 * 2)
    private val rightVerts = FloatArray((Rows + 1) * (ArmCols + 1) * 2)
    private val star = Path().apply {
        moveTo(0f, -1f)
        quadTo(0.14f, -0.14f, 1f, 0f)
        quadTo(0.14f, 0.14f, 0f, 1f)
        quadTo(-0.14f, 0.14f, -1f, 0f)
        quadTo(-0.14f, -0.14f, 0f, -1f)
        close()
    }
    private val moon = Path().apply {
        val disc = Path().apply { addCircle(0f, 0f, 1f, Path.Direction.CW) }
        val bite = Path().apply { addCircle(0.42f, -0.18f, 0.82f, Path.Direction.CW) }
        op(disc, bite, Path.Op.DIFFERENCE)
    }

    // animation state that has to survive between frames
    private var lastT = 0f
    private var nextBlink = 1.5f
    private var blinkStart = -10f
    private var sing = 0f
    private var eyesLevel = 0
    private var mouthLevel = 0

    private fun update(t: Float) {
        val dt = (t - lastT).coerceIn(0f, 0.1f)
        lastT = t
        if (t >= nextBlink) {
            blinkStart = t
            nextBlink = t + 2.4f + Random.nextFloat() * 3.4f
        }
        val s = t % 9f
        val singing = s < 4f
        sing += ((if (singing) 1f else 0f) - sing) * min(1f, dt * 4f)
    }

    fun draw(canvas: Canvas, w: Float, h: Float, density: Float, statusTop: Int, t: Float, bits: DezzyBits) {
        update(t)
        val d = t - blinkStart
        val closed = when {
            d < 0f || d > 0.28f -> 0f
            d < 0.08f -> d / 0.08f
            d < 0.16f -> 1f
            else -> 1f - (d - 0.16f) / 0.12f
        }
        val s9 = t % 9f
        val mouth = if (s9 < 4f) min(1f, 1.6f * max(0f, sin(9f * s9)) * min(1f, (4f - s9) * 2f)) else 0f
        composeFace(bits, closed, mouth)

        // one scale for everything; the reserve keeps the graffiti under the title on short or wide screens
        val reserve = statusTop + 80f * density
        val bottom = h + 70f * density
        val fit = (bottom - reserve) / (CanvasH - HeadTop + 0.7f * GraffitiRatio * GraffitiW * CanvasW)
        val s = min(min(1.26f * w / CanvasW, 640f * density / CanvasW), fit).coerceAtLeast(0.05f)
        val girlW = CanvasW * s
        val cx = w / 2f - 0.04f * girlW
        val left = cx - girlW / 2f
        val top = bottom - CanvasH * s
        val ph = t * 2f * PI.toFloat() / 9f

        canvas.save()
        canvas.translate(sin(ph) * 4f * density, cos(ph) * 4f * density)
        val sw = 1f + 0.015f * sin(ph + 1f)
        canvas.scale(sw, sw, cx, top + CanvasH * s / 2f)
        canvas.translate(left, top)
        canvas.scale(s, s)

        // graffiti: its lower 30% tucks behind the head
        val gW = GraffitiW * CanvasW
        val gH = gW * GraffitiRatio
        canvas.save()
        canvas.translate(CanvasW / 2f - gW / 2f, HeadTop + 0.3f * gH - gH)
        canvas.scale(gW / bits.graffiti.width, gW / bits.graffiti.width)
        canvas.drawBitmap(bits.graffiti, 0f, 0f, paint)
        canvas.restore()

        val k = 1f + 0.8f * sing
        drawStars(canvas, t, false)
        drawGirl(canvas, t, k, bits)
        drawStars(canvas, t, true)
        canvas.restore()

        val fadeH = h * 0.3f
        if (gradientH != fadeH) {
            gradient.shader = LinearGradient(0f, h - fadeH, 0f, h, 0x001C1C1C, 0xFF1C1C1C.toInt(), Shader.TileMode.CLAMP)
            gradientH = fadeH
        }
        canvas.drawRect(0f, h - fadeH, w, h, gradient)
    }

    // the eyes and mouth are painted into a spare copy of her left half, and only when their alpha steps change
    private fun composeFace(bits: DezzyBits, closed: Float, mouth: Float) {
        val e = (closed * Levels).roundToInt()
        val m = (mouth * Levels).roundToInt()
        if (e == eyesLevel && m == mouthLevel && composeCanvas != null) return
        eyesLevel = e
        mouthLevel = m
        val c = composeCanvas ?: Canvas(bits.composed).also { composeCanvas = it }
        c.drawBitmap(bits.baseLeft, 0f, 0f, srcPaint)
        if (e > 0) {
            patchPaint.alpha = e * 255 / Levels
            c.drawBitmap(bits.eyes, EyesX, EyesY, patchPaint)
        }
        if (m > 0) {
            patchPaint.alpha = m * 255 / Levels
            c.drawBitmap(bits.mouth, MouthX, MouthY, patchPaint)
        }
    }

    private fun drawGirl(canvas: Canvas, t: Float, k: Float, bits: DezzyBits) {
        val w = t * PI.toFloat() / 4f
        val br = sin(2f * w) * 3f
        val head = sin(w) * 7f * k
        val arm = sin(2f * w + 1f) * 6f * k
        for (i in 0..Rows) {
            val y = CanvasH * i / Rows
            val yy = y - br * (1f - y / CanvasH)
            val hx = head * (1f - smooth(230f, 480f, y)) +
                sin(2f * w - y / 70f) * 1.6f * smooth(240f, 400f, y) * (1f - smooth(430f, 500f, y))
            val ax = arm * (1f - smooth(440f, 640f, y))
            val l = i * 4
            leftVerts[l] = hx
            leftVerts[l + 1] = yy
            leftVerts[l + 2] = LeftW + hx
            leftVerts[l + 3] = yy
            // the sleeve follows the body where they meet, and from the wrist out the hand and phone move as one piece
            for (c in 0..ArmCols) {
                val x = SplitX + (CanvasW - SplitX) * c / ArmCols
                val free = smooth(SplitX.toFloat(), 705f, x)
                val r = (i * (ArmCols + 1) + c) * 2
                rightVerts[r] = x + hx + (ax - hx) * free
                rightVerts[r + 1] = yy
            }
        }
        canvas.drawBitmapMesh(bits.composed, 1, Rows, leftVerts, 0, null, 0, paint)
        canvas.drawBitmapMesh(bits.right, ArmCols, Rows, rightVerts, 0, null, 0, paint)
    }

    private fun drawStars(canvas: Canvas, t: Float, front: Boolean) {
        for (i in 0 until 18) {
            val a = i * 2.399f
            val ang = a + t * (0.16f + (i % 5) * 0.035f)
            val z = sin(ang)
            if ((z > 0f) != front) continue
            val x = 448f + cos(ang) * (300f + (i * 53) % 130)
            val y = 130f + (i * 337) % 860 + z * 34f + sin(0.8f * t + a) * 10f
            var alpha = (0.6f + 0.4f * sin(2f * t + 3f * a)) * (if (front) 0.95f else 0.55f)
            if (front && y < 520f) alpha *= smooth(170f, 250f, abs(x - 448f))
            if (alpha <= 0.01f) continue
            val size = (9 + (i * 7) % 17) * (1f + 0.3f * z) * (1f + 0.35f * sing)
            starPaint.color = when (i % 4) {
                1 -> 0xFF8E2B4B.toInt()
                2 -> 0xFFB9B9C4.toInt()
                else -> 0xFFFFFFFF.toInt()
            }
            starPaint.alpha = (alpha.coerceAtMost(1f) * 255f).roundToInt()
            canvas.save()
            canvas.translate(x, y)
            canvas.rotate(Math.toDegrees((sin(0.5f * t + a) * 0.5f).toDouble()).toFloat())
            canvas.scale(size, size)
            canvas.drawPath(if (i % 6 == 5) moon else star, starPaint)
            canvas.restore()
        }
    }

    private companion object {
        // the graffiti is 0.98 of a screen wide where she is 1.26, so 0.98/1.26 of her width, and 592/1072 as tall
        const val GraffitiW = 0.98f / 1.26f
        const val GraffitiRatio = 592f / 1072f
    }
}
