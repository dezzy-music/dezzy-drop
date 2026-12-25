// TimeMachineRuler.kt: the ruler of the Time machine. Every tick is a day (or, in the whole-year ruler, a month) and its height is how
// much was listened to then. It slides with the finger, settles on a month (or year) with a spring and ticks a haptic on each one. It is
// all one drawing: the position is only read while drawing, so dragging recomposes nothing.

package com.mochyy.mochymusic.ui.screens.timemachine

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mochyy.mochymusic.ui.screens.social.socialTextStyle
import com.mochyy.mochymusic.ui.screens.songdna.dnaReduced
import kotlinx.coroutines.launch
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

/** One block of the ruler: its [label], the [heights] of its ticks (0 to 1) and whether there is music in it ([enabled]). */
internal class RulerItem(val label: String, val heights: List<Float>, val enabled: Boolean)

/**
 * @param count how many blocks the ruler has; block [maxItem] is the last one that can be reached (nothing in the future)
 * @param selected the block in the middle; the ruler goes there by itself when this changes from outside
 * @param onSelected the finger moved the ruler onto another block
 * @param onTap a block was tapped (the ruler has already gone to it)
 * @param cacheKey changes when the labels change (the mode), so the measured labels are made again
 * @param interactive false for a ruler that is only shown (the empty year)
 * @param ink the colour of the faded marks and labels (white on the dark screens)
 */
@Composable
internal fun TimeMachineRuler(
    count: Int,
    selected: Int,
    onSelected: (Int) -> Unit,
    onTap: (Int) -> Unit,
    item: (Int) -> RulerItem,
    accent: Color,
    itemWidth: Dp,
    description: String,
    previousLabel: String,
    nextLabel: String,
    cacheKey: Any,
    modifier: Modifier = Modifier,
    barWidth: Dp = 2.4.dp,
    height: Dp = 150.dp,
    maxItem: Int = count - 1,
    interactive: Boolean = true,
    ink: Color = Color.White,
) {
    val reduced = dnaReduced()
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val itemPx = with(LocalDensity.current) { itemWidth.toPx() }
    val last = maxItem.coerceIn(0, (count - 1).coerceAtLeast(0))
    val pos = remember { Animatable(selected.coerceIn(0, last).toFloat()) }
    val spec: AnimationSpec<Float> = if (reduced) snap() else spring(dampingRatio = 0.82f, stiffness = 260f)
    val currentSelected = rememberUpdatedState(onSelected)
    val currentTap = rememberUpdatedState(onTap)
    val currentItem = rememberUpdatedState(item)
    val accentNow = rememberUpdatedState(accent)
    val inkNow = rememberUpdatedState(ink)
    // true while a finger (or a tap) is moving the ruler: then the ruler leads and the screen follows, not the other way round
    val driven = remember { BooleanArray(1) }
    val measurer = rememberTextMeasurer()
    val labels = remember(cacheKey) { HashMap<Int, TextLayoutResult>() }
    val labelStyle = remember { socialTextStyle(13, FontWeight.Bold) }

    LaunchedEffect(last) { pos.updateBounds(0f, last.toFloat()) }
    LaunchedEffect(selected) {
        if (!driven[0] && pos.value.roundToInt() != selected) pos.animateTo(selected.coerceIn(0, last).toFloat(), spec)
    }
    val notified = remember { mutableIntStateOf(selected) }
    LaunchedEffect(Unit) {
        snapshotFlow { pos.value.roundToInt() }.collect { i ->
            if (i != notified.intValue) {
                notified.intValue = i
                if (driven[0]) {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    currentSelected.value(i)
                }
            }
        }
    }

    fun glideTo(target: Int) {
        scope.launch {
            driven[0] = true
            pos.animateTo(target.coerceIn(0, last).toFloat(), spec)
            driven[0] = false
        }
    }

    val dragState = rememberDraggableState { delta -> scope.launch { pos.snapTo(pos.value - delta / itemPx) } }
    val move = if (interactive) {
        Modifier
            .draggable(
                state = dragState,
                orientation = Orientation.Horizontal,
                onDragStarted = {
                    driven[0] = true
                    pos.stop()
                },
                onDragStopped = { velocity ->
                    val target = (pos.value - velocity / itemPx * 0.22f).roundToInt().coerceIn(0, last)
                    pos.animateTo(target.toFloat(), spec)
                    driven[0] = false
                },
            )
            .pointerInput(last, itemPx) {
                detectTapGestures { at ->
                    val i = (pos.value + (at.x - size.width / 2f) / itemPx).roundToInt()
                    if (i in 0..last) {
                        scope.launch {
                            driven[0] = true
                            pos.animateTo(i.toFloat(), spec)
                            driven[0] = false
                            currentTap.value(i)
                        }
                    }
                }
            }
    } else {
        Modifier
    }

    Spacer(
        modifier
            .fillMaxWidth()
            .height(height)
            .then(move)
            .semantics {
                contentDescription = description
                if (interactive) {
                    customActions = listOf(
                        CustomAccessibilityAction(previousLabel) {
                            glideTo(pos.value.roundToInt() - 1)
                            true
                        },
                        CustomAccessibilityAction(nextLabel) {
                            glideTo(pos.value.roundToInt() + 1)
                            true
                        },
                    )
                }
            }
            // faded out at both edges, so the marks seem to come from far away
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawBehind {
                val w = size.width
                val cx = w / 2f
                val base = size.height * 0.68f
                val maxBar = size.height * 0.6f
                val minBar = 8.dp.toPx()
                val flat = 4.dp.toPx()
                val bw = barWidth.toPx()
                val pad = 7.dp.toPx()
                val p = pos.value
                val sel = p.roundToInt()
                val firstShown = floor(p - cx / itemPx - 1f).toInt().coerceAtLeast(0)
                val lastShown = ceil(p + cx / itemPx + 1f).toInt().coerceAtMost(last)
                val color = accentNow.value
                for (i in firstShown..lastShown) {
                    val block = currentItem.value(i)
                    val x0 = cx - itemPx / 2f + (i - p) * itemPx
                    val n = block.heights.size.coerceAtLeast(1)
                    val step = (itemPx - pad * 2f) / n
                    val chosen = i == sel
                    for (k in 0 until block.heights.size) {
                        val x = x0 + pad + (k + 0.5f) * step
                        val h = if (block.enabled) minBar + block.heights[k] * (maxBar - minBar) else flat
                        val c = when {
                            chosen && block.enabled -> color
                            chosen -> inkNow.value.copy(alpha = 0.3f)
                            block.enabled -> inkNow.value.copy(alpha = 0.34f)
                            else -> inkNow.value.copy(alpha = 0.14f)
                        }
                        drawRoundRect(c, Offset(x - bw / 2f, base - h), Size(bw, h), CornerRadius(bw / 2f))
                    }
                    drawRect(
                        inkNow.value.copy(alpha = if (block.enabled) 0.55f else 0.2f),
                        Offset(x0 + pad - 0.6.dp.toPx(), base + 8.dp.toPx()),
                        Size(1.2.dp.toPx(), 9.dp.toPx()),
                    )
                    if (chosen) {
                        drawRoundRect(
                            if (block.enabled) color else inkNow.value.copy(alpha = 0.3f),
                            Offset(x0 + pad, base + 8.dp.toPx()),
                            Size(itemPx - pad * 2f, 4.dp.toPx()),
                            CornerRadius(2.dp.toPx()),
                        )
                    }
                    val text = labels.getOrPut(i) { measurer.measure(block.label, labelStyle, softWrap = false, maxLines = 1) }
                    val lx = x0 + pad
                    if (lx >= 8.dp.toPx() && lx + text.size.width <= w - 8.dp.toPx()) {
                        drawText(
                            text,
                            color = inkNow.value,
                            topLeft = Offset(lx, base + 24.dp.toPx()),
                            alpha = if (chosen) 1f else if (block.enabled) 0.55f else 0.28f,
                        )
                    }
                }
                drawRect(
                    Brush.horizontalGradient(
                        0f to Color.Transparent,
                        (46.dp.toPx() / w) to Color.Black,
                        (1f - 46.dp.toPx() / w) to Color.Black,
                        1f to Color.Transparent,
                    ),
                    blendMode = BlendMode.DstIn,
                )
            },
    )
}
