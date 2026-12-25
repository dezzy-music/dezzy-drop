// CastLocalFiles.kt

package com.mochyy.mochymusic.cast

import android.content.Context
import android.content.res.AssetFileDescriptor
import android.net.Uri
import java.io.File
import java.io.FileInputStream
import java.io.InputStream

/** Reads a file on the phone (content://, file:// or a plain path) from any offset, for the bridge's ranges; nothing is loaded whole into memory. */
object CastLocalFiles {
    internal fun modifiedAt(context: Context, source: String): Long {
        if (!source.startsWith("content://", true)) return fileOf(source)?.lastModified() ?: 0L
        val uri = Uri.parse(source)
        return listOf("last_modified", "date_modified").firstNotNullOfOrNull { column ->
            runCatching {
                context.contentResolver.query(uri, arrayOf(column), null, null, null)?.use { cursor ->
                    val index = cursor.getColumnIndex(column)
                    if (index < 0 || !cursor.moveToFirst()) null else cursor.getLong(index).takeIf { it > 0 }
                }
            }.getOrNull()
        } ?: 0L
    }

    /** the size in bytes, or -1 when it can't be told; [context] is only used for content:// */
    fun lengthOf(context: Context?, source: String): Long = try {
        when {
            source.startsWith("content://", true) -> {
                val descriptor = context?.contentResolver?.openAssetFileDescriptor(Uri.parse(source), "r")
                descriptor?.use { d ->
                    d.length.takeIf { it != AssetFileDescriptor.UNKNOWN_LENGTH && it > 0L } ?: d.parcelFileDescriptor.statSize
                } ?: -1L
            }
            else -> fileOf(source)?.takeIf { it.isFile }?.length() ?: -1L
        }
    } catch (_: Exception) {
        -1L
    }

    /** a stream that starts at [offset], or null when the file can't be opened; the caller closes it */
    fun openAt(context: Context?, source: String, offset: Long): InputStream? = try {
        val stream: InputStream? = if (source.startsWith("content://", true)) {
            context?.contentResolver?.openAssetFileDescriptor(Uri.parse(source), "r")?.createInputStream()
        } else {
            fileOf(source)?.let { FileInputStream(it) }
        }
        stream?.let { skipTo(it, offset) }
    } catch (_: Exception) {
        null
    }

    private fun skipTo(stream: InputStream, offset: Long): InputStream? {
        var left = offset
        while (left > 0L) {
            val step = stream.skip(left)
            if (step <= 0L) {
                runCatching { stream.close() }
                return null
            }
            left -= step
        }
        return stream
    }

    private fun fileOf(source: String): File? =
        if (source.startsWith("file://", true)) Uri.parse(source).path?.let(::File) else File(source)
}
