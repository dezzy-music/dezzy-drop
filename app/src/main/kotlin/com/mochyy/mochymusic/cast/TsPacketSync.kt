package com.mochyy.mochymusic.cast

import java.io.InputStream

/** Find five consecutive MPEG-TS headers before trusting a new alignment. */
internal object TsPacketSync {
    const val Packet = 188
    const val ProbeBytes = 64 * 1024
    private const val LockBytes = 5 * Packet

    private fun header(data: ByteArray, at: Int, end: Int): Boolean {
        if (at < 0 || at + Packet > end || data[at].toInt() != 0x47) return false
        val control = (data[at + 3].toInt() shr 4) and 3
        return control != 0 && (control == 1 || (data[at + 4].toInt() and 255) <= 183)
    }

    fun find(data: ByteArray, from: Int, end: Int, through: Int = end): Int {
        val last = minOf(end - LockBytes, through)
        for (i in from..last) {
            if (data[i].toInt() == 0x47 && (0..4).all { header(data, i + it * Packet, end) }) return i
        }
        return -1
    }

    /** At a broken boundary, test earlier alignments before accepting a header-like byte in the prefix. */
    fun next(data: ByteArray, at: Int, end: Int): Int {
        if (!header(data, at, end)) return find(data, at + 1, end)
        if (header(data, at + Packet, end)) return at
        val shifted = find(data, at + 1, end, at + Packet - 1)
        return if (shifted < 0) at else shifted
    }

    /** Reuses its buffer and reports offsets in the original file, even after skipping a foreign prefix. */
    class Reader(private val input: InputStream, start: Long, private val firstAligned: Boolean = false) {
        val data = ByteArray(4096 * Packet)
        var index = 0
            private set
        val offset: Long get() = base + index
        private var base = start
        private var end = 0
        private var next = 0
        private var eof = false
        private var locked = firstAligned

        fun advance(): Boolean {
            while (true) {
                if (!eof && end - next < LockBytes + Packet) fill()
                if (end - next < Packet) return false
                val at = if (locked) next(data, next, end) else find(data, next, end)
                if (at >= 0) {
                    if (!locked && base + at > ProbeBytes) return false
                    locked = true
                    index = at
                    next = at + Packet
                    return true
                }
                if (eof || (!locked && base + end >= ProbeBytes + LockBytes)) return false
                next = (end - LockBytes + 1).coerceAtLeast(next)
                fill()
            }
        }

        private fun fill() {
            if (next > 0) {
                data.copyInto(data, 0, next, end)
                base += next
                end -= next
                next = 0
            }
            while (end < data.size) {
                val count = input.read(data, end, data.size - end)
                if (count <= 0) {
                    eof = true
                    return
                }
                end += count
            }
        }
    }
}

