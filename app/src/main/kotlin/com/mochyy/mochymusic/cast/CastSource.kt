// CastSource.kt

package com.mochyy.mochymusic.cast

import com.mochyy.mochymusic.audiobook.isAudiobookMediaId
import com.mochyy.mochymusic.podcast.isPodcastMediaId
import com.mochyy.mochymusic.radio.isRadioMediaId

/** what the player knows about the item being cast, copied out of the MediaItem so the decision stays a pure function */
data class CastSourceInput(
    val mediaId: String?,
    val uri: String? = null,
    val title: String? = null,
    val artist: String? = null,
    val artworkUri: String? = null,
    /** the song is saved on the phone by the downloader */
    val downloaded: Boolean = false,
    /** every byte of the song is already in the playback cache */
    val fullyCached: Boolean = false,
    /** the item is a video (Videos section, local video) */
    val isVideo: Boolean = false,
    /** the item is a movie or episode from Dezzy Stream */
    val isFilm: Boolean = false,
)

/** the text the tv page shows to pick one of its four screens, matches customData.dezzy.tipo */
data class CastInfo(
    val mediaId: String,
    val uri: String?,
    val title: String,
    val artist: String,
    val artworkUri: String?,
)

sealed class CastSource {
    abstract val info: CastInfo

    /** the tv page's tipo field */
    abstract val tvType: String

    /** a youtube song that is streamed from the internet */
    data class Song(override val info: CastInfo) : CastSource() { override val tvType get() = "cancion" }

    /** a file that lives on the phone (content://, file://, LOCAL_ id) */
    data class LocalFile(override val info: CastInfo) : CastSource() { override val tvType get() = "cancion" }

    /** a song read from the download or from a complete cache entry, no internet needed */
    data class CachedSong(override val info: CastInfo) : CastSource() { override val tvType get() = "cancion" }

    data class Radio(override val info: CastInfo) : CastSource() { override val tvType get() = "radio" }
    data class Podcast(override val info: CastInfo) : CastSource() { override val tvType get() = "podcast" }
    data class Audiobook(override val info: CastInfo) : CastSource() { override val tvType get() = "libro" }
    data class Video(override val info: CastInfo) : CastSource() { override val tvType get() = "video" }
    data class Film(override val info: CastInfo) : CastSource() { override val tvType get() = "peli" }

    /** radio has no end and no seek bar */
    val live: Boolean get() = this is Radio

    /** Cast's streamType for the LOAD message */
    val streamType: String get() = if (live) "LIVE" else "BUFFERED"

    /** the item is bytes on this phone that the bridge has to read with ranges */
    val readsFromPhone: Boolean get() = this is LocalFile || this is CachedSong

    val isVideoLike: Boolean get() = this is Video || this is Film

    /** only audiobooks and podcasts keep the person's speed, everything else is sent as 1 so the tv does not keep an old 1.5x */
    fun playbackRate(userSpeed: Float): Double {
        if (this !is Audiobook && this !is Podcast) return 1.0
        if (!userSpeed.isFinite()) return 1.0
        return userSpeed.toDouble().coerceIn(MinSpeed, MaxSpeed)
    }

    companion object {
        const val MinSpeed = 0.5
        const val MaxSpeed = 3.0
        private const val LocalPrefix = "LOCAL_"

        /** decides what kind of thing this is; never throws, whatever the input holds */
        fun decide(input: CastSourceInput): CastSource {
            val id = input.mediaId.orEmpty()
            val uri = input.uri?.trim()?.takeIf { it.isNotEmpty() }
            val info = CastInfo(
                mediaId = id,
                uri = uri,
                title = input.title?.trim().orEmpty(),
                artist = input.artist?.trim().orEmpty(),
                artworkUri = input.artworkUri?.trim()?.takeIf { it.isNotEmpty() },
            )
            return when {
                id.isRadioMediaId() -> Radio(info)
                id.isPodcastMediaId() -> Podcast(info)
                isAudiobookMediaId(id) -> Audiobook(info)
                input.isFilm -> Film(info)
                input.isVideo -> Video(info)
                isLocal(id, uri) -> LocalFile(info)
                input.downloaded || input.fullyCached -> CachedSong(info)
                else -> Song(info)
            }
        }

        fun isLocal(mediaId: String?, uri: String?): Boolean {
            if (mediaId?.startsWith(LocalPrefix) == true) return true
            val u = uri?.trim().orEmpty()
            if (u.startsWith("content://", ignoreCase = true) || u.startsWith("file://", ignoreCase = true)) return true
            // a bare absolute path, but not a url
            return u.startsWith("/") && !u.startsWith("//")
        }
    }
}
