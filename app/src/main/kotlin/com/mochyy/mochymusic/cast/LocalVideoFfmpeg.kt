package com.mochyy.mochymusic.cast

import android.content.Context
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.io.File
import java.io.IOException
import kotlin.math.roundToLong

internal class LocalVideoFfmpeg(private val context: Context, private val directory: File) {
    data class Info(
        val video: LocalVideoRules.Video, val videoIndex: Int, val audio: List<LocalVideoRules.Audio>,
        val container: String, val durationMs: Long, val startMs: Long, val encrypted: Boolean, val hasCover: Boolean,
    )

    suspend fun inspect(input: String, knownTs: Boolean = false): Info {
        val report = File(directory, "probe.json")
        try {
            execute("ffprobe", listOf("-v", "error", "-protocol_whitelist", LocalVideoProtocols, "-show_entries",
                "format=format_name,duration,start_time:format_tags=major_brand:stream=index,codec_name,codec_tag_string,codec_type,width,height,pix_fmt,avg_frame_rate,r_frame_rate,color_transfer,level,duration,channels:stream_tags=language,rotate:stream_disposition=attached_pic:stream_side_data=rotation",
                "-of", "json") + inputFormat(knownTs) + listOf("-i", input), report, 512_000)
            val root = JSONObject(report.readText())
            val format = root.getJSONObject("format")
            val streamList = root.getJSONArray("streams")
            val streams = (0 until streamList.length()).map(streamList::getJSONObject)
            val video = streams.firstOrNull {
                it.optString("codec_type") == "video" && it.optJSONObject("disposition")?.optInt("attached_pic") != 1
            } ?: throw IOException("No video track")
            val ratio = { text: String ->
                val top = text.substringBefore('/').toDoubleOrNull() ?: 0.0
                val bottom = text.substringAfter('/', "1").toDoubleOrNull()?.takeIf { it > 0 } ?: 1.0
                top / bottom
            }
            val audio = streams.filter { it.optString("codec_type") == "audio" }.map {
                LocalVideoRules.Audio(it.getInt("index"), it.optString("codec_name"), it.optInt("channels"), it.optJSONObject("tags")?.optString("language").orEmpty())
            }
            val names = format.optString("format_name").split(',')
            val brand = format.optJSONObject("tags")?.optString("major_brand").orEmpty()
            val container = when {
                "mp4" in names && brand.isNotBlank() && brand.trim() != "qt" -> "mp4"
                "matroska" in names -> "mkv"
                else -> names.firstOrNull().orEmpty()
            }.filter { it.isLetterOrDigit() }.take(16)
            val duration = format.optDouble("duration").takeIf { it.isFinite() && it > 0.0 }
                ?: video.optDouble("duration").takeIf { it.isFinite() && it > 0.0 }
                ?: throw IOException("No duration")
            return Info(
                LocalVideoRules.Video(
                    video.optString("codec_name").filter { it.isLetterOrDigit() }.take(24),
                    video.getInt("width"), video.getInt("height"),
                    ratio(video.optString("avg_frame_rate")).takeIf { it > 0 } ?: ratio(video.optString("r_frame_rate")),
                    video.optString("pix_fmt").filter { it.isLetterOrDigit() }.take(24),
                    video.optString("color_transfer") in setOf("smpte2084", "arib-std-b67"),
                    video.optJSONArray("side_data_list")?.optJSONObject(0)?.optInt("rotation")
                        ?: video.optJSONObject("tags")?.optInt("rotate") ?: 0,
                    video.optInt("level"),
                ),
                video.getInt("index"), audio, container, (duration * 1000).roundToLong(),
                (format.optDouble("start_time", 0.0).takeIf { it.isFinite() }?.times(1000) ?: 0.0).roundToLong(),
                streams.any { it.optString("codec_tag_string") in setOf("encv", "enca", "drmi", "drms") },
                streams.any { it.optJSONObject("disposition")?.optInt("attached_pic") == 1 },
            )
        } finally {
            report.delete()
        }
    }

    /** Stream the packet list and retain at most one keyframe per four seconds. */
    suspend fun keyframes(input: String, info: Info): LongArray = coroutineScope {
        val points = arrayListOf(0L)
        directory.mkdirs()
        val errFile = File(directory, "ffprobe-kf.err.log")
        val process = start("ffprobe", listOf(
            "-v", "error", "-protocol_whitelist", LocalVideoProtocols, "-select_streams", info.videoIndex.toString(),
            "-show_entries", "packet=pts_time,flags", "-of", "csv=p=0",
        ) + inputFormat(info.container == "mpegts") + listOf("-i", input), stderr = errFile)
        try {
            val reader = launch(Dispatchers.IO) {
                process.inputStream.bufferedReader().useLines { lines ->
                    lines.forEach { line ->
                        if ('K' in line.substringAfter(',')) {
                            val time = ((line.substringBefore(',').toDoubleOrNull() ?: return@forEach) * 1000).roundToLong() - info.startMs
                            if (time > points.last() + 3_900L && time < info.durationMs - 150L) points.add(time)
                        }
                    }
                }
            }
            if (withTimeoutOrNull(120_000L) {
                    while (running(process)) delay(50)
                    reader.join()
                    true
                } != true
            ) {
                FfmpegRuntime.logFailure("ffprobe", null, "keyframes timeout")
                throw IOException("Local video keyframe scan timed out")
            }
            val code = process.exitValue()
            if (code != 0) {
                FfmpegRuntime.logFailure("ffprobe", code, readErrorSummary(errFile))
                throw IllegalStateException("Local video keyframe scan failed")
            }
            points.toLongArray()
        } finally {
            stop(process)
            errFile.delete()
        }
    }

    suspend fun fragment(
        input: String, info: Info, audio: LocalVideoRules.Audio?, plan: LocalVideoRules.Plan,
        level: LocalVideoRules.Level, backend: VideoBackend, startMs: Long, durationMs: Long,
        output: File, chipFile: File?,
        segmentFormat: LocalSegmentFormat = LocalSegmentFormat.FMP4,
    ) {
        val args = LocalVideoCommand.arguments(input, info.video, info.videoIndex, audio, plan, level, backend, startMs, durationMs, output.absolutePath, chipFile?.absolutePath, info.container == "mpegts", segmentFormat)
        execute("ffmpeg", args, output, LocalVideoRules.PieceLimit)
    }

    private suspend fun execute(binary: String, args: List<String>, output: File, maxBytes: Long) {
        directory.mkdirs()
        val errFile = File(directory, "$binary.err.log")
        val process = start(binary, args, if (binary == "ffprobe") output else null, errFile)
        try {
            if (withTimeoutOrNull(90_000L) {
                    while (running(process)) {
                        if (output.length() > maxBytes) throw IOException("Local video exceeded its piece budget")
                        delay(25)
                    }
                    true
                } != true
            ) {
                FfmpegRuntime.logFailure(binary, null, "process timeout")
                throw IOException("Local video process timed out")
            }
            val code = process.exitValue()
            if (code != 0 || output.length() !in 1..maxBytes) {
                FfmpegRuntime.logFailure(binary, code, readErrorSummary(errFile))
                throw IOException("Local video process failed")
            }
        } finally {
            stop(process)
            errFile.delete()
        }
    }

    private fun readErrorSummary(errFile: File): String = runCatching {
        if (!errFile.isFile) "" else FfmpegRuntime.summarizeError(errFile.readText())
    }.getOrDefault("")

    private fun start(binary: String, args: List<String>, stdout: File? = null, stderr: File): Process {
        val libraryPath = FfmpegRuntime.prepareLibraryPath(context)
        val executable = File(context.applicationInfo.nativeLibraryDir, "lib$binary.so")
        return try {
            ProcessBuilder(listOf(executable.absolutePath) + args).apply {
                environment().apply {
                    put("LD_LIBRARY_PATH", libraryPath)
                    remove("http_proxy")
                    remove("https_proxy")
                    remove("all_proxy")
                    remove("HTTP_PROXY")
                    remove("HTTPS_PROXY")
                    remove("ALL_PROXY")
                }
                redirectError(stderr)
                if (stdout != null) redirectOutput(stdout)
                else if (binary == "ffmpeg") redirectOutput(File("/dev/null"))
            }.start()
        } catch (e: Exception) {
            FfmpegRuntime.logFailure(binary, null, e.javaClass.simpleName)
            throw e
        }
    }

    private fun running(process: Process): Boolean = try {
        process.exitValue()
        false
    } catch (_: IllegalThreadStateException) {
        true
    }

    private fun stop(process: Process) {
        if (!running(process)) return
        // Release the encoder before the next piece attempts to open it.
        if (Build.VERSION.SDK_INT >= 26) {
            process.destroyForcibly()
            process.waitFor(3, java.util.concurrent.TimeUnit.SECONDS)
        } else {
            process.destroy()
            repeat(60) {
                if (!running(process)) return
                Thread.sleep(50)
            }
        }
    }

}

