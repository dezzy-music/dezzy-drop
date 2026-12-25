package com.mochyy.mochymusic.cast

import com.mochyy.mochymusic.ui.player.menu.CastStatusKind
import com.mochyy.mochymusic.ui.player.menu.castStatusKind
import com.yausername.youtubedl_android.YoutubeDL
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Base64
import kotlin.math.abs

class LocalFilmCastFixesTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test
    fun libraryPathIncludesBothFfmpegAndPythonLibs() {
        val baseDir = tmp.newFolder("no_backup")
        val path = FfmpegRuntime.buildLibraryPath(baseDir)
        val parts = path.split(File.pathSeparator)
        val expectedFfmpeg = File(File(File(baseDir, YoutubeDL.baseName), "packages"), "ffmpeg/usr/lib").absolutePath
        val expectedPython = File(File(File(baseDir, YoutubeDL.baseName), "packages"), "python/usr/lib").absolutePath
        assertEquals(listOf(expectedFfmpeg, expectedPython), parts)
    }

    @Test
    fun summarizeErrorKeepsLinkerDetailAndStripsPersonalPathsAndUris() {
        val linker = """
            WARNING: something
            CANNOT LINK EXECUTABLE libffprobe.so: library "libc++_shared.so" not found, needed by librubberband.so
        """.trimIndent()
        assertEquals(
            "CANNOT LINK EXECUTABLE libffprobe.so: library \"libc++_shared.so\" not found, needed by librubberband.so",
            FfmpegRuntime.summarizeError(linker),
        )

        val personal = "Error opening /storage/emulated/0/Download/Movies/Secret.mp4 from https://private.host/video.m3u8"
        val cleaned = FfmpegRuntime.summarizeError(personal)
        assertFalse(cleaned.contains("Secret.mp4"))
        assertFalse(cleaned.contains("private.host"))
        assertTrue(cleaned.contains("<path>"))
        assertTrue(cleaned.contains("<uri>"))
    }

    @Test
    fun deviceSheetStatusShowsFailedWhenCastFailsAndNotPlayingHereNow() {
        assertEquals(
            CastStatusKind.FAILED,
            castStatusKind(isReconnecting = false, isConnecting = false, castFailed = true),
        )
        assertEquals(
            CastStatusKind.CONNECTING,
            castStatusKind(isReconnecting = false, isConnecting = true, castFailed = true),
        )
        assertEquals(
            CastStatusKind.RECONNECTING,
            castStatusKind(isReconnecting = true, isConnecting = false, castFailed = true),
        )
        assertEquals(
            CastStatusKind.PLAYING,
            castStatusKind(isReconnecting = false, isConnecting = false, castFailed = false),
        )
    }

    @Test
    fun tsWithPngPrefixAndTimestampResetsPreservesKeyframeAndAvSync() = runBlocking {
        assumeTrue("FFmpeg is required", runCatching { runCmd("ffmpeg", "-version") }.isSuccess)
        val pDir = tmp.newFolder("p")
        val qDir = tmp.newFolder("q")
        runCmd(
            "ffmpeg", "-v", "error", "-y",
            "-f", "lavfi", "-i", "testsrc2=s=160x96:r=24000/1001:d=22",
            "-f", "lavfi", "-i", "sine=frequency=440:sample_rate=44100:duration=22",
            "-c:v", "libx264", "-preset", "veryfast", "-profile:v", "high", "-level:v", "3.1", "-bf", "2",
            "-pix_fmt", "yuv420p", "-g", "132", "-keyint_min", "132", "-sc_threshold", "0",
            "-c:a", "aac", "-ac", "2",
            "-f", "segment", "-segment_time", "5.49", "-segment_format", "mpegts",
            File(pDir, "p%d.ts").absolutePath,
        )
        runCmd(
            "ffmpeg", "-v", "error", "-y",
            "-f", "lavfi", "-i", "testsrc2=s=160x96:r=24000/1001:d=17",
            "-f", "lavfi", "-i", "sine=frequency=523:sample_rate=44100:duration=17",
            "-c:v", "libx264", "-preset", "veryfast", "-profile:v", "high", "-level:v", "3.1", "-bf", "2",
            "-pix_fmt", "yuv420p", "-g", "132", "-keyint_min", "132", "-sc_threshold", "0",
            "-c:a", "aac", "-ac", "2", "-output_ts_offset", "500",
            "-f", "segment", "-segment_time", "5.49", "-segment_format", "mpegts",
            File(qDir, "q%d.ts").absolutePath,
        )
        val png = Base64.getDecoder().decode("iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVQImWNgYGD4DwABBAEAHnOcQAAAAABJRU5ErkJggg==")
        val parts = (pDir.listFiles()!!.sortedBy(File::getName) + qDir.listFiles()!!.sortedBy(File::getName)).map(File::readBytes)
        val combined = ByteArrayOutputStream().apply {
            repeat(6) {
                parts.forEach { write(png); write(it) }
            }
        }.toByteArray()

        val film = checkNotNull(LocalTsFilm.read(combined.size.toLong()) { off ->
            ByteArrayInputStream(combined, off.toInt(), combined.size - off.toInt())
        })
        assertTrue(film.pieceCount >= 20)

        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val mux = HlsToFmp4(LocalTsFilm.ListUrl, film::fetch, scope)
        try {
            val opened = mux.open() as HlsOpenResult.Ready
            val m3u8 = mux.playlist("init.mp4") { "seg$it.m4s" }
            val extinfs = Regex("#EXTINF:([0-9.]+),").findAll(m3u8).map { it.groupValues[1].toDouble() }.toList()
            assertEquals(film.pieceCount, extinfs.size)
            assertTrue(abs(opened.info.durationSec - extinfs.sum()) < 0.2)

            val starts = DoubleArray(extinfs.size)
            var acc = 0.0
            for (i in extinfs.indices) { starts[i] = acc; acc += extinfs[i] }

            val mid = extinfs.size / 2
            for (seq in listOf(0, 1, mid - 1, mid, mid + 1, extinfs.size - 1)) {
                val seg = mux.segment(seq.toLong())
                val tracks = readTracks(seg)
                val v = tracks.getValue(1)
                val a = tracks.getValue(2)
                assertEquals(Fmp4.SyncFlags, v.firstFlags)
                val vStartMs = v.baseTime / 90.0
                val aStartMs = a.baseTime * 1000.0 / opened.info.audioSampleRate
                assertTrue("EXTINF drift too large at seq=$seq: ${vStartMs - starts[seq] * 1000.0} ms",
                    abs(vStartMs - starts[seq] * 1000.0) < 250.0)
                assertTrue("A/V diff too large at seq=$seq: ${aStartMs - vStartMs} ms",
                    abs(aStartMs - vStartMs) < 100.0)
            }
        } finally {
            mux.close()
            scope.cancel()
        }
    }

    private class TrackBox(val baseTime: Long, val firstFlags: Int)

    private fun readTracks(seg: ByteArray): Map<Int, TrackBox> {
        fun i32(o: Int) = ((seg[o].toInt() and 0xFF) shl 24) or ((seg[o + 1].toInt() and 0xFF) shl 16) or
            ((seg[o + 2].toInt() and 0xFF) shl 8) or (seg[o + 3].toInt() and 0xFF)
        fun type(o: Int) = String(seg, o + 4, 4, Charsets.ISO_8859_1)
        val out = LinkedHashMap<Int, TrackBox>()
        var p = 0
        while (p + 8 <= seg.size) {
            val size = i32(p)
            if (type(p) == "moof") {
                var q = p + 8
                while (q < p + size) {
                    val qs = i32(q)
                    if (type(q) == "traf") {
                        var track = 0; var baseT = 0L; var ff = 0
                        var r = q + 8
                        while (r < q + qs) {
                            val rs = i32(r)
                            when (type(r)) {
                                "tfhd" -> track = i32(r + 12)
                                "tfdt" -> baseT = (i32(r + 12).toLong() shl 32) or (i32(r + 16).toLong() and 0xFFFFFFFFL)
                                "trun" -> ff = i32(r + 28)
                            }
                            r += rs
                        }
                        out[track] = TrackBox(baseT, ff)
                    }
                    q += qs
                }
            }
            p += size
        }
        return out
    }

    private fun runCmd(vararg args: String) {
        val process = ProcessBuilder(*args).redirectErrorStream(true).start()
        val output = process.inputStream.bufferedReader().use { it.readText() }
        assertEquals(output, 0, process.waitFor())
    }
}
