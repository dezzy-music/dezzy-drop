package com.mochyy.mochymusic.cast

import com.mochyy.mochymusic.cast.LocalVideoRules.Audio
import com.mochyy.mochymusic.cast.LocalVideoRules.Level
import com.mochyy.mochymusic.cast.LocalVideoRules.Plan
import com.mochyy.mochymusic.cast.LocalVideoRules.Video
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import kotlin.math.abs

class LocalVideoDesktopTest {
    @get:Rule val temp = TemporaryFolder()

    private data class Sample(
        val file: String, val codec: String, val encoder: List<String>,
        val width: Int = 320, val height: Int = 192, val fps: Int = 24, val pixel: String = "yuv420p",
        val audio: String? = "aac", val rotation: Int = 0, val copy: Boolean = false,
    )

    @Test fun workstationProducesContinuousFmp4FromTheAppArguments() {
        assumeTrue("FFmpeg and FFprobe are needed to create and inspect the temp files", runCatching {
            command("ffmpeg", listOf("-version"))
            command("ffprobe", listOf("-version"))
        }.isSuccess)

        val avc = listOf("-c:v", "libx264", "-preset", "ultrafast")
        val hevc = listOf("-c:v", "libx265", "-preset", "ultrafast", "-x265-params", "pools=1:frame-threads=1:log-level=error")
        val samples = listOf(
            Sample("hevc8.mkv", "hevc", hevc),
            Sample("hevc10.mkv", "hevc", hevc, pixel = "yuv420p10le"),
            Sample("vp9.mkv", "vp9", listOf("-c:v", "libvpx-vp9", "-deadline", "realtime", "-cpu-used", "8")),
            Sample("av1.mkv", "av1", listOf("-c:v", "libaom-av1", "-usage", "realtime", "-cpu-used", "8")),
            Sample("1080p60.mp4", "h264", avc, 1920, 1080, 60),
            Sample("4k.mp4", "h264", avc, 3840, 2160),
            Sample("ac3.mkv", "h264", avc, audio = "ac3", copy = true),
            Sample("dts.mkv", "h264", avc, audio = "dca", copy = true),
            Sample("xvid.avi", "mpeg4", listOf("-c:v", "mpeg4", "-vtag", "XVID"), audio = "mp3"),
            Sample("windows.wmv", "wmv2", listOf("-c:v", "wmv2"), audio = "wmav2"),
            Sample("mpeg2.mpg", "mpeg2video", listOf("-c:v", "mpeg2video"), audio = "mp2"),
            Sample("vertical.mp4", "h264", avc, rotation = 90),
            Sample("silent.mp4", "h264", avc, audio = null),
            Sample("remux.mov", "h264", avc, copy = true),
        )
        samples.forEach(::exercise)
    }

    private fun exercise(sample: Sample) {
        val input = File(temp.root, sample.file)
        val generated = if (sample.rotation == 0) input else File(temp.root, "base-${sample.file}")
        val audio = sample.audio?.let { codec ->
            val channels = if (codec == "ac3" || codec == "dca") "6" else "2"
            listOf("-c:a", codec, "-ac", channels, "-strict", "experimental")
        }.orEmpty()
        command("ffmpeg", buildList {
            addAll(listOf("-v", "error", "-y", "-filter_threads", "2", "-f", "lavfi", "-i",
                "testsrc2=size=${sample.width}x${sample.height}:rate=${sample.fps}:duration=6.5"))
            if (sample.audio != null) addAll(listOf("-f", "lavfi", "-i", "sine=frequency=440:sample_rate=48000:duration=6.5"))
            addAll(sample.encoder)
            addAll(listOf("-pix_fmt", sample.pixel, "-threads:v", "2", "-g", (sample.fps * 4).toString()))
            if (sample.copy) addAll(listOf("-sc_threshold", "0", "-bf", "2"))
            addAll(audio)
            add(generated.absolutePath)
        })
        if (sample.rotation != 0) {
            command("ffmpeg", listOf("-v", "error", "-y", "-display_rotation:v:0", sample.rotation.toString(),
                "-i", generated.absolutePath, "-c", "copy", input.absolutePath))
        }

        val video = Video(sample.codec, sample.width, sample.height, sample.fps.toDouble(), sample.pixel, false, sample.rotation)
        val sound = sample.audio?.let { Audio(1, it, if (it in setOf("ac3", "dca")) 6 else 2, "und") }
        val plan = if (!sample.copy) Plan.VIDEO else if (sample.audio == "aac") Plan.REMUX else Plan.AUDIO
        val backend = if (sample.copy) VideoBackend.COPY else VideoBackend.SOFTWARE
        val level = if (sample.width >= 1920) Level.HD1080 else Level.SD480
        val combined = File(temp.root, "result-${input.nameWithoutExtension}.mp4")
        val timeline = if (sample.copy) {
            val start = command("ffprobe", listOf("-v", "error", "-show_entries", "format=start_time",
                "-of", "csv=p=0", input.absolutePath)).trim().toDouble()
            val key = packets(input, "v:0", "pts_time").first { (time, sync) -> sync && time >= 3.9 }.first
            LocalVideoTimeline(6_500, longArrayOf(0, kotlin.math.round((key - start) * 1000).toLong()))
        } else LocalVideoTimeline(6_500)
        combined.outputStream().use { dest ->
            var init: ByteArray? = null
            val pieces = mutableMapOf<Int, Pair<File, LocalVideoFragment.Piece>>()
            for (i in listOf(1, 0)) {
                val out = File(temp.root, "piece-$i-${input.nameWithoutExtension}.mp4")
                command("ffmpeg", LocalVideoCommand.arguments(input.absolutePath, video, 0, sound, plan, level,
                    backend, timeline.start(i), timeline.length(i), out.absolutePath))
                val piece = LocalVideoFragment.place(out, timeline.start(i), i)
                if (init == null) init = piece.init else assertTrue(sample.file, init.contentEquals(piece.init))
                pieces[i] = out to piece
            }
            dest.write(checkNotNull(init))
            for (i in 0 until timeline.count) {
                val (out, piece) = pieces.getValue(i)
                java.io.RandomAccessFile(out, "r").use { bytes ->
                    bytes.seek(piece.offset)
                    val content = ByteArray(piece.bytes).also(bytes::readFully)
                    dest.write(content)
                }
            }
        }
        val details = command("ffprobe", listOf("-v", "error", "-show_entries",
            "stream=codec_name,profile,width,height,pix_fmt,channels", "-of", "compact", combined.absolutePath))
        assertTrue("${sample.file}: $details", details.contains("codec_name=h264") && details.contains("pix_fmt=yuv420p"))
        if (!sample.copy) assertTrue("${sample.file}: $details", details.contains("profile=High"))
        val videoTimes = packets(combined, "v:0")
        assertTrue(sample.file, videoTimes.isNotEmpty())
        assertTrue("${sample.file}: ${videoTimes.first()}", abs(videoTimes.first().first) <= 0.04)
        assertTrue(sample.file, videoTimes.any { (time, key) -> abs(time - 4.0) <= 0.04 && key })
        assertTrue(sample.file, videoTimes.zipWithNext().all { (left, right) -> right.first > left.first && right.first - left.first <= 0.09 })
        if (sample.copy) assertEquals(sample.file, pictureHashes(input), pictureHashes(combined))
        if (sound != null) {
            assertTrue("${sample.file}: $details", details.contains("codec_name=aac") && details.contains("channels=2"))
            val times = packets(combined, "a:0")
            val firstPicture = packets(combined, "v:0", "pts_time").first().first
            assertTrue("${sample.file}: sound=${times.first().first}, picture=$firstPicture", abs(times.first().first - firstPicture) <= 0.04)
            assertTrue(sample.file, times.any { (time, _) -> abs(time - 4.0) <= 0.04 })
        } else assertTrue(sample.file, !details.contains("codec_name=aac"))
        if (sample.rotation != 0) assertTrue(details, details.contains("width=192|height=320"))
        if (sample.file == "vp9.mkv") {
            val start = 3_600_000L
            val pieceFile = File(temp.root, "piece-1-${input.nameWithoutExtension}.mp4")
            // This file already has a 4-second clock. Place its same output at the hour mark.
            val piece = LocalVideoFragment.place(pieceFile, start - timeline.start(1), 900)
            val hour = File(temp.root, "at-hour.mp4")
            hour.outputStream().use { out ->
                out.write(piece.init)
                java.io.RandomAccessFile(pieceFile, "r").use { inputFile ->
                    inputFile.seek(piece.offset)
                    out.write(ByteArray(piece.bytes).also(inputFile::readFully))
                }
            }
            val picture = packets(hour, "v:0").first().first
            val audioTime = packets(hour, "a:0").first().first
            assertTrue("picture at $picture", abs(picture - start / 1000.0) <= 0.04)
            assertTrue("audio at $audioTime", abs(audioTime - picture) <= 0.04)
        }
    }

    private fun packets(file: File, stream: String, clock: String = "dts_time"): List<Pair<Double, Boolean>> =
        command("ffprobe", listOf("-v", "error", "-select_streams", stream,
            "-show_entries", "packet=$clock,flags", "-of", "csv=p=0", file.absolutePath))
            .lineSequence().mapNotNull { line ->
                line.substringBefore(',').toDoubleOrNull()?.let { it to ('K' in line.substringAfter(',')) }
            }.toList()

    private fun pictureHashes(file: File): List<String> =
        command("ffprobe", listOf("-v", "error", "-select_streams", "v:0", "-show_entries", "packet=data_hash",
            "-show_data_hash", "sha256", "-of", "csv=p=0", file.absolutePath)).lineSequence()
            .filter { it.startsWith("SHA256:") }.map { it.trim() }.toList()

    private fun command(program: String, args: List<String>): String {
        val process = ProcessBuilder(listOf(program) + args).redirectErrorStream(true).start()
        val result = process.inputStream.bufferedReader().use { it.readText() }
        assertEquals("$program ${args.joinToString(" ")}\n$result", 0, process.waitFor())
        return result
    }
}

