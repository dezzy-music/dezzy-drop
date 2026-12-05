// Adapted from Flow by A-EDev (https://github.com/Flow-Tube/Flow), GPL-3.0
package com.mochyy.mochymusic.video.ui.screens.settings.index

import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.video.ui.components.settings.SettingEntry
import com.mochyy.mochymusic.video.ui.components.settings.SettingsDestination

internal object AboutIndex {
    private val page = SettingsDestination.ABOUT

    private fun entry(
        key: String,
        title: Int,
        section: Int,
        summary: Int? = null,
    ) = SettingEntry(
        key = "about.$key",
        title = title,
        summary = summary,
        section = section,
        keywords = R.string.vid_settings_keywords_about,
        destination = page,
    )

    val changelog = entry("changelog", R.string.vid_about_changelog, R.string.vid_section_app, R.string.vid_whats_new_in_flow)
    val website = entry("website", R.string.vid_about_website, R.string.vid_section_contact, R.string.vid_about_website_address)
    val github = entry("github", R.string.vid_github_label, R.string.vid_section_contact, R.string.vid_github_subtitle)
    val reddit = entry("reddit", R.string.vid_about_reddit, R.string.vid_section_contact, R.string.vid_about_reddit_subtitle)
    val creator = entry("creator", R.string.vid_about_creator, R.string.vid_section_contact, R.string.vid_about_creator_name)
    val license = entry("license", R.string.vid_about_license, R.string.vid_section_legal, R.string.vid_about_license_name)
    val newPipe = entry("newpipe", R.string.vid_newpipe_extractor_title, R.string.vid_section_legal, R.string.vid_newpipe_extractor_credit)
    val notices = entry("notices", R.string.vid_about_notices, R.string.vid_section_legal, R.string.vid_about_notices_summary)
    val deviceInfo = entry("device_info", R.string.vid_about_device_info, R.string.vid_section_device)

    val all = listOf(changelog, website, github, reddit, creator, license, newPipe, notices, deviceInfo)
}
