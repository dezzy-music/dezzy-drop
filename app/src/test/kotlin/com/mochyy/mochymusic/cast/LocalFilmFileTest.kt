package com.mochyy.mochymusic.cast

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer

/** Opt-in diagnostic for a local file. Outputs and fixture are always supplied from outside the build. */
class LocalFilmFileTest {
    @Test fun inspectLocalFilm() = runBlocking {
        val source = System.getenv("CAST58_FILM")?.let(::File)
        val output = System.getenv("CAST58_OUTPUT")?.let(::File)
        assumeTrue("Supply CAST58_FILM and CAST58_OUTPUT", source?.isFile == true && output != null)
        val file = checkNotNull(source)
        val directory = checkNotNull(output)
        check(directory.isDirectory || directory.mkdirs())
        val film = checkNotNull(LocalTsFilm.read(file.length()) { offset ->
            file.inputStream().apply { channel.position(offset) }
        })
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val mux = film.mux(scope)
        try {
            val opened = mux.open()
            assertTrue(opened.toString(), opened is HlsOpenResult.Ready)
            val playlist = mux.playlist("init.mp4") { "seg$it.m4s" }
            File(directory, "init.mp4").writeBytes(checkNotNull(mux.initSegment))
            File(directory, "index.m3u8").writeText(playlist)
            val lengths = playlist.lineSequence().filter { it.startsWith("#EXTINF:") }
                .map { it.substringAfter(':').substringBefore(',').toDouble() }.toList()
            val middle = lengths.runningFold(0.0, Double::plus).indexOfLast { it <= 3483.0 }
            val keep = (0..5).toSet() + (middle - 1..middle + 1) + (film.pieceCount - 3 until film.pieceCount)
            File(directory, "tracks.csv").bufferedWriter().use { table ->
                table.appendLine("piece,track,bytes,extinf,tfdt,duration,first_pts,last_pts,first_dts,last_dts,samples,min_duration,max_duration,idr")
                for (index in lengths.indices) {
                    val fragment = mux.segment(index.toLong())
                    if (index in keep) File(directory, "seg$index.m4s").writeBytes(fragment)
                    for (track in trackTimes(fragment)) {
                        table.appendLine("$index,${track.id},${fragment.size},${lengths[index]},${track.times}")
                    }
                }
            }
            println("Film pieces ${film.pieceCount}, around 58:03 piece $middle, init ${mux.initSegment?.size} bytes")
        } finally {
            mux.close()
            scope.cancel()
        }
    }

    private data class Box(val type: String, val payload: Int, val end: Int)
    private data class Track(val id: Int, val times: String)

    private fun ByteBuffer.boxes(from: Int, until: Int): Sequence<Box> = sequence {
        var at = from
        while (at + 8 <= until) {
            val size = getInt(at)
            check(size in 8..(until - at))
            val type = String(array(), at + 4, 4, Charsets.US_ASCII)
            yield(Box(type, at + 8, at + size))
            at += size
        }
    }

    private fun trackTimes(bytes: ByteArray): List<Track> {
        val buffer = ByteBuffer.wrap(bytes)
        val moof = buffer.boxes(0, bytes.size).first { it.type == "moof" }
        return buffer.boxes(moof.payload, moof.end).filter { it.type == "traf" }.map { track ->
            val children = buffer.boxes(track.payload, track.end).associateBy(Box::type)
            val id = buffer.getInt(children.getValue("tfhd").payload + 4)
            val base = buffer.getLong(children.getValue("tfdt").payload + 4)
            var cursor = children.getValue("trun").payload + 4
            val count = buffer.getInt(cursor)
            val dataStart = buffer.getInt(cursor + 4)
            cursor += 8
            var decode = base
            var firstPts = 0L
            var lastPts = 0L
            var lastDts = base
            var shortest = Int.MAX_VALUE
            var longest = 0
            var idr = false
            repeat(count) { index ->
                val duration = buffer.getInt(cursor)
                val size = buffer.getInt(cursor + 4)
                val pts = decode + buffer.getInt(cursor + 12)
                if (index == 0) {
                    firstPts = pts
                    if (id == Fmp4.VideoTrack) {
                        var nal = dataStart
                        while (nal + 4 < dataStart + size) {
                            val length = buffer.getInt(nal)
                            check(length in 1..(dataStart + size - nal - 4))
                            idr = idr || (bytes[nal + 4].toInt() and 31) == 5
                            nal += 4 + length
                        }
                    }
                }
                lastDts = decode
                lastPts = pts
                decode += duration
                shortest = minOf(shortest, duration)
                longest = maxOf(longest, duration)
                cursor += 16
            }
            Track(id, "$base,${decode - base},$firstPts,$lastPts,$base,$lastDts,$count,$shortest,$longest,$idr")
        }.toList()
    }
}
