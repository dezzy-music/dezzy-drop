// Adapted from Flow by A-EDev (https://github.com/Flow-Tube/Flow), GPL-3.0
package com.mochyy.mochymusic.video.ui.screens.settings.index

import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.video.ui.components.settings.SettingEntry
import com.mochyy.mochymusic.video.ui.components.settings.SettingsDestination

internal object LocalMediaIndex {
    private val page = SettingsDestination.LOCAL_MEDIA

    private fun entry(
        key: String,
        title: Int,
        summary: Int? = null,
    ) = SettingEntry(
        key = "local_media.$key",
        title = title,
        summary = summary,
        section = R.string.vid_settings_local_media_title,
        keywords = R.string.vid_settings_local_media_keywords,
        destination = page,
    )

    val hideAppAudio = entry("hide_app_audio", R.string.vid_local_setting_hide_app_audio, R.string.vid_local_setting_hide_app_audio_desc)
    val minAudio = entry("min_audio", R.string.vid_local_setting_min_audio)
    val hiddenFolders = entry("hidden_folders", R.string.vid_local_setting_hidden_folders)

    val all = listOf(hideAppAudio, minAudio, hiddenFolders)
}
