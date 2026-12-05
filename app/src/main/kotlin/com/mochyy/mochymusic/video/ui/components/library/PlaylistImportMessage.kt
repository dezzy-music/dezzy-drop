// Adapted from Flow by A-EDev (https://github.com/Flow-Tube/Flow), GPL-3.0
package com.mochyy.mochymusic.video.ui.components.library

import android.content.Context
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.video.data.playlist.PlaylistImport

/** What to tell the viewer after an import, from the Playlists screen or a file opened in Flow. */
internal fun PlaylistImport.message(context: Context): String =
    when (this) {
        is PlaylistImport.Imported -> {
            val plural = if (isMusic) R.plurals.vid_music_playlist_imported else R.plurals.vid_playlist_imported
            context.resources.getQuantityString(plural, videoCount, name, videoCount)
        }

        is PlaylistImport.ImportedSeveral -> {
            context.resources.getQuantityString(R.plurals.vid_playlists_imported, playlistCount, playlistCount)
        }

        PlaylistImport.NotAPlaylist -> {
            context.getString(R.string.vid_playlist_import_not_a_playlist)
        }

        PlaylistImport.TooNew -> {
            context.getString(R.string.vid_playlist_import_too_new)
        }

        PlaylistImport.Empty -> {
            context.getString(R.string.vid_playlist_import_empty)
        }

        PlaylistImport.Unreadable -> {
            context.getString(R.string.vid_playlist_import_unreadable)
        }
    }
