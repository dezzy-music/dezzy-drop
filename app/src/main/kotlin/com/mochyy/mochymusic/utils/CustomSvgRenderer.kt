package com.mochyy.mochymusic.utils

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.RectF
import com.caverock.androidsvg.PreserveAspectRatio
import com.caverock.androidsvg.SVG
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.nio.charset.Charset
import java.util.zip.GZIPInputStream
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Sanitizes, normalizes, and renders user-imported SVG files for in-app icons, monochrome
 * status/navigation marks, and adaptive launcher shortcuts.
 */
internal object CustomSvgRenderer {

    private val BomRegex = Regex("^\uFEFF+")
    private val XmlPrologRegex = Regex("""^<\?xml[^>]*\?>""", RegexOption.IGNORE_CASE)
    private val XmlEncodingRegex = Regex("""encoding\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
    private const val MaxSvgBytes = 5 * 1024 * 1024
    private const val MonoMasterPx = 512
    private val CssVarDeclRegex = Regex("(--[A-Za-z0-9_-]+)\\s*:\\s*([^;}\\n]+)")
    private val CssVarUseRegex = Regex("var\\(\\s*(--[A-Za-z0-9_-]+)\\s*(?:,\\s*([^)]+))?\\)")
    private val DarkMediaRegex = Regex("@media\\s*\\([^)]*prefers-color-scheme\\s*:\\s*dark[^)]*\\)\\s*\\{(?:[^{}]|\\{[^{}]*\\})*\\}", RegexOption.IGNORE_CASE)
    private val LightMediaRegex = Regex("@media\\s*\\([^)]*prefers-color-scheme\\s*:\\s*light[^)]*\\)\\s*\\{((?:[^{}]|\\{[^{}]*\\})*)\\}", RegexOption.IGNORE_CASE)
    private val TransparentPropRegex = Regex("""(fill|stroke)\s*=\s*(["'])transparent\2""", RegexOption.IGNORE_CASE)
    private val TransparentCssRegex = Regex("""(fill|stroke)\s*:\s*transparent\b""", RegexOption.IGNORE_CASE)
    private val CurrentColorRegex = Regex("""\bcurrentColor\b""", RegexOption.IGNORE_CASE)
    private val RectTagRegex = Regex("""<rect\b((?:[^>"']|"[^"]*"|'[^']*')*?)/?>""", RegexOption.IGNORE_CASE)
    private val PathTagRegex = Regex("""<path\b((?:[^>"']|"[^"]*"|'[^']*')*?)(/?)>""", RegexOption.IGNORE_CASE)
    private val SvgOpenTagRegex = Regex("""<svg\b([^>]*)>""", RegexOption.IGNORE_CASE)
    private val ViewBoxAttrRegex = Regex("""\bviewBox\s*=""", RegexOption.IGNORE_CASE)
    private val WidthAttrRegex = Regex("""(?<![-\w:])width\s*=\s*(["'])([^"']+)\1""", RegexOption.IGNORE_CASE)
    private val HeightAttrRegex = Regex("""(?<![-\w:])height\s*=\s*(["'])([^"']+)\1""", RegexOption.IGNORE_CASE)
    private val FillAttrRegex = Regex("""\bfill\s*=\s*(["'])([^"']*)\1""", RegexOption.IGNORE_CASE)
    private val DAttrRegex = Regex("""\bd\s*=\s*(["'])([^"']*)\1""", RegexOption.IGNORE_CASE)
    private val StyleAttrRegex = Regex("""\bstyle\s*=\s*(["'])([^"']*)\1""", RegexOption.IGNORE_CASE)
    private val ClassAttrRegex = Regex("""\bclass\s*=\s*(["'])([^"']*)\1""", RegexOption.IGNORE_CASE)
    private val PathDRegex = Regex("""<path\b[^>]*\bd\s*=\s*(["'])([^"']+)\1""", RegexOption.IGNORE_CASE)
    private val PathTokenRegex = Regex("""[MmLlHhVvCcSsQqTtAaZz]|[+-]?(?:\d+\.?\d*|\.\d+)(?:[eE][+-]?\d+)?""")
    private val ShapeCoordRegex = Regex("""<(?:rect|circle|ellipse|line|polygon|polyline)\b([^>]+)/?>""", RegexOption.IGNORE_CASE)
    private val AttrNumberRegex = Regex("""(?<![-\w:])(?:x|y|x1|y1|x2|y2|cx|cy|r|rx|ry|width|height)\s*=\s*(["'])\s*(-?\d+(?:\.\d+)?)""", RegexOption.IGNORE_CASE)
    private val NumberRegex = Regex("""-?\d+(?:\.\d+)?""")

    /** Turns raw file bytes into text: gunzips .svgz, then picks utf-16 by bom or by `<` bytes, else the declared or utf-8 charset. */
    fun decodeSvg(bytes: ByteArray): String {
        val data = if (bytes.size >= 2 && bytes[0] == 0x1F.toByte() && bytes[1] == 0x8B.toByte()) {
            readCapped(GZIPInputStream(ByteArrayInputStream(bytes)))
        } else {
            bytes
        }
        val b0 = if (data.isNotEmpty()) data[0].toInt() and 0xFF else -1
        val b1 = if (data.size > 1) data[1].toInt() and 0xFF else -1
        val charset = when {
            b0 == 0xFF && b1 == 0xFE -> Charsets.UTF_16LE
            b0 == 0xFE && b1 == 0xFF -> Charsets.UTF_16BE
            b0 == 0x3C && b1 == 0x00 -> Charsets.UTF_16LE
            b0 == 0x00 && b1 == 0x3C -> Charsets.UTF_16BE
            else -> declaredCharset(data) ?: Charsets.UTF_8
        }
        return String(data, charset)
    }

    /** Reads at most 5 MB from [input] and decodes it; throws when the file is bigger. */
    fun readSvg(input: InputStream): String = decodeSvg(readCapped(input))

    private fun declaredCharset(data: ByteArray): Charset? {
        val head = String(data, 0, min(200, data.size), Charsets.ISO_8859_1)
        val name = XmlEncodingRegex.find(head)?.groupValues?.get(1) ?: return null
        if (name.startsWith("UTF-16", ignoreCase = true)) return null
        return runCatching { Charset.forName(name) }.getOrNull()
    }

    private fun readCapped(input: InputStream): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8192)
        input.use {
            while (true) {
                val n = it.read(buf)
                if (n < 0) break
                require(out.size() + n <= MaxSvgBytes) { "SVG too large" }
                out.write(buf, 0, n)
            }
        }
        return out.toByteArray()
    }

    /** Preprocesses raw SVG text so AndroidSVG 1.4 handles CSS vars, transparent fills, and missing viewBoxes reliably. */
    fun sanitizeSvg(raw: String): String {
        var text = raw.replace(BomRegex, "").trim()
        // a declared encoding (utf-16, iso-8859-1) would clash with the utf-8 bytes androidsvg is given
        text = XmlPrologRegex.replace(text, "").trim()
        require(text.contains("<svg", ignoreCase = true)) { "Invalid SVG" }

        text = LightMediaRegex.replace(text) { it.groupValues[1] }
        text = DarkMediaRegex.replace(text, "")

        val vars = LinkedHashMap<String, String>()
        CssVarDeclRegex.findAll(text).forEach { match ->
            vars[match.groupValues[1]] = match.groupValues[2].trim()
        }
        repeat(2) {
            text = CssVarUseRegex.replace(text) { match ->
                val key = match.groupValues[1]
                val fallback = match.groupValues[2].trim()
                vars[key] ?: fallback.ifEmpty { "currentColor" }
            }
        }

        text = TransparentPropRegex.replace(text) { "${it.groupValues[1]}=${it.groupValues[2]}none${it.groupValues[2]}" }
        text = TransparentCssRegex.replace(text) { "${it.groupValues[1]}: none" }
        text = CurrentColorRegex.replace(text, "#1C1C1E")
        text = ensureViewBox(text)
        return text
    }

    /** Adds a numeric viewBox when an `<svg>` has none and relies on `%` or omitted size attributes. */
    internal fun ensureViewBox(svgText: String): String {
        val openMatch = SvgOpenTagRegex.find(svgText) ?: return svgText
        val attrs = openMatch.groupValues[1]
        if (ViewBoxAttrRegex.containsMatchIn(attrs)) return svgText

        val w = parsePositivePx(WidthAttrRegex.find(attrs)?.groupValues?.get(2))
        val h = parsePositivePx(HeightAttrRegex.find(attrs)?.groupValues?.get(2))
        if (w != null && h != null) {
            val inserted = """ viewBox="0 0 ${formatNum(w)} ${formatNum(h)}""""
            return svgText.replaceRange(openMatch.range, "<svg$attrs$inserted>")
        }

        val estimated = estimateBounds(svgText) ?: ViewBoxBounds(0f, 0f, 100f, 100f)
        val vbW = max(1f, estimated.width)
        val vbH = max(1f, estimated.height)
        val inserted = """ viewBox="${formatNum(estimated.left)} ${formatNum(estimated.top)} ${formatNum(vbW)} ${formatNum(vbH)}""""
        return svgText.replaceRange(openMatch.range, "<svg$attrs$inserted>")
    }

    /** Strips full-canvas black/unstyled `<rect>` placeholders when an SVG renders as a solid black box. */
    internal fun stripFullCanvasBlackRects(svgText: String, vbWidth: Float, vbHeight: Float): String {
        var changed = false
        val stripped = RectTagRegex.replace(svgText) { match ->
            val attrs = match.groupValues[1]
            if (isLikelyOpaqueFullRect(attrs, vbWidth, vbHeight)) {
                changed = true
                ""
            } else {
                match.value
            }
        }
        return if (changed) stripped else svgText
    }

    /** Strips Potrace/vector-trace outer full-canvas rectangle subpaths so inverted cutout shapes become positive artwork. */
    internal fun stripFullCanvasFrameSubpaths(svgText: String): String {
        var changed = false
        val updated = PathTagRegex.replace(svgText) { match ->
            val attrs = match.groupValues[1]
            val selfClosing = match.groupValues[2] == "/"
            val dMatch = DAttrRegex.find(attrs) ?: return@replace match.value
            val quote = dMatch.groupValues[1]
            val dVal = dMatch.groupValues[2]
            val unwrapped = stripOuterFrameSubpathFromD(dVal) ?: return@replace match.value
            changed = true
            val newAttrs = attrs.replaceRange(dMatch.range, "d=$quote$unwrapped$quote").trimEnd()
            if (selfClosing) "<path$newAttrs/>" else "<path$newAttrs>"
        }
        return if (changed) updated else svgText
    }

    internal fun forceEvenOddFillRule(svgText: String): String {
        val openMatch = SvgOpenTagRegex.find(svgText) ?: return svgText
        val attrs = openMatch.groupValues[1]
        if (attrs.contains("fill-rule", ignoreCase = true)) return svgText
        return svgText.replaceRange(openMatch.range, """<svg$attrs fill-rule="evenodd">""")
    }

    fun parse(sanitizedSvg: String): SVG {
        val svg = SVG.getFromString(sanitizedSvg)
        normalizeSvgDimensions(svg)
        return svg
    }

    fun normalizeSvgDimensions(svg: SVG) {
        val vb = svg.documentViewBox
        val w = svg.documentWidth
        val h = svg.documentHeight
        if (vb == null) {
            val boxW = if (w > 0f) w else 100f
            val boxH = if (h > 0f) h else 100f
            svg.setDocumentViewBox(0f, 0f, boxW, boxH)
        }
        runCatching {
            svg.setDocumentWidth("100%")
            svg.setDocumentHeight("100%")
        }
        svg.documentPreserveAspectRatio = PreserveAspectRatio.LETTERBOX
    }

    /** Renders full-color SVG bitmap, fixing solid-black rect/frame occlusion and cropping excess whitespace. */
    fun renderColorBitmap(
        sanitizedSvg: String,
        sizePx: Int,
        paddingFraction: Float,
        tintDarkMonoWhite: Boolean = false,
    ): Bitmap {
        val hiSize = max(sizePx, 256)
        var svg = parse(sanitizedSvg)
        var hiBmp = drawSvgRaw(svg, hiSize)
        // a logo on a black background keeps its background; only empty dark boxes and frames get stripped
        if ((isSolidDarkSquare(hiBmp) || hasDarkOuterFrame(hiBmp)) && !hasLightArt(hiBmp)) {
            val vb = svg.documentViewBox
            val withoutRects = stripFullCanvasBlackRects(
                sanitizedSvg,
                vb?.width() ?: 100f,
                vb?.height() ?: 100f,
            )
            val withoutFrames = stripFullCanvasFrameSubpaths(withoutRects)
            val candidates = buildList {
                if (withoutFrames != sanitizedSvg) add(withoutFrames)
                if (withoutRects != sanitizedSvg && withoutRects != withoutFrames) add(withoutRects)
                add(forceEvenOddFillRule(withoutFrames))
            }.distinct()
            for (candidate in candidates) {
                val altSvg = runCatching { parse(candidate) }.getOrNull() ?: continue
                val altBmp = drawSvgRaw(altSvg, hiSize)
                if (hasVisiblePixels(altBmp) && !isSolidDarkSquare(altBmp) && !hasDarkOuterFrame(altBmp)) {
                    hiBmp.recycle()
                    hiBmp = altBmp
                    break
                }
                altBmp.recycle()
            }
        }
        val cropped = cropToOpaqueBounds(hiBmp)
        if (cropped !== hiBmp) hiBmp.recycle()
        val fitted = fitIntoSquare(cropped, sizePx, paddingFraction)
        if (cropped !== fitted) cropped.recycle()

        if (tintDarkMonoWhite && isMonochromeDark(fitted)) {
            val canvas = Canvas(fitted)
            canvas.drawColor(android.graphics.Color.WHITE, PorterDuff.Mode.SRC_IN)
        }
        return fitted
    }

    /**
     * The white mark at full quality, with nothing left over around it: a silhouette for simple logos, light and shade
     * for detailed art. Every size is made from this one with [fitMono].
     */
    fun renderMonoMaster(sanitizedSvg: String): Bitmap {
        val colorBmp = renderColorBitmap(sanitizedSvg, MonoMasterPx, paddingFraction = 0f, tintDarkMonoWhite = false)
        val mono = extractMonoMask(colorBmp)
        colorBmp.recycle()
        val cropped = cropToOpaqueBounds(mono)
        if (cropped !== mono) mono.recycle()
        return cropped
    }

    /** [master] at [sizePx], for navbar icons, launch splash, notification icons and TVs. */
    fun fitMono(master: Bitmap, sizePx: Int, paddingFraction: Float): Bitmap {
        val avail = max(1f, sizePx * (1f - 2f * paddingFraction))
        val scale = min(avail / master.width, avail / master.height)
        if (scale >= 1f) return fitIntoSquare(master, sizePx, paddingFraction)
        val w = (master.width * scale).roundToInt().coerceIn(1, sizePx)
        val h = (master.height * scale).roundToInt().coerceIn(1, sizePx)
        val pixels = IntArray(master.width * master.height)
        master.getPixels(pixels, 0, master.width, 0, 0, master.width, master.height)
        for (i in pixels.indices) pixels[i] = pixels[i] ushr 24
        val small = MonoMark.sharpen(MonoMark.shrink(pixels, master.width, master.height, w, h), w, h, 0.5f)
        for (i in small.indices) small[i] = (small[i] shl 24) or 0x00FFFFFF
        val out = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        out.setPixels(small, 0, w, (sizePx - w) / 2, (sizePx - h) / 2, w, h)
        return out
    }

    private fun drawSvgRaw(svg: SVG, sizePx: Int): Bitmap {
        val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        svg.renderToCanvas(canvas, RectF(0f, 0f, sizePx.toFloat(), sizePx.toFloat()))
        return bmp
    }

    private fun isSolidDarkSquare(bmp: Bitmap): Boolean {
        val w = bmp.width
        val h = bmp.height
        val pixels = IntArray(w * h)
        bmp.getPixels(pixels, 0, w, 0, 0, w, h)
        var opaqueCount = 0
        var darkCount = 0
        for (p in pixels) {
            val a = (p ushr 24) and 0xFF
            if (a > 240) {
                opaqueCount++
                val r = (p ushr 16) and 0xFF
                val g = (p ushr 8) and 0xFF
                val b = p and 0xFF
                if (r < 24 && g < 24 && b < 24) darkCount++
            }
        }
        val total = pixels.size.toFloat()
        return opaqueCount / total > 0.94f && darkCount / total > 0.94f
    }

    private fun hasDarkOuterFrame(bmp: Bitmap): Boolean {
        val w = bmp.width
        val h = bmp.height
        if (w < 4 || h < 4) return false
        val pixels = IntArray(w * h)
        bmp.getPixels(pixels, 0, w, 0, 0, w, h)
        var edgeTotal = 0
        var edgeDark = 0
        fun checkPixel(x: Int, y: Int) {
            edgeTotal++
            val p = pixels[y * w + x]
            val a = (p ushr 24) and 0xFF
            val r = (p ushr 16) and 0xFF
            val g = (p ushr 8) and 0xFF
            val b = p and 0xFF
            if (a > 200 && r < 28 && g < 28 && b < 28) edgeDark++
        }
        for (x in 0 until w) {
            checkPixel(x, 1)
            checkPixel(x, h - 2)
        }
        for (y in 0 until h) {
            checkPixel(1, y)
            checkPixel(w - 2, y)
        }
        return edgeTotal > 0 && edgeDark.toFloat() / edgeTotal > 0.85f
    }

    private fun hasLightArt(bmp: Bitmap): Boolean {
        val pixels = IntArray(bmp.width * bmp.height)
        bmp.getPixels(pixels, 0, bmp.width, 0, 0, bmp.width, bmp.height)
        val light = pixels.count {
            ((it ushr 24) and 0xFF) > 200 && max((it ushr 16) and 0xFF, max((it ushr 8) and 0xFF, it and 0xFF)) > 96
        }
        return light.toFloat() / pixels.size > 0.005f
    }

    internal fun hasVisiblePixels(bmp: Bitmap): Boolean {
        val w = bmp.width
        val h = bmp.height
        val pixels = IntArray(w * h)
        bmp.getPixels(pixels, 0, w, 0, 0, w, h)
        return pixels.any { ((it ushr 24) and 0xFF) > 16 }
    }

    private fun isMonochromeDark(bmp: Bitmap): Boolean {
        val w = bmp.width
        val h = bmp.height
        val pixels = IntArray(w * h)
        bmp.getPixels(pixels, 0, w, 0, 0, w, h)
        var visible = 0
        var dark = 0
        for (p in pixels) {
            val a = (p ushr 24) and 0xFF
            if (a < 24) continue
            visible++
            val r = (p ushr 16) and 0xFF
            val g = (p ushr 8) and 0xFF
            val b = p and 0xFF
            val lum = (0.299f * r + 0.587f * g + 0.114f * b) / 255f
            val spread = max(r, max(g, b)) - min(r, min(g, b))
            if (lum < 0.25f && spread < 35) dark++
        }
        return visible > 0 && dark.toFloat() / visible > 0.92f
    }

    private fun extractMonoMask(src: Bitmap): Bitmap {
        val w = src.width
        val h = src.height
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val pixels = IntArray(w * h)
        src.getPixels(pixels, 0, w, 0, 0, w, h)

        // Find the opaque bounding box so aspect-ratio letterbox margins never fool edge sampling
        // or get inverted into solid white borders.
        var minX = w
        var minY = h
        var maxX = -1
        var maxY = -1
        for (y in 0 until h) {
            val row = y * w
            for (x in 0 until w) {
                if (((pixels[row + x] ushr 24) and 0xFF) > 24) {
                    if (x < minX) minX = x
                    if (x > maxX) maxX = x
                    if (y < minY) minY = y
                    if (y > maxY) maxY = y
                }
            }
        }
        if (maxX < minX || maxY < minY) {
            out.setPixels(pixels, 0, w, 0, 0, w, h)
            return out
        }

        var edgeOpaque = 0
        var edgeTotal = 0
        var rSum = 0L
        var gSum = 0L
        var bSum = 0L
        fun sampleEdge(x: Int, y: Int) {
            if (x !in minX..maxX || y !in minY..maxY) return
            edgeTotal++
            val p = pixels[y * w + x]
            val a = (p ushr 24) and 0xFF
            if (a > 200) {
                edgeOpaque++
                rSum += (p ushr 16) and 0xFF
                gSum += (p ushr 8) and 0xFF
                bSum += p and 0xFF
            }
        }
        val boxW = maxX - minX + 1
        val boxH = maxY - minY + 1
        val topY = if (boxH > 2) minY + 1 else minY
        val botY = if (boxH > 2) maxY - 1 else maxY
        val leftX = if (boxW > 2) minX + 1 else minX
        val rightX = if (boxW > 2) maxX - 1 else maxX
        for (x in minX..maxX) {
            sampleEdge(x, topY)
            if (botY != topY) sampleEdge(x, botY)
        }
        for (y in minY..maxY) {
            sampleEdge(leftX, y)
            if (rightX != leftX) sampleEdge(rightX, y)
        }
        // Standard transparent-background SVG -> keep alpha silhouette in solid white.
        if (edgeTotal == 0 || edgeOpaque.toFloat() / edgeTotal < 0.65f) {
            val flat = IntArray(pixels.size) { pixels[it] ushr 24 }
            val alpha = MonoMark.tonal(pixels, flat, w, h, background = false) ?: flat
            for (i in pixels.indices) pixels[i] = (alpha[i] shl 24) or 0x00FFFFFF
            out.setPixels(pixels, 0, w, 0, 0, w, h)
            return out
        }

        // Opaque-background SVG card (any color, not just dark/black): estimate perimeter RGB
        // background color, knock it out by RGB distance while preserving transparent cutouts (fill-rule)
        // strictly inside the card bounds.
        val bgR = (rSum / max(1, edgeOpaque)).toInt()
        val bgG = (gSum / max(1, edgeOpaque)).toInt()
        val bgB = (bSum / max(1, edgeOpaque)).toInt()
        val bgArgb = (0xFF shl 24) or (bgR shl 16) or (bgG shl 8) or bgB
        val bgLuma = pixelLuma(bgArgb)
        var edgeNear = 0
        fun countNear(x: Int, y: Int) {
            val p = pixels[y * w + x]
            if ((p ushr 24) <= 200) return
            val away = max(abs(((p ushr 16) and 0xFF) - bgR), max(abs(((p ushr 8) and 0xFF) - bgG), abs((p and 0xFF) - bgB)))
            if (away < 40) edgeNear++
        }
        for (x in minX..maxX) {
            countNear(x, topY)
            if (botY != topY) countNear(x, botY)
        }
        for (y in minY..maxY) {
            countNear(leftX, y)
            if (rightX != leftX) countNear(rightX, y)
        }
        val art = pixels.copyOf()
        for (y in 0 until h) {
            val row = y * w
            val inY = y in minY..maxY
            for (x in 0 until w) {
                val i = row + x
                if (!inY || x !in minX..maxX) {
                    pixels[i] = 0
                    continue
                }
                val p = pixels[i]
                val a = (p ushr 24) and 0xFF
                val cutoutAlpha = if (a < 200) 255 - a else 0
                val colorAlpha = if (a >= 16) {
                    val dr = abs(((p ushr 16) and 0xFF) - bgR)
                    val dg = abs(((p ushr 8) and 0xFF) - bgG)
                    val db = abs((p and 0xFF) - bgB)
                    val dist = max(dr, max(dg, db))
                    val lumDiff = abs(pixelLuma(p) - bgLuma)
                    val delta = max(dist, lumDiff)
                    ((delta - 24) * 255 / 96).coerceIn(0, 255) * a / 255
                } else {
                    0
                }
                val newAlpha = max(cutoutAlpha, colorAlpha)
                pixels[i] = (newAlpha shl 24) or 0x00FFFFFF
            }
        }
        // a picture that fills the card has no single colour behind it, so nothing is knocked out of it
        val plainBackdrop = edgeNear.toFloat() / max(1, edgeOpaque) > 0.7f
        val flat = IntArray(pixels.size) { pixels[it] ushr 24 }
        MonoMark.tonal(art, flat, w, h, background = plainBackdrop)?.let { alpha ->
            for (i in pixels.indices) pixels[i] = (alpha[i] shl 24) or 0x00FFFFFF
        }
        out.setPixels(pixels, 0, w, 0, 0, w, h)
        return out
    }

    private fun pixelLuma(argb: Int): Int {
        val r = (argb ushr 16) and 0xFF
        val g = (argb ushr 8) and 0xFF
        val b = argb and 0xFF
        return (299 * r + 587 * g + 114 * b) / 1000
    }

    private fun cropToOpaqueBounds(src: Bitmap): Bitmap {
        val w = src.width
        val h = src.height
        val pixels = IntArray(w * h)
        src.getPixels(pixels, 0, w, 0, 0, w, h)
        var minX = w
        var minY = h
        var maxX = -1
        var maxY = -1
        for (y in 0 until h) {
            val row = y * w
            for (x in 0 until w) {
                val a = (pixels[row + x] ushr 24) and 0xFF
                if (a > 8) {
                    if (x < minX) minX = x
                    if (x > maxX) maxX = x
                    if (y < minY) minY = y
                    if (y > maxY) maxY = y
                }
            }
        }
        if (maxX < minX || maxY < minY) return src
        val bw = maxX - minX + 1
        val bh = maxY - minY + 1
        if (bw == w && bh == h) return src
        return Bitmap.createBitmap(src, minX, minY, bw, bh)
    }

    private fun fitIntoSquare(src: Bitmap, sizePx: Int, paddingFraction: Float): Bitmap {
        val out = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val pad = sizePx * paddingFraction
        val avail = max(1f, sizePx - 2f * pad)
        val scale = min(avail / max(1, src.width), avail / max(1, src.height))
        val dstW = src.width * scale
        val dstH = src.height * scale
        val left = (sizePx - dstW) / 2f
        val top = (sizePx - dstH) / 2f
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        canvas.drawBitmap(src, null, RectF(left, top, left + dstW, top + dstH), paint)
        return out
    }

    private fun isLikelyOpaqueFullRect(attrs: String, vbWidth: Float, vbHeight: Float): Boolean {
        val fill = FillAttrRegex.find(attrs)?.groupValues?.get(2)?.trim()?.lowercase()
        val style = StyleAttrRegex.find(attrs)?.groupValues?.get(2)?.trim()?.lowercase().orEmpty()
        val hasClass = ClassAttrRegex.containsMatchIn(attrs)
        if (fill == "none" || "fill:none" in style.replace(" ", "")) return false
        val isBlackOrImplicit = (fill == null && !hasClass && "fill:" !in style) ||
            fill in listOf("black", "#000", "#000000", "rgb(0,0,0)") ||
            "fill:black" in style.replace(" ", "") ||
            "fill:#000" in style.replace(" ", "")
        if (!isBlackOrImplicit) return false

        val rw = WidthAttrRegex.find(attrs)?.groupValues?.get(2)?.trim() ?: return false
        val rh = HeightAttrRegex.find(attrs)?.groupValues?.get(2)?.trim() ?: return false
        val wFull = rw == "100%" || (parsePositivePx(rw)?.let { it >= vbWidth * 0.9f } == true)
        val hFull = rh == "100%" || (parsePositivePx(rh)?.let { it >= vbHeight * 0.9f } == true)
        return wFull && hFull
    }

    private fun parsePositivePx(raw: String?): Float? {
        val clean = raw?.trim()?.lowercase() ?: return null
        if (clean.endsWith("%")) return null
        val numeric = clean.removeSuffix("px").toFloatOrNull() ?: return null
        return numeric.takeIf { it > 0f }
    }

    private data class ViewBoxBounds(val left: Float, val top: Float, val width: Float, val height: Float)

    private fun estimateBounds(svgText: String): ViewBoxBounds? {
        var maxCoord = 0f
        PathDRegex.findAll(svgText).forEach { match ->
            NumberRegex.findAll(match.groupValues[2]).forEach { num ->
                val v = num.value.toFloatOrNull() ?: return@forEach
                if (v > maxCoord && v < 100_000f) maxCoord = v
            }
        }
        ShapeCoordRegex.findAll(svgText).forEach { match ->
            AttrNumberRegex.findAll(match.groupValues[1]).forEach { attrNum ->
                val v = attrNum.groupValues[2].toFloatOrNull() ?: return@forEach
                if (v > maxCoord && v < 100_000f) maxCoord = v
            }
        }
        if (maxCoord <= 0f) return null
        val size = when {
            maxCoord <= 24f -> 24f
            maxCoord <= 32f -> 32f
            maxCoord <= 48f -> 48f
            maxCoord <= 64f -> 64f
            maxCoord <= 128f -> 128f
            maxCoord <= 256f -> 256f
            maxCoord <= 512f -> 512f
            maxCoord <= 1024f -> 1024f
            else -> maxCoord
        }
        return ViewBoxBounds(0f, 0f, size, size)
    }

    private fun stripOuterFrameSubpathFromD(d: String): String? {
        val tokens = PathTokenRegex.findAll(d).toList()
        if (tokens.size < 8) return null
        val firstCmd = tokens[0].value
        if (firstCmd != "M" && firstCmd != "m") return null

        var idx = 1
        val startX = tokens.getOrNull(idx)?.value?.toFloatOrNull() ?: return null
        val startY = tokens.getOrNull(idx + 1)?.value?.toFloatOrNull() ?: return null
        idx += 2

        var curX = startX
        var curY = startY
        var minX0 = startX
        var maxX0 = startX
        var minY0 = startY
        var maxY0 = startY
        var points0 = 1
        var closed0 = false
        var cmd0 = if (firstCmd == "M") 'L' else 'l'
        var subpath0EndIdx = -1

        fun recordPoint0(x: Float, y: Float) {
            if (x < minX0) minX0 = x
            if (x > maxX0) maxX0 = x
            if (y < minY0) minY0 = y
            if (y > maxY0) maxY0 = y
            points0++
        }

        while (idx < tokens.size) {
            val tok = tokens[idx].value
            if (tok.length == 1 && tok[0].isLetter()) {
                when (val ch = tok[0]) {
                    'Z', 'z' -> {
                        curX = startX
                        curY = startY
                        closed0 = true
                        subpath0EndIdx = idx + 1
                        break
                    }
                    'M', 'm' -> {
                        subpath0EndIdx = idx
                        break
                    }
                    'L', 'l', 'H', 'h', 'V', 'v' -> {
                        cmd0 = ch
                        idx++
                        continue
                    }
                    else -> return null
                }
            }
            when (cmd0) {
                'L', 'l' -> {
                    val x = tokens.getOrNull(idx)?.value?.toFloatOrNull() ?: return null
                    val y = tokens.getOrNull(idx + 1)?.value?.toFloatOrNull() ?: return null
                    idx += 2
                    curX = if (cmd0 == 'l') curX + x else x
                    curY = if (cmd0 == 'l') curY + y else y
                    recordPoint0(curX, curY)
                }
                'H', 'h' -> {
                    val x = tokens.getOrNull(idx)?.value?.toFloatOrNull() ?: return null
                    idx++
                    curX = if (cmd0 == 'h') curX + x else x
                    recordPoint0(curX, curY)
                }
                'V', 'v' -> {
                    val y = tokens.getOrNull(idx)?.value?.toFloatOrNull() ?: return null
                    idx++
                    curY = if (cmd0 == 'v') curY + y else y
                    recordPoint0(curX, curY)
                }
                else -> return null
            }
        }

        val w0 = maxX0 - minX0
        val h0 = maxY0 - minY0
        if (subpath0EndIdx !in 1 until tokens.size || points0 < 4 || w0 <= 0f || h0 <= 0f) return null
        if (!closed0 && (abs(curX - startX) > max(2f, w0 * 0.02f) || abs(curY - startY) > max(2f, h0 * 0.02f))) {
            return null
        }

        val nextTok = tokens[subpath0EndIdx]
        if (nextTok.value != "M" && nextTok.value != "m") return null

        val innerBounds = computeSubpathsBounds(tokens, subpath0EndIdx, curX, curY) ?: return null
        val tol = max(w0, h0) * 0.03f
        val encloses = innerBounds.minX >= minX0 - tol &&
            innerBounds.maxX <= maxX0 + tol &&
            innerBounds.minY >= minY0 - tol &&
            innerBounds.maxY <= maxY0 + tol
        val smallerInside = (innerBounds.maxX - innerBounds.minX) < w0 * 0.99f ||
            (innerBounds.maxY - innerBounds.minY) < h0 * 0.99f
        if (!encloses || !smallerInside) return null

        if (nextTok.value == "M") return d.substring(nextTok.range.first)

        val dx = tokens.getOrNull(subpath0EndIdx + 1)?.value?.toFloatOrNull() ?: return null
        val dy = tokens.getOrNull(subpath0EndIdx + 2)?.value?.toFloatOrNull() ?: return null
        val absX = curX + dx
        val absY = curY + dy
        val afterDyIdx = subpath0EndIdx + 3
        val nextIsNumber = afterDyIdx < tokens.size && !tokens[afterDyIdx].value[0].isLetter()
        val suffix = d.substring(tokens[subpath0EndIdx + 2].range.last + 1)
        val connector = if (nextIsNumber) " l" else ""
        return "M${formatNum(absX)} ${formatNum(absY)}$connector$suffix"
    }

    private data class PathBounds(val minX: Float, val maxX: Float, val minY: Float, val maxY: Float)

    private fun computeSubpathsBounds(
        tokens: List<MatchResult>,
        startIndex: Int,
        initialX: Float,
        initialY: Float,
    ): PathBounds? {
        var idx = startIndex
        var rx = initialX
        var ry = initialY
        var rStartX = initialX
        var rStartY = initialY
        var cmd = ' '
        var minX = Float.POSITIVE_INFINITY
        var maxX = Float.NEGATIVE_INFINITY
        var minY = Float.POSITIVE_INFINITY
        var maxY = Float.NEGATIVE_INFINITY
        var count = 0

        fun addPt(x: Float, y: Float) {
            if (x < minX) minX = x
            if (x > maxX) maxX = x
            if (y < minY) minY = y
            if (y > maxY) maxY = y
            count++
        }

        while (idx < tokens.size) {
            val tok = tokens[idx].value
            if (tok.length == 1 && tok[0].isLetter()) {
                cmd = tok[0]
                idx++
                if (cmd == 'Z' || cmd == 'z') {
                    rx = rStartX
                    ry = rStartY
                }
                continue
            }
            when (cmd) {
                'M', 'm', 'L', 'l', 'T', 't' -> {
                    val x = tokens.getOrNull(idx)?.value?.toFloatOrNull() ?: return null
                    val y = tokens.getOrNull(idx + 1)?.value?.toFloatOrNull() ?: return null
                    idx += 2
                    val rel = cmd.isLowerCase()
                    rx = if (rel) rx + x else x
                    ry = if (rel) ry + y else y
                    if (cmd == 'M' || cmd == 'm') {
                        rStartX = rx
                        rStartY = ry
                        cmd = if (cmd == 'm') 'l' else 'L'
                    }
                    addPt(rx, ry)
                }
                'H', 'h' -> {
                    val x = tokens.getOrNull(idx)?.value?.toFloatOrNull() ?: return null
                    idx++
                    rx = if (cmd == 'h') rx + x else x
                    addPt(rx, ry)
                }
                'V', 'v' -> {
                    val y = tokens.getOrNull(idx)?.value?.toFloatOrNull() ?: return null
                    idx++
                    ry = if (cmd == 'v') ry + y else y
                    addPt(rx, ry)
                }
                'S', 's', 'Q', 'q' -> {
                    val x1 = tokens.getOrNull(idx)?.value?.toFloatOrNull() ?: return null
                    val y1 = tokens.getOrNull(idx + 1)?.value?.toFloatOrNull() ?: return null
                    val x = tokens.getOrNull(idx + 2)?.value?.toFloatOrNull() ?: return null
                    val y = tokens.getOrNull(idx + 3)?.value?.toFloatOrNull() ?: return null
                    idx += 4
                    val rel = cmd.isLowerCase()
                    addPt(if (rel) rx + x1 else x1, if (rel) ry + y1 else y1)
                    rx = if (rel) rx + x else x
                    ry = if (rel) ry + y else y
                    addPt(rx, ry)
                }
                'C', 'c' -> {
                    val x1 = tokens.getOrNull(idx)?.value?.toFloatOrNull() ?: return null
                    val y1 = tokens.getOrNull(idx + 1)?.value?.toFloatOrNull() ?: return null
                    val x2 = tokens.getOrNull(idx + 2)?.value?.toFloatOrNull() ?: return null
                    val y2 = tokens.getOrNull(idx + 3)?.value?.toFloatOrNull() ?: return null
                    val x = tokens.getOrNull(idx + 4)?.value?.toFloatOrNull() ?: return null
                    val y = tokens.getOrNull(idx + 5)?.value?.toFloatOrNull() ?: return null
                    idx += 6
                    val rel = cmd == 'c'
                    addPt(if (rel) rx + x1 else x1, if (rel) ry + y1 else y1)
                    addPt(if (rel) rx + x2 else x2, if (rel) ry + y2 else y2)
                    rx = if (rel) rx + x else x
                    ry = if (rel) ry + y else y
                    addPt(rx, ry)
                }
                'A', 'a' -> {
                    val x = tokens.getOrNull(idx + 5)?.value?.toFloatOrNull() ?: return null
                    val y = tokens.getOrNull(idx + 6)?.value?.toFloatOrNull() ?: return null
                    idx += 7
                    val rel = cmd == 'a'
                    rx = if (rel) rx + x else x
                    ry = if (rel) ry + y else y
                    addPt(rx, ry)
                }
                else -> return null
            }
        }
        return if (count >= 2) PathBounds(minX, maxX, minY, maxY) else null
    }

    private fun formatNum(v: Float): String {
        val rounded = v.roundToInt()
        return if (abs(v - rounded) < 0.001f) rounded.toString() else v.toString()
    }
}
