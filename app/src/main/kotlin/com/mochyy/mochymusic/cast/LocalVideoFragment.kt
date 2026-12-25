package com.mochyy.mochymusic.cast

import java.io.File
import java.io.RandomAccessFile

/** Move FFmpeg's zero-based fragment clock to the timeline advertised by HLS. */
internal object LocalVideoFragment {
    data class Piece(val init: ByteArray, val offset: Long, val bytes: Int)
    private data class Box(val start: Long, val end: Long, val type: Int) {
        val data: Long get() = start + 8
    }

    fun place(path: File, startMs: Long, index: Int): Piece = RandomAccessFile(path, "rw").use { file ->
        val boxes = file.boxes(0L, file.length())
        val moov = boxes.first { it.type == tag("moov") }
        val fragments = boxes.filter { it.type == tag("moof") }
        require(fragments.isNotEmpty() && fragments.first().start == moov.end && moov.end <= 1_000_000L)
        val clocks = file.children(moov, "trak").associate { track ->
            val tkhd = file.children(track, "tkhd").single()
            val media = file.children(track, "mdia").single()
            val mdhd = file.children(media, "mdhd").single()
            file.readIntAt(tkhd.data + file.clockOffset(tkhd)) to file.readIntAt(mdhd.data + file.clockOffset(mdhd))
        }
        for ((part, fragment) in fragments.withIndex()) {
            val mfhd = file.children(fragment, "mfhd").single()
            file.seek(mfhd.data + 4)
            file.writeInt(index * 64 + part + 1)
            for (track in file.children(fragment, "traf")) {
                val tfhd = file.children(track, "tfhd").single()
                val tfdt = file.children(track, "tfdt").single()
                val timescale = clocks.getValue(file.readIntAt(tfhd.data + 4))
                file.seek(tfdt.data)
                val version = file.readUnsignedByte()
                require(version == 1 && timescale > 0)
                file.seek(tfdt.data + 4)
                val relative = file.readLong()
                file.seek(tfdt.data + 4)
                file.writeLong(relative + (startMs * timescale + 500) / 1000)
            }
        }
        val init = ByteArray(moov.end.toInt())
        file.seek(0)
        file.readFully(init)
        val end = boxes.last { it.type == tag("mdat") }.end
        Piece(init, moov.end, (end - moov.end).toInt())
    }

    private fun RandomAccessFile.clockOffset(box: Box): Int {
        seek(box.data)
        return if (readUnsignedByte() == 1) 20 else 12
    }

    private fun RandomAccessFile.readIntAt(at: Long): Int {
        seek(at)
        return readInt()
    }

    private fun RandomAccessFile.children(parent: Box, type: String): List<Box> =
        boxes(parent.data, parent.end).filter { it.type == tag(type) }

    private fun RandomAccessFile.boxes(start: Long, end: Long): List<Box> = buildList {
        var at = start
        while (at + 8 <= end) {
            seek(at)
            val length = readInt().toLong() and 0xffffffffL
            val type = readInt()
            require(length in 8..(end - at))
            add(Box(at, at + length, type))
            at += length
        }
        require(at == end)
    }

    private fun tag(name: String): Int = name.fold(0) { value, c -> (value shl 8) or c.code }
}

