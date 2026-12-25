package com.mochyy.mochymusic.ui.player.styles

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max
import kotlin.math.roundToInt

private const val ClassicCustomFileName = "classic_custom_bg.jpg"
private const val MaxLongSidePx = 2048

/**
 * Copies a photo picked from the gallery into app-private storage, downscaled so its long side
 * is at most 2048 px, avoiding expiring URI permissions after app restarts.
 */
internal suspend fun importClassicCustomImage(context: Context, uri: Uri): String? = withContext(Dispatchers.IO) {
    runCatching {
        val resolver = context.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null

        var sample = 1
        while (max(bounds.outWidth / sample, bounds.outHeight / sample) > MaxLongSidePx * 2) {
            sample *= 2
        }
        val decoded = resolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        } ?: return@runCatching null

        val longSide = max(decoded.width, decoded.height)
        val scaled = if (longSide > MaxLongSidePx) {
            val factor = MaxLongSidePx.toFloat() / longSide.toFloat()
            val w = (decoded.width * factor).roundToInt().coerceAtLeast(1)
            val h = (decoded.height * factor).roundToInt().coerceAtLeast(1)
            Bitmap.createScaledBitmap(decoded, w, h, true).also {
                if (it !== decoded) decoded.recycle()
            }
        } else {
            decoded
        }

        val target = File(context.filesDir, ClassicCustomFileName)
        val tmp = File(context.filesDir, "$ClassicCustomFileName.tmp")
        FileOutputStream(tmp).use { out ->
            scaled.compress(Bitmap.CompressFormat.JPEG, 92, out)
        }
        scaled.recycle()
        if (!tmp.renameTo(target)) {
            tmp.copyTo(target, overwrite = true)
            tmp.delete()
        }
        Uri.fromFile(target).buildUpon()
            .appendQueryParameter("v", System.currentTimeMillis().toString())
            .build()
            .toString()
    }.getOrNull()
}

internal fun clearClassicCustomImage(context: Context) {
    runCatching {
        val file = File(context.filesDir, ClassicCustomFileName)
        if (file.exists()) file.delete()
    }
}
