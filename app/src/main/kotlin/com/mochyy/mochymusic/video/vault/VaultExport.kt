package com.mochyy.mochymusic.video.vault

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Sacar de la bóveda: decrypts the video into the public Movies/Dezzy folder through MediaStore and,
 * only once the whole file was written, forgets the vault copy. Returns false and keeps the vault
 * copy when anything fails.
 */
internal suspend fun exportFromVault(context: Context, video: VaultVideo): Boolean = withContext(Dispatchers.IO) {
    val resolver = context.contentResolver
    val extension = when (video.mime) {
        "video/webm" -> "webm"
        "video/x-matroska" -> "mkv"
        "video/quicktime" -> "mov"
        "video/mp2t" -> "ts"
        "video/x-flv" -> "flv"
        else -> "mp4"
    }
    val base = video.title.replace(Regex("""[\\/:*?"<>|\p{Cntrl}%]"""), "_").trim().take(110).trim('.').ifBlank { "Dezzy" }
    val name = "$base.$extension"
    val modern = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
    val values = ContentValues().apply {
        put(MediaStore.MediaColumns.DISPLAY_NAME, name)
        put(MediaStore.MediaColumns.MIME_TYPE, video.mime.ifBlank { "video/mp4" })
        if (modern) {
            put(MediaStore.MediaColumns.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/Dezzy")
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        } else {
            val folder = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES), "Dezzy")
            folder.mkdirs()
            val destination = generateSequence(0) { it + 1 }.map { index ->
                File(folder, if (index == 0) name else "$base ($index).$extension")
            }.first { !it.exists() }
            put(MediaStore.MediaColumns.DATA, destination.absolutePath)
        }
    }
    val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values) ?: return@withContext false
    try {
        val output = checkNotNull(resolver.openOutputStream(uri))
        output.use { VideoVault.export(context, video, it) { VaultSession.isUnlocked() } }
        if (modern) resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
    } catch (error: Throwable) {
        runCatching { resolver.delete(uri, null, null) }
        if (error is kotlinx.coroutines.CancellationException) throw error
        return@withContext false
    }
    VideoVault.forget(context, video)
    true
}
