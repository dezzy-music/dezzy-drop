// CastHub.kt

package com.mochyy.mochymusic.cast

import android.app.Activity
import android.content.Context
import com.mochyy.mochymusic.playback.CastConnectionHandler

/** The google flavor has no tv of its own for films and videos, so this does nothing and the cast buttons stay as they were. */
object CastHub {
    fun install() = Unit

    fun attach(context: Context, handler: CastConnectionHandler) = Unit

    fun detach() = Unit

    fun takesVideoCasts(): Boolean = false

    fun castYouTubeVideo(
        activity: Activity,
        videoId: String,
        title: String,
        author: String,
        thumbnailUrl: String?,
        durationMs: Long,
        startMs: Long,
        onStarted: () -> Unit,
        onEnded: () -> Unit,
    ): Boolean = false

    fun castLocalVideo(
        activity: Activity,
        videoId: String,
        uri: String,
        title: String,
        author: String,
        thumbnailUrl: String?,
        startMs: Long,
        onStarted: () -> Unit,
        onEnded: () -> Unit,
        audioOrdinal: Int? = null,
    ): Boolean = false

    fun videoStarted(
        videoId: String,
        localUri: String?,
        title: String,
        author: String,
        thumbnailUrl: String?,
        durationMs: Long,
        startMs: Long,
        onStarted: () -> Unit,
        onEnded: () -> Unit,
        audioOrdinal: Int? = null,
    ) = Unit

    fun videoClosed() = Unit

    fun tvTakesVideo(videoId: String?): Boolean = false

    fun tvTakesFilm(): Boolean = false

    fun replayVideo(videoId: String): Boolean = false

    fun filmStarted() = Unit

    fun filmClosed() = Unit

    const val takesChannels = false

    fun channelOpened(url: String, name: String, logo: String?): Boolean = false

    fun channelAgain(url: String, name: String, logo: String?): Boolean = false

    fun channelClosed(url: String) = Unit

    fun castChannel(activity: Activity, url: String, name: String, logo: String?) = Unit

    fun filmSheetOpened() = Unit

    fun filmSheetClosed() = Unit
}
