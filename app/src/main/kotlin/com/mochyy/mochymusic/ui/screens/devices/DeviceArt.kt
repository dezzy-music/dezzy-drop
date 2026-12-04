// DeviceArt.kt

package com.mochyy.mochymusic.ui.screens.devices

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.mochyy.mochymusic.link.DeviceKind

@Composable
internal fun LinkPicture(modifier: Modifier, scale: Float = 1f, centered: Boolean = true) {
    val body = DeviceArtBody
    val edge = DeviceArtEdge
    val arrow = DeviceArtArrow
    Canvas(modifier) {
        val phone = Size(20.dp.toPx() * scale, 34.dp.toPx() * scale)
        val tv = Size(38.dp.toPx() * scale, 26.dp.toPx() * scale)
        val gap = 34.dp.toPx() * scale
        val total = phone.width + gap + tv.width
        val left = if (centered) (size.width - total) / 2 else 0f
        val middle = size.height / 2
        drawPhone(Offset(left, middle - phone.height / 2), phone, body, edge)
        val tvLeft = left + phone.width + gap
        drawTv(Offset(tvLeft, middle - tv.height / 2 - 2.dp.toPx() * scale), tv, body, edge)
        drawArrow(
            from = Offset(left + phone.width + 7.dp.toPx() * scale, middle),
            to = Offset(tvLeft - 7.dp.toPx() * scale, middle),
            width = 1.5.dp.toPx() * scale.coerceAtLeast(1f),
            dash = 4.dp.toPx() * scale,
            color = arrow,
        )
    }
}

// one device drawn large, the way the device sheet opens: a tv or a computer's screen on its stand, or a phone, tablet or car screen
@Composable
internal fun DevicePicture(kind: DeviceKind, modifier: Modifier) {
    val body = DeviceArtBody
    val edge = DeviceArtEdge
    Canvas(modifier) {
        when (kind) {
            DeviceKind.Tv, DeviceKind.Desktop -> {
                val screen = Size(size.width * 0.8f, size.height * 0.78f)
                drawTv(Offset((size.width - screen.width) / 2, 0f), screen, body, edge)
            }
            DeviceKind.Phone -> {
                val bodySize = Size(size.height * 0.52f, size.height)
                drawPhone(Offset((size.width - bodySize.width) / 2, 0f), bodySize, body, edge)
            }
            DeviceKind.Tablet, DeviceKind.Car -> {
                val bodySize = Size(size.width * 0.7f, size.height * 0.86f)
                drawPhone(Offset((size.width - bodySize.width) / 2, (size.height - bodySize.height) / 2), bodySize, body, edge)
            }
        }
    }
}

private fun DrawScope.drawPhone(topLeft: Offset, body: Size, fill: Color, edge: Color) {
    val corner = CornerRadius(body.width * 0.2f)
    drawRoundRect(fill, topLeft, body, corner)
    drawRoundRect(edge, topLeft, body, corner, style = Stroke(1.2.dp.toPx()))
}

// the screen with its little stand underneath, the stand tucked half behind the screen's edge
private fun DrawScope.drawTv(topLeft: Offset, screen: Size, fill: Color, edge: Color) {
    val stand = Size(screen.width * 0.36f, screen.height * 0.12f)
    val standTop = Offset(topLeft.x + (screen.width - stand.width) / 2, topLeft.y + screen.height - stand.height * 0.2f)
    drawRoundRect(fill, standTop, stand, CornerRadius(stand.height / 2))
    drawRoundRect(edge, standTop, stand, CornerRadius(stand.height / 2), style = Stroke(1.dp.toPx()))
    val corner = CornerRadius(screen.height * 0.16f)
    drawRoundRect(fill, topLeft, screen, corner)
    drawRoundRect(edge, topLeft, screen, corner, style = Stroke(1.2.dp.toPx()))
}

private fun DrawScope.drawArrow(from: Offset, to: Offset, width: Float, dash: Float, color: Color) {
    val head = width * 4f
    drawLine(color, from, Offset(to.x - width, to.y), width, StrokeCap.Round, PathEffect.dashPathEffect(floatArrayOf(dash, dash * 0.8f)))
    drawLine(color, Offset(to.x - head, to.y - head), to, width, StrokeCap.Round)
    drawLine(color, Offset(to.x - head, to.y + head), to, width, StrokeCap.Round)
}
