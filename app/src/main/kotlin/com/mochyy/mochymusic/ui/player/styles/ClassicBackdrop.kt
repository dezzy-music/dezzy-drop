// the Classic player's background, the eight looks of OpenTune's player background picker (PlayerComponents.kt PlayerBackground), drawn with Dezzy's cover colours; OpenTune is GPL-3.0

package com.mochyy.mochymusic.ui.player.styles

import android.graphics.Color as AndroidColor
import android.net.Uri
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.mochyy.mochymusic.constants.ClassicBackgroundStyle
import kotlin.math.PI
import kotlin.math.floor
import kotlin.math.sin

@Composable
internal fun ClassicBackdrop(
    style: ClassicBackgroundStyle,
    url: String?,
    colors: List<Color>,
    defaultColor: Color,
    customUri: String,
    customBlur: Float,
    customContrast: Float,
    customBrightness: Float,
    clock: () -> Float,
) {
    val fade = fadeIn(tween(1000)) togetherWith fadeOut(tween(1000))
    Box(Modifier.fillMaxSize()) {
        when (style) {
            ClassicBackgroundStyle.DEFAULT -> Box(Modifier.fillMaxSize().background(defaultColor))
            ClassicBackgroundStyle.BLUR -> AnimatedContent(url, transitionSpec = { fade }, label = "bgBlur") { u ->
                if (u != null) Box(Modifier.fillMaxSize()) {
                    AsyncImage(u, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize().blur(28.dp))
                    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(colorStops = blurOverlayStops(colors))))
                    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.08f)))
                }
            }
            ClassicBackgroundStyle.GRADIENT -> AnimatedContent(colors, transitionSpec = { fade }, label = "bgGradient") { c ->
                Box(Modifier.fillMaxSize()) {
                    val stops = arrayOf(
                        0f to c[0].copy(alpha = 0.92f),
                        0.5f to c[1].copy(alpha = 0.75f),
                        1f to c[2].copy(alpha = 0.65f),
                    )
                    Box(Modifier.fillMaxSize().background(Color.Black))
                    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(colorStops = stops)))
                    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.18f)))
                }
            }
            ClassicBackgroundStyle.COLORING -> AnimatedContent(colors, transitionSpec = { fade }, label = "bgColoring") { c ->
                val base = comfortable(c[0])
                Box(Modifier.fillMaxSize()) {
                    Box(Modifier.fillMaxSize().background(base))
                    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(colorStops = coloringStops(base))))
                    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.25f)))
                }
            }
            ClassicBackgroundStyle.BLUR_GRADIENT -> AnimatedContent(url, transitionSpec = { fade }, label = "bgBlurGradient") { u ->
                if (u != null) Box(Modifier.fillMaxSize()) {
                    AsyncImage(u, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize().blur(28.dp))
                    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(colorStops = blurGradientStops(colors))))
                    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.05f)))
                }
            }
            ClassicBackgroundStyle.CUSTOM -> AnimatedContent(customUri, transitionSpec = { fade }, label = "bgCustom") { uri ->
                if (uri.isNotBlank()) Box(Modifier.fillMaxSize()) {
                    val t = (1f - customContrast) * 128f + (customBrightness - 1f) * 255f
                    val matrix = ColorMatrix(
                        floatArrayOf(
                            customContrast, 0f, 0f, 0f, t,
                            0f, customContrast, 0f, 0f, t,
                            0f, 0f, customContrast, 0f, t,
                            0f, 0f, 0f, 1f, 0f,
                        )
                    )
                    AsyncImage(
                        model = Uri.parse(uri),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize().blur(customBlur.dp),
                        colorFilter = ColorFilter.colorMatrix(matrix),
                    )
                    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.4f)))
                } else Box(Modifier.fillMaxSize().background(defaultColor))
            }
            ClassicBackgroundStyle.GLOW -> AnimatedContent(colors, transitionSpec = { fade }, label = "bgGlow") { c ->
                Box(Modifier.fillMaxSize().drawBehind { drawGlow(c, 0f, false) })
            }
            ClassicBackgroundStyle.GLOW_ANIMATED -> AnimatedContent(colors, transitionSpec = { fade }, label = "bgGlowMoving") { c ->
                // read while drawing: a frame repaints the background and recomposes nothing
                Box(Modifier.fillMaxSize().drawBehind { drawGlow(c, (clock() / 20f).mod(1f), true) })
            }
        }
    }
}

// six soft glows over a near-black base; still, or drifting and rotating colours with the progress p (0..1)
private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawGlow(colors: List<Color>, p: Float, moving: Boolean) {
    val w = size.width
    val h = size.height
    drawRect(Color(0xFF050505))
    fun colorAt(i: Int): Color {
        if (!moving) return colors.getOrElse(i) { colors[i % colors.size] }
        val idx = i + p * colors.size
        val a = floor(idx).toInt() % colors.size
        val b = (a + 1) % colors.size
        return lerp(colors[a], colors[b], idx - floor(idx))
    }
    fun osc(min: Float, max: Float, phase: Float): Float =
        min + (max - min) * ((sin(2f * PI.toFloat() * (p + phase)) + 1f) * 0.5f)
    // centre x, y and radius (in widths), still and drifting
    val still = arrayOf(
        floatArrayOf(0.2f, 0.25f, 1.2f), floatArrayOf(0.85f, 0.8f, 1.1f), floatArrayOf(0.9f, 0.15f, 1.0f),
        floatArrayOf(0.1f, 0.9f, 1.0f), floatArrayOf(0.5f, 0.1f, 0.9f), floatArrayOf(0.5f, 0.95f, 0.9f),
    )
    val alphas = floatArrayOf(0.8f, 0.75f, 0.7f, 0.65f, 0.6f, 0.6f)
    for (i in 0 until 6) {
        val c = colorAt(i)
        val (x, y, r) = if (!moving) still[i].let { Triple(it[0], it[1], it[2]) } else Triple(
            osc(if (i % 2 == 0) 0f else 1f, if (i % 2 == 0) 1f else 0f, i * 0.11f),
            osc(0.1f + 0.1f * i % 0.5f, 0.5f + 0.08f * i, i * 0.13f),
            osc(0.7f, 1.5f, i * 0.1f),
        )
        drawRect(
            Brush.radialGradient(
                listOf(c.copy(alpha = alphas[i]), c.copy(alpha = alphas[i] * 0.55f), Color.Transparent),
                center = Offset(w * x, h * y), radius = w * r,
            )
        )
    }
}

private fun hsv(c: Color) = FloatArray(3).also { AndroidColor.colorToHSV(c.toArgb(), it) }

private fun comfortable(c: Color, minB: Float = 0.15f, maxB: Float = 0.58f, minS: Float = 0.32f): Color {
    val h = hsv(c)
    h[1] = h[1].coerceAtLeast(minS)
    h[2] = h[2].coerceIn(minB, maxB)
    return Color(AndroidColor.HSVToColor(h))
}

private fun darken(c: Color, f: Float): Color {
    val h = hsv(c)
    h[2] = (h[2] * f).coerceAtLeast(0f)
    return Color(AndroidColor.HSVToColor(h))
}

private fun coloringStops(base: Color): Array<Pair<Float, Color>> {
    val c = comfortable(base, 0.18f, 0.5f)
    return arrayOf(0f to c.copy(alpha = 0.97f), 0.4f to darken(c, 0.82f).copy(alpha = 0.94f), 0.75f to darken(c, 0.6f).copy(alpha = 0.92f), 1f to Color.Black.copy(alpha = 0.88f))
}

private fun blurOverlayStops(colors: List<Color>): Array<Pair<Float, Color>> {
    val c = colors.map { comfortable(it) }
    val a = c[0]; val b = c[1]; val d = c[2]
    return arrayOf(0f to a.copy(alpha = 0.45f), 0.4f to lerp(a, b, 0.5f).copy(alpha = 0.38f), 0.75f to lerp(b, d, 0.55f).copy(alpha = 0.35f), 1f to d.copy(alpha = 0.5f))
}

private fun blurGradientStops(colors: List<Color>): Array<Pair<Float, Color>> {
    val c = colors.map { comfortable(it) }
    val a = c[0]; val b = c[1]; val d = c[2]
    return arrayOf(0f to a.copy(alpha = 0.55f), 0.2f to lerp(a, b, 0.3f).copy(alpha = 0.48f), 0.5f to b.copy(alpha = 0.42f), 0.8f to lerp(b, d, 0.6f).copy(alpha = 0.38f), 1f to d.copy(alpha = 0.35f))
}
