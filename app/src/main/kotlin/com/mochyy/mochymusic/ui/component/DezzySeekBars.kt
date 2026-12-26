/*
 * Dezzy Project Original (2026)
 * Dezzy (github.com/dezzy-music)
 * Licensed Under GPL-3.0 | see git history for contributors
 */

package com.mochyy.mochymusic.ui.component

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin

// the twelve Dezzy seek bars, drawn only (no slider, no gestures): SeekBarTrack owns the clock, the fraction and the touch
// glow is made of a few stacked translucent strokes instead of a blur filter, so it looks the same on every android version and never allocates a paint per frame

private val TwoPi = (Math.PI * 2).toFloat()

/** One twinkling dot of the shooting star sky, positions are 0..1 along the bar. */
internal class StarSpec(val x: Float, val yOffset: Float, val phase: Float, val speed: Float, val size: Float)

/** One ribbon of the aurora. */
internal class RibbonSpec(val color: Color, val amplitude: Float, val wavelength: Float, val speed: Float, val phase: Float)

/** Everything a bar needs that depends on the song, built once per song and not once per frame. */
internal class DezzySpecs(
    val stars: List<StarSpec>,
    val sparks: List<StarSpec>,
    val ribbons: List<RibbonSpec>,
    val neonPeriod: Float,
)

private val NoSpecs = DezzySpecs(emptyList(), emptyList(), emptyList(), 1f)

@Composable
internal fun rememberDezzySpecs(style: SeekBarStyle, seed: Int, activeColor: Color): DezzySpecs {
    val star = style == SeekBarStyle.DEZZY_SHOOTING_STAR
    val aurora = style == SeekBarStyle.DEZZY_AURORA
    val neon = style == SeekBarStyle.DEZZY_NEON
    val tint = if (aurora) activeColor else Color.Unspecified
    return remember(star, aurora, neon, seed, tint) {
        when {
            star -> {
                val rnd = java.util.Random(seed.toLong())
                val stars = List(24) {
                    StarSpec(
                        x = rnd.nextFloat(),
                        yOffset = (rnd.nextFloat() - 0.5f) * 2f,
                        phase = rnd.nextFloat() * TwoPi,
                        speed = 0.6f + rnd.nextFloat() * 1.6f,
                        size = 0.5f + rnd.nextFloat(),
                    )
                }
                val rnd2 = java.util.Random(seed.toLong() * 31 + 7)
                val sparks = List(12) {
                    StarSpec(
                        x = rnd2.nextFloat().pow(1.4f),
                        yOffset = (rnd2.nextFloat() - 0.5f) * 2f,
                        phase = rnd2.nextFloat() * TwoPi,
                        speed = 1f + rnd2.nextFloat() * 2f,
                        size = 0.4f + rnd2.nextFloat() * 0.8f,
                    )
                }
                DezzySpecs(stars, sparks, emptyList(), 1f)
            }
            aurora -> {
                val rnd = java.util.Random(seed.toLong())
                val ribbons = listOf(-38f, 0f, 34f).map { hueShift ->
                    RibbonSpec(
                        color = shiftHue(activeColor, hueShift),
                        amplitude = 0.55f + rnd.nextFloat() * 0.45f,
                        wavelength = 0.55f + rnd.nextFloat() * 0.75f,
                        speed = if (rnd.nextBoolean()) 1f + rnd.nextFloat() else -(1f + rnd.nextFloat()),
                        phase = rnd.nextFloat() * TwoPi,
                    )
                }
                DezzySpecs(emptyList(), emptyList(), ribbons, 1f)
            }
            neon -> DezzySpecs(emptyList(), emptyList(), emptyList(), 0.85f + abs(seed % 900) / 1000f)
            else -> NoSpecs
        }
    }
}

/** Rotates the hue of [color] by [degrees], keeping saturation and value. */
private fun shiftHue(color: Color, degrees: Float): Color {
    val hsv = FloatArray(3)
    android.graphics.Color.colorToHSV(color.toArgb(), hsv)
    hsv[0] = (hsv[0] + degrees + 360f) % 360f
    return Color(android.graphics.Color.HSVToColor(hsv))
}

/** The track colour at a given strength; [gain] keeps the original look whatever alpha the caller's inactive colour has. */
private fun Color.ghost(alpha: Float, gain: Float): Color = copy(alpha = (alpha * gain).coerceIn(0f, 1f))

/**
 * Draws one Dezzy bar.
 * [tSec] is the clock in seconds (it only advances while something moves), [alive] goes 1 to 0 when playback pauses,
 * the bar is held or the track loads, so the moving parts calm down instead of stopping dead.
 */
internal fun DrawScope.drawDezzyTrack(
    style: SeekBarStyle,
    fraction: Float,
    open: Float,
    tSec: Float,
    alive: Float,
    active: Color,
    inactive: Color,
    specs: DezzySpecs,
    path: Path,
) {
    val gain = inactive.alpha / 0.24f
    val base = inactive.copy(alpha = 1f)
    // a few pixels at each end so a thumb or a round cap is never cut off by the edge of the bar
    inset(horizontal = 4.dp.toPx(), vertical = 0f) {
        val w = size.width
        val y = size.height / 2f
        val x = w * fraction
        val grow = 1f + 0.2f * open
        when (style) {
            SeekBarStyle.DEZZY_STANDARD -> {
                val half = 8.dp.toPx() * grow
                val gap = 8.dp.toPx()
                val corner = 2.dp.toPx()
                drawPill(path, 0f, y - half, x - gap, y + half, half, corner, active)
                drawPill(path, x + gap, y - half, w, y + half, corner, half, base.ghost(0.15f, gain))
                drawRoundRect(
                    color = active,
                    topLeft = Offset(x - 2.dp.toPx(), 2.dp.toPx()),
                    size = Size(4.dp.toPx(), size.height - 4.dp.toPx()),
                    cornerRadius = CornerRadius(2.dp.toPx()),
                )
            }
            SeekBarStyle.DEZZY_WAVY, SeekBarStyle.DEZZY_CIRCULAR -> {
                val stroke = 6.dp.toPx() * grow
                drawLine(
                    color = base.ghost(0.15f, gain),
                    start = Offset(x, y),
                    end = Offset((w - 3.dp.toPx()).coerceAtLeast(x), y),
                    strokeWidth = stroke,
                    cap = StrokeCap.Round,
                )
                drawWave(path, x, y, 2.6.dp.toPx() * alive, stroke, tSec * 4.5f, active)
                if (style == SeekBarStyle.DEZZY_CIRCULAR) {
                    drawCircle(color = active, radius = 9.dp.toPx(), center = Offset(x, y))
                }
            }
            SeekBarStyle.DEZZY_THICK, SeekBarStyle.DEZZY_CAPSULE -> {
                val stroke = 12.dp.toPx() * grow
                val edge = 6.dp.toPx()
                drawLine(base.ghost(0.2f, gain), Offset(edge, y), Offset(w - edge, y), stroke, StrokeCap.Round)
                drawLine(active, Offset(edge, y), Offset(x.coerceAtLeast(edge + 1.dp.toPx()), y), stroke, StrokeCap.Round)
                if (style == SeekBarStyle.DEZZY_CAPSULE) {
                    drawRoundRect(
                        color = active,
                        topLeft = Offset(x - 4.dp.toPx(), y - 9.dp.toPx()),
                        size = Size(8.dp.toPx(), 18.dp.toPx()),
                        cornerRadius = CornerRadius(4.dp.toPx()),
                    )
                }
            }
            SeekBarStyle.DEZZY_SIMPLE -> {
                val stroke = 3.dp.toPx() * grow
                val edge = 2.dp.toPx()
                drawLine(base.ghost(0.12f, gain), Offset(edge, y), Offset(w - edge, y), stroke, StrokeCap.Round)
                drawLine(active.copy(alpha = 0.8f), Offset(edge, y), Offset(x.coerceAtLeast(edge), y), stroke, StrokeCap.Round)
            }
            SeekBarStyle.DEZZY_NEON -> drawNeon(x, w, y, active, base, gain, tSec, alive, specs.neonPeriod)
            SeekBarStyle.DEZZY_DOUBLE_LINE -> {
                val stroke = 2.dp.toPx()
                val edge = 1.dp.toPx()
                for (o in DoubleLineOffsets) {
                    val yy = y + o.dp.toPx()
                    drawLine(base.ghost(0.15f, gain), Offset(edge, yy), Offset(w - edge, yy), stroke, StrokeCap.Round)
                    drawLine(active, Offset(edge, yy), Offset(x.coerceAtLeast(edge), yy), stroke, StrokeCap.Round)
                }
                drawRoundRect(
                    color = active,
                    topLeft = Offset(x - 2.dp.toPx(), y - 8.dp.toPx()),
                    size = Size(4.dp.toPx(), 16.dp.toPx()),
                    cornerRadius = CornerRadius(2.dp.toPx()),
                )
            }
            SeekBarStyle.DEZZY_DOTTED -> {
                val edge = 4.dp.toPx()
                val ghost = base.ghost(0.25f, gain)
                for (i in 0 until DotCount) {
                    val q = i / (DotCount - 1f)
                    val filled = q <= fraction
                    drawCircle(
                        color = if (filled) active else ghost,
                        radius = (if (filled) 4f else 3f).dp.toPx(),
                        center = Offset(edge + q * (w - 2f * edge), y),
                    )
                }
                drawCircle(color = active, radius = 7.dp.toPx(), center = Offset(x, y))
            }
            SeekBarStyle.DEZZY_WAVEFORM -> {
                val count = 35
                val slot = w / count
                val ghost = base.ghost(0.2f, gain)
                val minBar = 4.dp.toPx()
                for (i in 0 until count) {
                    val barHeight = (size.height * (sin(i * 0.3f) * 0.4f + 0.6f) * 0.8f).coerceAtLeast(minBar)
                    val bx = slot * (i + 0.5f)
                    drawLine(
                        color = if (i / (count - 1f) <= fraction) active else ghost,
                        start = Offset(bx, y - barHeight / 2f),
                        end = Offset(bx, y + barHeight / 2f),
                        strokeWidth = 3.dp.toPx(),
                        cap = StrokeCap.Round,
                    )
                }
            }
            SeekBarStyle.DEZZY_SHOOTING_STAR -> drawShootingStar(x, w, y, fraction, active, base, gain, tSec, alive, specs)
            SeekBarStyle.DEZZY_AURORA -> drawAurora(path, x, w, y, fraction, active, base, gain, tSec, specs)
            else -> Unit
        }
    }
}

private val DoubleLineOffsets = floatArrayOf(-3f, 3f)
private const val DotCount = 20

/** True when the style has something that moves by itself, so SeekBarTrack knows it needs a clock. */
internal val SeekBarStyle.dezzyMoves: Boolean
    get() = this == SeekBarStyle.DEZZY_WAVY || this == SeekBarStyle.DEZZY_CIRCULAR ||
        this == SeekBarStyle.DEZZY_NEON || this == SeekBarStyle.DEZZY_SHOOTING_STAR || this == SeekBarStyle.DEZZY_AURORA

// a bar segment with round outer ends and tighter inner ends, like the thumb is cutting it
private fun DrawScope.drawPill(path: Path, left: Float, top: Float, right: Float, bottom: Float, leftR: Float, rightR: Float, color: Color) {
    if (right - left < 1f) return
    path.reset()
    path.addRoundRect(
        RoundRect(
            left, top, right, bottom,
            CornerRadius(leftR), CornerRadius(rightR), CornerRadius(rightR), CornerRadius(leftR),
        ),
    )
    drawPath(path, color)
}

// the played part as a wave that fades flat at both ends, [phase] slides it along
private fun DrawScope.drawWave(path: Path, x: Float, y: Float, amplitude: Float, stroke: Float, phase: Float, color: Color) {
    if (x <= 0.5f) return
    val wavelength = 20.dp.toPx()
    val taper = 14.dp.toPx()
    val step = 2.dp.toPx()
    path.reset()
    var px = 0f
    while (true) {
        val edge = minOf(1f, px / taper, (x - px) / taper).coerceAtLeast(0f)
        val py = y + sin(px / wavelength * TwoPi - phase) * amplitude * edge
        if (px == 0f) path.moveTo(px, py) else path.lineTo(px, py)
        if (px >= x) break
        px = minOf(px + step, x)
    }
    drawPath(path, color, style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
}

// a soft halo made of three widening, translucent strokes (instead of a blur filter)
private fun DrawScope.glowLine(color: Color, x1: Float, x2: Float, y: Float, stroke: Float, spread: Float) {
    if (x2 < x1 || color.alpha <= 0f) return
    val layer = color.copy(alpha = color.alpha * 0.42f)
    drawLine(layer, Offset(x1, y), Offset(x2, y), stroke + spread * 2f, StrokeCap.Round)
    drawLine(layer, Offset(x1, y), Offset(x2, y), stroke + spread * 1.2f, StrokeCap.Round)
    drawLine(layer, Offset(x1, y), Offset(x2, y), stroke + spread * 0.5f, StrokeCap.Round)
}

private fun DrawScope.glowDot(color: Color, center: Offset, radius: Float, spread: Float) {
    if (color.alpha <= 0f) return
    val layer = color.copy(alpha = color.alpha * 0.42f)
    drawCircle(layer, radius + spread, center)
    drawCircle(layer, radius + spread * 0.6f, center)
    drawCircle(layer, radius + spread * 0.25f, center)
}

private fun DrawScope.drawNeon(
    x: Float, w: Float, y: Float,
    active: Color, base: Color, gain: Float,
    tSec: Float, alive: Float, period: Float,
) {
    val hotBase = if (base.luminance() > 0.5f) Color.White else Color.Black
    val triangle = abs((tSec / period) % 2f - 1f)
    val p = 0.55f + 0.45f * triangle * alive
    val edge = 2.dp.toPx()
    // the unlit tube, like a switched off neon sign
    drawLine(base.ghost(0.1f, gain), Offset(edge, y), Offset(w - edge, y), 2.dp.toPx(), StrokeCap.Round)
    glowLine(active.copy(alpha = 0.14f), edge, w - edge, y, 4.dp.toPx(), 3.dp.toPx())
    if (x > 1f) {
        glowLine(active.copy(alpha = (0.3f * p + 0.05f).coerceAtMost(1f)), edge, x, y, 10.dp.toPx(), 7.dp.toPx() * p)
        glowLine(active.copy(alpha = 0.6f * p), edge, x, y, 5.dp.toPx(), 3.5f.dp.toPx() * p)
        drawLine(active, Offset(edge, y), Offset(x, y), 3.dp.toPx(), StrokeCap.Round)
        drawLine(lerp(active, hotBase, 0.72f), Offset(edge, y), Offset(x, y), 1.2.dp.toPx(), StrokeCap.Round)
        if (alive > 0.05f) {
            // a spark running down the lit part while music plays
            val spark = (tSec / 2.4f) % 1f
            glowDot(lerp(active, hotBase, 0.8f).copy(alpha = 0.65f * alive), Offset(x * spark, y), 2.5.dp.toPx(), 3.dp.toPx())
        }
    }
    glowDot(active.copy(alpha = (0.55f * p + 0.2f).coerceAtMost(1f)), Offset(x, y), 5.dp.toPx() + 2.dp.toPx() * p, 4.dp.toPx())
    drawCircle(lerp(active, hotBase, 0.85f), 3.dp.toPx(), Offset(x, y))
}

private fun DrawScope.drawShootingStar(
    x: Float, w: Float, y: Float, fraction: Float,
    active: Color, base: Color, gain: Float,
    tSec: Float, alive: Float, specs: DezzySpecs,
) {
    val time = tSec / 2f
    val starColor = lerp(active, base, 0.5f)
    val hot = if (base.luminance() > 0.5f) Color.White else lerp(active, Color.Black, 0.25f)
    val edge = 1.dp.toPx()
    drawLine(base.ghost(0.10f, gain), Offset(edge, y), Offset(w - edge, y), 1.5.dp.toPx(), StrokeCap.Round)

    // the sky ahead of the comet
    val stars = specs.stars
    for (i in stars.indices) {
        val star = stars[i]
        if (star.x <= fraction) continue
        val twinkle = 0.5f + 0.5f * sin(TwoPi * star.speed * time + star.phase)
        drawCircle(
            color = starColor.copy(alpha = 0.12f + 0.5f * twinkle),
            radius = (0.8f + star.size) * 1.dp.toPx() * (0.75f + 0.25f * twinkle),
            center = Offset(star.x * w, y + star.yOffset * 8.dp.toPx()),
        )
    }

    if (fraction > 0.001f && x > 1f) {
        glowLine(active.copy(alpha = 0.3f), 0f, x, y, 6.dp.toPx(), 4.dp.toPx())
        drawLine(
            brush = Brush.horizontalGradient(
                0f to active.copy(alpha = 0f),
                0.55f to active.copy(alpha = 0.35f),
                1f to active.copy(alpha = 0.95f),
                startX = 0f,
                endX = x,
            ),
            start = Offset(0f, y),
            end = Offset(x, y),
            strokeWidth = 3.dp.toPx(),
            cap = StrokeCap.Round,
        )
        // embers in the comet's wake
        val span = minOf(x, w * 0.35f)
        if (span > 4.dp.toPx()) {
            val sparks = specs.sparks
            for (i in sparks.indices) {
                val spark = sparks[i]
                val dist = spark.x * span
                val fade = 1f - dist / span
                val wobble = sin(TwoPi * spark.speed * time + spark.phase)
                drawCircle(
                    color = lerp(active, base, 0.5f + 0.3f * wobble)
                        .copy(alpha = ((0.15f + 0.55f * fade) * (0.6f + 0.4f * wobble)).coerceIn(0f, 1f)),
                    radius = spark.size * 1.6.dp.toPx() * (0.5f + 0.5f * fade),
                    center = Offset(x - dist, y + spark.yOffset * 6.dp.toPx() * (1f - fade * 0.4f) * (0.7f + 0.3f * wobble)),
                )
            }
        }
        // a meteor racing along the tail while playing
        if (alive > 0.05f && x > 12.dp.toPx()) {
            val meteor = (tSec / 2.86f) % 1f
            glowDot(hot.copy(alpha = 0.55f * meteor * alive), Offset(x * meteor, y), 2.dp.toPx(), 3.dp.toPx())
        }
    }

    // the star: halo, four point flare and a bright core
    val pulse = 0.85f + (0.8f + 0.2f * sin(TwoPi * 2.3f * tSec / 6f) - 0.85f) * alive
    val head = Offset(x, y)
    glowDot(active.copy(alpha = 0.65f * pulse), head, 6.dp.toPx() * pulse, 5.dp.toPx())
    val angle = sin(TwoPi * tSec / 6f) * 0.35f * alive
    val longArm = 8.dp.toPx() * pulse
    for (i in 0 until 4) {
        val a = angle + i * (TwoPi / 4f)
        val len = if (i % 2 == 0) longArm else longArm * 0.55f
        drawLine(
            color = hot.copy(alpha = 0.85f * pulse),
            start = head,
            end = Offset(x + cos(a) * len, y + sin(a) * len),
            strokeWidth = 1.4.dp.toPx(),
            cap = StrokeCap.Round,
        )
    }
    drawCircle(hot, 2.8.dp.toPx(), head)
}

private fun DrawScope.drawAurora(
    path: Path, x: Float, w: Float, y: Float, fraction: Float,
    active: Color, base: Color, gain: Float,
    tSec: Float, specs: DezzySpecs,
) {
    val time = tSec / 7f
    val edge = 1.dp.toPx()
    drawLine(base.ghost(0.12f, gain), Offset(edge, y), Offset(w - edge, y), 2.dp.toPx(), StrokeCap.Round)
    if (fraction > 0.001f && x > 1f) {
        val samples = (x / 6.dp.toPx()).toInt().coerceIn(2, 96)
        val amp = 7.dp.toPx()
        val halo = Stroke(width = 6.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        val core = Stroke(width = 2.6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        val ribbons = specs.ribbons
        for (r in ribbons.indices) {
            val ribbon = ribbons[r]
            path.reset()
            for (s in 0..samples) {
                val f = s.toFloat() / samples
                // the waves fade out at both ends so the ribbon melts into the start and the playhead
                val taper = sin(f * Math.PI.toFloat()).coerceAtLeast(0f).pow(0.7f)
                val py = y + taper * amp * ribbon.amplitude *
                    sin(TwoPi * f / ribbon.wavelength + ribbon.phase + TwoPi * ribbon.speed * time)
                if (s == 0) path.moveTo(0f, py) else path.lineTo(x * f, py)
            }
            drawPath(path, ribbon.color.copy(alpha = 0.16f), style = Stroke(width = 9.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            drawPath(path, ribbon.color.copy(alpha = 0.22f), style = halo)
            drawPath(path, ribbon.color.copy(alpha = 0.65f), style = core)
        }
    }
    val hotBase = if (base.luminance() > 0.5f) Color.White else Color.Black
    val head = Offset(x, y)
    glowDot(lerp(active, hotBase, 0.3f).copy(alpha = 0.6f), head, 5.dp.toPx(), 4.dp.toPx())
    drawCircle(lerp(active, hotBase, if (hotBase == Color.White) 0.9f else 0.35f), 2.6.dp.toPx(), head)
}
