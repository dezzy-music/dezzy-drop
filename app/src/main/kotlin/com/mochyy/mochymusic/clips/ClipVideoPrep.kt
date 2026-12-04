// ClipVideoPrep.kt: gets a picked video ready for a clip. Copies only the picture track into a new MP4 (so the sound is gone,
// and the location and the other metadata of the original are not copied), keeps the first 15 seconds, then lets
// SocialMedia.prepareVideo check the size and take the poster frame. Uses the phone's own MediaExtractor and MediaMuxer.

package com.mochyy.mochymusic.clips

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import android.net.Uri
import com.mochyy.mochymusic.social.MediaProblem
import com.mochyy.mochymusic.social.PreparedVideo
import com.mochyy.mochymusic.social.SocialMedia
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.File
import java.nio.ByteBuffer

/** A clip video with no sound and no location: the file's bytes, its poster frame and its size. */
class ClipVideo(val prepared: PreparedVideo, val width: Int, val height: Int, val durationSec: Int)

object ClipVideoPrep {
    const val MAX_SECONDS = 15L

    /** Throws [MediaProblem] when the video cannot be used (unreadable, too big). */
    suspend fun prepare(context: Context, source: Uri): ClipVideo = withContext(Dispatchers.IO) {
        val stripped = File(context.cacheDir, "clip_prep_${System.nanoTime()}.mp4")
        try {
            val (width, height) = strip(context, source, stripped)
            val prepared = SocialMedia.prepareVideo(context, Uri.fromFile(stripped))
            val seconds = runCatching {
                MediaMetadataRetriever().let { r ->
                    try {
                        r.setDataSource(stripped.path)
                        ((r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L) / 1000L).toInt()
                    } finally {
                        r.release()
                    }
                }
            }.getOrDefault(0)
            ClipVideo(prepared, width, height, seconds.coerceIn(1, MAX_SECONDS.toInt()))
        } finally {
            stripped.delete()
        }
    }

    /** Writes the picture track of [source] (first 15 s) into [target]; returns the width and height as the video is shown. */
    private fun strip(context: Context, source: Uri, target: File): Pair<Int, Int> {
        val extractor = MediaExtractor()
        var muxer: MediaMuxer? = null
        var started = false
        try {
            try {
                extractor.setDataSource(context, source, null)
            } catch (e: Exception) {
                throw MediaProblem(MediaProblem.Reason.UNREADABLE)
            }
            val track = (0 until extractor.trackCount).firstOrNull {
                extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true
            } ?: throw MediaProblem(MediaProblem.Reason.UNREADABLE)
            val format = extractor.getTrackFormat(track)
            extractor.selectTrack(track)
            val rotation = if (format.containsKey(MediaFormat.KEY_ROTATION)) format.getInteger(MediaFormat.KEY_ROTATION) else rotationOf(context, source)
            var width = format.getInteger(MediaFormat.KEY_WIDTH)
            var height = format.getInteger(MediaFormat.KEY_HEIGHT)
            if (rotation == 90 || rotation == 270) width = height.also { height = width }
            muxer = MediaMuxer(target.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            // never setLocation: the new file has no place in it
            muxer.setOrientationHint(rotation)
            val out = muxer.addTrack(format)
            muxer.start()
            started = true
            val capacity = maxOf(if (format.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) format.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE) else 0, 2 shl 20)
            val buffer = ByteBuffer.allocate(capacity)
            val info = MediaCodec.BufferInfo()
            var first = -1L
            while (true) {
                buffer.clear()
                val size = extractor.readSampleData(buffer, 0)
                if (size < 0) break
                val time = extractor.sampleTime
                if (first < 0) first = time
                if (time - first > MAX_SECONDS * 1_000_000L) break
                val flags = if (extractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0
                info.set(0, size, time - first, flags)
                muxer.writeSampleData(out, buffer, info)
                extractor.advance()
            }
            muxer.stop()
            started = false
            return width to height
        } catch (e: MediaProblem) {
            throw e
        } catch (e: Exception) {
            Timber.tag("Clips").d("Video preparation failed: ${e.javaClass.simpleName}")
            throw MediaProblem(MediaProblem.Reason.UNREADABLE)
        } finally {
            runCatching { if (started) muxer?.stop() }
            runCatching { muxer?.release() }
            extractor.release()
        }
    }

    private fun rotationOf(context: Context, source: Uri): Int = runCatching {
        val r = MediaMetadataRetriever()
        try {
            r.setDataSource(context, source)
            r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
        } finally {
            r.release()
        }
    }.getOrDefault(0)
}
