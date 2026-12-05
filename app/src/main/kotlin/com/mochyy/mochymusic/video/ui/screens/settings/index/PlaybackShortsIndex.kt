// Adapted from Flow by A-EDev (https://github.com/Flow-Tube/Flow), GPL-3.0
package com.mochyy.mochymusic.video.ui.screens.settings.index

import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.video.ui.components.settings.SettingEntry
import com.mochyy.mochymusic.video.ui.components.settings.SettingsDestination

internal object PlaybackShortsIndex {
    private val page = SettingsDestination.PLAYBACK

    val disableShortsPlayer =
        SettingEntry(
            key = "playback.disable_shorts_player",
            title = R.string.vid_content_settings_disable_shorts_player_title,
            summary = R.string.vid_content_settings_disable_shorts_player_subtitle,
            section = R.string.vid_settings_section_shorts_player,
            destination = page,
        )
    val shortsPlayerPrompt =
        SettingEntry(
            key = "playback.shorts_player_prompt",
            title = R.string.vid_content_settings_shorts_player_prompt_title,
            summary = R.string.vid_content_settings_shorts_player_prompt_subtitle,
            section = R.string.vid_settings_section_shorts_player,
            destination = page,
        )
    val shortsPlaybackMode =
        SettingEntry(
            key = "playback.shorts_playback_mode",
            title = R.string.vid_player_settings_shorts_playback_mode_title,
            section = R.string.vid_settings_section_shorts_player,
            destination = page,
        )
    val shortsBackgroundPlay =
        SettingEntry(
            key = "playback.shorts_background_play",
            title = R.string.vid_player_settings_shorts_background_play,
            summary = R.string.vid_player_settings_shorts_background_play_subtitle,
            section = R.string.vid_settings_section_shorts_player,
            destination = page,
        )
    val shortsPip =
        SettingEntry(
            key = "playback.shorts_pip",
            title = R.string.vid_player_settings_shorts_pip,
            summary = R.string.vid_player_settings_shorts_pip_subtitle,
            section = R.string.vid_settings_section_shorts_player,
            destination = page,
        )
    val shortsContinueIntoFeed =
        SettingEntry(
            key = "playback.shorts_continue_into_feed",
            title = R.string.vid_player_settings_shorts_continue_into_feed,
            summary = R.string.vid_player_settings_shorts_continue_into_feed_subtitle,
            section = R.string.vid_settings_section_shorts_player,
            destination = page,
        )

    val all =
        listOf(
            disableShortsPlayer,
            shortsPlayerPrompt,
            shortsPlaybackMode,
            shortsBackgroundPlay,
            shortsPip,
            shortsContinueIntoFeed,
        )
}
