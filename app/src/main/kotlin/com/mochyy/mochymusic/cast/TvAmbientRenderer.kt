package com.mochyy.mochymusic.cast

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.Shader
import java.io.ByteArrayOutputStream

/**
 * Generates the exact 1280x720 ambient background drawn by the Chromecast page
 * (`design/tele-plantilla.html` + `design/tele-hacer.py`):
 * - base blob: cover downscaled, blurred, saturation 1.45, brightness 0.90
 * - 3 soft radial blobs: saturation 1.60, brightness 1.12, placed at
 *   (205, 205, size 1250), (1130, 390, size 1300), and (700, 620, size 1000, alpha 0.85)
 * - horizontal darkening gradient matching `mix(0.66, 0.50, x / 1280)` in the WebGL shader.
 */
object TvAmbientRenderer {
    const val Width = 1280
    const val Height = 720

    fun renderJpeg(coverBytes: ByteArray?, fallbackHex: List<String> = emptyList()): ByteArray? = runCatching {
        val out = Bitmap.createBitmap(Width, Height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)

        val decoded = coverBytes?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }
        if (decoded != null) {
            val baseBlob = makeBlob(decoded, sat = 1.45f, bright = 0.90f, soft = false)
            val accentBlob = makeBlob(decoded, sat = 1.60f, bright = 1.12f, soft = true)
            decoded.recycle()

            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            // Base fills entire screen (equivalent to 1800x1800 centered at 640,360)
            drawCentered(canvas, baseBlob, cx = 640f, cy = 360f, size = 1800f, alpha = 1f, paint)
            drawCentered(canvas, accentBlob, cx = 205f, cy = 205f, size = 1250f, alpha = 1f, paint)
            drawCentered(canvas, accentBlob, cx = 1130f, cy = 390f, size = 1300f, alpha = 1f, paint)
            drawCentered(canvas, accentBlob, cx = 700f, cy = 620f, size = 1000f, alpha = 0.85f, paint)
            baseBlob.recycle()
            accentBlob.recycle()
        } else {
            val c1 = fallbackHex.getOrNull(0)?.let(::parseColor) ?: Color.parseColor("#5A5A66")
            val c2 = fallbackHex.getOrNull(1)?.let(::parseColor) ?: c1
            val grad = LinearGradient(0f, 0f, Width.toFloat(), Height.toFloat(), c1, c2, Shader.TileMode.CLAMP)
            val p = Paint().apply { shader = grad }
            canvas.drawRect(0f, 0f, Width.toFloat(), Height.toFloat(), p)
        }

        // Match Chromecast WebGL fragment darkening: mix(0.66, 0.50, x / 1280)
        // Rendered as a black overlay going from alpha (1 - 0.66 = 0.34) to (1 - 0.50 = 0.50)
        val shade = LinearGradient(
            0f, 0f, Width.toFloat(), 0f,
            Color.argb((0.34f * 255).toInt(), 0, 0, 0),
            Color.argb((0.50f * 255).toInt(), 0, 0, 0),
            Shader.TileMode.CLAMP,
        )
        canvas.drawRect(0f, 0f, Width.toFloat(), Height.toFloat(), Paint().apply { shader = shade })

        val stream = ByteArrayOutputStream()
        out.compress(Bitmap.CompressFormat.JPEG, 86, stream)
        out.recycle()
        stream.toByteArray().takeIf { it.isNotEmpty() }
    }.getOrNull()

    private fun makeBlob(src: Bitmap, sat: Float, bright: Float, soft: Boolean): Bitmap {
        // Multi-stage downscale/upscale approximates GaussianBlur cleanly on all Android versions
        val tiny = Bitmap.createScaledBitmap(src, 48, 48, true)
        val mid = Bitmap.createScaledBitmap(tiny, 12, 12, true)
        val blurred = Bitmap.createScaledBitmap(mid, 128, 128, true)
        if (tiny !== src) tiny.recycle()
        if (mid !== blurred) mid.recycle()

        // Smooth box blur pass over the 128x128 bitmap
        boxBlurInPlace(blurred, radius = 6)

        val result = Bitmap.createBitmap(128, 128, Bitmap.Config.ARGB_8888)
        val c = Canvas(result)
        val cm = ColorMatrix().apply {
            setSaturation(sat)
            val bMatrix = ColorMatrix(
                floatArrayOf(
                    bright, 0f, 0f, 0f, 0f,
                    0f, bright, 0f, 0f, 0f,
                    0f, 0f, bright, 0f, 0f,
                    0f, 0f, 0f, 1f, 0f,
                ),
            )
            postConcat(bMatrix)
        }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            colorFilter = ColorMatrixColorFilter(cm)
        }
        c.drawBitmap(blurred, 0f, 0f, paint)
        blurred.recycle()

        if (soft) {
            val maskPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
                shader = RadialGradient(
                    64f, 64f, 64f,
                    intArrayOf(Color.BLACK, Color.BLACK, Color.TRANSPARENT),
                    floatArrayOf(0f, 0.55f, 1f),
                    Shader.TileMode.CLAMP,
                )
            }
            c.drawRect(0f, 0f, 128f, 128f, maskPaint)
        }
        return result
    }

    private fun drawCentered(
        canvas: Canvas,
        bmp: Bitmap,
        cx: Float,
        cy: Float,
        size: Float,
        alpha: Float,
        paint: Paint,
    ) {
        val half = size / 2f
        paint.alpha = (alpha * 255).toInt().coerceIn(0, 255)
        canvas.drawBitmap(
            bmp,
            null,
            android.graphics.RectF(cx - half, cy - half, cx + half, cy + half),
            paint,
        )
    }

    private fun parseColor(hex: String): Int? = runCatching { Color.parseColor(hex) }.getOrNull()

    // Two-pass separable box blur for soft organic blobs without RenderScript
    private fun boxBlurInPlace(bmp: Bitmap, radius: Int) {
        val w = bmp.width
        val h = bmp.height
        val src = IntArray(w * h)
        val tmp = IntArray(w * h)
        bmp.getPixels(src, 0, w, 0, 0, w, h)
        val div = radius * 2 + 1
        // Horizontal pass
        for (y in 0 until h) {
            var rSum = 0; var gSum = 0; var bSum = 0
            val row = y * w
            for (i in -radius..radius) {
                val p = src[row + i.coerceIn(0, w - 1)]
                rSum += (p shr 16) and 0xFF
                gSum += (p shr 8) and 0xFF
                bSum += p and 0xFF
            }
            for (x in 0 until w) {
                tmp[row + x] = (0xFF shl 24) or ((rSum / div) shl 16) or ((gSum / div) shl 8) or (bSum / div)
                val add = src[row + (x + radius + 1).coerceIn(0, w - 1)]
                val rem = src[row + (x - radius).coerceIn(0, w - 1)]
                rSum += ((add shr 16) and 0xFF) - ((rem shr 16) and 0xFF)
                gSum += ((add shr 8) and 0xFF) - ((rem shr 8) and 0xFF)
                bSum += (add and 0xFF) - (rem and 0xFF)
            }
        }
        // Vertical pass
        for (x in 0 until w) {
            var rSum = 0; var gSum = 0; var bSum = 0
            for (i in -radius..radius) {
                val p = tmp[i.coerceIn(0, h - 1) * w + x]
                rSum += (p shr 16) and 0xFF
                gSum += (p shr 8) and 0xFF
                bSum += p and 0xFF
            }
            for (y in 0 until h) {
                src[y * w + x] = (0xFF shl 24) or ((rSum / div) shl 16) or ((gSum / div) shl 8) or (bSum / div)
                val add = tmp[(y + radius + 1).coerceIn(0, h - 1) * w + x]
                val rem = tmp[(y - radius).coerceIn(0, h - 1) * w + x]
                rSum += ((add shr 16) and 0xFF) - ((rem shr 16) and 0xFF)
                gSum += ((add shr 8) and 0xFF) - ((rem shr 8) and 0xFF)
                bSum += (add and 0xFF) - (rem and 0xFF)
            }
        }
        bmp.setPixels(src, 0, w, 0, 0, w, h)
    }
}
