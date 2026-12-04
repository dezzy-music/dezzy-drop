package com.mochyy.mochymusic.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.GZIPOutputStream

class CustomSvgRendererTest {

    @Test
    fun `sanitizeSvg resolves css vars and transparent fill to none`() {
        val raw = """
            <svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24">
              <style>:root { --bg: transparent; --fg: #ff5500; }</style>
              <rect width="24" height="24" fill="var(--bg)" />
              <path d="M4 4h16v16H4z" fill="var(--fg, #000)" />
            </svg>
        """.trimIndent()
        val clean = CustomSvgRenderer.sanitizeSvg(raw)
        assertTrue(clean.contains("fill=\"none\""))
        assertTrue(clean.contains("fill=\"#ff5500\""))
        assertFalse(clean.contains("var(--"))
    }

    @Test
    fun `sanitizeSvg adds estimated viewBox when svg has percentage size and no viewBox`() {
        val raw = """
            <svg xmlns="http://www.w3.org/2000/svg" width="100%" height="100%">
              <path d="M50 50 L450 50 L450 450 Z" fill="#111111" />
            </svg>
        """.trimIndent()
        val clean = CustomSvgRenderer.sanitizeSvg(raw)
        assertTrue(clean.contains("viewBox=\"0 0 512 512\""))
    }

    @Test
    fun `stripFullCanvasBlackRects removes unstyled full-size black rect`() {
        val svg = """
            <svg viewBox="0 0 24 24">
              <rect width="24" height="24" />
              <circle cx="12" cy="12" r="6" fill="#ffffff" />
            </svg>
        """.trimIndent()
        val stripped = CustomSvgRenderer.stripFullCanvasBlackRects(svg, 24f, 24f)
        assertFalse(stripped.contains("<rect"))
        assertTrue(stripped.contains("<circle"))
    }

    @Test
    fun `stripFullCanvasFrameSubpaths removes Potrace outer box and converts m to M using closed start point`() {
        val svg = """
            <svg viewBox="0 0 1024 1024">
              <g transform="translate(0,1024) scale(0.1,-0.1)" fill="#000000" stroke="none">
                <path d="M0 5120 l0 -5120 5120 0 5120 0 0 5120 0 5120 -5120 0 -5120 0 0
                -5120z m5941 3620 c43 -31 -1000 -500 -1200 -800z m-100 -200 c50 0 50 -100 0 -100z"/>
              </g>
            </svg>
        """.trimIndent()
        val stripped = CustomSvgRenderer.stripFullCanvasFrameSubpaths(svg)
        assertFalse(stripped.contains("M0 5120"))
        assertFalse(stripped.contains("//>"))
        assertTrue(stripped.contains("d=\"M5941 8740 c43 -31"))
        assertTrue(stripped.contains("m-100 -200"))
        assertTrue(stripped.contains("0 -100z\"/>"))
    }

    @Test
    fun `stripFullCanvasFrameSubpaths preserves implicit relative lineto after converted m`() {
        val svg = """
            <svg viewBox="0 0 100 100">
              <path d="M0 0 H100 V100 H0 Z m20 20 30 0 0 30 z"/>
            </svg>
        """.trimIndent()
        val stripped = CustomSvgRenderer.stripFullCanvasFrameSubpaths(svg)
        assertTrue(stripped.contains("d=\"M20 20 l 30 0 0 30 z\"") || stripped.contains("d=\"M20 20 l30 0 0 30 z\""))
    }

    @Test
    fun `stripFullCanvasFrameSubpaths ignores non-rectangular curved outer path`() {
        val svg = """
            <svg viewBox="0 0 100 100">
              <path d="M50 0 C80 0 100 20 100 50 C100 80 80 100 50 100 Z M30 30 L70 30 L70 70 Z"/>
            </svg>
        """.trimIndent()
        val stripped = CustomSvgRenderer.stripFullCanvasFrameSubpaths(svg)
        assertTrue(stripped == svg)
    }

    private val sample = "<svg viewBox=\"0 0 24 24\"><path d=\"M0 0h24v24z\"/></svg>"

    @Test
    fun `decodeSvg reads plain utf-8 and utf-8 bom`() {
        assertEquals(sample, CustomSvgRenderer.decodeSvg(sample.toByteArray(Charsets.UTF_8)))
        val bom = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + sample.toByteArray(Charsets.UTF_8)
        assertEquals(sample, CustomSvgRenderer.decodeSvg(bom).trimStart('﻿'))
    }

    @Test
    fun `decodeSvg reads utf-16 with and without bom`() {
        val le = byteArrayOf(0xFF.toByte(), 0xFE.toByte()) + sample.toByteArray(Charsets.UTF_16LE)
        val be = byteArrayOf(0xFE.toByte(), 0xFF.toByte()) + sample.toByteArray(Charsets.UTF_16BE)
        assertEquals(sample, CustomSvgRenderer.decodeSvg(le).trimStart('﻿'))
        assertEquals(sample, CustomSvgRenderer.decodeSvg(be).trimStart('﻿'))
        assertEquals(sample, CustomSvgRenderer.decodeSvg(sample.toByteArray(Charsets.UTF_16LE)))
        assertEquals(sample, CustomSvgRenderer.decodeSvg(sample.toByteArray(Charsets.UTF_16BE)))
    }

    @Test
    fun `decodeSvg gunzips svgz`() {
        val out = ByteArrayOutputStream()
        GZIPOutputStream(out).use { it.write(sample.toByteArray(Charsets.UTF_8)) }
        assertEquals(sample, CustomSvgRenderer.decodeSvg(out.toByteArray()))
    }

    @Test
    fun `readSvg rejects files over 5 MB`() {
        val big = ByteArray(5 * 1024 * 1024 + 1) { 'a'.code.toByte() }
        val failure = runCatching { CustomSvgRenderer.readSvg(ByteArrayInputStream(big)) }.exceptionOrNull()
        assertTrue(failure is IllegalArgumentException)
    }

    @Test
    fun `sanitizeSvg drops the xml prolog`() {
        val clean = CustomSvgRenderer.sanitizeSvg("<?xml version=\"1.0\" encoding=\"UTF-16\"?>\n$sample")
        assertTrue(clean.startsWith("<svg"))
        assertFalse(clean.contains("<?xml"))
    }

    @Test
    fun `ensureViewBox ignores stroke-width when reading width`() {
        val out = CustomSvgRenderer.ensureViewBox("<svg stroke-width=\"2\" width=\"24\" height=\"24\"></svg>")
        assertTrue(out.contains("viewBox=\"0 0 24 24\""))
    }
}
