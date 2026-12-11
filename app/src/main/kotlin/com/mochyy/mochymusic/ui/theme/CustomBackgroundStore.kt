package com.mochyy.mochymusic.ui.theme

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.ExifInterface
import android.media.MediaMetadataRetriever
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.concurrent.TimeUnit

@Serializable
enum class CustomBgSource {
    GALLERY,
    PINTEREST,
    CLIP,
}

@Serializable
enum class CustomBgMediaType {
    IMAGE,
    VIDEO,
}

@Serializable
data class CustomBackgroundConfig(
    val enabled: Boolean = false,
    val source: CustomBgSource = CustomBgSource.GALLERY,
    val mediaType: CustomBgMediaType = CustomBgMediaType.IMAGE,
    val localFilePath: String? = null,
    val focalX: Float = 0.5f,
    val focalY: Float = 0.5f,
    val trimStartMs: Long = 0L,
    val trimEndMs: Long = 6_000L,
    val durationMs: Long = 0L,
    val scrimStrength: Float = 0.42f,
    val glassStrength: Float = 0.75f,
    val useBgColors: Boolean = true,
    val musicBreathing: Boolean = false,
    val extractedAccentArgb: Int? = null,
)

class HorizontalMediaException : IllegalArgumentException("Only vertical images and videos are accepted")

object CustomBackgroundStore {

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val http = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val _config = MutableStateFlow(CustomBackgroundConfig())
    val config: StateFlow<CustomBackgroundConfig> = _config.asStateFlow()

    @Volatile
    private var loaded = false

    fun init(context: Context) {
        if (loaded) return
        loaded = true
        val file = configFile(context)
        if (file.exists()) {
            runCatching {
                _config.value = json.decodeFromString<CustomBackgroundConfig>(file.readText())
            }
        }
    }

    fun update(context: Context, transform: (CustomBackgroundConfig) -> CustomBackgroundConfig) {
        val next = transform(_config.value)
        _config.value = next
        runCatching {
            configFile(context).writeText(json.encodeToString(next))
        }
    }

    /**
     * Imports a photo or video from the system picker, validating that its effective
     * orientation is strictly vertical (height > width). Rejects horizontal/square media.
     */
    suspend fun importGalleryUri(context: Context, uri: Uri): Result<CustomBackgroundConfig> = withContext(Dispatchers.IO) {
        runCatching {
            val mime = context.contentResolver.getType(uri).orEmpty().lowercase()
            val isVideo = mime.startsWith("video/")
            val dir = bgDir(context)
            val ext = if (isVideo) "mp4" else "jpg"
            val tempFile = File(dir, "tmp_${System.currentTimeMillis()}.$ext")

            context.contentResolver.openInputStream(uri)?.use { input ->
                tempFile.outputStream().use { out -> input.copyTo(out) }
            } ?: error("Cannot read selected media")

            try {
                if (isVideo) {
                    validateAndSaveVideo(context, tempFile, CustomBgSource.GALLERY)
                } else {
                    validateAndSaveImage(context, tempFile, CustomBgSource.GALLERY)
                }
            } finally {
                if (tempFile.exists()) tempFile.delete()
            }
        }
    }

    /**
     * Fetches a Pinterest pin URL without API keys, extracts its image or video URL,
     * validates that it is strictly vertical, and saves it locally.
     */
    suspend fun importPinterestUrl(context: Context, pinUrl: String): Result<CustomBackgroundConfig> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanUrl = pinUrl.trim()
            if (!cleanUrl.startsWith("http")) error("Invalid URL")
            val html = http.newCall(
                Request.Builder()
                    .url(cleanUrl)
                    .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36")
                    .build()
            ).execute().use { resp ->
                if (!resp.isSuccessful) error("HTTP ${resp.code}")
                resp.body?.string().orEmpty()
            }

            val videoUrl = Regex("""<meta[^>]+property=["']og:video(?::secure_url)?["'][^>]+content=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
                .find(html)?.groupValues?.getOrNull(1)
            val imageUrl = Regex("""<meta[^>]+property=["']og:image["'][^>]+content=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
                .find(html)?.groupValues?.getOrNull(1)
                ?: Regex("""https://i\.pinimg\.com/originals/[^\s"'<>]+""").find(html)?.value

            val targetUrl = videoUrl ?: imageUrl ?: error("No media found in pin")
            val isVideo = videoUrl != null || targetUrl.lowercase().contains(".mp4")
            val ext = if (isVideo) "mp4" else "jpg"
            val tempFile = File(bgDir(context), "tmp_pin_${System.currentTimeMillis()}.$ext")

            http.newCall(Request.Builder().url(targetUrl).build()).execute().use { resp ->
                if (!resp.isSuccessful) error("Download failed")
                resp.body?.byteStream()?.use { input ->
                    tempFile.outputStream().use { out -> input.copyTo(out) }
                } ?: error("Empty response")
            }

            try {
                if (isVideo) {
                    validateAndSaveVideo(context, tempFile, CustomBgSource.PINTEREST)
                } else {
                    validateAndSaveImage(context, tempFile, CustomBgSource.PINTEREST)
                }
            } finally {
                if (tempFile.exists()) tempFile.delete()
            }
        }
    }

    private fun validateAndSaveImage(
        context: Context,
        tempFile: File,
        source: CustomBgSource,
    ): CustomBackgroundConfig {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(tempFile.absolutePath, opts)
        var w = opts.outWidth
        var h = opts.outHeight
        if (w <= 0 || h <= 0) error("Invalid image")

        val orientation = runCatching {
            ExifInterface(tempFile.absolutePath).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL,
            )
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)

        if (orientation == ExifInterface.ORIENTATION_ROTATE_90 ||
            orientation == ExifInterface.ORIENTATION_ROTATE_270 ||
            orientation == ExifInterface.ORIENTATION_TRANSPOSE ||
            orientation == ExifInterface.ORIENTATION_TRANSVERSE
        ) {
            val tmp = w; w = h; h = tmp
        }

        if (w >= h) throw HorizontalMediaException()

        val prevPath = _config.value.localFilePath
        val dest = File(bgDir(context), "bg_${System.currentTimeMillis()}.jpg")
        tempFile.copyTo(dest, overwrite = true)
        if (!prevPath.isNullOrBlank() && prevPath != dest.absolutePath) {
            runCatching { File(prevPath).delete() }
        }

        val accent = extractDominantColor(dest)
        val next = _config.value.copy(
            enabled = true,
            source = source,
            mediaType = CustomBgMediaType.IMAGE,
            localFilePath = dest.absolutePath,
            focalX = 0.5f,
            focalY = 0.5f,
            extractedAccentArgb = accent,
        )
        _config.value = next
        runCatching { configFile(context).writeText(json.encodeToString(next)) }
        return next
    }

    private fun validateAndSaveVideo(
        context: Context,
        tempFile: File,
        source: CustomBgSource,
    ): CustomBackgroundConfig {
        val retriever = MediaMetadataRetriever()
        var w = 0
        var h = 0
        var rot = 0
        var dur = 0L
        var frameBmp: Bitmap? = null
        try {
            retriever.setDataSource(tempFile.absolutePath)
            w = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
            h = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
            rot = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
            dur = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            frameBmp = retriever.getFrameAtTime(0L)
        } finally {
            runCatching { retriever.release() }
        }

        if (rot == 90 || rot == 270) {
            val tmp = w; w = h; h = tmp
        }
        if (w <= 0 || h <= 0 || w >= h) throw HorizontalMediaException()

        val prevPath = _config.value.localFilePath
        val dest = File(bgDir(context), "bg_${System.currentTimeMillis()}.mp4")
        tempFile.copyTo(dest, overwrite = true)
        if (!prevPath.isNullOrBlank() && prevPath != dest.absolutePath) {
            runCatching { File(prevPath).delete() }
        }
        val accent = frameBmp?.let { averageColor(it) }
        frameBmp?.recycle()

        val trimEnd = dur.coerceIn(3_000L, 8_000L).let { if (dur in 1L..2_999L) dur else it }
        val next = _config.value.copy(
            enabled = true,
            source = source,
            mediaType = CustomBgMediaType.VIDEO,
            localFilePath = dest.absolutePath,
            focalX = 0.5f,
            focalY = 0.5f,
            trimStartMs = 0L,
            trimEndMs = trimEnd,
            durationMs = dur,
            extractedAccentArgb = accent,
        )
        _config.value = next
        runCatching { configFile(context).writeText(json.encodeToString(next)) }
        return next
    }

    private fun extractDominantColor(file: File): Int? = runCatching {
        val opts = BitmapFactory.Options().apply { inSampleSize = 16 }
        val bmp = BitmapFactory.decodeFile(file.absolutePath, opts) ?: return null
        val col = averageColor(bmp)
        bmp.recycle()
        col
    }.getOrNull()

    private fun averageColor(bmp: Bitmap): Int {
        var r = 0L; var g = 0L; var b = 0L; var count = 0L
        val stepX = (bmp.width / 8).coerceAtLeast(1)
        val stepY = (bmp.height / 8).coerceAtLeast(1)
        var y = 0
        while (y < bmp.height) {
            var x = 0
            while (x < bmp.width) {
                val px = bmp.getPixel(x, y)
                r += (px shr 16) and 0xFF
                g += (px shr 8) and 0xFF
                b += px and 0xFF
                count++
                x += stepX
            }
            y += stepY
        }
        if (count == 0L) return 0xFFFFB38F.toInt()
        val ar = (r / count).toInt().coerceIn(0, 255)
        val ag = (g / count).toInt().coerceIn(0, 255)
        val ab = (b / count).toInt().coerceIn(0, 255)
        return (0xFF shl 24) or (ar shl 16) or (ag shl 8) or ab
    }

    private fun bgDir(context: Context): File =
        File(context.filesDir, "custom_bg").apply { mkdirs() }

    private fun configFile(context: Context): File =
        File(bgDir(context), "config.json")
}
