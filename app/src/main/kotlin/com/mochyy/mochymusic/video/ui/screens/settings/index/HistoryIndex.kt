// Adapted from Flow by A-EDev (https://github.com/Flow-Tube/Flow), GPL-3.0
package com.mochyy.mochymusic.video.ui.screens.settings.index

import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.video.ui.components.settings.SettingEntry
import com.mochyy.mochymusic.video.ui.components.settings.SettingsDestination

internal object HistoryIndex {
    private val page = SettingsDestination.HISTORY

    private fun entry(
        key: String,
        title: Int,
        summary: Int? = null,
        revealVia: String? = null,
    ) = SettingEntry(
        key = "history.$key",
        title = title,
        summary = summary,
        section = R.string.vid_search_history_title,
        keywords = R.string.vid_settings_keywords_history,
        revealVia = revealVia,
        destination = page,
    )

    val pauseWatchHistory =
        SettingEntry(
            key = "history.pause_watch_history",
            title = R.string.vid_pause_watch_history_title,
            summary = R.string.vid_pause_watch_history_subtitle,
            section = R.string.vid_settings_section_watch_history,
            keywords = R.string.vid_settings_keywords_history,
            destination = page,
        )
    val save = entry("save", R.string.vid_save_search_history_title, R.string.vid_save_searches_subtitle)
    val suggestions = entry("suggestions", R.string.vid_search_suggestions_title, R.string.vid_show_suggestions_subtitle)
    val maxSize = entry("max_size", R.string.vid_max_history_size_title)
    val autoDelete = entry("auto_delete", R.string.vid_auto_delete_history_title)
    val retention = entry("retention", R.string.vid_retention_period_title, revealVia = "history.auto_delete")
    val clear = entry("clear", R.string.vid_clear_history_item_title, R.string.vid_remove_all_queries)

    val all = listOf(pauseWatchHistory, save, suggestions, maxSize, autoDelete, retention, clear)
}
