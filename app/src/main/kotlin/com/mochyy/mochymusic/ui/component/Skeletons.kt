// Skeletons.kt: what the app shows while something loads. Loading is never a turning circle here, it's a piece with a
// shine crossing it, shaped like what is about to arrive. SkeletonMark goes inside buttons and small gaps, the others fill lists and pages.

package com.mochyy.mochymusic.ui.component

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.pulltorefresh.PullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mochyy.mochymusic.ui.screens.calls.reducedMotion

/** Where the shine is, 0 to 1; it stays in the middle when the phone asks for less motion. */
@Composable
private fun rememberShine(): State<Float> {
    val context = LocalContext.current
    val still = remember(context) { reducedMotion(context) }
    if (still) return remember { mutableFloatStateOf(0.5f) }
    return rememberInfiniteTransition(label = "skeleton")
        .animateFloat(0f, 1f, infiniteRepeatable(tween(1200, easing = LinearEasing), RepeatMode.Restart), label = "shine")
}

private fun shineBrush(color: Color, at: Float, width: Float, base: Float, light: Float): Brush {
    val centre = width * (at * 2f - 0.5f)
    return Brush.horizontalGradient(
        listOf(color.copy(alpha = base), color.copy(alpha = light), color.copy(alpha = base)),
        startX = centre - width * 0.5f,
        endX = centre + width * 0.5f,
    )
}

/** One grey piece of a skeleton. The shine is read only while drawing, so it never recomposes the screen. */
@Composable
private fun Bone(shine: State<Float>, color: Color, corner: Dp, modifier: Modifier) {
    Spacer(
        modifier
            .clip(RoundedCornerShape(corner))
            .drawBehind { drawRect(shineBrush(color, shine.value, size.width, 0.10f, 0.22f)) },
    )
}

/** The small one, for buttons and gaps: a rounded bar. With [progress] (0 to 1) the bar fills up to it. */
@Composable
fun SkeletonMark(
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    progress: (() -> Float)? = null,
) {
    val shine = rememberShine()
    val ink = color.takeOrElse { LocalContentColor.current }
    Spacer(
        modifier
            .defaultMinSize(minWidth = 24.dp, minHeight = 12.dp)
            .semantics {
                progressBarRangeInfo = progress?.let { ProgressBarRangeInfo(it().coerceIn(0f, 1f), 0f..1f) } ?: ProgressBarRangeInfo.Indeterminate
            }
            .drawBehind {
                // in a square gap the bar runs a little past both sides, or it would read as a dot
                val wide = maxOf(size.width, size.height * 1.5f)
                val bar = Size(wide, minOf(size.height * 0.5f, 12.dp.toPx()))
                val top = Offset((size.width - wide) / 2f, (size.height - bar.height) / 2f)
                val round = CornerRadius(bar.height / 2f)
                drawRoundRect(shineBrush(ink, shine.value, size.width, 0.28f, if (progress == null) 0.9f else 0.45f), top, bar, round)
                progress?.let { drawRoundRect(ink, top, bar.copy(width = bar.width * it().coerceIn(0f, 1f)), round) }
            },
    )
}

/** Rows that are on their way: the picture and its two lines of text. */
@Composable
fun SkeletonRows(
    modifier: Modifier = Modifier,
    count: Int = 3,
    color: Color = Color.Unspecified,
) {
    val shine = rememberShine()
    val ink = color.takeOrElse { LocalContentColor.current }
    Column(
        modifier.fillMaxWidth().padding(horizontal = 16.dp).semantics { progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate },
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        repeat(count) { row ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Bone(shine, ink, 12.dp, Modifier.size(52.dp))
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                    Bone(shine, ink, 7.dp, Modifier.fillMaxWidth(if (row % 2 == 0) 0.72f else 0.56f).height(14.dp))
                    Bone(shine, ink, 6.dp, Modifier.fillMaxWidth(if (row % 2 == 0) 0.4f else 0.48f).height(11.dp))
                }
            }
        }
    }
}

/** A paragraph on its way. */
@Composable
fun SkeletonLines(
    modifier: Modifier = Modifier,
    count: Int = 4,
    color: Color = Color.Unspecified,
) {
    val shine = rememberShine()
    val ink = color.takeOrElse { LocalContentColor.current }
    Column(
        modifier.fillMaxWidth().padding(horizontal = 16.dp).semantics { progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate },
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        repeat(count) { line -> Bone(shine, ink, 6.dp, Modifier.fillMaxWidth(if (line == count - 1) 0.55f else 1f - 0.07f * (line % 2)).height(13.dp)) }
    }
}

/** A whole page on its way: the big picture, the title and its line. */
@Composable
fun SkeletonPage(
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
) {
    val shine = rememberShine()
    val ink = color.takeOrElse { LocalContentColor.current }
    Column(
        modifier.fillMaxWidth().padding(horizontal = 24.dp).semantics { progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate },
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Bone(shine, ink, 28.dp, Modifier.fillMaxWidth(0.8f).aspectRatio(1f))
        Spacer(Modifier.height(6.dp))
        Bone(shine, ink, 14.dp, Modifier.fillMaxWidth(0.7f).height(34.dp))
        Bone(shine, ink, 8.dp, Modifier.fillMaxWidth(0.45f).height(16.dp))
    }
}

/** Pull to refresh: a bar that widens with the finger and shines while the page refreshes. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SkeletonPullBar(
    state: PullToRefreshState,
    isRefreshing: Boolean,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
) {
    val visible by remember(state, isRefreshing) { derivedStateOf { isRefreshing || state.distanceFraction > 0f } }
    val pulled = { if (isRefreshing) 1f else state.distanceFraction.coerceIn(0f, 1f) }
    Box(modifier.padding(top = 14.dp).size(width = 120.dp, height = 20.dp), contentAlignment = Alignment.Center) {
        // nothing animates while the finger isn't pulling
        if (visible) {
            SkeletonMark(
                Modifier.size(width = 120.dp, height = 20.dp).graphicsLayer {
                    scaleX = 0.25f + 0.75f * pulled()
                    alpha = pulled()
                },
                color,
            )
        }
    }
}
