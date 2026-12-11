// Adapted from Flow by A-EDev (https://github.com/Flow-Tube/Flow), GPL-3.0
package com.mochyy.mochymusic.video.ui.screens.settings.index

import android.os.Build
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.video.ui.components.settings.SettingAvailability
import com.mochyy.mochymusic.video.ui.components.settings.SettingEntry
import com.mochyy.mochymusic.video.ui.components.settings.SettingsDestination

internal object DownloadsIndex {
    private val page = SettingsDestination.DOWNLOADS

    private fun entry(
        key: String,
        title: Int,
        section: Int,
        summary: Int? = null,
        availability: SettingAvailability = SettingAvailability.Always,
        keywords: Int = R.string.vid_settings_keywords_downloads,
    ) = SettingEntry(
        key = "downloads.$key",
        title = title,
        summary = summary,
        section = section,
        keywords = keywords,
        availability = availability,
        destination = page,
    )

    private fun cacheEntry(
        key: String,
        title: Int,
    ) = entry(key, title, R.string.vid_cache_group_header, keywords = R.string.vid_settings_keywords_cache)

    val videoLocation = entry("video_location", R.string.vid_video_download_location_label, R.string.vid_storage_header)
    val musicLocation =
        entry(
            "music_location",
            R.string.vid_music_download_location_label,
            R.string.vid_storage_header,
            summary = R.string.vid_music_download_location_summary,
        )
    val usage = entry("usage", R.string.vid_internal_storage_label, R.string.vid_storage_header)
    val cacheUsage = cacheEntry("cache_usage", R.string.vid_cache_group_header)
    val videoCache = cacheEntry("cache_size", R.string.vid_cache_videos)
    val songCache = cacheEntry("song_cache", R.string.vid_cache_songs)
    val artworkCache = cacheEntry("artwork_cache", R.string.vid_cache_artwork)
    val otherCache = cacheEntry("other_cache", R.string.vid_cache_other)
    val quickQuality =
        entry(
            "quick_quality",
            R.string.vid_settings_quick_download_quality,
            R.string.vid_settings_section_download_defaults,
            summary = R.string.vid_settings_quick_download_quality_summary,
        )
    val codec = entry("codec", R.string.vid_default_download_codec_label, R.string.vid_settings_section_download_defaults)
    val musicQuality =
        entry(
            "music_quality",
            R.string.vid_settings_music_download_quality,
            R.string.vid_settings_section_download_defaults,
            summary = R.string.vid_settings_music_download_quality_summary,
        )
    val menuStyle =
        entry(
            "menu_style",
            R.string.vid_download_menu_style_title,
            R.string.vid_settings_section_download_defaults,
            summary = R.string.vid_download_menu_style_subtitle,
        )
    val askEveryTime =
        entry(
            "ask_every_time",
            R.string.vid_download_ask_every_time_title,
            R.string.vid_settings_section_download_defaults,
            summary = R.string.vid_download_ask_every_time_summary,
        )
    val autoDownloadLikes =
        entry(
            "auto_download_likes",
            R.string.vid_settings_auto_download_likes_title,
            R.string.vid_settings_section_download_defaults,
            summary = R.string.vid_settings_auto_download_likes_summary,
        )
    val autoDownloadPlaylistAdditions =
        entry(
            "auto_download_playlist_additions",
            R.string.vid_settings_auto_download_playlist_additions_title,
            R.string.vid_settings_section_download_defaults,
            summary = R.string.vid_settings_auto_download_playlist_additions_summary,
        )
    val autoDownloadOpened =
        entry(
            "auto_download_opened",
            R.string.vid_settings_auto_download_opened_title,
            R.string.vid_settings_section_download_defaults,
            summary = R.string.vid_settings_auto_download_opened_summary,
        )
    val wifiOnly =
        entry(
            "wifi_only",
            R.string.vid_download_over_wifi_only,
            R.string.vid_settings_section_download_defaults,
            summary = R.string.vid_reduce_data_usage_subtitle,
        )
    val subtitleFile =
        entry(
            "subtitle_file",
            R.string.vid_download_subtitle_file,
            R.string.vid_settings_section_download_defaults,
            summary = R.string.vid_download_subtitle_file_subtitle,
        )
    val storageCard =
        entry(
            "storage_card",
            R.string.vid_downloads_storage_card_title,
            R.string.vid_local_section_library,
            summary = R.string.vid_downloads_storage_card_summary,
        )
    val confirmDelete =
        entry(
            "confirm_delete",
            R.string.vid_downloads_confirm_delete_title,
            R.string.vid_local_section_library,
            summary = R.string.vid_downloads_confirm_delete_summary,
        )
    val retag = entry("retag", R.string.vid_download_retag_title, R.string.vid_local_section_library)
    val findEarlier = entry("find_earlier", R.string.vid_downloads_find_earlier_title, R.string.vid_local_section_library)
    val concurrentDownloads =
        entry(
            "concurrent_downloads",
            R.string.vid_concurrent_downloads_title,
            R.string.vid_performance_header,
            summary = R.string.vid_concurrent_downloads_summary,
        )
    val threads = entry("threads", R.string.vid_concurrent_threads_title, R.string.vid_performance_header)
    val allFilesAccess =
        entry(
            "all_files",
            R.string.vid_files_access_title,
            R.string.vid_settings_section_storage_access,
            availability = SettingAvailability.MinSdk(Build.VERSION_CODES.R),
        )
    val videoAccess =
        entry(
            "media_video",
            R.string.vid_media_access_title,
            R.string.vid_settings_section_storage_access,
            availability = SettingAvailability.MinSdk(Build.VERSION_CODES.TIRAMISU),
        )
    val audioAccess =
        entry(
            "media_audio",
            R.string.vid_audio_access_title,
            R.string.vid_settings_section_storage_access,
            availability = SettingAvailability.MinSdk(Build.VERSION_CODES.TIRAMISU),
        )

    val all =
        listOf(
            videoLocation,
            musicLocation,
            usage,
            cacheUsage,
            videoCache,
            songCache,
            artworkCache,
            otherCache,
            quickQuality,
            codec,
            musicQuality,
            menuStyle,
            askEveryTime,
            autoDownloadLikes,
            autoDownloadPlaylistAdditions,
            autoDownloadOpened,
            wifiOnly,
            subtitleFile,
            storageCard,
            confirmDelete,
            retag,
            findEarlier,
            concurrentDownloads,
            threads,
            allFilesAccess,
            videoAccess,
            audioAccess,
        )
}
