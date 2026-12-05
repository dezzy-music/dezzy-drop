// Adapted from Flow by A-EDev (https://github.com/Flow-Tube/Flow), GPL-3.0
package com.mochyy.mochymusic.video.ui.screens.settings.index

import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.video.ui.components.settings.SettingEntry
import com.mochyy.mochymusic.video.ui.components.settings.SettingsDestination

internal object DiagnosticsIndex {
    private val page = SettingsDestination.DIAGNOSTICS

    private fun entry(
        key: String,
        title: Int,
        section: Int,
        summary: Int? = null,
    ) = SettingEntry(
        key = "diagnostics.$key",
        title = title,
        summary = summary,
        section = section,
        keywords = R.string.vid_settings_keywords_diagnostics,
        destination = page,
    )

    val model = entry("model", R.string.vid_settings_diagnostics_model, R.string.vid_settings_section_this_device)
    val android = entry("android", R.string.vid_settings_diagnostics_android, R.string.vid_settings_section_this_device)
    val appVersion = entry("app_version", R.string.vid_settings_diagnostics_app_version, R.string.vid_settings_section_this_device)
    val copy = entry("copy", R.string.vid_diagnostics_copy, R.string.vid_settings_section_report, R.string.vid_settings_diagnostics_copy_summary)
    val share = entry("share", R.string.vid_diagnostics_share, R.string.vid_settings_section_report, R.string.vid_settings_diagnostics_share_summary)
    val resetSession =
        entry(
            "reset_session",
            R.string.vid_diagnostics_reset_session,
            R.string.vid_settings_section_report,
            R.string.vid_settings_diagnostics_reset_summary,
        )
    val clearCrashes = entry("clear_crashes", R.string.vid_diagnostics_clear_crashes, R.string.vid_diagnostics_tab_crashes)
    val recordSnapshots =
        entry(
            "record_snapshots",
            R.string.vid_diagnostics_record_home_snapshots,
            R.string.vid_settings_section_home_snapshots,
            R.string.vid_settings_diagnostics_record_snapshots_summary,
        )
    val exportSnapshot =
        entry(
            "export_snapshot",
            R.string.vid_diagnostics_export_home_snapshot,
            R.string.vid_settings_section_home_snapshots,
            R.string.vid_settings_diagnostics_export_snapshot_summary,
        )

    val all =
        listOf(
            model,
            android,
            appVersion,
            copy,
            share,
            resetSession,
            recordSnapshots,
            exportSnapshot,
        )
}
