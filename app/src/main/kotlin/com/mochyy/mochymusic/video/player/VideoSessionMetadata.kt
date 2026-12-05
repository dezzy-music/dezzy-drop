// Adapted from Flow by A-EDev (https://github.com/Flow-Tube/Flow), GPL-3.0
package com.mochyy.mochymusic.video.player

import android.net.Uri
import androidx.media3.common.MediaMetadata
import com.mochyy.mochymusic.video.data.model.Video

internal data class VideoSessionMetadata(
    val mediaId: String,
    val title: String,
    val artist: String,
    val artworkUrl: String,
)

internal fun Video.toVideoSessionMetadata(): VideoSessionMetadata =
    VideoSessionMetadata(
        mediaId = id,
        title = title,
        artist = channelName,
        artworkUrl = thumbnailUrl,
    )

internal fun VideoSessionMetadata.toMedia3Metadata(): MediaMetadata =
    MediaMetadata
        .Builder()
        .setTitle(title)
        .setDisplayTitle(title)
        .setArtist(artist)
        .setMediaType(MediaMetadata.MEDIA_TYPE_VIDEO)
        .also { builder ->
            artworkUrl.takeIf(String::isNotBlank)?.let { builder.setArtworkUri(Uri.parse(it)) }
        }.build()
