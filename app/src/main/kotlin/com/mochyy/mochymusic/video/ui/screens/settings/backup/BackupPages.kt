// Adapted from Flow by A-EDev (https://github.com/Flow-Tube/Flow), GPL-3.0
package com.mochyy.mochymusic.video.ui.screens.settings.backup

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.video.data.backup.ExportKind
import com.mochyy.mochymusic.video.data.backup.ImportKind
import com.mochyy.mochymusic.video.data.backup.ImportSource
import com.mochyy.mochymusic.video.data.local.LocalDataManager.AutoBackupFrequency
import com.mochyy.mochymusic.video.data.local.LocalDataManager.AutoBackupType
import com.mochyy.mochymusic.video.ui.components.settings.SettingsListScope
import com.mochyy.mochymusic.video.ui.components.settings.info
import com.mochyy.mochymusic.video.ui.components.settings.nav
import com.mochyy.mochymusic.video.ui.components.settings.notice
import com.mochyy.mochymusic.video.ui.components.settings.option
import com.mochyy.mochymusic.video.ui.components.settings.toggleGroup
import com.mochyy.mochymusic.video.ui.components.shared.FlowToggleOption
import com.mochyy.mochymusic.video.ui.screens.settings.index.BackupIndex

internal fun SettingsListScope.exportPage(onExport: (ExportKind) -> Unit) {
    group(key = "backup.export.full", header = R.string.vid_settings_backup_full) {
        nav(BackupIndex.exportEntry(ExportKind.MASTER), onClick = {
            onExport(ExportKind.MASTER)
        }, icon = Icons.Outlined.CloudUpload, showChevron = false)
    }
    group(key = "backup.export.individual", header = R.string.vid_settings_backup_individual) {
        ExportKind.entries.filter { it != ExportKind.MASTER }.forEach { kind ->
            nav(BackupIndex.exportEntry(kind), onClick = { onExport(kind) }, showChevron = false)
        }
    }
}

internal fun SettingsListScope.importPage(
    onImport: (ImportKind) -> Unit,
    onImportFromYouTubeAccount: () -> Unit = {},
) {
    group(key = "backup.import.youtube_account", header = R.string.vid_import_youtube_account_header) {
        nav(BackupIndex.youtubeAccountImport, onClick = onImportFromYouTubeAccount, showChevron = false)
    }
    ImportSource.entries.forEachIndexed { index, source ->
        group(key = "backup.import.section.$index", header = source.titleRes) {
            source.kinds.forEach { kind -> nav(BackupIndex.importEntry(kind), onClick = { onImport(kind) }, showChevron = false) }
        }
    }
}

internal class AutoBackupState(
    val frequency: AutoBackupFrequency,
    val type: AutoBackupType,
    val folderName: String?,
    val noFolderLabel: String,
    val lastRun: String?,
    val running: Boolean,
    val severalProfiles: Boolean,
    val frequencyOptions: List<FlowToggleOption<AutoBackupFrequency>>,
    val typeLabels: Map<AutoBackupType, String>,
)

internal fun SettingsListScope.autoBackupPage(
    state: AutoBackupState,
    onFrequency: (AutoBackupFrequency) -> Unit,
    onType: (AutoBackupType) -> Unit,
    onPickFolder: () -> Unit,
    onBackUpNow: () -> Unit,
) {
    group(key = "backup.auto.schedule.group", header = R.string.vid_auto_backup_schedule_section) {
        toggleGroup(BackupIndex.schedule, state.frequencyOptions, state.frequency, onFrequency)
    }
    val type = if (state.severalProfiles) AutoBackupType.MASTER else state.type
    group(
        key = BackupIndex.type.key,
        header = R.string.vid_auto_backup_type_section,
        footer = R.string.vid_auto_backup_type_all_profiles.takeIf { state.severalProfiles },
    ) {
        AutoBackupType.entries.forEach { option ->
            option(
                key = "backup.auto.type.${option.name}",
                label = state.typeLabels.getValue(option),
                selected = type == option,
                onClick = { onType(option) },
                enabled = !state.severalProfiles,
            )
        }
    }
    group(key = "backup.auto.folder.group", header = R.string.vid_auto_backup_folder_section) {
        nav(BackupIndex.folder, value = state.folderName ?: state.noFolderLabel, icon = Icons.Outlined.Folder, onClick = onPickFolder)
    }
    group(key = "backup.auto.status", header = R.string.vid_auto_backup_status_section) {
        info(BackupIndex.lastRun, value = state.lastRun, icon = Icons.Outlined.History)
    }
    item(BackupIndex.backUpNow.key) {
        FilledTonalButton(
            onClick = onBackUpNow,
            enabled = state.folderName != null && !state.running,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Icon(Icons.Outlined.CloudUpload, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
            Spacer(Modifier.width(ButtonDefaults.IconSpacing))
            Text(
                text =
                    if (state.folderName == null) {
                        stringResource(R.string.vid_settings_backup_needs_folder)
                    } else {
                        stringResource(R.string.vid_auto_backup_run_now)
                    },
            )
        }
    }
    notice("backup.auto.notice", text = { stringResource(R.string.vid_settings_backup_one_copy) }, icon = Icons.Outlined.Info)
}
