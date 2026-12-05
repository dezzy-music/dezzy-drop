// Adapted from Flow by A-EDev (https://github.com/Flow-Tube/Flow), GPL-3.0
package com.mochyy.mochymusic.video.ui.components.library

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.PlaylistPlay
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.PermMedia
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.StickyNote2
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material.icons.outlined.WatchLater
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import com.mochyy.mochymusic.R

/** Every Library section, each of which the viewer can hide. The names are stored, so they must never be renamed. */
internal enum class LibrarySection(
    @StringRes val titleRes: Int,
) {
    HISTORY(R.string.vid_library_history_label),
    PLAYLISTS(R.string.vid_library_playlists_label),
    VIDEO_PLAYLISTS(R.string.vid_library_video_playlists),
    MUSIC_PLAYLISTS(R.string.vid_library_music_playlists),
    WATCH_LATER(R.string.vid_library_watch_later_label),
    LIKED_VIDEOS(R.string.vid_liked_videos_playlist),
    LIKED_MUSIC(R.string.vid_liked_music_playlist),
    DOWNLOADS(R.string.vid_library_downloads_label),
    SAVED_SHORTS(R.string.vid_library_saved_shorts_label),
    LOCAL_MEDIA(R.string.vid_library_local_media_label),
    NOTES(R.string.vid_notes_title),
    SETTINGS(R.string.vid_settings),
    ;

    val icon: ImageVector
        @Composable get() =
            when (this) {
                HISTORY -> Icons.Outlined.History
                PLAYLISTS, VIDEO_PLAYLISTS -> Icons.AutoMirrored.Outlined.PlaylistPlay
                MUSIC_PLAYLISTS -> Icons.Outlined.LibraryMusic
                WATCH_LATER -> Icons.Outlined.WatchLater
                LIKED_VIDEOS -> Icons.Outlined.ThumbUp
                LIKED_MUSIC -> Icons.Outlined.FavoriteBorder
                DOWNLOADS -> Icons.Outlined.Download
                SAVED_SHORTS -> ImageVector.vectorResource(R.drawable.vid_ic_shorts)
                LOCAL_MEDIA -> Icons.Outlined.PermMedia
                NOTES -> Icons.Outlined.StickyNote2
                SETTINGS -> Icons.Outlined.Settings
            }

    val title: String
        @Composable get() = stringResource(titleRes)

    companion object {
        /** The sections under "Your content" in the order Library lays them out. */
        fun content(separatePlaylistKinds: Boolean): List<LibrarySection> =
            buildList {
                add(HISTORY)
                if (separatePlaylistKinds) addAll(listOf(VIDEO_PLAYLISTS, MUSIC_PLAYLISTS)) else add(PLAYLISTS)
                addAll(listOf(WATCH_LATER, LIKED_VIDEOS, LIKED_MUSIC, DOWNLOADS, SAVED_SHORTS))
            }

        val settingsAndData: List<LibrarySection> = listOf(LOCAL_MEDIA, NOTES, SETTINGS)

        fun fromStored(names: Set<String>): Set<LibrarySection> = entries.filterTo(HashSet()) { it.name in names }
    }
}
