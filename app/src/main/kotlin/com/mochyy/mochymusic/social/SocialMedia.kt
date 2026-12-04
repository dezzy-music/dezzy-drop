// SocialMedia.kt: photos and cover videos for profiles. Shrinks them on the phone and uploads them to free Blossom servers (signed with kind 24242)

package com.mochyy.mochymusic.social

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import com.mochyy.mochymusic.p2p.crypto.CryptoUtils
import com.mochyy.mochymusic.p2p.crypto.toHex
import com.mochyy.mochymusic.p2p.nostr.Kinds
import com.mochyy.mochymusic.p2p.nostr.NostrEvent
import com.mochyy.mochymusic.p2p.nostr.NostrKeys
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
import java.util.Base64
import java.util.concurrent.TimeUnit

/** Why a picked file cannot be used. The screen turns each into its own message. */
class MediaProblem(val reason: Reason) : Exception(reason.name) {
    enum class Reason { TOO_BIG, TOO_LONG, UNREADABLE }
}

/** A cover video ready to upload: the file and its first frame as a JPEG. */
class PreparedVideo(val video: ByteArray, val mime: String, val poster: ByteArray)

internal object SocialMedia {
    const val VIDEO_MAX_BYTES = 30L * 1024 * 1024
    const val VIDEO_MAX_MS = 15_500L

    /** Free Blossom servers; the pictures are public anyway. */
    private val SERVERS = listOf("https://blossom.primal.net", "https://nostr.download")

    private val json = Json { ignoreUnknownKeys = true }
    private val http: OkHttpClient by lazy { OkHttpClient.Builder().callTimeout(90, TimeUnit.SECONDS).build() }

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

    /** Checks the video (15 s, 30 MB at most) and takes its first frame. Throws [MediaProblem]. */
    fun prepareVideo(context: Context, uri: Uri): PreparedVideo {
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
            if (ms > VIDEO_MAX_MS) throw MediaProblem(MediaProblem.Reason.TOO_LONG)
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
    fun upload(keys: NostrKeys, bytes: ByteArray, mime: String): String? {
        val hash = CryptoUtils.sha256(bytes).toHex()
        val auth = NostrEvent.sign(
            keys,
            Kinds.BLOSSOM_AUTH,
            listOf(listOf("t", "upload"), listOf("x", hash), listOf("expiration", (NostrEvent.now() + 600).toString())),
            "Dezzy upload",
        )
        val header = "Nostr " + Base64.getEncoder().encodeToString(auth.toJson().toByteArray(Charsets.UTF_8))
        for (server in SERVERS) {
            val url = runCatching {
                val request = Request.Builder()
                    .url("$server/upload")
                    .put(bytes.toRequestBody(mime.toMediaType()))
                    .header("Authorization", header)
                    .build()
                http.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) return@use null
                    json.parseToJsonElement(response.body?.string() ?: return@use null).jsonObject["url"]?.jsonPrimitive?.contentOrNull
                }
            }.onFailure { Timber.tag("Social").d("Blossom $server failed: ${it.javaClass.simpleName}") }.getOrNull()
            if (url != null && url.startsWith("https://")) return url
        }
        return null
    }
}
