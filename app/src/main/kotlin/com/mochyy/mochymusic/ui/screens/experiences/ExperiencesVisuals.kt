package com.mochyy.mochymusic.ui.screens.experiences

import android.provider.Settings
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import com.mochyy.mochymusic.ui.theme.LocalAppPalette
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PointMode
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalContext
import com.mochyy.mochymusic.musicmap.MusicMapCountries
import com.mochyy.mochymusic.musicmap.MusicMapProjection
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.random.Random

@Composable
internal fun rememberReduceMotion(): Boolean {
    val context = LocalContext.current
    return remember(context) {
        runCatching {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f,
            ) == 0f
        }.getOrDefault(false)
    }
}

/**
 * Pequeña textura de ruido (128x128) generada una sola vez para el grano fino (~7 %).
 */
@Composable
internal fun rememberGrainBrush(alpha: Float = 0.07f): ShaderBrush {
    val bitmap = remember(alpha) {
        val size = 128
        val pixels = IntArray(size * size)
        val rng = Random(42)
        val maxA = (alpha.coerceIn(0f, 1f) * 255f).toInt()
        for (i in pixels.indices) {
            val v = rng.nextInt(256)
            val a = (rng.nextFloat() * maxA).toInt()
            pixels[i] = (a shl 24) or (v shl 16) or (v shl 8) or v
        }
        val bmp = android.graphics.Bitmap.createBitmap(pixels, size, size, android.graphics.Bitmap.Config.ARGB_8888)
        bmp.asImageBitmap()
    }
    return remember(bitmap) {
        ShaderBrush(ImageShader(bitmap, TileMode.Repeated, TileMode.Repeated))
    }
}

@Composable
internal fun GrainOverlay(
    modifier: Modifier = Modifier,
    alpha: Float = 0.07f,
) {
    val brush = rememberGrainBrush(alpha)
    Canvas(modifier = modifier.fillMaxSize()) {
        drawRect(brush = brush)
    }
}

@Composable
internal fun MiniGlobeVisual(
    dots: FloatArray,
    rotationLon: Float,
    modifier: Modifier = Modifier,
    glowColor: Color = Color(0xFF88FF76),
) {
    val highlights = remember {
        listOf(
            MusicMapCountries.find("MX"),
            MusicMapCountries.find("BR"),
            MusicMapCountries.find("ES"),
            MusicMapCountries.find("US"),
            MusicMapCountries.find("AR"),
        ).filterNotNull()
    }
    Canvas(modifier = modifier) {
        val r = size.minDimension * 0.44f
        val cx = size.width / 2f
        val cy = size.height / 2f

        // Halo verde detrás del globo
        drawCircle(
            brush = Brush.radialGradient(
                0.65f to glowColor.copy(alpha = 0.16f),
                1.0f to Color.Transparent,
                center = Offset(cx, cy),
                radius = r * 1.32f,
            ),
            radius = r * 1.32f,
            center = Offset(cx, cy),
        )
        // Esfera oscura
        drawCircle(
            brush = Brush.radialGradient(
                0f to Color(0xFF1A1A1D),
                0.75f to Color(0xFF070708),
                1f to Color.Black,
                center = Offset(cx - r * 0.22f, cy - r * 0.26f),
                radius = r * 1.35f,
            ),
            radius = r,
            center = Offset(cx, cy),
        )
        // Borde sutil
        drawCircle(
            color = Color.White.copy(alpha = 0.09f),
            radius = r,
            center = Offset(cx, cy),
            style = Stroke(width = 1.2f),
        )

        val count = dots.size / 2
        // Dibujamos 1 de cada 2 puntos para que el mini globo vaya muy ligero
        var i = 0
        while (i < count) {
            val lon = dots[i * 2]
            val lat = dots[i * 2 + 1]
            val p = MusicMapProjection.orthographic(lon, lat, rotationLon, 12f)
            if (p.cosC > 0f) {
                var hi = 0f
                val cosLat = cos(lat * PI / 180.0).toFloat().coerceAtLeast(0.2f)
                for (c in highlights) {
                    val d = hypot((lon - c.longitude.toFloat()) * cosLat, lat - c.latitude.toFloat())
                    if (d < 10f) {
                        val v = 1f - (d / 10f) * 0.6f
                        if (v > hi) hi = v
                    }
                }
                val depth = 0.25f + 0.75f * p.cosC
                val ptColor = if (hi > 0f) {
                    glowColor.copy(alpha = (0.35f + 0.65f * hi) * depth)
                } else {
                    Color.White.copy(alpha = 0.40f * depth)
                }
                val ptRadius = (1.1f + 0.65f * p.cosC) * (if (hi > 0f) 1.25f else 1f) * (size.minDimension / 240f).coerceIn(0.75f, 1.35f)
                drawCircle(
                    color = ptColor,
                    radius = ptRadius,
                    center = Offset(cx + p.x * r, cy - p.y * r),
                )
            }
            i += 2
        }
    }
}

@Composable
internal fun HelixVisual(modifier: Modifier = Modifier) {
    val ink = LocalAppPalette.current.primary
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val midY = h / 2f
        val amp = h * 0.30f
        for (k in 0 until 12) {
            val x = w * (k + 0.5f) / 12f
            val a = sin(k * 0.62f) * amp
            drawLine(
                color = Color.White.copy(alpha = 0.18f),
                start = Offset(x, midY + a),
                end = Offset(x, midY - a),
                strokeWidth = 2f,
            )
        }
        val steps = 48
        val p1 = Path()
        val p2 = Path()
        for (i in 0..steps) {
            val t = i.toFloat() / steps
            val x = w * t
            val yOff = sin(t * 12f * 0.62f - 0.31f) * amp
            if (i == 0) {
                p1.moveTo(x, midY + yOff)
                p2.moveTo(x, midY - yOff)
            } else {
                p1.lineTo(x, midY + yOff)
                p2.lineTo(x, midY - yOff)
            }
        }
        drawPath(p1, color = Color(0xFF3987E5), style = Stroke(width = 3.2f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawPath(p2, color = ink, style = Stroke(width = 3.2f, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

@Composable
internal fun AuraVisual(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val r = size.minDimension * 0.45f
        val c = Offset(size.width / 2f, size.height / 2f)
        drawCircle(
            brush = Brush.radialGradient(
                0.0f to Color(0xFFFFD2BC),
                0.28f to Color(0xFFFFB38F),
                0.58f to Color(0xFFD55181),
                0.82f to Color(0xFF3A1030).copy(alpha = 0.45f),
                1.0f to Color.Transparent,
                center = Offset(c.x - r * 0.12f, c.y - r * 0.14f),
                radius = r,
            ),
            radius = r,
            center = c,
        )
    }
}

@Composable
internal fun DiceVisual(
    modifier: Modifier = Modifier,
    pipColor: Color = Color(0xFFD95926),
    rotationDeg: Float = -14f,
) {
    Canvas(modifier = modifier) {
        val s = size.minDimension * 0.84f
        val left = (size.width - s) / 2f
        val top = (size.height - s) / 2f
        rotate(degrees = rotationDeg, pivot = Offset(size.width / 2f, size.height / 2f)) {
            drawRoundRect(
                color = Color.White,
                topLeft = Offset(left, top),
                size = Size(s, s),
                cornerRadius = CornerRadius(s * 0.24f, s * 0.24f),
            )
            val pipR = s * 0.09f
            val pips = listOf(0.28f to 0.28f, 0.72f to 0.28f, 0.50f to 0.50f, 0.28f to 0.72f, 0.72f to 0.72f)
            pips.forEach { (px, py) ->
                drawCircle(
                    color = pipColor,
                    radius = pipR,
                    center = Offset(left + px * s, top + py * s),
                )
            }
        }
    }
}

@Composable
internal fun WaveformVisual(
    modifier: Modifier = Modifier,
    accent: Color = Color(0xFF3987E5),
) {
    val ink = LocalAppPalette.current.primary
    Canvas(modifier = modifier) {
        val n = 24
        val step = size.width / n
        val barW = step * 0.58f
        val midY = size.height / 2f
        val rng = Random(2)
        for (i in 0 until n) {
            val h = (0.18f + 0.82f * abs(sin(i * 0.55f)) * (0.5f + 0.5f * rng.nextFloat())) * (size.height * 0.45f)
            drawRoundRect(
                color = if (i < n * 0.42f) accent else ink.copy(alpha = 0.30f),
                topLeft = Offset(i * step + (step - barW) / 2f, midY - h),
                size = Size(barW, h * 2f),
                cornerRadius = CornerRadius(barW / 2f, barW / 2f),
            )
        }
    }
}
