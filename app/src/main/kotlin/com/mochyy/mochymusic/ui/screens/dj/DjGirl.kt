// DjGirl.kt: the DJ girl. Her pictures are decoded once while the DJ pages are open and drawn by hand on one canvas at ~30 fps

package com.mochyy.mochymusic.ui.screens.dj

import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.provider.Settings
import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntSize
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.mochyy.mochymusic.LocalAppContentObscured
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.ui.utils.AppMotion
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

internal enum class DjPose { SEARCH, TALK, IDLE }

private const val GirlW = 896f
private const val GirlH = 1200f
internal const val GirlRatio = GirlW / GirlH
private const val FadeSeconds = 0.35f
private const val SmileSeconds = 0.45f
private const val MouthStepSeconds = 0.11f
private const val BlinkEvery = 3.1f
private const val BlinkFor = 0.13f
private const val RadToDeg = (180.0 / PI).toFloat()

/** her face inside dj_talk_base and dj_search_base (Dezzy girl) */
private val FaceSource = Rect(193, 57, 608, 472)
private val FacePaint = Paint(Paint.FILTER_BITMAP_FLAG)

internal class DjGirlBits(
    val talk: Bitmap,
    val search: Bitmap,
    val mouthMedia: Bitmap,
    val mouthA: Bitmap,
    val mouthO: Bitmap,
    val mouthSmile: Bitmap,
    val eyesClosed: Bitmap,
    val searchEyes: Bitmap,
    val searchHand: Bitmap,
)

internal fun decode(resources: Resources, @DrawableRes res: Int, sample: Int = 1): Bitmap {
    val options = BitmapFactory.Options().apply {
        inScaled = false
        inSampleSize = sample
    }
    return requireNotNull(BitmapFactory.decodeResource(resources, res, options))
}

private suspend fun loadBits(resources: Resources): DjGirlBits? = withContext(Dispatchers.IO) {
    runCatching {
        DjGirlBits(
            talk = decode(resources, R.drawable.dj_talk_base),
            search = decode(resources, R.drawable.dj_search_base),
            mouthMedia = decode(resources, R.drawable.dj_mouth_media),
            mouthA = decode(resources, R.drawable.dj_mouth_a),
            mouthO = decode(resources, R.drawable.dj_mouth_o),
            mouthSmile = decode(resources, R.drawable.dj_mouth_sonrisa),
            eyesClosed = decode(resources, R.drawable.dj_eyes_closed),
            searchEyes = decode(resources, R.drawable.dj_search_eyes),
            searchHand = decode(resources, R.drawable.dj_search_hand),
        ).also {
            it.talk.prepareToDraw()
            it.search.prepareToDraw()
        }
    }.getOrNull()
}

/** The pictures, her one painter (so a change of pose fades even when the page changes) and the clock that drives her. */
internal class DjArt(val bits: DjGirlBits, val animate: State<Boolean>) {
    val clock = mutableFloatStateOf(0f)
    val painter = GirlPainter()
}

internal val LocalDjArt = staticCompositionLocalOf<DjArt?> { null }

@Composable
internal fun rememberDjAnimate(): Boolean {
    val context = LocalContext.current
    val systemOn = remember {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) != 0f
    }
    return AppMotion.enabled && systemOn
}

/**
 * Decodes her pictures off the main thread and keeps them for as long as [content] is on screen.
 * Leaving drops the references; nothing is recycled by hand because a late frame may still be drawing them.
 */
@Composable
internal fun ProvideDjArt(content: @Composable () -> Unit) {
    val resources = LocalContext.current.resources
    val bits by produceState<DjGirlBits?>(null) { value = loadBits(resources) }
    val animate = rememberDjAnimate()
    val animateState = rememberUpdatedState(animate)
    val art = remember(bits) { bits?.let { DjArt(it, animateState) } }
    DjFrames(enabled = animate && art != null) { dt -> art?.let { it.clock.floatValue += dt } }
    CompositionLocalProvider(LocalDjArt provides art, content = content)
}

/** Calls [onFrame] with the seconds since the last call, only while the app is resumed and not covered. Nothing recomposes by itself. */
@Composable
internal fun DjFrames(enabled: Boolean, minStepNanos: Long = 30_000_000L, onFrame: (Float) -> Unit) {
    val obscured = LocalAppContentObscured.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val tick = rememberUpdatedState(onFrame)
    LaunchedEffect(enabled, obscured, lifecycle, minStepNanos) {
        if (!enabled) return@LaunchedEffect
        combine(snapshotFlow { !obscured.value }, lifecycle.currentStateFlow) { free, state ->
            free && state == Lifecycle.State.RESUMED
        }
            .distinctUntilChanged()
            .collectLatest { run ->
                if (!run) return@collectLatest
                var last = -1L
                while (true) {
                    withFrameNanos { now ->
                        if (last < 0L) {
                            last = now
                        } else if (now - last >= minStepNanos) {
                            // a stall counts as a short step, so nothing leaps after a hitch
                            tick.value(((now - last) / 1_000_000_000f).coerceAtMost(0.1f))
                            last = now
                        }
                    }
                    // sleeps out most of the step instead of waking the screen 120 times a second to draw 30
                    delay((minStepNanos / 1_000_000L - 8L).coerceAtLeast(0L))
                }
            }
    }
}

/**
 * The girl, feet on the bottom edge of her box (3:4). [mouthLevel] is read while drawing, never while composing.
 * Her pictures are decorative, so she has no description for TalkBack.
 */
@Composable
internal fun DjGirl(pose: DjPose, mouthLevel: () -> Float, modifier: Modifier = Modifier) {
    val art = LocalDjArt.current
    val level = rememberUpdatedState(mouthLevel)
    Spacer(
        modifier
            .aspectRatio(GirlRatio)
            .drawBehind {
                // the clock is read here and only here: a new frame redraws, it never recomposes
                val a = art ?: return@drawBehind
                val t = a.clock.floatValue
                drawIntoCanvas {
                    a.painter.draw(it.nativeCanvas, size.width, size.height, t, pose, level.value(), a.animate.value, a.bits)
                }
            },
    )
}

/** Her face alone, cut from the still base picture. Fill a square with it. */
@Composable
internal fun DjFace(modifier: Modifier = Modifier, search: Boolean = false) {
    val art = LocalDjArt.current
    Spacer(
        modifier.drawBehind {
            val a = art ?: return@drawBehind
            val target = Rect(0, 0, size.width.toInt(), size.height.toInt())
            drawIntoCanvas { it.nativeCanvas.drawBitmap(if (search) a.bits.search else a.bits.talk, FaceSource, target, FacePaint) }
        },
    )
}

/** One still picture of her at half the size, for the busy home page. No clock, no animation. */
@Composable
internal fun DjStillGirl(modifier: Modifier = Modifier) {
    val resources = LocalContext.current.resources
    val image by produceState<ImageBitmap?>(null) {
        value = withContext(Dispatchers.IO) {
            runCatching { decode(resources, R.drawable.dj_talk_base, sample = 2).asImageBitmap() }.getOrNull()
        }
    }
    Spacer(
        modifier
            .aspectRatio(GirlRatio)
            .drawBehind {
                image?.let { drawImage(it, dstSize = IntSize(size.width.toInt(), size.height.toInt())) }
            },
    )
}

private enum class Mouth { CLOSED, MEDIA, A, O, SMILE }

internal class GirlPainter {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val patch = Paint(Paint.FILTER_BITMAP_FLAG)
    private var to: DjPose? = null
    private var from: DjPose? = null
    private var fadeStart = 0f
    private var smileUntil = 0f
    private var mouth = Mouth.CLOSED
    private var mouthSince = -1f

    fun draw(canvas: Canvas, w: Float, h: Float, t: Float, pose: DjPose, level: Float, animate: Boolean, bits: DjGirlBits) {
        if (pose != to) {
            val old = to
            to = pose
            // talk and idle are the same picture, so only going to or from the search pose fades
            from = if (animate && old != null && (old == DjPose.SEARCH) != (pose == DjPose.SEARCH)) old else null
            fadeStart = t
            if (old == DjPose.SEARCH && pose != DjPose.SEARCH) smileUntil = t + SmileSeconds
        }
        updateMouth(t, pose, level, animate)
        val previous = from
        val fade = if (previous == null) 1f else ((t - fadeStart) / FadeSeconds).coerceIn(0f, 1f)
        if (fade >= 1f) from = null

        val s = min(w / GirlW, h / GirlH)
        canvas.save()
        canvas.translate((w - GirlW * s) / 2f, h - GirlH * s)
        canvas.scale(s, s)
        // the same turn and breath for the base and every patch, pivoting at her feet
        canvas.rotate(sin(t / 0.9f) * 0.003f * RadToDeg, GirlW / 2f, GirlH)
        canvas.scale(1f, 1f + sin(t / 1.1f) * 0.004f, GirlW / 2f, GirlH)
        if (previous != null && fade < 1f) {
            // the old pose leaves in the last stretch, so her other arm doesn't vanish at once
            canvas.saveLayerAlpha(-20f, -20f, GirlW + 20f, GirlH + 20f, (((1f - fade) / 0.4f).coerceAtMost(1f) * 255f).roundToInt())
            drawPose(canvas, previous, t, bits)
            canvas.restore()
            canvas.saveLayerAlpha(-20f, -20f, GirlW + 20f, GirlH + 20f, (fade * 255f).roundToInt())
            drawPose(canvas, pose, t, bits)
            canvas.restore()
        } else {
            drawPose(canvas, pose, t, bits)
        }
        canvas.restore()
    }

    /** changes at most every 110 ms so the mouth doesn't flutter */
    private fun updateMouth(t: Float, pose: DjPose, level: Float, animate: Boolean) {
        val wanted = when {
            pose == DjPose.IDLE -> Mouth.SMILE
            !animate -> Mouth.CLOSED
            t < smileUntil -> Mouth.SMILE
            level < 0.08f -> Mouth.CLOSED
            level < 0.3f -> Mouth.MEDIA
            else -> if (mouth == Mouth.A) Mouth.O else Mouth.A
        }
        if (wanted != mouth && (mouthSince < 0f || t - mouthSince >= MouthStepSeconds)) {
            mouth = wanted
            mouthSince = t
        }
    }

    private fun drawPose(canvas: Canvas, pose: DjPose, t: Float, bits: DjGirlBits) {
        if (pose == DjPose.SEARCH) {
            canvas.drawBitmap(bits.search, 0f, 0f, paint)
            if (t % 1.3f > 0.75f) drawPatch(canvas, bits.searchEyes, 274f, 240f, 1f)
            if (t % 0.65f > 0.4f) drawPatch(canvas, bits.searchHand, 376f, 470f, 1f)
            return
        }
        canvas.drawBitmap(bits.talk, 0f, 0f, paint)
        val mouthPatch = when (mouth) {
            Mouth.CLOSED -> null
            Mouth.MEDIA -> bits.mouthMedia
            Mouth.A -> bits.mouthA
            Mouth.O -> bits.mouthO
            Mouth.SMILE -> bits.mouthSmile
        }
        if (mouthPatch != null) drawPatch(canvas, mouthPatch, 334f, 338f, 1f)
        val into = t % BlinkEvery
        if (into < BlinkFor) {
            drawPatch(canvas, bits.eyesClosed, 274f, 258f, min(1f, 2.2f * sin(PI.toFloat() * into / BlinkFor)))
        }
    }

    private fun drawPatch(canvas: Canvas, bitmap: Bitmap, x: Float, y: Float, alpha: Float) {
        val a = (alpha * 255f).roundToInt()
        if (a <= 0) return
        patch.alpha = a
        canvas.drawBitmap(bitmap, x, y, patch)
    }
}
