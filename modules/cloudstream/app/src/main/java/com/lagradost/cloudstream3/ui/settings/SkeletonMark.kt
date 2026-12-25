package com.lagradost.cloudstream3.ui.settings

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/** The loading mark: a bar with a shine crossing it, never a turning circle. With [progress] it fills instead. */
@Composable
fun SkeletonMark(modifier: Modifier = Modifier, color: Color, progress: (() -> Float)? = null) {
    val shine by rememberInfiniteTransition(label = "skeleton").animateFloat(
        initialValue = -0.5f,
        targetValue = 1.5f,
        animationSpec = infiniteRepeatable(tween(1200, easing = LinearEasing)),
        label = "shine",
    )
    Spacer(
        modifier.drawBehind {
            val bar = Size(size.width, minOf(size.height * 0.5f, 12.dp.toPx()))
            val top = Offset(0f, (size.height - bar.height) / 2f)
            val round = CornerRadius(bar.height / 2f)
            drawRoundRect(color.copy(alpha = 0.24f), top, bar, round)
            if (progress != null) {
                val filled = bar.copy(width = bar.width * progress().coerceIn(0f, 1f))
                drawRoundRect(color, top, filled, round)
            } else {
                val middle = size.width * shine
                val reach = size.width * 0.5f
                val brush = Brush.horizontalGradient(
                    listOf(Color.Transparent, color.copy(alpha = 0.7f), Color.Transparent),
                    startX = middle - reach,
                    endX = middle + reach,
                )
                drawRoundRect(brush, top, bar, round)
            }
        },
    )
}
