// Adapted from Flow by A-EDev (https://github.com/Flow-Tube/Flow), GPL-3.0
package com.mochyy.mochymusic.video.ui.screens.settings.index

import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.video.ui.components.settings.SettingAvailability
import com.mochyy.mochymusic.video.ui.components.settings.SettingEntry
import com.mochyy.mochymusic.video.ui.components.settings.SettingsDestination

/** One entry per settings page, so a page is found by its own name as well as by its options. */
internal object DestinationIndex {
    private const val KEY_PREFIX = "dest."

    /**
     * Pages about phone hardware or features TV leaves out: widgets, the navigation bar, local media,
     * notifications and the background check behind automatic channel downloads, and the app lock, which needs a screen lock most TVs don't have.
     */
    private val notOnTv =
        setOf(
            SettingsDestination.WIDGETS,
            SettingsDestination.NAVIGATION_BAR,
            SettingsDestination.LOCAL_MEDIA,
            SettingsDestination.CHANNEL_AUTO_DOWNLOAD,
            SettingsDestination.NOTIFICATIONS,
            SettingsDestination.SECURITY,
        )

    fun entry(destination: SettingsDestination): SettingEntry =
        SettingEntry(
            key = KEY_PREFIX + destination.id,
            title = destination.titleRes,
            destination = destination.parent ?: SettingsDestination.HOME,
            summary = summaryOf(destination),
            keywords = if (destination == SettingsDestination.EQUALIZER) R.string.vid_eq_settings_keywords else null,
            availability =
                when (destination) {
                    in notOnTv -> SettingAvailability.NotOnTv
                    SettingsDestination.REMOTE_GUIDE -> SettingAvailability.TvOnly
                    else -> SettingAvailability.Always
                },
        )

    private val hiddenDestinations =
        setOf(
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
            SettingsDestination.REMOTE_GUIDE,
        )

    /** Whether [option] can be reached on a TV ([tv]) or elsewhere: it and every page above it exist there. */
    fun isReachable(
        option: SettingEntry,
        tv: Boolean,
    ): Boolean =
        option.destination !in hiddenDestinations &&
            destinationOf(option) !in hiddenDestinations &&
            option.destination.path.none { it in hiddenDestinations } &&
            option.availability.shownOn(tv) &&
            option.destination.path.all { entry(it).availability.shownOn(tv) }

    /** The page a destination entry stands for, or null for an option entry. */
    fun destinationOf(entry: SettingEntry): SettingsDestination? =
        entry.key
            .takeIf { it.startsWith(KEY_PREFIX) }
            ?.removePrefix(KEY_PREFIX)
            ?.let(SettingsDestination::fromId)

    /** The editor is left out: it opens one theme, so it has no page of its own to find. */
    val all: List<SettingEntry> =
        SettingsDestination.entries
            .filter {
                it != SettingsDestination.HOME && it !in hiddenDestinations &&
                    it != SettingsDestination.PROFILE_EDIT
            }.map(::entry)

    private fun summaryOf(destination: SettingsDestination): Int? =
        when (destination) {
            SettingsDestination.HOME -> null
            SettingsDestination.TASTE -> R.string.vid_taste_summary
            SettingsDestination.HIDDEN_CONTENT -> R.string.vid_taste_hidden_summary
            SettingsDestination.FAVOURITE_ARTISTS -> R.string.vid_favourite_artists_summary
            SettingsDestination.DISCOVER_CHANNELS -> R.string.vid_discover_channels_summary
            SettingsDestination.APPEARANCE -> R.string.vid_settings_appearance_summary
            SettingsDestination.THEME -> R.string.vid_settings_theme_summary
            SettingsDestination.FONT -> R.string.vid_settings_font_summary
            SettingsDestination.CUSTOM_THEME -> R.string.vid_settings_custom_theme_summary
            SettingsDestination.CUSTOM_THEME_EDIT -> null
            SettingsDestination.NAVIGATION_BAR -> R.string.vid_settings_navigation_bar_summary
            SettingsDestination.DATE_TIME -> R.string.vid_settings_item_datetime_subtitle
            SettingsDestination.PLAYER_APPEARANCE -> R.string.vid_settings_player_appearance_summary
            SettingsDestination.LANGUAGE_REGION -> R.string.vid_settings_language_region_summary
            SettingsDestination.PLAYBACK -> R.string.vid_settings_playback_summary
            SettingsDestination.BUFFER -> R.string.vid_settings_item_buffer_subtitle
            SettingsDestination.EQUALIZER -> R.string.vid_eq_settings_summary
            SettingsDestination.QUALITY -> R.string.vid_settings_quality_summary
            SettingsDestination.CONTENT -> R.string.vid_settings_content_summary
            SettingsDestination.MUSIC_HOME -> R.string.vid_settings_music_home_summary
            SettingsDestination.LIBRARY -> R.string.vid_settings_library_summary
            SettingsDestination.TOPICS -> R.string.vid_settings_topics_summary
            SettingsDestination.INTEGRATIONS -> R.string.vid_settings_integrations_summary
            SettingsDestination.SCROBBLING -> R.string.vid_scrobbling_summary
            SettingsDestination.BACKUP -> R.string.vid_settings_backup_summary
            SettingsDestination.SYNC -> R.string.vid_sync_devices_summary
            SettingsDestination.PROFILES -> R.string.vid_profiles_summary
            SettingsDestination.PROFILE_EDIT -> null
            SettingsDestination.HISTORY -> R.string.vid_settings_history_summary
            SettingsDestination.DOWNLOADS -> R.string.vid_settings_downloads_summary
            SettingsDestination.LOCAL_MEDIA -> R.string.vid_settings_local_media_summary
            SettingsDestination.CHANNEL_AUTO_DOWNLOAD -> R.string.vid_channel_auto_download_summary
            SettingsDestination.NOTIFICATIONS -> R.string.vid_settings_item_notifications_subtitle
            SettingsDestination.NETWORK -> R.string.vid_settings_network_summary
            SettingsDestination.WELLBEING -> R.string.vid_settings_wellbeing_summary
            SettingsDestination.SECURITY -> R.string.vid_settings_security_summary
            SettingsDestination.WIDGETS -> R.string.vid_settings_widgets_summary
            SettingsDestination.ABOUT -> R.string.vid_settings_about_summary
            SettingsDestination.DIAGNOSTICS -> R.string.vid_settings_item_diagnostics_subtitle
            SettingsDestination.REMOTE_GUIDE -> R.string.vid_tv_remote_guide_subtitle
        }
}
