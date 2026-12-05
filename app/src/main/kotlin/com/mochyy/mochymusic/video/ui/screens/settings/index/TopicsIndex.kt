// Adapted from Flow by A-EDev (https://github.com/Flow-Tube/Flow), GPL-3.0
package com.mochyy.mochymusic.video.ui.screens.settings.index

import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.video.ui.components.settings.SettingEntry
import com.mochyy.mochymusic.video.ui.components.settings.SettingsDestination
import com.mochyy.mochymusic.video.ui.components.settings.SettingsTabs

internal object TopicsIndex {
    private val page = SettingsDestination.TOPICS

    val addInterest =
        SettingEntry(
            key = "topics.add_interest",
            title = R.string.vid_ui_custom_interest_title,
            summary = R.string.vid_ui_custom_interest_hint,
            keywords = R.string.vid_settings_keywords_topics,
            tab = SettingsTabs.TOPICS_INTERESTS,
            destination = page,
        )
    val block =
        SettingEntry(
            key = "topics.block",
            title = R.string.vid_block_topic_title,
            summary = R.string.vid_hidden_content_desc,
            keywords = R.string.vid_settings_keywords_topics,
            tab = SettingsTabs.TOPICS_BLOCKED,
            destination = page,
        )
    val quickAdd =
        SettingEntry(
            key = "topics.quick_add",
            title = R.string.vid_quick_add,
            tab = SettingsTabs.TOPICS_BLOCKED,
            section = R.string.vid_settings_topics_tab_blocked,
            destination = page,
        )

    val all = listOf(addInterest, block, quickAdd)
}
