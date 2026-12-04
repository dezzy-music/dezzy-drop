// ConnectDeviceArt.kt: a device drawn as the real object (monitor, laptop, phone, tablet, tv) with its cover on the screen

package com.mochyy.mochymusic.ui.screens.connect

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import com.mochyy.mochymusic.connect.DeviceForm
import com.mochyy.mochymusic.connect.DezzyConnect
import com.mochyy.mochymusic.ui.screens.listentogether.CoverFill

private val VideoId = Regex("^[A-Za-z0-9_-]{11}$")

/** the cover another device has on: its video id is checked before it becomes part of a url */
fun connectCoverUrl(now: DezzyConnect.Now?): String? =
    now?.id?.takeIf { VideoId.matches(it) }?.let { "https://i.ytimg.com/vi/$it/hqdefault.jpg" }

/** all sizes are fractions of the width: total height, and the screen's left, top, width, height and corner */
private class Geo(val h: Float, val sx: Float, val sy: Float, val sw: Float, val sh: Float, val r: Float)

private fun geo(form: DeviceForm) = when (form) {
    DeviceForm.Desktop -> Geo(0.715f, 0.022f, 0.022f, 0.956f, 0.556f, 0.04f)
    DeviceForm.Laptop -> Geo(0.66f, 0.12f, 0.02f, 0.76f, 0.52f, 0.03f)
    DeviceForm.Phone -> Geo(2.05f, 0.05f, 0.05f, 0.9f, 1.95f, 0.17f)
    DeviceForm.Tablet -> Geo(1.333f, 0.05f, 0.05f, 0.9f, 1.233f, 0.04f)
    DeviceForm.Tv -> Geo(0.62f, 0.012f, 0.012f, 0.976f, 0.536f, 0.015f)
}

private val Bezel = Color(0xFF0B0B0C)
private val StandDark = Color(0xFF3A3A3E)
private val StandLight = Color(0xFF77777C)

/**
 * Draws the device. A laptop is always a screen over a keyboard base, never a monitor.
 * [dimmed] is for the ones asleep; [lit] is the soft glow of the one that is playing; [screen] is drawn on its screen.
 */
@Composable
fun ConnectDeviceArt(
    form: DeviceForm,
    coverUrl: String?,
    width: Dp,
    modifier: Modifier = Modifier,
    dimmed: Boolean = false,
    lit: Boolean = false,
    screen: (@Composable BoxScope.() -> Unit)? = null,
) {
    val g = geo(form)
    Box(
        modifier
            .width(width)
            .height(width * g.h)
            .alpha(if (dimmed) 0.6f else 1f)
            .drawBehind { drawBody(form, lit) },
    ) {
        val shape = RoundedCornerShape(width * g.r)
        val fill = Modifier
            .offset(x = width * g.sx, y = width * g.sy)
            .size(width * g.sw, width * g.sh)
            .clip(shape)
        if (coverUrl != null) {
            CoverFill(coverUrl, fill)
        } else {
            Box(fill.background(Brush.verticalGradient(listOf(Color(0xFF2A2A2E), Color(0xFF19191B)))))
        }
        // something drawn on the screen itself (a code, a QR), over the cover
        if (screen != null) Box(fill, contentAlignment = Alignment.Center, content = screen)
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawBody(form: DeviceForm, lit: Boolean) {
    val w = size.width
    if (lit) {
        drawCircle(
            Brush.radialGradient(listOf(Color(0x66FF825A), Color.Transparent), center = center, radius = maxOf(size.width, size.height) * 0.8f),
            radius = maxOf(size.width, size.height) * 0.8f,
        )
    }
    val outline = Color.White.copy(alpha = 0.3f)
    fun bezel(x: Float, y: Float, bw: Float, bh: Float, r: Float) {
        drawRoundRect(Bezel, Offset(x, y), Size(bw, bh), CornerRadius(r))
        drawRoundRect(outline, Offset(x, y), Size(bw, bh), CornerRadius(r), style = Stroke(1f))
    }
    when (form) {
        DeviceForm.Desktop -> {
            drawRect(StandDark, Offset(w * 0.41f, w * 0.6f), Size(w * 0.18f, w * 0.11f))
            drawRoundRect(StandLight, Offset(w * 0.31f, w * 0.69f), Size(w * 0.38f, w * 0.025f + 1f), CornerRadius(9f))
            bezel(0f, 0f, w, w * 0.6f, w * 0.06f)
        }
        DeviceForm.Laptop -> {
            val top = w * 0.56f
            val base = Path().apply {
                moveTo(w * 0.1f, top); lineTo(w * 0.9f, top); lineTo(w, top + w * 0.072f)
                lineTo(w * 0.98f, top + w * 0.1f); lineTo(w * 0.02f, top + w * 0.1f); lineTo(0f, top + w * 0.072f); close()
            }
            drawPath(base, Brush.verticalGradient(listOf(Color(0xFFC9C9CE), StandLight), startY = top, endY = top + w * 0.1f))
            drawRoundRect(Color(0xFF55555A), Offset(w * 0.4f, top + w * 0.04f), Size(w * 0.2f, w * 0.03f), CornerRadius(2f))
            bezel(w * 0.1f, 0f, w * 0.8f, top, w * 0.05f)
        }
        DeviceForm.Phone -> bezel(0f, 0f, w, w * 2.05f, w * 0.22f)
        DeviceForm.Tablet -> bezel(0f, 0f, w, w * 1.333f, w * 0.07f)
        DeviceForm.Tv -> {
            drawRect(StandDark, Offset(w * 0.18f, w * 0.56f), Size(w * 0.06f, w * 0.06f))
            drawRect(StandDark, Offset(w * 0.76f, w * 0.56f), Size(w * 0.06f, w * 0.06f))
            bezel(0f, 0f, w, w * 0.56f, w * 0.02f)
        }
    }
}

/** the drawn height over the drawn width, so a screen can reserve room for the picture */
fun deviceArtRatio(form: DeviceForm): Float = geo(form).h
