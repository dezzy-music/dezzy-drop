package com.mochyy.mochymusic.ui.screens.experiences

import android.provider.Settings
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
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
