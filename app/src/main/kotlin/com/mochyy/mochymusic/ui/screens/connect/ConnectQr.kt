// ConnectQr.kt: reads a QR out of one camera frame (pure, no Android) and decides if it is a Dezzy link code

package com.mochyy.mochymusic.ui.screens.connect

import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import com.mochyy.mochymusic.connect.link.DesktopLink

/** What a scanned QR turned out to be. */
sealed interface QrVerdict {
    /** A valid Dezzy link code, already cleaned (8 characters). */
    data class Code(val code: String) : QrVerdict

    /** A shared card's code (dezzy://open or dezzy-tele.vercel.app/a), already checked; [link] is the text to open. */
    data class Item(val link: String) : QrVerdict

    /** A QR that is not Dezzy's. */
    data object Foreign : QrVerdict
}

object ConnectQr {
    private val hints = mapOf(DecodeHintType.TRY_HARDER to true, DecodeHintType.POSSIBLE_FORMATS to listOf(com.google.zxing.BarcodeFormat.QR_CODE))

    /**
     * Reads a QR from the Y (brightness) plane of a camera frame. [rowStride] can be wider than [width],
     * and [rotation] (0, 90, 180 or 270) is how many degrees the frame must turn to stand upright.
     * Tries the normal image and then the inverted one (light code on a dark screen). Null if none found.
     */
    fun decode(luma: ByteArray, rowStride: Int, width: Int, height: Int, rotation: Int = 0): String? {
        if (width <= 0 || height <= 0 || rowStride < width || luma.size < rowStride * (height - 1) + width) return null
        val (data, w, h) = upright(luma, rowStride, width, height, ((rotation % 360) + 360) % 360)
        val source = PlanarYUVLuminanceSource(data, w, h, 0, 0, w, h, false)
        for (candidate in listOf(source, source.invert())) {
            try {
                return QRCodeReader().decode(BinaryBitmap(HybridBinarizer(candidate)), hints).text
            } catch (_: Exception) {
                // not in this version of the picture (zxing can also trip over a damaged QR, which must not close the app)
            }
        }
        return null
    }

    private fun upright(luma: ByteArray, stride: Int, width: Int, height: Int, rotation: Int): Triple<ByteArray, Int, Int> {
        if (rotation == 0 && stride == width) return Triple(luma, width, height)
        val swap = rotation == 90 || rotation == 270
        val w = if (swap) height else width
        val h = if (swap) width else height
        val out = ByteArray(w * h)
        for (y in 0 until height) {
            for (x in 0 until width) {
                val v = luma[y * stride + x]
                val (nx, ny) = when (rotation) {
                    90 -> height - 1 - y to x
                    180 -> width - 1 - x to height - 1 - y
                    270 -> y to width - 1 - x
                    else -> x to y
                }
                out[ny * w + nx] = v
            }
        }
        return Triple(out, w, h)
    }

    /** Accepts `dezzy://link?c=CODE`, a bare valid code or a shared card's link; any other text is [QrVerdict.Foreign]. */
    fun classify(text: String): QrVerdict {
        val trimmed = text.trim()
        if (com.mochyy.mochymusic.ui.player.share.item.ShareLinks.parse(trimmed) != null) return QrVerdict.Item(trimmed)
        val isLink = trimmed.startsWith("dezzy://link", ignoreCase = true)
        if (!isLink && "://" in trimmed) return QrVerdict.Foreign
        return DesktopLink.parseCode(trimmed)?.let { QrVerdict.Code(it) } ?: QrVerdict.Foreign
    }
}
