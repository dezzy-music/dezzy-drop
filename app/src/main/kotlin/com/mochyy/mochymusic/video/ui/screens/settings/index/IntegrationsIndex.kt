// Adapted from Flow by A-EDev (https://github.com/Flow-Tube/Flow), GPL-3.0
package com.mochyy.mochymusic.video.ui.screens.settings.index

import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.video.ui.components.settings.SettingAvailability
import com.mochyy.mochymusic.video.ui.components.settings.SettingEntry
import com.mochyy.mochymusic.video.ui.components.settings.SettingsDestination

internal object IntegrationsIndex {
    private val page = SettingsDestination.INTEGRATIONS

    val sponsorBlock =
        SettingEntry(
            key = "integrations.sponsorblock",
            title = R.string.vid_player_settings_sponsorblock,
            summary = R.string.vid_player_settings_sponsorblock_subtitle,
            keywords = R.string.vid_settings_keywords_sponsorblock,
            destination = page,
        )
    val segments =
        SettingEntry(
            key = "integrations.sponsorblock.segments",
            title = R.string.vid_sb_segments_header,
            keywords = R.string.vid_settings_keywords_sponsorblock,
            revealVia = sponsorBlock.key,
            destination = page,
        )
    val contribute =
        SettingEntry(
            key = "integrations.sponsorblock.contribute",
            title = R.string.vid_sb_contribute_toggle_title,
            summary = R.string.vid_sb_contribute_toggle_subtitle,
            section = R.string.vid_player_settings_sponsorblock,
            revealVia = sponsorBlock.key,
            destination = page,
        )
    val startOff =
        SettingEntry(
            key = "integrations.sponsorblock.start_off",
            title = R.string.vid_sb_start_off_title,
            summary = R.string.vid_sb_start_off_summary,
            section = R.string.vid_player_settings_sponsorblock,
            revealVia = sponsorBlock.key,
            destination = page,
        )
    val skipNotice =
        SettingEntry(
            key = "integrations.sponsorblock.skip_notice",
            title = R.string.vid_sb_skip_notice_title,
            summary = R.string.vid_sb_skip_notice_summary,
            section = R.string.vid_player_settings_sponsorblock,
            revealVia = sponsorBlock.key,
            destination = page,
        )
    val skipButtonStyle =
        SettingEntry(
            key = "integrations.sponsorblock.skip_button_style",
            title = R.string.vid_sb_skip_style_title,
            section = R.string.vid_player_settings_sponsorblock,
            revealVia = sponsorBlock.key,
            destination = page,
        )
    val userId =
        SettingEntry(
            key = "integrations.sponsorblock.user_id",
            title = R.string.vid_sb_user_id_title,
            section = R.string.vid_player_settings_sponsorblock,
            revealVia = sponsorBlock.key,
            destination = page,
        )
    val deArrow =
        SettingEntry(
            key = "integrations.dearrow",
            title = R.string.vid_player_settings_dearrow,
            summary = R.string.vid_player_settings_dearrow_subtitle,
            keywords = R.string.vid_settings_keywords_dearrow,
            destination = page,
        )
    val deArrowRandomFrame =
        SettingEntry(
            key = "integrations.dearrow.random_frame",
            title = R.string.vid_dearrow_random_frame,
            summary = R.string.vid_dearrow_random_frame_subtitle,
            section = R.string.vid_player_settings_dearrow,
            destination = page,
        )
    val deArrowThumbnailsOnly =
        SettingEntry(
            key = "integrations.dearrow.thumbnails_only",
            title = R.string.vid_dearrow_thumbnails_only,
            summary = R.string.vid_dearrow_thumbnails_only_subtitle,
            section = R.string.vid_player_settings_dearrow,
            destination = page,
        )
    val deArrowBadge =
        SettingEntry(
            key = "integrations.dearrow.badge",
            title = R.string.vid_dearrow_badge_toggle,
            summary = R.string.vid_dearrow_badge_toggle_subtitle,
            section = R.string.vid_player_settings_dearrow,
            destination = page,
        )
    val aiListBlock =
        SettingEntry(
            key = "integrations.ai_list.block",
            title = R.string.vid_ai_list_block_title,
            summary = R.string.vid_ai_list_block_summary,
            keywords = R.string.vid_settings_keywords_ai_list,
            section = R.string.vid_ai_list_title,
            destination = page,
        )
    val aiListWarn =
        SettingEntry(
            key = "integrations.ai_list.warn",
            title = R.string.vid_ai_list_warn_title,
            summary = R.string.vid_ai_list_warn_summary,
            keywords = R.string.vid_settings_keywords_ai_list,
            section = R.string.vid_ai_list_title,
            destination = page,
        )
    val aiMusicBlock =
        SettingEntry(
            key = "integrations.ai_music.block",
            title = R.string.vid_ai_music_block_title,
            summary = R.string.vid_ai_music_block_summary,
            keywords = R.string.vid_settings_keywords_ai_list,
            section = R.string.vid_ai_list_title,
            destination = page,
        )
    val aiHidden =
        SettingEntry(
            key = "integrations.ai_list.hidden",
            title = R.string.vid_ai_hidden_title,
            summary = R.string.vid_ai_hidden_summary,
            keywords = R.string.vid_settings_keywords_ai_list,
            section = R.string.vid_ai_list_title,
            destination = page,
        )
    val aiListServer =
        SettingEntry(
            key = "integrations.ai_list.server",
            title = R.string.vid_ai_list_source_title,
            keywords = R.string.vid_settings_keywords_ai_list,
            section = R.string.vid_ai_list_title,
            destination = page,
        )
    val aiMusicSoulSource =
        SettingEntry(
            key = "integrations.ai_music.source.soul",
            title = R.string.vid_ai_music_attribution_soul_title,
            summary = R.string.vid_ai_music_attribution_soul_summary,
            keywords = R.string.vid_settings_keywords_ai_list,
            section = R.string.vid_ai_list_title,
            destination = page,
        )
    val aiMusicBlockerSource =
        SettingEntry(
            key = "integrations.ai_music.source.blocker",
            title = R.string.vid_ai_music_attribution_blocker_title,
            summary = R.string.vid_ai_music_attribution_blocker_summary,
            keywords = R.string.vid_settings_keywords_ai_list,
            section = R.string.vid_ai_list_title,
            destination = page,
        )
    val aiReport =
        SettingEntry(
            key = "integrations.ai_list.report",
            title = R.string.vid_ai_report_enabled_title,
            summary = R.string.vid_ai_report_enabled_summary,
            keywords = R.string.vid_settings_keywords_ai_list,
            section = R.string.vid_ai_report_header,
            destination = page,
        )
    val aiReportName =
        SettingEntry(
            key = "integrations.ai_list.report_name",
            title = R.string.vid_ai_report_name_title,
            keywords = R.string.vid_settings_keywords_ai_list,
            section = R.string.vid_ai_report_header,
            destination = page,
        )
    val aiListSource =
        SettingEntry(
            key = "integrations.ai_list.source",
            title = R.string.vid_ai_list_attribution_title,
            summary = R.string.vid_ai_list_attribution_summary,
            keywords = R.string.vid_settings_keywords_ai_list,
            section = R.string.vid_ai_list_title,
            destination = page,
        )
    val dislikes =
        SettingEntry(
            key = "integrations.dislikes",
            title = R.string.vid_player_settings_rytd_title,
            summary = R.string.vid_player_settings_rytd_subtitle,
            destination = page,
        )
    val discord =
        SettingEntry(
            key = "integrations.discord",
            title = R.string.vid_discord_presence_enable,
            summary = R.string.vid_discord_presence_enable_description,
            keywords = R.string.vid_settings_keywords_discord,
            section = R.string.vid_discord_presence_title,
            availability = SettingAvailability.GithubOnly,
            destination = page,
        )
    val discordAccount =
        SettingEntry(
            key = "integrations.discord.account",
            title = R.string.vid_discord_presence_account,
            keywords = R.string.vid_settings_keywords_discord,
            section = R.string.vid_discord_presence_title,
            availability = SettingAvailability.GithubOnly,
            destination = page,
        )

    val all =
        listOf(
            sponsorBlock,
            segments,
            startOff,
            skipNotice,
            skipButtonStyle,
            contribute,
            userId,
            deArrow,
            deArrowRandomFrame,
            deArrowThumbnailsOnly,
            deArrowBadge,
            aiListBlock,
            aiListWarn,
            aiMusicBlock,
            aiHidden,
            aiListServer,
            aiListSource,
            aiMusicSoulSource,
            aiMusicBlockerSource,
            aiReport,
            aiReportName,
            dislikes,
            discord,
            discordAccount,
        )
}
