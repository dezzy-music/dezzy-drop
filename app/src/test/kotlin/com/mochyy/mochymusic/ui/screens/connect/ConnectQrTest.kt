package com.mochyy.mochymusic.ui.screens.connect

import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ConnectQrTest {
    /** a QR as a brightness plane: black 0, white 255, with a quiet zone and padding at the end of each row */
    private fun frame(text: String, invert: Boolean = false, padding: Int = 0): Triple<ByteArray, Int, Int> {
        val matrix = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 0, 0, mapOf(EncodeHintType.MARGIN to 4))
        val scale = 6
        val w = matrix.width * scale
        val h = matrix.height * scale
        val stride = w + padding
        val data = ByteArray(stride * h) { 128.toByte() }
        for (y in 0 until h) for (x in 0 until w) {
            val dark = matrix.get(x / scale, y / scale)
            data[y * stride + x] = if (dark != invert) 0.toByte() else 255.toByte()
        }
        return Triple(data, w, h)
    }

    @Test fun `reads a generated qr`() {
        val (d, w, h) = frame("dezzy://link?c=7KQ4M2XD")
        assertEquals("dezzy://link?c=7KQ4M2XD", ConnectQr.decode(d, w, w, h))
    }

    @Test fun `respects row stride and rotation`() {
        val (d, w, h) = frame("dezzy://link?c=7KQ4M2XD", padding = 13)
        for (r in listOf(0, 90, 180, 270)) assertEquals("rotation $r", "dezzy://link?c=7KQ4M2XD", ConnectQr.decode(d, w + 13, w, h, r))
    }

    /** real camera frames are wider than tall (640x480): turned upright they become taller than wide */
    @Test fun `reads a frame that is not square`() {
        val (q, qw, qh) = frame("dezzy://link?c=7KQ4M2XD")
        val w = qw + 160
        val h = qh
        val d = ByteArray(w * h) { 255.toByte() }
        for (y in 0 until qh) for (x in 0 until qw) d[y * w + x + 80] = q[y * qw + x]
        for (r in listOf(0, 90, 180, 270)) assertEquals("rotation $r", "dezzy://link?c=7KQ4M2XD", ConnectQr.decode(d, w, w, h, r))
    }

    @Test fun `reads an inverted qr`() {
        val (d, w, h) = frame("7KQ4M2XD", invert = true)
        assertEquals("7KQ4M2XD", ConnectQr.decode(d, w, w, h))
    }

    @Test fun `no qr gives null`() {
        assertNull(ConnectQr.decode(ByteArray(200 * 200) { 200.toByte() }, 200, 200, 200))
    }

    @Test fun `only dezzy codes are accepted`() {
        assertEquals(QrVerdict.Code("7KQ4M2XD"), ConnectQr.classify("dezzy://link?c=7kq4-m2xd"))
        assertEquals(QrVerdict.Code("7KQ4M2XD"), ConnectQr.classify("7KQ4M2XD"))
        assertEquals(QrVerdict.Foreign, ConnectQr.classify("https://example.com/?c=7KQ4M2XD"))
        assertEquals(QrVerdict.Foreign, ConnectQr.classify("hello world"))
        assertEquals(QrVerdict.Foreign, ConnectQr.classify("dezzy://link?c=short"))
        assertEquals(
            QrVerdict.Item("https://dezzy-tele.vercel.app/a/#k=room&c=ABC123"),
            ConnectQr.classify("https://dezzy-tele.vercel.app/a/#k=room&c=ABC123"),
        )
        assertEquals(QrVerdict.Foreign, ConnectQr.classify("https://dezzy-tele.vercel.app/a/#k=album"))
    }
}
