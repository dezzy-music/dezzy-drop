// Adapted from Flow by A-EDev (https://github.com/Flow-Tube/Flow), GPL-3.0
package com.mochyy.mochymusic.video.ui.screens.settings.index

import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.video.ui.components.library.LibrarySection
import com.mochyy.mochymusic.video.ui.components.settings.SettingEntry
import com.mochyy.mochymusic.video.ui.components.settings.SettingsDestination

internal object LibrarySectionsIndex {
    private val entries: Map<LibrarySection, SettingEntry> =
        LibrarySection.entries.associateWith { section ->
            SettingEntry(
                key = "library.${section.name.lowercase()}",
                title = section.titleRes,
                section =
                    if (section in
                        LibrarySection.settingsAndData
                    ) {
                        R.string.vid_library_settings_data_header
                    } else {
                        R.string.vid_library_section_header
                    },
                destination = SettingsDestination.LIBRARY,
            )
        }

    fun entry(section: LibrarySection): SettingEntry = entries.getValue(section)

    val playlistSwipeLeft = playlistEntry("playlist_swipe_left", R.string.vid_playlist_swipe_left)
    val playlistSwipeRight = playlistEntry("playlist_swipe_right", R.string.vid_playlist_swipe_right)

    val all: List<SettingEntry> = LibrarySection.entries.map(::entry) + listOf(playlistSwipeLeft, playlistSwipeRight)

    private fun playlistEntry(
        key: String,
        title: Int,
    ) = SettingEntry(
        key = "library.$key",
        title = title,
        summary = R.string.vid_playlist_swipe_subtitle,
        section = R.string.vid_library_playlists_label,
        destination = SettingsDestination.LIBRARY,
    )
}
