package com.lagradost.cloudstream3.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Shader
import android.util.AttributeSet
import androidx.appcompat.widget.AppCompatImageView

/** Fades the image's own alpha so the host wallpaper shows through. */
class SoftHeroImageView(context: Context, attrs: AttributeSet?) : AppCompatImageView(context, attrs) {
    private val mask = Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN) }
    private var vertical: Shader? = null
    private var horizontal: Shader? = null

    override fun onSizeChanged(width: Int, height: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(width, height, oldw, oldh)
        val colors = intArrayOf(Color.TRANSPARENT, Color.WHITE, Color.WHITE, Color.TRANSPARENT)
        vertical = LinearGradient(0f, 0f, 0f, height.toFloat(), colors,
            floatArrayOf(0f, 0.14f, 0.44f, 1f), Shader.TileMode.CLAMP)
        horizontal = LinearGradient(0f, 0f, width.toFloat(), 0f, colors,
            floatArrayOf(0f, 0.10f, 0.90f, 1f), Shader.TileMode.CLAMP)
    }

    override fun onDraw(canvas: Canvas) {
        if (drawable == null || width == 0 || height == 0) return
        val right = width.toFloat()
        val bottom = height.toFloat()
        val layer = canvas.saveLayer(0f, 0f, right, bottom, null)
        super.onDraw(canvas)
        mask.shader = vertical
        canvas.drawRect(0f, 0f, right, bottom, mask)
        mask.shader = horizontal
        canvas.drawRect(0f, 0f, right, bottom, mask)
        canvas.restoreToCount(layer)
    }
}

