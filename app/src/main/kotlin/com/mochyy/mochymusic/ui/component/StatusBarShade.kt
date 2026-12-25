package com.mochyy.mochymusic.ui.component

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** keeps what scrolls under the clock and the battery from mixing with them; goes before the scroll in the chain */
fun Modifier.statusBarShade(color: Color, statusTop: Dp): Modifier = drawWithContent {
    drawContent()
    val height = (statusTop + 14.dp).toPx()
    drawRect(
        Brush.verticalGradient(0f to color, 0.7f to color.copy(alpha = 0.92f), 1f to Color.Transparent, endY = height),
        size = Size(size.width, height),
    )
}
