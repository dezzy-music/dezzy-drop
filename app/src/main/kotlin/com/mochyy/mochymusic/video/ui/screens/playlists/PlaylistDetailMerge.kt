// Adapted from Flow by A-EDev (https://github.com/Flow-Tube/Flow), GPL-3.0
package com.mochyy.mochymusic.video.ui.screens.playlists

import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.video.data.local.PlaylistRepository
import com.mochyy.mochymusic.video.data.model.Video

internal suspend fun mergeVideosIntoPlaylist(
    repository: PlaylistRepository,
    videos: List<Video>,
    targetPlaylistId: String,
): PlaylistUiMessage =
    try {
        repository.addVideosToPlaylist(targetPlaylistId, videos)
        val targetInfo = repository.getPlaylistInfo(targetPlaylistId)
        PlaylistUiMessage(
            pluralRes = R.plurals.vid_merge_playlist_success,
            count = videos.size,
            args = listOf(videos.size, targetInfo?.name ?: ""),
        )
    } catch (_: Exception) {
        PlaylistUiMessage(stringRes = R.string.vid_toast_failed_to_merge_playlist)
    }

internal suspend fun createVideoPlaylistAndMerge(
    repository: PlaylistRepository,
    videos: List<Video>,
    name: String,
    description: String,
): PlaylistUiMessage =
    try {
        val playlistId = System.currentTimeMillis().toString()
        repository.createPlaylist(playlistId, name, description, isPrivate = true)
        mergeVideosIntoPlaylist(repository, videos, playlistId)
    } catch (_: Exception) {
        PlaylistUiMessage(stringRes = R.string.vid_toast_failed_to_merge_playlist)
    }
