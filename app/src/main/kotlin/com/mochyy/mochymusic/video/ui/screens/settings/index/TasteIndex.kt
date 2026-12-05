// Adapted from Flow by A-EDev (https://github.com/Flow-Tube/Flow), GPL-3.0
package com.mochyy.mochymusic.video.ui.screens.settings.index

import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.video.ui.components.settings.SettingEntry
import com.mochyy.mochymusic.video.ui.components.settings.SettingsDestination

internal object TasteIndex {
    private val page = SettingsDestination.TASTE

    private fun entry(
        key: String,
        title: Int,
        section: Int? = null,
    ) = SettingEntry(key = "taste.$key", title = title, destination = page, keywords = R.string.vid_taste_keywords, section = section)

    val shape = entry("shape", R.string.vid_taste_shape_header)
    val interests = entry("interests", R.string.vid_taste_interests_header)
    val channels = entry("channels", R.string.vid_taste_channels_header)
    val music = entry("music", R.string.vid_taste_music_header)
    val appetite = entry("appetite", R.string.vid_music_discovery_appetite, R.string.vid_taste_music_header)
    val hidden = entry("hidden", R.string.vid_taste_hidden_title)
    val remembered = entry("remembered_channels", R.string.vid_taste_remembered_header)
    val clearRemembered = entry("clear_remembered", R.string.vid_taste_remembered_clear, R.string.vid_taste_remembered_header)
    val recap =
        SettingEntry(
            key = "taste.recap",
            title = R.string.vid_recap_title,
            summary = R.string.vid_recap_summary,
            keywords = R.string.vid_recap_keywords,
            destination = page,
        )
    val engineInteractions = entry("engine.interactions", R.string.vid_metric_interactions, R.string.vid_diagnostics_engine_header)
    val engineTopics = entry("engine.topics", R.string.vid_metric_topics, R.string.vid_diagnostics_engine_header)
    val engineChannels = entry("engine.channels", R.string.vid_metric_channels, R.string.vid_diagnostics_engine_header)
    val engineHistory = entry("engine.history", R.string.vid_metric_history, R.string.vid_diagnostics_engine_header)
    val engineFeedMemory = entry("engine.feed_memory", R.string.vid_metric_feed_memory, R.string.vid_diagnostics_engine_header)
    val engineSuppressed = entry("engine.suppressed", R.string.vid_metric_suppressed, R.string.vid_diagnostics_engine_header)
    val engineShortsSeen = entry("engine.shorts_seen", R.string.vid_discovery_shorts_seen, R.string.vid_diagnostics_engine_header)
    val engineQueries = entry("engine.queries", R.string.vid_discovery_query_memory, R.string.vid_diagnostics_engine_header)
    val engineStarters = entry("engine.starters", R.string.vid_taste_starter_searches, R.string.vid_diagnostics_engine_header)
    val exportVideo = entry("export_video", R.string.vid_taste_export_video, R.string.vid_taste_data_header)
    val importVideo = entry("import_video", R.string.vid_taste_import_video, R.string.vid_taste_data_header)
    val resetVideo = entry("reset_video", R.string.vid_taste_reset_video, R.string.vid_taste_data_header)
    val exportMusic = entry("export_music", R.string.vid_taste_export_music, R.string.vid_taste_data_header)
    val importMusic = entry("import_music", R.string.vid_taste_import_music, R.string.vid_taste_data_header)
    val resetMusic = entry("reset_music", R.string.vid_taste_reset_music, R.string.vid_taste_data_header)

    val all =
        listOf(
            recap,
            shape,
            interests,
            channels,
            remembered,
            clearRemembered,
            music,
            appetite,
            exportVideo,
            importVideo,
            resetVideo,
            exportMusic,
            importMusic,
            resetMusic,
            engineInteractions,
            engineTopics,
            engineChannels,
            engineHistory,
            engineFeedMemory,
            engineSuppressed,
            engineShortsSeen,
            engineQueries,
            engineStarters,
        )
}
