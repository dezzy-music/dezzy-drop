package com.mochyy.mochymusic.cast

import android.content.Context
import android.util.Log
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLException
import java.io.File
import java.io.IOException

/**
 * Prepares the bundled FFmpeg and Python native package directories and builds the shared
 * `LD_LIBRARY_PATH` required so binaries like `libffmpeg.so` and `libffprobe.so` find
 * `libc++_shared.so` and companion shared libraries from `packages/python/usr/lib`.
 */
internal object FfmpegRuntime {
    private val UriPattern = Regex("(?:https?|content|file)://\\S+", RegexOption.IGNORE_CASE)
    private val PersonalPathPattern = Regex("/(?:storage|data|sdcard|mnt)/\\S+")

    fun init(context: Context) {
        try {
            FFmpeg.init(context)
            YoutubeDL.init(context)
        } catch (e: LinkageError) {
            throw IOException("Local video tools could not start", e)
        } catch (e: YoutubeDLException) {
            throw IOException("Local video tools could not start", e)
        }
    }

    internal fun buildLibraryPath(noBackupFilesDir: File, baseName: String = YoutubeDL.baseName): String {
        val packages = File(File(noBackupFilesDir, baseName), "packages")
        val ffmpegLibs = File(File(packages, "ffmpeg"), "usr/lib").absolutePath
        val pythonLibs = File(File(packages, "python"), "usr/lib").absolutePath
        return "$ffmpegLibs${File.pathSeparator}$pythonLibs"
    }

    fun prepareLibraryPath(context: Context): String {
        init(context)
        return buildLibraryPath(context.noBackupFilesDir)
    }

    /** Keep only one short linker/tool diagnostic line without personal paths or URLs. */
    internal fun summarizeError(text: String): String {
        val lines = text.lineSequence().map(String::trim).filter(String::isNotEmpty).toList()
        val chosen = lines.lastOrNull {
            it.contains("CANNOT LINK", ignoreCase = true) ||
                it.contains("not found", ignoreCase = true) ||
                it.contains("error", ignoreCase = true)
        } ?: lines.lastOrNull() ?: return ""
        return chosen
            .replace(UriPattern, "<uri>")
            .replace(PersonalPathPattern, "<path>")
            .take(180)
    }

    internal fun logFailure(binary: String, exitCode: Int?, detail: String) {
        val clean = detail.trim()
        val msg = buildString {
            append(binary)
            if (exitCode != null) append(" exit=").append(exitCode) else append(" start failed")
            if (clean.isNotEmpty()) append(": ").append(clean)
        }
        try {
            Log.w("DezzyCast", msg)
        } catch (_: Throwable) {
        }
    }
}
