// SocialMedia.kt: photos and cover videos for profiles. Shrinks them on the phone and uploads them to free Blossom servers (signed with kind 24242)

package com.mochyy.mochymusic.social

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.effect.Presentation
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.VideoEncoderSettings
import com.mochyy.mochymusic.p2p.crypto.CryptoUtils
import com.mochyy.mochymusic.p2p.crypto.toHex
import com.mochyy.mochymusic.p2p.nostr.Kinds
import com.mochyy.mochymusic.p2p.nostr.NostrEvent
import com.mochyy.mochymusic.p2p.nostr.NostrKeys
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import timber.log.Timber
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Base64
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Why a picked file cannot be used. The screen turns each into its own message. */
class MediaProblem(val reason: Reason) : Exception(reason.name) {
    enum class Reason { TOO_BIG, TOO_LONG, UNREADABLE, NO_CONNECTION, SERVER_REJECTED }
}

/** A cover video ready to upload: the file and its first frame as a JPEG. */
class PreparedVideo(val video: ByteArray, val mime: String, val poster: ByteArray)

internal object SocialMedia {
    const val VIDEO_MAX_BYTES = 30L * 1024 * 1024
    const val VIDEO_MAX_MS = 15_500L
    const val COVER_VIDEO_MAX_MS = 60_500L

    /** Free Blossom servers; the pictures are public anyway. */
    private val SERVERS = listOf("https://blossom.primal.net", "https://nostr.download")

    private val json = Json { ignoreUnknownKeys = true }
    private val http: OkHttpClient by lazy { OkHttpClient.Builder().callTimeout(90, TimeUnit.SECONDS).build() }
    private val videoHttp: OkHttpClient by lazy { http.newBuilder().callTimeout(5, TimeUnit.MINUTES).build() }

    /** A JPEG no bigger than [maxSide] pixels on its longest side (square-cropped when [square]). Null if unreadable. */
    fun compressPhoto(context: Context, uri: Uri, maxSide: Int, square: Boolean = false): ByteArray? = runCatching {
        val source = decodeScaled(context, uri, maxSide) ?: return null
        var bitmap = source
        if (square) {
            val side = minOf(bitmap.width, bitmap.height)
            bitmap = Bitmap.createBitmap(bitmap, (bitmap.width - side) / 2, (bitmap.height - side) / 2, side, side)
        }
        val scale = minOf(1f, maxSide.toFloat() / maxOf(bitmap.width, bitmap.height))
        if (scale < 1f) {
            bitmap = Bitmap.createScaledBitmap(bitmap, (bitmap.width * scale).toInt(), (bitmap.height * scale).toInt(), true)
        }
        ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.JPEG, 84, it) }.toByteArray()
    }.getOrNull()

    private fun decodeScaled(context: Context, uri: Uri, target: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= target && bounds.outHeight / (sample * 2) >= target) sample *= 2
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        return context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
    }

    /** Checks the video (up to [maxMs], 30 MB at most) and takes its first frame. Throws [MediaProblem]. */
    fun prepareVideo(context: Context, uri: Uri, maxMs: Long = VIDEO_MAX_MS): PreparedVideo {
        val resolver = context.contentResolver
        val size = runCatching { resolver.openAssetFileDescriptor(uri, "r")?.use { it.length } }.getOrNull() ?: -1L
        if (size > VIDEO_MAX_BYTES) throw MediaProblem(MediaProblem.Reason.TOO_BIG)
        val retriever = MediaMetadataRetriever()
        try {
            try {
                retriever.setDataSource(context, uri)
            } catch (e: Exception) {
                throw MediaProblem(MediaProblem.Reason.UNREADABLE)
            }
            val ms = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            if (ms > maxMs) throw MediaProblem(MediaProblem.Reason.TOO_LONG)
            val frame = retriever.getFrameAtTime(0) ?: throw MediaProblem(MediaProblem.Reason.UNREADABLE)
            val scale = minOf(1f, 1280f / maxOf(frame.width, frame.height))
            val poster = if (scale < 1f) {
                Bitmap.createScaledBitmap(frame, (frame.width * scale).toInt(), (frame.height * scale).toInt(), true)
            } else {
                frame
            }
            val jpeg = ByteArrayOutputStream().use {
                poster.compress(Bitmap.CompressFormat.JPEG, 85, it)
                it.toByteArray()
            }
            val mime = resolver.getType(uri)?.takeIf { it == "video/mp4" || it == "video/webm" } ?: "video/mp4"
            val bytes = resolver.openInputStream(uri)?.use { it.readBytes() } ?: throw MediaProblem(MediaProblem.Reason.UNREADABLE)
            if (bytes.size > VIDEO_MAX_BYTES) throw MediaProblem(MediaProblem.Reason.TOO_BIG)
            return PreparedVideo(bytes, mime, jpeg)
        } finally {
            retriever.release()
        }
    }

    /**
     * Prepares a cover video up to 1 minute: clips to 60 s if longer, transcodes to 720p H.264
     * without audio (~2 Mbps, retrying at 1 Mbps if > 30 MB), and falls back to [prepareVideo]
     * if Media3 Transformer fails on this device.
     */
    suspend fun prepareCoverVideo(context: Context, uri: Uri): PreparedVideo = withContext(Dispatchers.IO) {
        val durationMs = runCatching {
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(context, uri)
                retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            } finally {
                retriever.release()
            }
        }.getOrElse { throw MediaProblem(MediaProblem.Reason.UNREADABLE) }

        val mediaItemBuilder = MediaItem.Builder().setUri(uri)
        if (durationMs > COVER_VIDEO_MAX_MS) {
            mediaItemBuilder.setClippingConfiguration(
                MediaItem.ClippingConfiguration.Builder()
                    .setStartPositionMs(0L)
                    .setEndPositionMs(60_000L)
                    .build(),
            )
        }
        val editedWithScale = EditedMediaItem.Builder(mediaItemBuilder.build())
            .setRemoveAudio(true)
            .setEffects(
                Effects(
                    emptyList(),
                    listOf(Presentation.createForWidthAndHeight(720, 720, Presentation.LAYOUT_SCALE_TO_FIT)),
                ),
            )
            .build()
        val editedPlain = EditedMediaItem.Builder(mediaItemBuilder.build())
            .setRemoveAudio(true)
            .build()

        val tempOut = File.createTempFile("cover_video_", ".mp4", context.cacheDir)
        try {
            var exported = runCatching {
                runCoverTransformer(context, editedWithScale, tempOut, bitrate = 2_000_000)
                if (tempOut.length() > VIDEO_MAX_BYTES) {
                    tempOut.delete()
                    runCoverTransformer(context, editedWithScale, tempOut, bitrate = 1_000_000)
                }
            }.onFailure {
                if (it is kotlinx.coroutines.CancellationException) throw it
                Timber.tag("Social").w("Cover video scaled transform failed: ${it.javaClass.simpleName}")
            }.isSuccess

            if (!exported) {
                tempOut.delete()
                exported = runCatching {
                    runCoverTransformer(context, editedPlain, tempOut, bitrate = 1_500_000)
                    if (tempOut.length() > VIDEO_MAX_BYTES) {
                        tempOut.delete()
                        runCoverTransformer(context, editedPlain, tempOut, bitrate = 800_000)
                    }
                }.onFailure {
                    if (it is kotlinx.coroutines.CancellationException) throw it
                    Timber.tag("Social").w("Cover video plain transform failed: ${it.javaClass.simpleName}")
                }.isSuccess
            }

            if (!exported) {
                if (durationMs <= COVER_VIDEO_MAX_MS) {
                    return@withContext prepareVideo(context, uri, COVER_VIDEO_MAX_MS)
                }
                throw MediaProblem(MediaProblem.Reason.UNREADABLE)
            }

            if (tempOut.length() > VIDEO_MAX_BYTES) throw MediaProblem(MediaProblem.Reason.TOO_BIG)
            val bytes = tempOut.readBytes()
            val retriever = MediaMetadataRetriever()
            val jpeg = try {
                retriever.setDataSource(tempOut.absolutePath)
                val frame = retriever.getFrameAtTime(0) ?: throw MediaProblem(MediaProblem.Reason.UNREADABLE)
                val scale = minOf(1f, 1280f / maxOf(frame.width, frame.height))
                val poster = if (scale < 1f) {
                    Bitmap.createScaledBitmap(frame, (frame.width * scale).toInt(), (frame.height * scale).toInt(), true)
                } else {
                    frame
                }
                ByteArrayOutputStream().use {
                    poster.compress(Bitmap.CompressFormat.JPEG, 85, it)
                    it.toByteArray()
                }
            } finally {
                retriever.release()
            }
            PreparedVideo(bytes, "video/mp4", jpeg)
        } finally {
            tempOut.delete()
        }
    }

    private suspend fun runCoverTransformer(
        context: Context,
        editedMediaItem: EditedMediaItem,
        out: File,
        bitrate: Int,
    ) = withContext(Dispatchers.Main) {
        suspendCancellableCoroutine { continuation ->
            val listener = object : Transformer.Listener {
                override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                    if (continuation.isActive) continuation.resume(Unit)
                }

                override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) {
                    if (continuation.isActive) continuation.resumeWithException(exportException)
                }
            }
            val encoders = DefaultEncoderFactory.Builder(context)
                .setRequestedVideoEncoderSettings(VideoEncoderSettings.Builder().setBitrate(bitrate).build())
                .setEnableFallback(true)
                .build()
            val transformer = Transformer.Builder(context)
                .setVideoMimeType(MimeTypes.VIDEO_H264)
                .setEncoderFactory(encoders)
                .addListener(listener)
                .build()
            transformer.start(editedMediaItem, out.absolutePath)
            continuation.invokeOnCancellation { transformer.cancel() }
        }
    }

    /** Downloads [url] (https only); null when it fails or is bigger than [maxBytes]. */
    fun download(url: String, maxBytes: Int): ByteArray? {
        if (!url.startsWith("https://")) return null
        return runCatching {
            http.newCall(Request.Builder().url(url).build()).execute().use { response ->
                val body = response.body
                if (!response.isSuccessful || body == null || body.contentLength() > maxBytes) return@use null
                val out = ByteArrayOutputStream()
                val buffer = ByteArray(8192)
                body.byteStream().use { input ->
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        if (out.size() + n > maxBytes) return@use null
                        out.write(buffer, 0, n)
                    }
                }
                out.toByteArray()
            }
        }.onFailure { Timber.tag("Social").d("Download failed: ${it.javaClass.simpleName}") }.getOrNull()
    }

    /** Uploads [bytes] to the first Blossom server that takes them, and returns the public https URL; null if all fail. */
    fun upload(keys: NostrKeys, bytes: ByteArray, mime: String): String? =
        runCatching { uploadDetailed(keys, bytes, mime) }.getOrNull()

    /** Uploads [bytes], retrying once per server on network/5xx errors, and throws [MediaProblem] with the cause on failure. */
    fun uploadDetailed(keys: NostrKeys, bytes: ByteArray, mime: String): String {
        val hash = CryptoUtils.sha256(bytes).toHex()
        val auth = NostrEvent.sign(
            keys,
            Kinds.BLOSSOM_AUTH,
            listOf(listOf("t", "upload"), listOf("x", hash), listOf("expiration", (NostrEvent.now() + 600).toString())),
            "Dezzy upload",
        )
        val header = "Nostr " + Base64.getEncoder().encodeToString(auth.toJson().toByteArray(Charsets.UTF_8))
        val client = if (mime.startsWith("video/")) videoHttp else http
        var sawHttpRejection = false
        for (server in SERVERS) {
            repeat(2) { attempt ->
                var retryable = false
                val url = runCatching {
                    val request = Request.Builder()
                        .url("$server/upload")
                        .put(bytes.toRequestBody(mime.toMediaType()))
                        .header("Authorization", header)
                        .build()
                    client.newCall(request).execute().use { response ->
                        if (!response.isSuccessful) {
                            Timber.tag("Social").w("Blossom $server HTTP ${response.code} (attempt ${attempt + 1})")
                            if (response.code >= 500) retryable = true else sawHttpRejection = true
                            if (response.code >= 500) sawHttpRejection = true
                            return@use null
                        }
                        json.parseToJsonElement(response.body?.string() ?: return@use null).jsonObject["url"]?.jsonPrimitive?.contentOrNull
                    }
                }.onFailure {
                    Timber.tag("Social").w("Blossom $server failed (attempt ${attempt + 1}): ${it.javaClass.simpleName}")
                    retryable = true
                }.getOrNull()
                if (url != null && url.startsWith("https://")) return url
                if (!retryable) return@repeat
            }
        }
        throw MediaProblem(if (sawHttpRejection) MediaProblem.Reason.SERVER_REJECTED else MediaProblem.Reason.NO_CONNECTION)
    }
}
