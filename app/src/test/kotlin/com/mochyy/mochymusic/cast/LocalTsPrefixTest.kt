package com.mochyy.mochymusic.cast

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Base64

class LocalTsPrefixTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun decoratedDownloadsKeepEveryPacketAndTimestamp() = runBlocking {
        assumeTrue("FFmpeg is needed to create the temporary fixture", runCatching { command("ffmpeg", "-version") }.isSuccess)
        command(
            "ffmpeg", "-v", "error", "-y", "-f", "lavfi", "-i", "testsrc2=s=160x96:r=24:d=30",
            "-f", "lavfi", "-i", "sine=frequency=601:sample_rate=44100:duration=30",
            "-c:v", "libx264", "-threads:v", "2", "-pix_fmt", "yuv420p", "-profile:v", "high", "-g", "120",
            "-keyint_min", "120", "-sc_threshold", "0", "-c:a", "aac", "-ac", "2",
            "-f", "segment", "-segment_time", "5", "-segment_format", "mpegts",
            File(tmp.root, "part-%d.ts").absolutePath,
        )
        val parts = tmp.root.listFiles()!!.filter { it.extension == "ts" }.sortedBy(File::getName).map(File::readBytes)
        assertEquals(6, parts.size)
        val png = Base64.getDecoder().decode("iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVQImWNgYGD4DwABBAEAHnOcQAAAAABJRU5ErkJggg==")
        assertEquals(70, png.size)
        val mixed = parts.indices.map { index ->
            // The first byte and another header-like byte are false syncs.
            ByteArray(if (index == 0) 64_000 else 67 + index * 93) { 1 }.apply {
                this[0] = 0x47
                this[3] = 0
                if (size > 190) {
                    this[188] = 0x47
                    this[191] = 0
                }
            }
        }
        val clean = join(parts) { ByteArray(0) }
        val withPng = join(parts) { png }
        val withOtherPrefixes = join(parts) { mixed[it] }
        val original = TsDemuxer.parse(clean)
        assertEquals(720, original.videoSamples.size)
        assertTrue(original.audioSamples.isNotEmpty())
        val cleanFilm = read(clean)
        val cleanOutput = remux(cleanFilm)
        for (decorated in listOf(withPng, withOtherPrefixes)) {
            // This is also how the internet path reads a provider's decorated TS segment.
            val observed = TsDemuxer.parse(decorated)
            compareSamples(original.videoSamples, observed.videoSamples)
            compareSamples(original.audioSamples, observed.audioSamples)

            val local = read(decorated)
            assertEquals(cleanFilm.pieceCount, local.pieceCount)
            val saved = ByteArrayOutputStream().also(local::writeIndex).toByteArray()
            val restored = checkNotNull(LocalTsFilm.readIndex(ByteArrayInputStream(saved), decorated.size.toLong(), opener(decorated)))
            remux(restored).zip(cleanOutput).forEach { (actual, expected) -> assertArrayEquals(expected, actual) }
        }
    }

    private fun command(vararg args: String) {
        val process = ProcessBuilder(*args).redirectErrorStream(true).start()
        val output = process.inputStream.bufferedReader().use { it.readText() }
        assertEquals(output, 0, process.waitFor())
    }

    private fun join(parts: List<ByteArray>, prefix: (Int) -> ByteArray): ByteArray =
        ByteArrayOutputStream().apply {
            parts.forEachIndexed { index, bytes -> write(prefix(index)); write(bytes) }
        }.toByteArray()

    private fun compareSamples(expected: List<TsSample>, actual: List<TsSample>) {
        assertEquals(expected.size, actual.size)
        expected.zip(actual).forEach { (left, right) ->
            assertEquals(left.pts, right.pts)
            assertEquals(left.dts, right.dts)
            assertEquals(left.sync, right.sync)
            assertArrayEquals(left.data, right.data)
        }
    }

    private fun opener(data: ByteArray): (Long) -> ByteArrayInputStream = { offset ->
        ByteArrayInputStream(data, offset.toInt(), data.size - offset.toInt())
    }

    private suspend fun read(data: ByteArray): LocalTsFilm = checkNotNull(LocalTsFilm.read(data.size.toLong(), opener(data)))

    private suspend fun remux(film: LocalTsFilm): List<ByteArray> {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val mux = film.mux(scope)
        try {
            val opened = mux.open()
            assertTrue(opened.toString(), opened is HlsOpenResult.Ready)
            return listOf(checkNotNull(mux.initSegment)) + (0 until film.pieceCount).map { mux.segment(it.toLong()) }
        } finally {
            mux.close()
            scope.cancel()
        }
    }
}

