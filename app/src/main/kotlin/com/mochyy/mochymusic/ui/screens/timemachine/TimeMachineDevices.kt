// TimeMachineDevices.kt: the six devices (vinyl, cassette, CD, MP3 player, smartphone, speaker) and the rings of the ruler, all drawn with
// Canvas paths and gradients (no images). The light always comes from the top left; every device is tinted with the colour of the cover.

package com.mochyy.mochymusic.ui.screens.timemachine

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import com.mochyy.mochymusic.ui.screens.social.socialTextStyle
import com.mochyy.mochymusic.timemachine.TimeMachineRules.Era
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

private fun Color.dark(f: Float): Color = lerp(this, Color.Black, f)
private fun Color.light(f: Float): Color = lerp(this, Color.White, f)

/** The grey a device takes when the year has no music of yours. */
internal val TmGrey = Color(0xFF8D8D92)

/**
 * The device of [era], centred in whatever box it gets, with a soft glow of [tint] behind it. Decoration only: the caller gives it a
 * spoken name, so it is hidden from TalkBack unless [description] is given.
 */
@Composable
internal fun TimeMachineDevice(era: Era, tint: Color, modifier: Modifier = Modifier, glow: Float = 0.45f, description: String? = null) {
    val measurer = rememberTextMeasurer()
    val semantic = if (description != null) modifier.clearAndSetSemantics { contentDescription = description } else modifier.clearAndSetSemantics { }
    Canvas(semantic) {
        val u = min(size.width, size.height)
        if (glow > 0f) {
            drawCircle(Brush.radialGradient(listOf(tint.copy(alpha = glow), Color.Transparent), center, u * 0.72f), u * 0.72f, center)
        }
        when (era) {
            Era.VINYL -> vinyl(u, tint)
            Era.CASSETTE -> cassette(u, tint)
            Era.CD -> compactDisc(u, tint)
            Era.MP3 -> mp3Player(u, tint)
            Era.PHONE -> smartphone(u, tint, measurer)
            Era.SPEAKER -> speaker(u, tint)
        }
    }
}

/** A soft dark oval on the floor under a device. */
private fun DrawScope.floorShadow(cx: Float, y: Float, w: Float, h: Float, alpha: Float = 0.5f) {
    scale(1f, h / w, pivot = Offset(cx, y)) {
        drawCircle(Brush.radialGradient(listOf(Color.Black.copy(alpha = alpha), Color.Transparent), Offset(cx, y), w / 2f), w / 2f, Offset(cx, y))
    }
}

private fun DrawScope.vinyl(u: Float, tint: Color) {
    val cx = center.x
    val cy = center.y
    val pw = u * 0.96f
    val ph = u * 0.6f
    val px = cx - pw / 2f
    val py = cy - ph / 2f - u * 0.03f
    val depth = u * 0.1f
    val corner = CornerRadius(u * 0.07f)
    floorShadow(cx, py + ph + depth + u * 0.02f, pw * 1.02f, u * 0.14f)
    // the plinth: a darker side under the lit top
    drawRoundRect(tint.dark(0.72f), Offset(px, py + depth), Size(pw, ph), corner)
    drawRoundRect(
        Brush.linearGradient(listOf(tint.dark(0.18f), tint.dark(0.5f)), Offset(px, py), Offset(px + pw, py + ph)),
        Offset(px, py),
        Size(pw, ph),
        corner,
    )
    drawRoundRect(Color.White.copy(alpha = 0.28f), Offset(px, py), Size(pw, ph), corner, style = Stroke(u * 0.006f))
    // the record
    val rc = Offset(px + pw * 0.4f, py + ph * 0.52f)
    val rw = u * 0.6f
    val rh = rw * 0.78f
    drawOval(Color(0xFF2A2A2E), Offset(rc.x - rw / 2f - u * 0.012f, rc.y - rh / 2f + u * 0.016f), Size(rw + u * 0.024f, rh + u * 0.012f))
    drawOval(Color(0xFF0B0B0D), Offset(rc.x - rw / 2f, rc.y - rh / 2f), Size(rw, rh))
    for (k in 1..5) {
        val f = 1f - k * 0.12f
        drawOval(Color.White.copy(alpha = 0.07f), Offset(rc.x - rw * f / 2f, rc.y - rh * f / 2f), Size(rw * f, rh * f), style = Stroke(u * 0.003f))
    }
    drawOval(
        Brush.sweepGradient(
            0f to Color.Transparent, 0.1f to Color.White.copy(alpha = 0.26f), 0.24f to Color.Transparent,
            0.58f to Color.Transparent, 0.7f to Color.White.copy(alpha = 0.2f), 0.84f to Color.Transparent, 1f to Color.Transparent,
            center = rc,
        ),
        Offset(rc.x - rw / 2f, rc.y - rh / 2f),
        Size(rw, rh),
    )
    val lw = rw * 0.34f
    val lh = rh * 0.34f
    drawOval(Brush.linearGradient(listOf(tint.light(0.25f), tint.dark(0.25f)), Offset(rc.x - lw / 2f, rc.y - lh / 2f), Offset(rc.x + lw / 2f, rc.y + lh / 2f)), Offset(rc.x - lw / 2f, rc.y - lh / 2f), Size(lw, lh))
    drawOval(Color(0xFFEDEDF0), Offset(rc.x - u * 0.012f, rc.y - u * 0.01f), Size(u * 0.024f, u * 0.02f))
    // the tonearm
    val pivot = Offset(px + pw * 0.9f, py + ph * 0.2f)
    val tip = Offset(rc.x + rw * 0.26f, rc.y - rh * 0.02f)
    drawLine(Color.Black.copy(alpha = 0.35f), pivot + Offset(u * 0.006f, u * 0.014f), tip + Offset(u * 0.006f, u * 0.014f), u * 0.02f, StrokeCap.Round)
    drawLine(Brush.linearGradient(listOf(Color(0xFFF2F3F6), Color(0xFF8E939E)), pivot, tip), pivot, tip, u * 0.02f, StrokeCap.Round)
    drawLine(Color(0xFF1A1A1E), tip, tip + Offset(-u * 0.035f, u * 0.015f), u * 0.034f, StrokeCap.Round)
    drawCircle(Brush.radialGradient(listOf(Color(0xFFF6F7FA), Color(0xFF7D828D)), pivot - Offset(u * 0.01f, u * 0.01f), u * 0.06f), u * 0.05f, pivot)
    // two buttons on the front
    drawCircle(Color.White.copy(alpha = 0.85f), u * 0.022f, Offset(px + pw * 0.07f, py + ph * 0.88f))
    drawCircle(Color.White.copy(alpha = 0.85f), u * 0.022f, Offset(px + pw * 0.14f, py + ph * 0.88f))
}

private fun DrawScope.cassette(u: Float, tint: Color) {
    val cx = center.x
    val cy = center.y
    floorShadow(cx, cy + u * 0.36f, u * 0.9f, u * 0.12f, 0.4f)
    rotate(-9f, Offset(cx, cy)) {
        val w = u * 0.96f
        val h = w * 0.64f
        val tl = Offset(cx - w / 2f, cy - h / 2f - u * 0.02f)
        val corner = CornerRadius(w * 0.05f)
        drawRoundRect(tint.dark(0.7f), tl + Offset(0f, u * 0.03f), Size(w, h), corner)
        drawRoundRect(Brush.linearGradient(listOf(tint.light(0.22f), tint.dark(0.38f)), tl, tl + Offset(w, h)), tl, Size(w, h), corner)
        // the label
        val lt = tl + Offset(w * 0.07f, h * 0.09f)
        drawRoundRect(Color(0xFFF2E8D6), lt, Size(w * 0.86f, h * 0.54f), CornerRadius(w * 0.03f))
        drawRect(tint.dark(0.05f), lt + Offset(0f, h * 0.035f), Size(w * 0.86f, h * 0.065f))
        drawRoundRect(tint.dark(0.2f), lt + Offset(w * 0.03f, h * 0.025f), Size(w * 0.07f, w * 0.07f), CornerRadius(w * 0.012f))
        // the window with its two reels
        val wt = tl + Offset(w * 0.26f, h * 0.27f)
        val wh = h * 0.25f
        drawRoundRect(Color(0xFF1A1214), wt, Size(w * 0.48f, wh), CornerRadius(wh / 2f))
        for (dx in listOf(-0.115f, 0.115f)) {
            val c = Offset(cx + w * dx, wt.y + wh / 2f)
            drawCircle(Color(0xFFE8E8EE), wh * 0.38f, c)
            drawCircle(Color(0xFF1A1214), wh * 0.15f, c)
            for (s in 0 until 6) {
                val a = s * PI.toFloat() / 3f
                drawLine(Color(0xFF1A1214), c, c + Offset(cos(a), sin(a)) * (wh * 0.3f), u * 0.006f)
            }
        }
        // the lower part with its holes
        val low = Path().apply {
            moveTo(cx - w * 0.3f, tl.y + h * 0.68f)
            lineTo(cx + w * 0.3f, tl.y + h * 0.68f)
            lineTo(cx + w * 0.37f, tl.y + h)
            lineTo(cx - w * 0.37f, tl.y + h)
            close()
        }
        drawPath(low, tint.dark(0.6f))
        for (dx in listOf(-0.17f, -0.02f, 0.13f)) {
            drawRoundRect(Color(0xFF140D0F), Offset(cx + w * dx, tl.y + h * 0.8f), Size(w * 0.05f, h * 0.1f), CornerRadius(w * 0.01f))
        }
        for (dx in listOf(-0.44f, 0.44f)) {
            drawCircle(tint.dark(0.6f), u * 0.012f, Offset(cx + w * dx, tl.y + h * 0.09f))
            drawCircle(tint.dark(0.6f), u * 0.012f, Offset(cx + w * dx, tl.y + h * 0.91f))
        }
        drawRoundRect(Color.White.copy(alpha = 0.2f), tl + Offset(w * 0.03f, h * 0.02f), Size(w * 0.94f, h * 0.03f), CornerRadius(h * 0.015f))
    }
}

private fun DrawScope.compactDisc(u: Float, tint: Color) {
    val cx = center.x
    val cy = center.y
    // the case behind
    val cs = u * 0.66f
    val ctl = Offset(cx - u * 0.47f, cy - u * 0.42f)
    drawRoundRect(Color.Black.copy(alpha = 0.3f), ctl + Offset(u * 0.02f, u * 0.025f), Size(cs, cs), CornerRadius(u * 0.03f))
    drawRoundRect(Brush.linearGradient(listOf(tint.light(0.25f), tint.dark(0.45f)), ctl, ctl + Offset(cs, cs)), ctl, Size(cs, cs), CornerRadius(u * 0.03f))
    val art = ctl + Offset(cs * 0.07f, cs * 0.07f)
    drawRoundRect(Brush.verticalGradient(listOf(tint.light(0.1f), tint.dark(0.6f)), art.y, art.y + cs * 0.86f), art, Size(cs * 0.86f, cs * 0.86f), CornerRadius(u * 0.012f))
    drawCircle(tint.light(0.5f).copy(alpha = 0.75f), cs * 0.2f, art + Offset(cs * 0.43f, cs * 0.4f))
    for (k in 0 until 5) {
        drawRect(Color.Black.copy(alpha = 0.3f), art + Offset(0f, cs * (0.46f + k * 0.055f)), Size(cs * 0.86f, cs * 0.02f))
    }
    drawRoundRect(Brush.linearGradient(listOf(Color.White.copy(alpha = 0.34f), Color.Transparent), ctl, ctl + Offset(cs * 0.6f, cs * 0.6f)), ctl, Size(cs, cs), CornerRadius(u * 0.03f))
    // the disc in front
    val dc = Offset(cx + u * 0.12f, cy + u * 0.1f)
    val r = u * 0.34f
    floorShadow(dc.x, dc.y + r * 0.95f, r * 2.1f, u * 0.1f, 0.45f)
    drawCircle(
        Brush.sweepGradient(
            0f to Color(0xFFE6E9F2), 0.2f to Color(0xFF9BD6E8), 0.4f to Color(0xFFF2C6E8), 0.6f to Color(0xFFFFE9B8),
            0.8f to Color(0xFFD2F0E0), 1f to Color(0xFFE6E9F2), center = dc,
        ),
        r,
        dc,
    )
    drawCircle(
        Brush.sweepGradient(
            0f to Color.Transparent, 0.08f to Color.White.copy(alpha = 0.55f), 0.18f to Color.Transparent,
            0.5f to Color.Transparent, 0.58f to Color.White.copy(alpha = 0.45f), 0.68f to Color.Transparent, 1f to Color.Transparent, center = dc,
        ),
        r,
        dc,
    )
    drawCircle(Color.White.copy(alpha = 0.4f), r * 0.34f, dc)
    drawCircle(Color(0xFF3C3F48), r * 0.12f, dc)
    drawCircle(Color.White.copy(alpha = 0.6f), r * 0.12f, dc, style = Stroke(u * 0.004f))
    drawCircle(Color.White.copy(alpha = 0.55f), r, dc, style = Stroke(u * 0.005f))
}

private fun DrawScope.mp3Player(u: Float, tint: Color) {
    val cx = center.x
    val top = center.y - u * 0.5f
    floorShadow(cx + u * 0.02f, center.y + u * 0.45f, u * 0.55f, u * 0.08f, 0.4f)
    rotate(8f, Offset(cx, center.y - u * 0.1f)) {
        val w = u * 0.5f
        val h = u * 0.78f
        val tl = Offset(cx - w / 2f, top)
        val corner = CornerRadius(w * 0.17f)
        drawRoundRect(tint.dark(0.6f), tl + Offset(u * 0.018f, u * 0.02f), Size(w, h), corner)
        drawRoundRect(Brush.linearGradient(listOf(tint.light(0.38f), tint.dark(0.12f)), tl, tl + Offset(w, h)), tl, Size(w, h), corner)
        drawRoundRect(Color.White.copy(alpha = 0.35f), tl, Size(w, h), corner, style = Stroke(u * 0.005f))
        // the screen
        val st = tl + Offset(w * 0.1f, h * 0.06f)
        val ss = Size(w * 0.8f, h * 0.3f)
        drawRoundRect(Color(0xFF14161B), st, ss, CornerRadius(w * 0.05f))
        drawRoundRect(tint.light(0.1f), st + Offset(ss.width * 0.07f, ss.height * 0.14f), Size(ss.height * 0.5f, ss.height * 0.5f), CornerRadius(w * 0.02f))
        for (k in 0 until 3) {
            drawRoundRect(Color.White.copy(alpha = 0.7f - k * 0.2f), st + Offset(ss.width * 0.5f, ss.height * (0.2f + k * 0.2f)), Size(ss.width * (0.4f - k * 0.08f), ss.height * 0.07f), CornerRadius(4f))
        }
        drawRoundRect(Color.White.copy(alpha = 0.5f), st + Offset(ss.width * 0.07f, ss.height * 0.8f), Size(ss.width * 0.86f, ss.height * 0.05f), CornerRadius(4f))
        // the click wheel
        val wc = Offset(cx, tl.y + h * 0.69f)
        val wr = w * 0.35f
        drawCircle(Brush.linearGradient(listOf(Color(0xFFFFFFFF), Color(0xFFB4B8C2)), wc - Offset(wr, wr), wc + Offset(wr, wr)), wr, wc)
        drawCircle(Color.Black.copy(alpha = 0.12f), wr, wc, style = Stroke(u * 0.004f))
        drawCircle(Brush.linearGradient(listOf(Color(0xFFE9EAEE), Color(0xFF9EA3AE)), wc - Offset(wr, wr) * 0.4f, wc + Offset(wr, wr) * 0.4f), wr * 0.4f, wc)
        val mark = Color(0xFF5B5F6A)
        drawLine(mark, wc + Offset(0f, -wr * 0.78f), wc + Offset(0f, -wr * 0.64f), u * 0.012f, StrokeCap.Round)
        drawLine(mark, wc + Offset(0f, wr * 0.64f), wc + Offset(0f, wr * 0.78f), u * 0.012f, StrokeCap.Round)
        drawLine(mark, wc + Offset(-wr * 0.78f, 0f), wc + Offset(-wr * 0.64f, 0f), u * 0.012f, StrokeCap.Round)
        drawLine(mark, wc + Offset(wr * 0.64f, 0f), wc + Offset(wr * 0.78f, 0f), u * 0.012f, StrokeCap.Round)
        // the headphone cable
        val cable = Path().apply {
            moveTo(cx - w * 0.12f, tl.y + h)
            cubicTo(cx - w * 0.5f, tl.y + h + u * 0.16f, cx - w * 0.9f, tl.y + h - u * 0.02f, cx - w * 0.95f, tl.y + h + u * 0.1f)
        }
        drawPath(cable, Color.White.copy(alpha = 0.9f), style = Stroke(u * 0.011f, cap = StrokeCap.Round))
        drawCircle(Color.White, u * 0.022f, Offset(cx - w * 0.95f, tl.y + h + u * 0.1f))
    }
}

private fun DrawScope.smartphone(u: Float, tint: Color, measurer: TextMeasurer) {
    val cx = center.x
    val cy = center.y
    floorShadow(cx, cy + u * 0.47f, u * 0.5f, u * 0.08f, 0.4f)
    rotate(-6f, Offset(cx, cy)) {
        val w = u * 0.46f
        val h = u * 0.9f
        val tl = Offset(cx - w / 2f, cy - h / 2f)
        val corner = CornerRadius(w * 0.17f)
        // the metal frame and its side buttons
        drawRoundRect(Color(0xFF50555F), tl + Offset(u * 0.012f, u * 0.014f), Size(w, h), corner)
        drawRoundRect(Color(0xFF9AA2B1), tl + Offset(-u * 0.008f, h * 0.2f), Size(u * 0.012f, h * 0.06f), CornerRadius(4f))
        drawRoundRect(Color(0xFF9AA2B1), tl + Offset(w - u * 0.004f, h * 0.28f), Size(u * 0.012f, h * 0.1f), CornerRadius(4f))
        drawRoundRect(Brush.linearGradient(listOf(Color(0xFFC3CAD6), Color(0xFF3A3F49), Color(0xFF7A8292)), tl, tl + Offset(w, h)), tl, Size(w, h), corner)
        val bezel = w * 0.045f
        val sTl = tl + Offset(bezel, bezel)
        val sSize = Size(w - bezel * 2f, h - bezel * 2f)
        val sCorner = CornerRadius(w * 0.13f)
        drawRoundRect(Color.Black, sTl, sSize, sCorner)
        val inset = bezel * 0.5f
        drawRoundRect(
            Brush.verticalGradient(listOf(tint.light(0.25f), tint.dark(0.2f), tint.dark(0.72f)), sTl.y, sTl.y + sSize.height),
            sTl + Offset(inset, inset),
            Size(sSize.width - inset * 2f, sSize.height - inset * 2f),
            sCorner,
        )
        drawRoundRect(Color.Black, Offset(cx - w * 0.14f, sTl.y + h * 0.025f), Size(w * 0.28f, h * 0.026f), CornerRadius(h * 0.013f))
        val clock = measurer.measure("9:41", socialTextStyle(12, FontWeight.ExtraBold, Color.White).copy(fontSize = (w * 0.34f).toSp(), letterSpacing = (-0.06).em))
        drawText(clock, topLeft = Offset(cx - clock.size.width / 2f, sTl.y + h * 0.1f))
        drawRoundRect(Color.White.copy(alpha = 0.22f), Offset(sTl.x + w * 0.1f, sTl.y + h * 0.5f), Size(w * 0.38f, h * 0.13f), CornerRadius(w * 0.06f))
        drawRoundRect(Color.White.copy(alpha = 0.16f), Offset(sTl.x + w * 0.52f, sTl.y + h * 0.5f), Size(w * 0.3f, h * 0.13f), CornerRadius(w * 0.06f))
        drawRoundRect(Color.White.copy(alpha = 0.14f), Offset(sTl.x + w * 0.1f, sTl.y + h * 0.66f), Size(w * 0.72f, h * 0.07f), CornerRadius(w * 0.04f))
        drawRoundRect(Color.White.copy(alpha = 0.7f), Offset(cx - w * 0.17f, tl.y + h - bezel - h * 0.022f), Size(w * 0.34f, h * 0.008f), CornerRadius(4f))
        // the reflection across the glass
        val glare = Path().apply {
            moveTo(sTl.x + inset, sTl.y + inset + sSize.height * 0.42f)
            lineTo(sTl.x + sSize.width - inset, sTl.y + inset)
            lineTo(sTl.x + inset, sTl.y + inset)
            close()
        }
        drawPath(glare, Color.White.copy(alpha = 0.1f))
    }
}

private fun DrawScope.speaker(u: Float, tint: Color) {
    val cx = center.x
    val w = u * 0.62f
    val ell = w * 0.3f
    val topY = center.y - u * 0.26f
    val botY = center.y + u * 0.3f
    val left = cx - w / 2f
    floorShadow(cx, botY + ell * 0.35f, w * 1.3f, u * 0.1f, 0.5f)
    val fabric = Brush.horizontalGradient(
        listOf(Color(0xFF14171D), lerp(Color(0xFF4A5260), tint, 0.12f), Color(0xFF2A303B), Color(0xFF111318)),
        startX = left,
        endX = left + w,
    )
    drawRect(fabric, Offset(left, topY), Size(w, botY - topY))
    drawOval(fabric, Offset(left, botY - ell / 2f), Size(w, ell))
    // the mesh: a grid of tiny holes
    val cols = 11
    val rows = 9
    for (r in 0 until rows) {
        for (c in 0 until cols) {
            val fx = (c + 0.5f) / cols
            val x = left + w * fx
            val y = topY + (botY - topY) * (r + 0.5f) / rows + sin(fx * PI.toFloat()) * ell * 0.12f
            drawCircle(Color.Black.copy(alpha = 0.38f), u * 0.0075f, Offset(x, y))
            drawCircle(Color.White.copy(alpha = 0.09f), u * 0.004f, Offset(x - u * 0.004f, y - u * 0.004f))
        }
    }
    // the top: a dark disc with a glowing ring and its three controls
    val top = Offset(left, topY - ell / 2f)
    drawOval(Brush.radialGradient(listOf(Color(0xFF3A404C), Color(0xFF0E1015)), Offset(cx - w * 0.15f, topY - ell * 0.2f), w * 0.7f), top, Size(w, ell))
    drawOval(Color.White.copy(alpha = 0.22f), top, Size(w, ell), style = Stroke(u * 0.005f))
    val ringInset = w * 0.1f
    val ringTl = top + Offset(ringInset, ell * 0.16f)
    val ringSize = Size(w - ringInset * 2f, ell * 0.68f)
    drawOval(tint.copy(alpha = 0.3f), ringTl, ringSize, style = Stroke(u * 0.03f))
    drawOval(tint.light(0.45f), ringTl, ringSize, style = Stroke(u * 0.011f))
    val ink = Color.White.copy(alpha = 0.88f)
    drawLine(ink, Offset(cx - w * 0.27f, topY), Offset(cx - w * 0.19f, topY), u * 0.01f, StrokeCap.Round)
    drawLine(ink, Offset(cx + w * 0.19f, topY), Offset(cx + w * 0.27f, topY), u * 0.01f, StrokeCap.Round)
    drawLine(ink, Offset(cx + w * 0.23f, topY - w * 0.04f), Offset(cx + w * 0.23f, topY + w * 0.04f), u * 0.01f, StrokeCap.Round)
    val play = Path().apply {
        moveTo(cx - w * 0.025f, topY - w * 0.03f)
        lineTo(cx + w * 0.035f, topY)
        lineTo(cx - w * 0.025f, topY + w * 0.03f)
        close()
    }
    drawPath(play, ink)
    drawCircle(tint.light(0.5f), u * 0.011f, Offset(cx, botY - u * 0.05f))
    drawCircle(tint.copy(alpha = 0.35f), u * 0.03f, Offset(cx, botY - u * 0.05f))
}

/**
 * Rings made of short radial dashes around the middle of the box: [count] of them, the first of radius [first] and each [gap] wider.
 * [spin] (a turn in degrees) and [spread] (1 = as drawn, 0 = collapsed into the middle) are read only while drawing, so animating them
 * recomposes nothing.
 */
@Composable
internal fun TimeMachineRings(
    tint: Color,
    modifier: Modifier = Modifier,
    count: Int = 4,
    first: Dp = 60.dp,
    gap: Dp = 22.dp,
    alpha: Float = 0.55f,
    spin: () -> Float = { 0f },
    spread: () -> Float = { 1f },
) {
    val color = remember(tint) { tint.light(0.35f) }
    Canvas(modifier.clearAndSetSemantics { }) {
        val s = spread()
        val width = 12.dp.toPx()
        val on = 2.dp.toPx()
        val off = 6.dp.toPx()
        for (j in 0 until count) {
            val radius = (first.toPx() + j * gap.toPx()) * s
            if (radius <= 0f) continue
            val a = (alpha - j * 0.07f).coerceAtLeast(0.1f)
            val phase = spin() * (radius * (PI.toFloat() / 180f)) * (if (j % 2 == 0) 1f else -1f)
            drawCircle(color.copy(alpha = a), radius, center, style = Stroke(width, pathEffect = PathEffect.dashPathEffect(floatArrayOf(on, off), phase)))
        }
    }
}
