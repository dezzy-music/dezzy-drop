// Adapted from Flow by A-EDev (https://github.com/Flow-Tube/Flow), GPL-3.0
package com.mochyy.mochymusic.video.ui.screens.settings.index

import com.mochyy.mochymusic.video.ui.components.settings.SettingEntry

/** Every option in Settings, in the order the pages show them. */
internal object SettingsIndex {
    val all: List<SettingEntry> by lazy {
        HomeIndex.all +
            TasteIndex.all +
            DestinationIndex.all +
            AppearanceIndex.all +
            NavigationBarIndex.all +
            DateTimeIndex.all +
            LanguageRegionIndex.all +
            PlaybackIndex.all +
            BufferIndex.all +
            QualityIndex.all +
            ContentIndex.all +
            LibrarySectionsIndex.all +
            TopicsIndex.all +
            IntegrationsIndex.all +
            ProfilesIndex.all +
            BackupIndex.all +
            DownloadsIndex.all +
            LocalMediaIndex.all +
            ChannelAutoDownloadIndex.all +
            NotificationsIndex.all +
            NetworkIndex.all +
            HistoryIndex.all +
            WellbeingIndex.all +
            DiagnosticsIndex.all +
            AboutIndex.all
    }
}
