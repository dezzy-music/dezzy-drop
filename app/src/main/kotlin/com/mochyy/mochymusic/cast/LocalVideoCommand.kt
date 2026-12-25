package com.mochyy.mochymusic.cast

import java.util.Locale
import kotlin.math.roundToLong

internal const val LocalVideoProtocols = "file,http,tcp"
internal fun inputFormat(forceTs: Boolean): List<String> = if (forceTs) listOf("-f", "mpegts") else emptyList()

internal enum class VideoBackend { COPY, CHIP, FFMPEG_CHIP, SOFTWARE }

internal object LocalVideoCommand {
    fun arguments(
        input: String, video: LocalVideoRules.Video, videoIndex: Int, audio: LocalVideoRules.Audio?,
        plan: LocalVideoRules.Plan, level: LocalVideoRules.Level, backend: VideoBackend,
        startMs: Long, durationMs: Long, output: String, chipFile: String? = null, forceTs: Boolean = false,
        segmentFormat: LocalSegmentFormat = LocalSegmentFormat.FMP4,
    ): List<String> = buildList {
        val copy = backend == VideoBackend.COPY
        val chip = chipFile != null
        val encode = !copy && !chip
        val fps = video.fps.takeIf { it > 0 }?.coerceAtMost(level.fps.toDouble()) ?: level.fps.toDouble()
        addAll(listOf("-nostdin", "-v", "error", "-y", "-threads", "2", "-protocol_whitelist", LocalVideoProtocols))
        if (copy) addAll(listOf("-copyts", "-start_at_zero", "-noautorotate"))
        val seekMs = if (copy) (startMs - 5).coerceAtLeast(0L) else startMs
        val duration = LocalVideoTimeline.seconds(durationMs)
        val start = LocalVideoTimeline.seconds(startMs)
        addAll(inputFormat(forceTs))
        addAll(listOf("-ss", LocalVideoTimeline.seconds(seekMs)))
        if (copy) addAll(listOf("-t", LocalVideoTimeline.seconds(durationMs + 260L)))
        addAll(listOf("-i", input))
        if (chip) addAll(listOf("-i", chipFile))
        addAll(listOf("-map", if (chip) "1:v:0" else "0:$videoIndex"))
        if (audio != null) addAll(listOf("-map", "0:${audio.index}"))
        addAll(listOf("-map_metadata", "-1", "-map_chapters", "-1", "-sn", "-dn"))
        if (!copy) addAll(listOf("-t", duration))
        val trimCopy = if (copy) {
            // Container seeks may return an earlier cluster. Trim by presentation time, including reordered frames.
            val lower = LocalVideoTimeline.seconds(startMs - 1L)
            val upper = LocalVideoTimeline.seconds(startMs + durationMs - 1L)
            "noise=drop=lt(pts*tb\\,$lower)+gte(pts*tb\\,$upper)"
        } else ""
        if (!encode) {
            addAll(listOf("-c:v", "copy"))
            val annexB = segmentFormat == LocalSegmentFormat.TS && !forceTs && video.codec == "h264"
            if (copy) {
                val bsf = if (annexB) "$trimCopy,h264_mp4toannexb,setts=pts=PTS-STARTPTS:dts=DTS-STARTDTS"
                else "$trimCopy,setts=pts=PTS-STARTPTS:dts=DTS-STARTDTS"
                addAll(listOf("-bsf:v", bsf))
            } else if (annexB) {
                addAll(listOf("-bsf:v", "h264_mp4toannexb"))
            }
        } else {
            val (w, h) = level.size(video)
            val toneMap = if (video.hdr) "zscale=t=linear:npl=100,format=gbrpf32le,tonemap=mobius,zscale=p=bt709:t=bt709:m=bt709:r=tv," else ""
            val rate = String.format(Locale.ROOT, "%.6f", fps)
            addAll(listOf("-filter_threads", "2", "-vf", "${toneMap}scale=$w:$h:flags=fast_bilinear,format=yuv420p,fps=$rate"))
            if (video.hdr) addAll(listOf("-color_primaries", "bt709", "-color_trc", "bt709", "-colorspace", "bt709"))
            if (backend == VideoBackend.FFMPEG_CHIP) {
                addAll(listOf("-c:v", "h264_mediacodec", "-profile:v", "high", "-level:v", "4.1",
                    "-b:v", level.bitrate.toString(), "-g", (fps * 4).roundToLong().toString(), "-bf", "0"))
            } else {
                addAll(listOf("-c:v", "libx264", "-threads:v", "2", "-preset", "ultrafast", "-8x8dct", "1", "-profile:v", "high",
                    "-level:v", "4.1", "-crf", "22", "-maxrate", level.bitrate.toString(), "-bufsize", (level.bitrate * 2).toString(),
                    "-g", (fps * 4).roundToLong().toString(), "-sc_threshold", "0", "-bf", "0"))
            }
        }
        if (audio != null) {
            if (plan == LocalVideoRules.Plan.REMUX) {
                addAll(listOf("-c:a", "copy", "-bsf:a", "$trimCopy,setts=pts=PTS-$start/TB:dts=DTS-$start/TB"))
            } else {
                val filter = "aresample=48000:async=1:first_pts=0,apad"
                val clip = when {
                    copy -> "asetpts=PTS-$start/TB,$filter,atrim=duration=$duration"
                    // A TS seek can start mid-PES. The async resampler and apad together can keep
                    // the output queue waiting there even though a finite clip was requested.
                    forceTs -> "aresample=48000:async=1:first_pts=0"
                    else -> filter
                }
                addAll(listOf("-c:a", "aac", "-ac", "2", "-ar", "48000", "-b:a", "128k",
                    "-af", clip, "-bsf:a", "noise=drop=lt(pts\\,0)"))
            }
        }
        if (segmentFormat == LocalSegmentFormat.TS) {
            addAll(listOf("-output_ts_offset", start, "-muxdelay", "0", "-muxpreload", "0", "-f", "mpegts", output))
        } else {
            addAll(listOf("-video_track_timescale", "90000", "-movflags", "+empty_moov+default_base_moof+frag_keyframe+negative_cts_offsets",
                "-use_editlist", "0", "-f", "mp4", output))
        }
    }
}

