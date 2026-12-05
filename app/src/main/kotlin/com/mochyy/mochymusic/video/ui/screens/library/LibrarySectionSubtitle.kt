// Adapted from Flow by A-EDev (https://github.com/Flow-Tube/Flow), GPL-3.0
package com.mochyy.mochymusic.video.ui.screens.library

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.video.ui.components.library.LibrarySection

/** Null while the counts are still loading, so a row never flashes a wrong "0". */
@Composable
internal fun LibrarySection.subtitle(counts: LibraryCounts?): String? =
    when (this) {
        LibrarySection.LOCAL_MEDIA -> {
            stringResource(R.string.vid_library_local_media_subtitle)
        }

        LibrarySection.SETTINGS -> {
            stringResource(R.string.vid_library_settings_subtitle)
        }

        LibrarySection.NOTES -> {
            stringResource(R.string.vid_notes_library_subtitle)
        }

        LibrarySection.HISTORY -> {
            counts?.let { itemsSubtitle(it.history) }
        }

        LibrarySection.PLAYLISTS -> {
            counts?.let { playlistsSubtitle(it.videoPlaylists + it.musicPlaylists) }
        }

        LibrarySection.VIDEO_PLAYLISTS -> {
            counts?.let { playlistsSubtitle(it.videoPlaylists) }
        }

        LibrarySection.MUSIC_PLAYLISTS -> {
            counts?.let { playlistsSubtitle(it.musicPlaylists) }
        }

        LibrarySection.WATCH_LATER -> {
            counts?.let {
                pluralStringResource(R.plurals.vid_videos_count_template, it.watchLater, it.watchLater)
            }
        }

        LibrarySection.LIKED_VIDEOS -> {
            counts?.let {
                pluralStringResource(R.plurals.vid_videos_count_template, it.likedVideos, it.likedVideos)
            }
        }

        LibrarySection.LIKED_MUSIC -> {
            counts?.let {
                pluralStringResource(R.plurals.vid_songs_count_template, it.likedMusic, it.likedMusic)
            }
        }

        LibrarySection.SAVED_SHORTS -> {
            counts?.let {
                pluralStringResource(R.plurals.vid_shorts_count_template, it.savedShorts, it.savedShorts)
            }
        }

        LibrarySection.DOWNLOADS -> {
            counts?.let { downloadsSubtitle(it) }
        }
    }

@Composable
private fun playlistsSubtitle(count: Int): String = pluralStringResource(R.plurals.vid_playlists_count_template, count, count)

@Composable
private fun itemsSubtitle(count: Int): String = pluralStringResource(R.plurals.vid_library_items_count, count, count)

@Composable
private fun downloadsSubtitle(counts: LibraryCounts): String {
    val videos = counts.downloadedVideos
    val tracks = counts.downloadedTracks
    if (videos == 0 && tracks == 0) return stringResource(R.string.vid_empty_downloads)

    val videoLabel =
        if (videos > 0) pluralStringResource(R.plurals.vid_videos_count_template, videos, videos) else null
    val trackLabel =
        if (tracks > 0) pluralStringResource(R.plurals.vid_songs_count_template, tracks, tracks) else null
    return listOfNotNull(videoLabel, trackLabel).joinToString(stringResource(R.string.vid_list_separator_dot))
}
