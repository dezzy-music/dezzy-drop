// Adapted from Flow by A-EDev (https://github.com/Flow-Tube/Flow), GPL-3.0
package com.mochyy.mochymusic.video.ui.screens.settings.index

import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.video.ui.components.settings.SettingAvailability
import com.mochyy.mochymusic.video.ui.components.settings.SettingEntry
import com.mochyy.mochymusic.video.ui.components.settings.SettingsDestination

/** Options that live directly on the settings list rather than on a page of their own. */
internal object HomeIndex {
    private val home = SettingsDestination.HOME

    val persona =
        SettingEntry(
            key = "home.persona",
            title = R.string.vid_taste_title,
            summary = R.string.vid_taste_summary,
            section = R.string.vid_settings_flow_engine_header,
            destination = home,
        )
    val deepFlow =
        SettingEntry(
            key = "home.deep_flow",
            title = R.string.vid_deep_flow_mode_title,
            summary = R.string.vid_deep_flow_mode_subtitle,
            section = R.string.vid_settings_flow_engine_header,
            destination = home,
        )
    val deepFlowDuration =
        SettingEntry(
            key = "home.deep_flow_duration",
            title = R.string.vid_deep_flow_expire_duration_title,
            section = R.string.vid_settings_flow_engine_header,
            destination = home,
        )
    val deepFlowHistory =
        SettingEntry(
            key = "home.deep_flow_history",
            title = R.string.vid_deep_flow_save_history_title,
            summary = R.string.vid_deep_flow_save_history_subtitle,
            section = R.string.vid_settings_flow_engine_header,
            destination = home,
        )
    val deepFlowScrobble =
        SettingEntry(
            key = "home.deep_flow_scrobble",
            title = R.string.vid_deep_flow_scrobble_title,
            summary = R.string.vid_deep_flow_scrobble_subtitle,
            section = R.string.vid_settings_flow_engine_header,
            destination = home,
        )
    val deepFlowOnSearch =
        SettingEntry(
            key = "home.deep_flow_on_search",
            title = R.string.vid_deep_flow_on_search_title,
            summary = R.string.vid_deep_flow_on_search_subtitle,
            section = R.string.vid_settings_flow_engine_header,
            destination = home,
        )
    val checkForUpdates =
        SettingEntry(
            key = "home.updates",
            title = R.string.vid_check_for_updates,
            summary = R.string.vid_check_for_updates_subtitle,
            section = R.string.vid_settings_header_about,
            destination = home,
            availability = SettingAvailability.GithubOnly,
        )
    val support =
        SettingEntry(
            key = "home.support",
            title = R.string.vid_settings_item_support,
            summary = R.string.vid_settings_item_support_subtitle,
            section = R.string.vid_settings_header_about,
            destination = home,
        )

    /** The persona card is found through Your taste's own destination entry, not listed twice. */
    val all = listOf(deepFlow, deepFlowDuration, deepFlowHistory, deepFlowScrobble, deepFlowOnSearch, checkForUpdates, support)
}
