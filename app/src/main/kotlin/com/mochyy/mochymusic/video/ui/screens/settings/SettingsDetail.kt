// Adapted from Flow by A-EDev (https://github.com/Flow-Tube/Flow), GPL-3.0
package com.mochyy.mochymusic.video.ui.screens.settings

import androidx.compose.runtime.Composable
import com.mochyy.mochymusic.video.ui.components.settings.SettingsDestination
import com.mochyy.mochymusic.video.ui.components.settings.SettingsTarget
import com.mochyy.mochymusic.video.ui.screens.settings.about.AboutScreen
import com.mochyy.mochymusic.video.ui.screens.settings.appearance.AppearanceScreen
import com.mochyy.mochymusic.video.ui.screens.settings.appearance.DateTimeScreen
import com.mochyy.mochymusic.video.ui.screens.settings.appearance.NavigationBarScreen
import com.mochyy.mochymusic.video.ui.screens.settings.backup.BackupScreen
import com.mochyy.mochymusic.video.ui.screens.settings.content.ContentSettingsScreen
import com.mochyy.mochymusic.video.ui.screens.settings.content.LibrarySettingsScreen
import com.mochyy.mochymusic.video.ui.screens.settings.diagnostics.DiagnosticsScreen
import com.mochyy.mochymusic.video.ui.screens.settings.downloads.ChannelAutoDownloadScreen
import com.mochyy.mochymusic.video.ui.screens.settings.downloads.DownloadSettingsScreen
import com.mochyy.mochymusic.video.ui.screens.settings.history.HistorySettingsScreen
import com.mochyy.mochymusic.video.ui.screens.settings.integrations.IntegrationsScreen
import com.mochyy.mochymusic.video.ui.screens.settings.localmedia.LocalMediaSettingsScreen
import com.mochyy.mochymusic.video.ui.screens.settings.network.NetworkSettingsScreen
import com.mochyy.mochymusic.video.ui.screens.settings.notifications.NotificationSettingsScreen
import com.mochyy.mochymusic.video.ui.screens.settings.playback.BufferSettingsScreen
import com.mochyy.mochymusic.video.ui.screens.settings.playback.PlaybackSettingsScreen
import com.mochyy.mochymusic.video.ui.screens.settings.profiles.ProfileEditScreen
import com.mochyy.mochymusic.video.ui.screens.settings.profiles.ProfilesScreen
import com.mochyy.mochymusic.video.ui.screens.settings.quality.QualitySettingsScreen
import com.mochyy.mochymusic.video.ui.screens.settings.region.LanguageRegionScreen
import com.mochyy.mochymusic.video.ui.screens.settings.taste.DiscoverChannelsScreen
import com.mochyy.mochymusic.video.ui.screens.settings.taste.HiddenContentScreen
import com.mochyy.mochymusic.video.ui.screens.settings.taste.TasteScreen
import com.mochyy.mochymusic.video.ui.screens.settings.topics.TopicPreferencesScreen
import com.mochyy.mochymusic.video.ui.screens.settings.wellbeing.WellbeingScreen

/**
 * The page a [SettingsTarget] opens. [onBack] is null for the root page beside the settings list,
 * where there is nothing to go back to; [onNavigate] opens a sub-page over this one.
 */
@Composable
internal fun SettingsDetail(
    target: SettingsTarget,
    onBack: (() -> Unit)?,
    onNavigate: (SettingsTarget) -> Unit,
    onOpenRecap: () -> Unit,
    onOpenCloudBackup: () -> Unit = {},
    options: SettingsHostOptions = SettingsHostOptions(),
) {
    options.pages[target.destination]?.let { page ->
        page(onBack)
        return
    }
    when (target.destination) {
        SettingsDestination.HOME,
        SettingsDestination.APPEARANCE,
        -> {
            AppearanceScreen(onBack = onBack, highlight = target.highlight, onNavigate = onNavigate)
        }

        SettingsDestination.TASTE -> {
            TasteScreen(onBack = onBack, highlight = target.highlight, onNavigate = onNavigate, onOpenRecap = onOpenRecap)
        }

        SettingsDestination.HIDDEN_CONTENT -> {
            HiddenContentScreen(onBack = onBack, highlight = target.highlight)
        }

        SettingsDestination.FAVOURITE_ARTISTS,
        SettingsDestination.THEME,
        SettingsDestination.FONT,
        SettingsDestination.CUSTOM_THEME,
        SettingsDestination.CUSTOM_THEME_EDIT,
        SettingsDestination.MUSIC_HOME,
        SettingsDestination.PLAYER_APPEARANCE,
        SettingsDestination.EQUALIZER,
        SettingsDestination.SCROBBLING,
        SettingsDestination.SYNC,
        SettingsDestination.SECURITY,
        SettingsDestination.WIDGETS,
        SettingsDestination.REMOTE_GUIDE -> Unit

        SettingsDestination.DISCOVER_CHANNELS -> {
            DiscoverChannelsScreen(onBack = onBack, highlight = target.highlight)
        }

        SettingsDestination.NAVIGATION_BAR -> {
            NavigationBarScreen(onBack = onBack, highlight = target.highlight)
        }

        SettingsDestination.CONTENT -> {
            ContentSettingsScreen(onBack = onBack, highlight = target.highlight, onNavigate = onNavigate)
        }

        SettingsDestination.LIBRARY -> {
            LibrarySettingsScreen(onBack = onBack, highlight = target.highlight)
        }

        SettingsDestination.DATE_TIME -> {
            DateTimeScreen(onBack = onBack, highlight = target.highlight)
        }

        SettingsDestination.LANGUAGE_REGION -> {
            LanguageRegionScreen(onBack = onBack, highlight = target.highlight)
        }

        SettingsDestination.PLAYBACK -> {
            PlaybackSettingsScreen(onBack = onBack, highlight = target.highlight, onNavigate = onNavigate)
        }

        SettingsDestination.BUFFER -> {
            BufferSettingsScreen(onBack = onBack, highlight = target.highlight, onNavigate = onNavigate)
        }

        SettingsDestination.QUALITY -> {
            QualitySettingsScreen(onBack = onBack, highlight = target.highlight, tab = target.tab)
        }

        SettingsDestination.TOPICS -> {
            TopicPreferencesScreen(onBack = onBack, highlight = target.highlight, tab = target.tab)
        }

        SettingsDestination.INTEGRATIONS -> {
            IntegrationsScreen(onBack = onBack, highlight = target.highlight, onNavigate = onNavigate)
        }

        SettingsDestination.BACKUP -> {
            BackupScreen(
                onBack = onBack,
                highlight = target.highlight,
                tab = target.tab,
                onOpenCloudBackup = onOpenCloudBackup,
            )
        }

        SettingsDestination.PROFILES -> {
            ProfilesScreen(onBack = onBack, highlight = target.highlight, onNavigate = onNavigate)
        }

        SettingsDestination.PROFILE_EDIT -> {
            ProfileEditScreen(profileId = target.tab, onBack = onBack, highlight = target.highlight)
        }

        SettingsDestination.HISTORY -> {
            HistorySettingsScreen(onBack = onBack, highlight = target.highlight)
        }

        SettingsDestination.DOWNLOADS -> {
            DownloadSettingsScreen(onBack = onBack, highlight = target.highlight, onNavigate = onNavigate)
        }

        SettingsDestination.LOCAL_MEDIA -> {
            LocalMediaSettingsScreen(onBack = onBack, highlight = target.highlight)
        }

        SettingsDestination.CHANNEL_AUTO_DOWNLOAD -> {
            ChannelAutoDownloadScreen(onBack = onBack, highlight = target.highlight)
        }

        SettingsDestination.NOTIFICATIONS -> {
            NotificationSettingsScreen(onBack = onBack, highlight = target.highlight)
        }

        SettingsDestination.NETWORK -> {
            NetworkSettingsScreen(onBack = onBack, highlight = target.highlight)
        }

        SettingsDestination.WELLBEING -> {
            WellbeingScreen(onBack = onBack, highlight = target.highlight)
        }

        SettingsDestination.ABOUT -> {
            AboutScreen(onBack = onBack, highlight = target.highlight, onNavigate = onNavigate)
        }

        SettingsDestination.DIAGNOSTICS -> {
            DiagnosticsScreen(onBack = onBack, highlight = target.highlight)
        }
    }
}
