package com.mochyy.mochymusic.cast

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import android.util.LruCache
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.ByteArrayOutputStream

/**
 * Renders transparent white blurred lyric line PNGs for Roku SceneGraph (which has no live text blur).
 *
 * Blur tiers follow Dezzy's lyrics progression (`MochyLyrics.kt` / `MetroLyrics.kt`):
 * - tier 1 (|distance| == 1): soft blur (radius 2 px)
 * - tier 2 (|distance| == 2): medium blur (radius 4 px)
 * - tier 3 (|distance| >= 3): deep blur (radius 7 px)
 *
 * Pure white RGB with a two-pass separable alpha blur avoids dark fringes and runs fast on-device.
 */
object TvLyricBlurRenderer {
    /** Matches Roku's 3 lyric viewports (width px, font size px) so Label <-> Poster swaps align cleanly. */
    data class ViewSpec(val key: String, val widthPx: Int, val fontSizePx: Int) {
        // room for two lines of text, so a long line wraps inside its own space and never meets the next one
        val heightPx: Int get() = fontSizePx * 2 + 28
    }

    val ViewSpecs: Map<String, ViewSpec> = mapOf(
        "v1" to ViewSpec("v1", widthPx = 668, fontSizePx = 52),
        "v3" to ViewSpec("v3", widthPx = 548, fontSizePx = 60),
        "v6" to ViewSpec("v6", widthPx = 780, fontSizePx = 48),
    )

    private const val MaxCacheEntries = 240
    private val cacheLock = Any()
    private val pngCache = LruCache<String, ByteArray>(MaxCacheEntries)

    fun radiusForTier(tier: Int): Int = when (tier.coerceIn(1, 3)) {
        1 -> 2
        2 -> 4
        else -> 7
    }

    fun renderLinePng(
        cacheTag: String,
        text: String,
        spec: ViewSpec,
        tier: Int,
    ): ByteArray? {
        val safeTier = tier.coerceIn(1, 3)
        val cleanText = text.trim()
        if (cleanText.isEmpty()) return null
        val key = "$cacheTag|${spec.key}|$safeTier|$cleanText"
        synchronized(cacheLock) {
            pngCache.get(key)?.let { return it }
        }
        val rendered = runCatching { drawBlurredTextPng(cleanText, spec, radiusForTier(safeTier)) }.getOrNull() ?: return null
        synchronized(cacheLock) {
            pngCache.put(key, rendered)
        }
        return rendered
    }

    private fun drawBlurredTextPng(text: String, spec: ViewSpec, radius: Int): ByteArray? {
        val w = spec.widthPx.coerceIn(64, 1280)
        val h = spec.heightPx.coerceIn(32, 240)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            color = Color.WHITE
            textSize = spec.fontSizePx.toFloat()
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val layout = StaticLayout.Builder
            .obtain(text, 0, text.length, paint, w)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setLineSpacing(0f, 1.0f)
            .setIncludePad(false)
            .setMaxLines(2)
            .setEllipsize(TextUtils.TruncateAt.END)
            .build()
        val topOffset = ((h - layout.height) / 2f).coerceAtLeast(0f)
        canvas.save()
        canvas.translate(0f, topOffset)
        layout.draw(canvas)
        canvas.restore()

        // Blur only the alpha channel (all pixels stay pure white RGB) to avoid dark edge halos.
        blurAlphaInPlace(bmp, radius)
        val out = ByteArrayOutputStream()
        val ok = bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
        bmp.recycle()
        return if (ok && out.size() > 0) out.toByteArray() else null
    }

    private fun blurAlphaInPlace(bmp: Bitmap, radius: Int) {
        if (radius <= 0) return
        val w = bmp.width
        val h = bmp.height
        val size = w * h
        val pixels = IntArray(size)
        val alpha = IntArray(size)
        val tmp = IntArray(size)
        bmp.getPixels(pixels, 0, w, 0, 0, w, h)
        for (i in 0 until size) {
            alpha[i] = (pixels[i] ushr 24) and 0xFF
        }
        val div = radius * 2 + 1
        // Horizontal pass
        for (y in 0 until h) {
            var sum = 0
            val row = y * w
            for (i in -radius..radius) sum += alpha[row + i.coerceIn(0, w - 1)]
            for (x in 0 until w) {
                tmp[row + x] = sum / div
                sum += alpha[row + (x + radius + 1).coerceIn(0, w - 1)] - alpha[row + (x - radius).coerceIn(0, w - 1)]
            }
        }
        // Vertical pass
        for (x in 0 until w) {
            var sum = 0
            for (i in -radius..radius) sum += tmp[i.coerceIn(0, h - 1) * w + x]
            for (y in 0 until h) {
                val a = (sum / div).coerceIn(0, 255)
                pixels[y * w + x] = (a shl 24) or 0x00FFFFFF
                sum += tmp[(y + radius + 1).coerceIn(0, h - 1) * w + x] - tmp[(y - radius).coerceIn(0, h - 1) * w + x]
            }
        }
        bmp.setPixels(pixels, 0, w, 0, 0, w, h)
    }

    /** Dynamic `CastMediaProxy` route serving `letra/<view>/<lineIndex>-<tier>.png` for one song. */
    class LyricBlurRoute(
        private val songKey: String,
        private val lines: List<String>,
        private val preferredViewKey: String,
    ) : CastRoute {
        private val warmScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        private var warmJob: Job? = null

        fun startWarmUp() {
            if (warmJob != null || lines.isEmpty()) return
            val orderedSpecs = buildList {
                ViewSpecs[preferredViewKey]?.let(::add)
                ViewSpecs.values.filter { it.key != preferredViewKey }.forEach(::add)
            }
            warmJob = warmScope.launch {
                // Only the first few lines are made ahead (the tv shows 3 at a time, all with the soft blur);
                // the rest are made when the tv asks for them, so the whole song is never done at once.
                val primary = orderedSpecs.firstOrNull() ?: return@launch
                val limit = minOf(lines.size, WarmLines)
                for (i in 0 until limit) {
                    if (!isActive) return@launch
                    val txt = lines[i]
                    if (txt.isBlank()) continue
                    renderLinePng(songKey, txt, primary, 1)
                }
            }
        }

        override suspend fun reply(path: String): RouteReply? {
            if (path == "ok.png" || path == "letra/ok.txt") {
                return RouteReply("text/plain", ByteArray(0))
            }
            // Expect: letra/<view>/<idx>-<tier>.png
            val match = PathRegex.matchEntire(path) ?: return null
            val viewKey = match.groupValues[1]
            val idx = match.groupValues[2].toIntOrNull() ?: return null
            val tier = match.groupValues[3].toIntOrNull() ?: return null
            val spec = ViewSpecs[viewKey] ?: return null
            val text = lines.getOrNull(idx) ?: return null
            val png = renderLinePng(songKey, text, spec, tier) ?: return null
            return RouteReply("image/png", png)
        }

        override fun close() {
            warmJob?.cancel()
            warmScope.cancel()
        }

        private companion object {
            const val WarmLines = 6
            val PathRegex = Regex("""^letra/(v1|v3|v6)/(\d+)-([1-3])\.png$""")
        }
    }
}
