// Adapted from Flow by A-EDev (https://github.com/Flow-Tube/Flow), GPL-3.0
package com.mochyy.mochymusic.video.ui.screens.library

import com.mochyy.mochymusic.video.ui.components.library.LibrarySection

/** Saved Shorts goes with the Shorts content switch as well as its own. */
internal fun visibleContentSections(
    hidden: Set<LibrarySection>,
    separatePlaylistKinds: Boolean,
    shortsEnabled: Boolean,
): List<LibrarySection> =
    LibrarySection
        .content(separatePlaylistKinds)
        .filter { it !in hidden && (shortsEnabled || it != LibrarySection.SAVED_SHORTS) }

/** Notes goes with the notes switch in Content settings as well as its own. */
internal fun visibleSettingsSections(
    hidden: Set<LibrarySection>,
    notesEnabled: Boolean,
): List<LibrarySection> = LibrarySection.settingsAndData.filter { it !in hidden && (notesEnabled || it != LibrarySection.NOTES) }
