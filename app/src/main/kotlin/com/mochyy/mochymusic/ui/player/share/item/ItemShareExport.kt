// ItemShareExport.kt: the card's picture made at 1080 px wide, then sent to an app, kept in the gallery, or handed to the phone's own share sheet

package com.mochyy.mochymusic.ui.player.share.item

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.core.content.FileProvider
import com.mochyy.mochymusic.ui.player.share.song.export.OffscreenFrames
import com.mochyy.mochymusic.ui.player.share.song.export.ShareApp
import com.mochyy.mochymusic.ui.player.share.song.export.ShareTheme
import com.mochyy.mochymusic.ui.player.share.song.export.installedPackage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.roundToInt

private const val ExportWidth = 1080
private const val WarmUp = 3

// the same folder the song share uses, so the same FileProvider hands the file out
private const val ExportDir = "song_share"

/** The picture as a PNG: the whole picture of the chosen format, or just the card with see-through corners. */
internal suspend fun exportItemPicture(context: Context, session: ItemShareSession, theme: ShareTheme): File {
    val host = checkNotNull(session.offscreenHost) { "The share isn't on screen" }
    val frames = if (session.cardOnly) {
        OffscreenFrames(host, ExportWidth, ExportWidth * 4, wrapHeight = true) { ExportCard(session, theme) }
    } else {
        val format = session.format
        val height = (ExportWidth * format.designHeight / format.designWidth).roundToInt()
        OffscreenFrames(host, ExportWidth, height) { ExportWhole(session, theme) }
    }
    try {
        frames.warmUp(WarmUp)
        val frame = frames.capture()
        val picture = Bitmap.createBitmap(frame.bitmap, 0, 0, frame.width, frame.height)
        // written before the frames are let go: letting go recycles the frame, and the copy can be the frame itself
        return withContext(Dispatchers.IO) {
            newFile(context).also { file -> file.outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) } }
        }
    } finally {
        frames.release()
    }
}

@Composable
private fun ExportWhole(session: ItemShareSession, theme: ShareTheme) {
    val format = session.format
    MaterialTheme(colorScheme = theme.colors, typography = theme.typography) {
        CompositionLocalProvider(
            LocalDensity provides Density(ExportWidth / format.designWidth, fontScale = 1f),
            LocalContentColor provides Color.White,
        ) {
            Box(Modifier.fillMaxSize()) { ShareItemPicture(session) }
        }
    }
}

@Composable
private fun ExportCard(session: ItemShareSession, theme: ShareTheme) {
    MaterialTheme(colorScheme = theme.colors, typography = theme.typography) {
        CompositionLocalProvider(
            LocalDensity provides Density(ExportWidth / ItemCardWidth.value, fontScale = 1f),
            LocalContentColor provides Color.White,
        ) {
            ShareItemCard(session, Modifier.fillMaxWidth())
        }
    }
}

private fun newFile(context: Context): File {
    val dir = File(context.cacheDir, ExportDir).apply { mkdirs() }
    dir.listFiles()?.filter { it.name.startsWith("dezzy-item-") && System.currentTimeMillis() - it.lastModified() > 60_000L }?.forEach { it.delete() }
    return File(dir, "dezzy-item-${System.currentTimeMillis()}.png")
}

private fun uriOf(context: Context, file: File): Uri = FileProvider.getUriForFile(context, "${context.packageName}.FileProvider", file)

// what goes with the picture: the title and the link, never anything else
internal fun captionOf(session: ItemShareSession): String {
    val link = session.link
    return if (link != null) "${session.item.title}\n$link" else session.item.title
}

/** Straight to one app; false when it isn't installed. */
internal fun sendToApp(context: Context, session: ItemShareSession, file: File, app: ShareApp): Boolean {
    val target = app.installedPackage(context) ?: return false
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "image/png"
        putExtra(Intent.EXTRA_STREAM, uriOf(context, file))
        putExtra(Intent.EXTRA_TEXT, captionOf(session))
        setPackage(target)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    context.startActivity(send)
    return true
}

/** The phone's own share sheet with the picture and its text. */
internal fun sendWithChooser(context: Context, session: ItemShareSession, file: File) {
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "image/png"
        putExtra(Intent.EXTRA_STREAM, uriOf(context, file))
        putExtra(Intent.EXTRA_TEXT, captionOf(session))
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

/** What was sent before cards existed: plain text. Used when the picture can't be made. */
internal fun sendPlainText(context: Context, session: ItemShareSession) {
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, session.item.text ?: captionOf(session))
    }
    context.startActivity(Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

/** Keeps a copy in Pictures/Dezzy; the shared folders only take files without a permission from android 10 on. */
internal suspend fun saveToPictures(context: Context, file: File): Boolean = withContext(Dispatchers.IO) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return@withContext false
    runCatching {
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, file.name)
            put(MediaStore.MediaColumns.MIME_TYPE, "image/png")
            put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/Dezzy")
        }
        val uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return@runCatching false
        context.contentResolver.openOutputStream(uri)?.use { out -> file.inputStream().use { it.copyTo(out) } } != null
    }.getOrDefault(false)
}
