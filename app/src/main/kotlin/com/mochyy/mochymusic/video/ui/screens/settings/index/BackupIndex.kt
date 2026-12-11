// Adapted from Flow by A-EDev (https://github.com/Flow-Tube/Flow), GPL-3.0
package com.mochyy.mochymusic.video.ui.screens.settings.index

import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.video.data.backup.ExportKind
import com.mochyy.mochymusic.video.data.backup.ImportKind
import com.mochyy.mochymusic.video.ui.components.settings.SettingEntry
import com.mochyy.mochymusic.video.ui.components.settings.SettingsDestination
import com.mochyy.mochymusic.video.ui.components.settings.SettingsTabs

internal object BackupIndex {
    private val page = SettingsDestination.BACKUP

    fun exportEntry(kind: ExportKind) =
        SettingEntry(
            key = "backup.export.${kind.name.lowercase()}",
            title = kind.titleRes,
            summary = kind.descriptionRes,
            keywords = R.string.vid_settings_keywords_backup,
            section = R.string.vid_settings_backup_tab_export,
            tab = SettingsTabs.BACKUP_EXPORT,
            destination = page,
        )

    fun importEntry(kind: ImportKind) =
        SettingEntry(
            key = "backup.import.${kind.name.lowercase()}",
            title = kind.titleRes,
            summary = kind.descriptionRes,
            keywords = R.string.vid_settings_keywords_backup,
            section = R.string.vid_settings_backup_tab_import,
            tab = SettingsTabs.BACKUP_IMPORT,
            destination = page,
        )

    private fun auto(
        key: String,
        title: Int,
        summary: Int? = null,
    ) = SettingEntry(
        key = "backup.auto.$key",
        title = title,
        summary = summary,
        section = R.string.vid_settings_backup_tab_auto,
        tab = SettingsTabs.BACKUP_AUTO,
        destination = page,
    )

    val schedule = auto("schedule", R.string.vid_auto_backup_schedule_section, R.string.vid_auto_backup_subtitle)
    val type = auto("type", R.string.vid_auto_backup_type_section)
    val folder = auto("folder", R.string.vid_auto_backup_folder_label)
    val lastRun = auto("last_run", R.string.vid_auto_backup_last_run_label)
    val backUpNow = auto("now", R.string.vid_auto_backup_run_now)

    val youtubeAccountImport =
        SettingEntry(
            key = "backup.import.youtube_account",
            title = R.string.vid_import_youtube_account_title,
            summary = R.string.vid_import_youtube_account_summary,
            keywords = R.string.vid_settings_keywords_backup,
            section = R.string.vid_import_youtube_account_header,
            tab = SettingsTabs.BACKUP_IMPORT,
            destination = page,
        )

    val all: List<SettingEntry> =
        ExportKind.entries.map(::exportEntry) + ImportKind.entries.map(::importEntry) + listOf(schedule, type, folder, lastRun, backUpNow, youtubeAccountImport)
}
