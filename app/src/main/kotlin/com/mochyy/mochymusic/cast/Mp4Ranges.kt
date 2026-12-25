// Mp4Ranges.kt

package com.mochyy.mochymusic.cast

/**
 * Where the start (ftyp + moov) and the index (sidx) of a youtube mp4 sit, read from its first bytes.
 * The tv's player needs both places to ask for the file in pieces, and some sources hand over the link without them.
 */
internal class Mp4Ranges(val init: LongRange, val index: LongRange) {
    companion object {
        // the header comes first and is a few kilobytes at most
        const val HeadBytes = 32 * 1024

        fun of(head: ByteArray): Mp4Ranges? {
            var at = 0L
            var init: LongRange? = null
            while (at + 8 <= head.size) {
                val i = at.toInt()
                val size = (0..3).fold(0L) { sum, n -> (sum shl 8) or (head[i + n].toLong() and 0xFF) }
                if (size < 8) return null
                val end = at + size - 1
                when (String(head, i + 4, 4, Charsets.ISO_8859_1)) {
                    "moov" -> init = 0L..end
                    "sidx" -> return init?.let { Mp4Ranges(it, at..end) }
                    "moof", "mdat" -> return null
                }
                at += size
            }
            return null
        }
    }
}
