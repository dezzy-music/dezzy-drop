// DjDisc.kt: the vinyl pieces of the DJ pages: the mood dial, the spinning record and the arm whose needle follows the song

package com.mochyy.mochymusic.ui.screens.dj

import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.core.content.res.ResourcesCompat
import coil3.compose.AsyncImage
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.ui.utils.resize
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.roundToInt

private val Moods = DjMood.values().toList()
private const val StepDeg = 33f
private const val StepRad = StepDeg * (PI / 180.0).toFloat()
private val VinylBlack = Color(0xFF0B0B0D)
private val VinylGroove = Color(0xFF1B1A1E)
private val VinylRim = Color(0xFF2C2A30)
private val ArmColor = Color(0xFFF1E7E2)
private val ArmBase = Color(0xFF2A1512)

/** black vinyl with its grooves */
private fun Modifier.vinylGrooves(labelFraction: Float): Modifier = drawWithCache {
    val r = size.minDimension / 2f
    val step = 3.5.dp.toPx()
    val line = Stroke(1.dp.toPx())
    onDrawBehind {
        drawCircle(VinylBlack)
        var g = r - 3.dp.toPx()
        while (g > r * labelFraction) {
            drawCircle(VinylGroove, g, style = line)
            g -= step
        }
        drawCircle(VinylRim, r - 0.5.dp.toPx(), style = line)
    }
}

/** the light that slides over a record and stays still while it spins */
private fun Modifier.vinylSheen(): Modifier = drawWithCache {
    val brush = Brush.sweepGradient(
        0f to Color.Transparent,
        0.06f to Color.Transparent,
        0.11f to Color.White.copy(alpha = 0.13f),
        0.17f to Color.Transparent,
        0.52f to Color.Transparent,
        0.6f to Color.White.copy(alpha = 0.10f),
        0.67f to Color.Transparent,
        1f to Color.Transparent,
    )
    onDrawBehind { drawCircle(brush) }
}

/** A record with the cover as its label (a plain [labelColor] without one). It turns only while [spinning], and loses its colour when [grayscale]. */
@Composable
internal fun DjRecord(
    coverUrl: String?,
    spinning: Boolean,
    modifier: Modifier = Modifier,
    grayscale: Boolean = false,
    labelColor: Color = VinylGroove,
) {
    val angle = remember { mutableFloatStateOf(0f) }
    val animate = rememberDjAnimate()
    DjFrames(enabled = spinning && animate, minStepNanos = 0L) { dt ->
        angle.floatValue = (angle.floatValue + dt * 40f) % 360f
    }
    val filter = remember(grayscale) {
        if (grayscale) ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(DjTints.OfflineSaturation) }) else null
    }
    Box(modifier.aspectRatio(1f)) {
        // the grooves look the same at any angle, so they stay still and only the label turns
        Box(Modifier.fillMaxSize().vinylGrooves(0.5f).vinylSheen())
        Box(Modifier.fillMaxSize().graphicsLayer { rotationZ = angle.floatValue }) {
            Box(Modifier.fillMaxSize(0.5f).align(Alignment.Center).clip(CircleShape).background(labelColor)) {
                if (coverUrl != null) {
                    AsyncImage(
                        model = coverUrl.resize(512, 512),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        colorFilter = filter,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
            Box(Modifier.fillMaxSize(0.036f).align(Alignment.Center).clip(CircleShape).background(VinylBlack))
        }
    }
}

/**
 * The record peeking in from the right, with the arm whose needle moves in toward the label as the song goes on.
 * [progress] (0 to 1) is read only while drawing, a few times a second.
 */
@Composable
internal fun DjDeck(
    coverUrl: String?,
    spinning: Boolean,
    progress: () -> Float,
    modifier: Modifier = Modifier,
    grayscale: Boolean = false,
) {
    val beat = remember { mutableFloatStateOf(0f) }
    DjFrames(enabled = true, minStepNanos = 250_000_000L) { dt -> beat.floatValue += dt }
    BoxWithConstraints(modifier.aspectRatio(1f / 1.14f).clipToBounds()) {
        val diameter = maxWidth * 1.1f
        DjRecord(
            coverUrl = coverUrl,
            spinning = spinning,
            grayscale = grayscale,
            modifier = Modifier
                .wrapContentSize(Alignment.TopStart, unbounded = true)
                .offset(x = maxWidth * 0.77f - diameter / 2, y = maxHeight * 0.53f - diameter / 2)
                .size(diameter),
        )
        Box(
            Modifier.fillMaxSize().drawBehind {
                beat.floatValue
                val w = size.width
                val centre = Offset(w * 0.77f, size.height * 0.53f)
                val r = w * 0.55f
                val reach = r * (0.97f - 0.42f * progress().coerceIn(0f, 1f))
                val tip = Offset(centre.x - reach * 0.896f, centre.y + reach * 0.442f)
                val pivot = Offset(w * 0.10f, size.height * 0.2f)
                val along = tip - pivot
                val len = hypot(along.x, along.y).coerceAtLeast(1f)
                val head = tip + Offset(along.x / len, along.y / len) * 22.dp.toPx()
                drawLine(ArmColor, pivot, tip, strokeWidth = 7.dp.toPx(), cap = StrokeCap.Round)
                drawLine(ArmColor, tip, head, strokeWidth = 16.dp.toPx(), cap = StrokeCap.Round)
                drawCircle(ArmBase, 23.dp.toPx(), pivot)
                drawCircle(ArmColor, 10.dp.toPx(), pivot)
            },
        )
    }
}

/**
 * The mood dial: a big record peeking from the bottom with the moods written along its edge.
 * Drag it round (it snaps and keeps a little momentum) or tap a mood; the centre button starts.
 */
@Composable
internal fun DjDial(
    selected: Int,
    onSelect: (Int) -> Unit,
    buttonColor: State<Color>,
    startDescription: String,
    onStart: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val last = Moods.lastIndex
    val labels = Moods.map { stringResource(it.label) }
    val dialDescription = stringResource(R.string.dj_dial_cd)
    val pos = remember { Animatable(selected.toFloat()) }
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val latestSelect = rememberUpdatedState(onSelect)
    val diameter = remember { mutableFloatStateOf(1f) }
    val context = LocalContext.current
    val bold = remember { runCatching { ResourcesCompat.getFont(context, R.font.inter_bold) }.getOrNull() }
    val semi = remember { runCatching { ResourcesCompat.getFont(context, R.font.inter_semibold) }.getOrNull() }
    val paint = remember { Paint(Paint.ANTI_ALIAS_FLAG) }
    val arrow = remember { Path() }

    LaunchedEffect(Unit) {
        var first = true
        snapshotFlow { pos.value.roundToInt().coerceIn(0, last) }.distinctUntilChanged().collect {
            if (!first) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            first = false
            latestSelect.value(it)
        }
    }
    fun goTo(index: Int) {
        scope.launch { pos.animateTo(index.toFloat(), spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessLow)) }
    }

    Box(
        modifier
            .aspectRatio(1f)
            .onSizeChanged { diameter.floatValue = it.width.toFloat() }
            .semantics {
                role = Role.DropdownList
                contentDescription = dialDescription
                stateDescription = labels[selected.coerceIn(0, last)]
                customActions = labels.mapIndexed { i, label ->
                    CustomAccessibilityAction(label) {
                        goTo(i)
                        true
                    }
                }
            }
            .draggable(
                orientation = Orientation.Horizontal,
                state = rememberDraggableState { dx ->
                    // one drag pixel moves the edge by one pixel, whatever the size of the disc
                    val perPixel = 1f / (diameter.floatValue * 0.381f * StepRad)
                    scope.launch { pos.snapTo((pos.value - dx * perPixel).coerceIn(-0.4f, last + 0.4f)) }
                },
                onDragStopped = { velocity ->
                    val perPixel = 1f / (diameter.floatValue * 0.381f * StepRad)
                    val target = (pos.value - velocity * perPixel * 0.18f).roundToInt().coerceIn(0, last)
                    goTo(target)
                },
            )
            .pointerInput(Unit) {
                detectTapGestures { tap ->
                    val dx = tap.x - size.width / 2f
                    val dy = tap.y - size.height / 2f
                    val ring = size.width * 0.381f
                    val distance = hypot(dx, dy)
                    if (distance < ring * 0.78f || distance > ring * 1.14f) return@detectTapGestures
                    val angle = Math.toDegrees(atan2(dx, -dy).toDouble()).toFloat()
                    val index = Moods.indices.minByOrNull { abs((it - pos.value) * StepDeg - angle) } ?: return@detectTapGestures
                    if (abs((index - pos.value) * StepDeg - angle) < StepDeg / 2f) goTo(index)
                }
            }
            .vinylGrooves(0.3f)
            .vinylSheen()
            .drawBehind {
                val cx = size.width / 2f
                val cy = size.height / 2f
                val ring = size.width * 0.381f
                val arc = Path().apply { addArc(RectF(cx - ring, cy - ring, cx + ring, cy + ring), 270f - 30f, 60f) }
                val arcLength = ring * 60f * (PI / 180f).toFloat()
                drawIntoCanvas { canvas ->
                    val nc = canvas.nativeCanvas
                    val p = pos.value
                    Moods.forEachIndexed { i, _ ->
                        val d = i - p
                        val angle = d * StepDeg
                        if (abs(angle) > 85f) return@forEachIndexed
                        val near = (1f - abs(d)).coerceIn(0f, 1f)
                        paint.typeface = if (near > 0.5f) bold else semi
                        paint.textSize = (17f + 5f * near) * density * fontScale.coerceAtMost(1.15f)
                        paint.color = android.graphics.Color.argb((255 * (0.72f + 0.28f * near)).roundToInt(), 255, 255, 255)
                        val width = paint.measureText(labels[i])
                        nc.save()
                        nc.rotate(angle, cx, cy)
                        nc.drawTextOnPath(labels[i], arc, arcLength / 2f - width / 2f, 0f, paint)
                        nc.restore()
                    }
                    paint.color = android.graphics.Color.WHITE
                    arrow.rewind()
                    val top = cy - ring + 16.dp.toPx()
                    arrow.moveTo(cx, top)
                    arrow.lineTo(cx - 7.dp.toPx(), top + 12.dp.toPx())
                    arrow.lineTo(cx + 7.dp.toPx(), top + 12.dp.toPx())
                    arrow.close()
                    nc.drawPath(arrow, paint)
                }
            },
    ) {
        Box(
            Modifier
                .fillMaxSize(0.28f)
                .align(Alignment.Center)
                .clip(CircleShape)
                .drawBehind { drawCircle(buttonColor.value) }
                .semantics { contentDescription = startDescription }
                .clickable(role = Role.Button, onClick = onStart),
            contentAlignment = Alignment.Center,
        ) {
            Image(
                painterResource(R.drawable.play),
                contentDescription = null,
                colorFilter = ColorFilter.tint(DjTints.ButtonInk),
                modifier = Modifier.fillMaxSize(0.45f),
            )
        }
    }
}
