// Adapted from Flow by A-EDev (https://github.com/Flow-Tube/Flow), GPL-3.0
package com.mochyy.mochymusic.video.ui.screens.settings.index

import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.video.ui.components.settings.SettingEntry
import com.mochyy.mochymusic.video.ui.components.settings.SettingsDestination

internal object ChannelAutoDownloadIndex {
    private val page = SettingsDestination.CHANNEL_AUTO_DOWNLOAD

    private fun entry(
        key: String,
        title: Int,
        summary: Int? = null,
    ) = SettingEntry(
        key = "channel_auto_download.$key",
        title = title,
        summary = summary,
        section = R.string.vid_channel_auto_download_title,
        keywords = R.string.vid_channel_auto_download_keywords,
        destination = page,
    )

    val enabled = entry("enabled", R.string.vid_channel_auto_download_enabled, R.string.vid_channel_auto_download_enabled_summary)
    val quality = entry("quality", R.string.vid_channel_auto_download_quality)
    val shorts = entry("shorts", R.string.vid_channel_auto_download_shorts, R.string.vid_channel_auto_download_shorts_summary)
    val wifiOnly = entry("wifi_only", R.string.vid_channel_auto_download_wifi_only, R.string.vid_channel_auto_download_wifi_only_summary)
    val interval = entry("interval", R.string.vid_channel_auto_download_interval)
    val channels = entry("channels", R.string.vid_channel_auto_download_channels)

    val all = listOf(enabled, quality, shorts, wifiOnly, interval, channels)
}
