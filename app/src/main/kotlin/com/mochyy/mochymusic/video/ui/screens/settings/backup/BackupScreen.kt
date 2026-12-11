// Adapted from Flow by A-EDev (https://github.com/Flow-Tube/Flow), GPL-3.0
package com.mochyy.mochymusic.video.ui.screens.settings.backup

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.FileUpload
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.Alignment
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.video.data.backup.BackupOperation
import com.mochyy.mochymusic.video.data.backup.ExportKind
import com.mochyy.mochymusic.video.data.backup.ImportKind
import com.mochyy.mochymusic.video.data.local.LocalDataManager.AutoBackupFrequency
import com.mochyy.mochymusic.video.data.local.LocalDataManager.AutoBackupType
import com.mochyy.mochymusic.video.ui.components.settings.SettingsPage
import com.mochyy.mochymusic.video.ui.components.settings.SettingsTabs
import com.mochyy.mochymusic.video.ui.components.settings.notice
import com.mochyy.mochymusic.video.ui.components.shared.FlowConfirmDialog
import com.mochyy.mochymusic.video.ui.components.shared.FlowConnectedToggleGroup
import com.mochyy.mochymusic.video.ui.components.shared.FlowProgressBanner
import com.mochyy.mochymusic.video.ui.components.shared.FlowToggleOption
import com.mochyy.mochymusic.video.ui.utils.rememberDocumentPickerAvailable
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

private val HeaderSpacing = 8.dp

/**
 * Export, import and automatic backups on one page. Work runs in the backup coordinator, so it
 * keeps going when this page closes; progress and results show here whenever the page is open.
 */
@Composable
internal fun BackupScreen(
    onBack: (() -> Unit)?,
    highlight: String?,
    tab: String?,
    onOpenCloudBackup: () -> Unit = {},
    viewModel: BackupViewModel = hiltViewModel(),
) {
    val operation by viewModel.operation.collectAsStateWithLifecycle()
    val frequency by viewModel.frequency.collectAsStateWithLifecycle()
    val type by viewModel.type.collectAsStateWithLifecycle()
    val severalProfiles by viewModel.severalProfiles.collectAsStateWithLifecycle()
    val folder by viewModel.folder.collectAsStateWithLifecycle()
    val lastRun by viewModel.lastRun.collectAsStateWithLifecycle()
    val accountImportBusy by viewModel.accountImportBusy.collectAsStateWithLifecycle()
    val accountImportResult by viewModel.accountImportResult.collectAsStateWithLifecycle()
    var showAccountImportDialog by remember { mutableStateOf(false) }
    var accountSignedIn by remember { mutableStateOf(true) }
    var importSubs by rememberSaveable { mutableStateOf(true) }
    var importPlaylists by rememberSaveable { mutableStateOf(true) }
    var importLikes by rememberSaveable { mutableStateOf(true) }
    var importWatchLater by rememberSaveable { mutableStateOf(true) }
    var importHistory by rememberSaveable { mutableStateOf(false) }
    var selectedTab by rememberSaveable {
        mutableStateOf(
            if (tab == SettingsTabs.BACKUP_AUTO) SettingsTabs.BACKUP_EXPORT else (tab ?: SettingsTabs.BACKUP_EXPORT),
        )
    }
    LaunchedEffect(tab) {
        if (tab == SettingsTabs.BACKUP_AUTO) {
            onOpenCloudBackup()
        }
    }
    var pendingExport by rememberSaveable { mutableStateOf<ExportKind?>(null) }
    var pendingImport by rememberSaveable { mutableStateOf<ImportKind?>(null) }
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val busy = stringResource(R.string.vid_backup_busy)
    val start: (Boolean) -> Unit = { started -> if (!started) scope.launch { snackbarHostState.showSnackbar(busy) } }

    (operation as? BackupOperation.Confirming)?.let { confirming ->
        FlowConfirmDialog(
            title = stringResource(R.string.vid_master_restore_confirm_title),
            text = confirming.message,
            confirmLabel = stringResource(R.string.vid_master_restore_confirm),
            onConfirm = viewModel.coordinator::confirm,
            onDismiss = viewModel.coordinator::cancelConfirmation,
        )
    }

    LaunchedEffect(operation) {
        val message =
            when (val current = operation) {
                is BackupOperation.Succeeded -> current.message
                is BackupOperation.Failed -> current.message
                else -> return@LaunchedEffect
            }
        viewModel.dismiss()
        // Dismissing changes this effect's key, which would cancel a snackbar shown from here.
        scope.launch { snackbarHostState.showSnackbar(message) }
    }

    LaunchedEffect(accountImportResult) {
        val res = accountImportResult ?: return@LaunchedEffect
        viewModel.consumeAccountImportResult()
        val msg =
            if (res.notSignedIn) {
                ""
            } else {
                val summary =
                    buildString {
                        append("subs=${res.subscriptionsAdded}, ")
                        append("playlists=${res.playlistsSynced}, ")
                        append("likes=${res.likesAdded}, ")
                        append("watchLater=${res.watchLaterAdded}, ")
                        append("history=${res.historyAdded}")
                        if (res.failedSections.isNotEmpty()) {
                            append(" (failed: ${res.failedSections.joinToString()})")
                        }
                    }
                summary
            }
        if (msg.isNotEmpty()) {
            scope.launch { snackbarHostState.showSnackbar(msg) }
        }
    }

    if (showAccountImportDialog) {
        AlertDialog(
            onDismissRequest = { if (!accountImportBusy) showAccountImportDialog = false },
            title = { Text(stringResource(R.string.vid_import_youtube_account_title)) },
            text = {
                if (!accountSignedIn) {
                    Text(stringResource(R.string.vid_import_youtube_account_not_signed_in))
                } else {
                    Column {
                        val rows =
                            listOf(
                                Triple(R.string.vid_import_youtube_account_subscriptions, importSubs) { v: Boolean -> importSubs = v },
                                Triple(R.string.vid_import_youtube_account_playlists, importPlaylists) { v: Boolean -> importPlaylists = v },
                                Triple(R.string.vid_import_youtube_account_likes, importLikes) { v: Boolean -> importLikes = v },
                                Triple(R.string.vid_import_youtube_account_watch_later, importWatchLater) { v: Boolean -> importWatchLater = v },
                                Triple(R.string.vid_import_youtube_account_history, importHistory) { v: Boolean -> importHistory = v },
                            )
                        rows.forEach { (labelRes, checked, onChange) ->
                            Row(
                                modifier = Modifier.fillMaxWidth().clickable(enabled = !accountImportBusy) { onChange(!checked) },
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Checkbox(checked = checked, onCheckedChange = { if (!accountImportBusy) onChange(it) })
                                Text(stringResource(labelRes))
                            }
                        }
                    }
                }
            },
            confirmButton = {
                if (accountSignedIn) {
                    TextButton(
                        enabled = !accountImportBusy && (importSubs || importPlaylists || importLikes || importWatchLater || importHistory),
                        onClick = {
                            viewModel.importFromYouTubeAccount(
                                com.mochyy.mochymusic.video.data.backup.AccountImportSelection(
                                    subscriptions = importSubs,
                                    playlists = importPlaylists,
                                    likes = importLikes,
                                    watchLater = importWatchLater,
                                    history = importHistory,
                                ),
                            )
                            showAccountImportDialog = false
                        },
                    ) {
                        Text(stringResource(R.string.vid_import_youtube_account_action))
                    }
                }
            },
            dismissButton = {
                TextButton(
                    enabled = !accountImportBusy,
                    onClick = { showAccountImportDialog = false },
                ) {
                    Text(stringResource(android.R.string.cancel))
                }
            },
        )
    }

    val onExported: (Uri?) -> Unit = { uri ->
        val kind = pendingExport
        pendingExport = null
        if (uri != null && kind != null) start(kind.start(viewModel.coordinator, uri))
    }
    val jsonExport = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json"), onExported)
    val zipExport = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip"), onExported)
    val importPicker =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            val kind = pendingImport
            pendingImport = null
            if (uri != null && kind != null) start(kind.start(viewModel.coordinator, listOf(uri)))
        }
    val multiImportPicker =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
            val kind = pendingImport
            pendingImport = null
            if (uris.isNotEmpty() && kind != null) start(kind.start(viewModel.coordinator, uris))
        }
    val folderPicker =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
            uri?.let(viewModel::setFolder)
        }

    val canPickFile = rememberDocumentPickerAvailable()
    val autoState =
        AutoBackupState(
            frequency = frequency,
            type = type,
            folderName = folder?.let { viewModel.folderName(it) },
            noFolderLabel = stringResource(R.string.vid_auto_backup_no_folder),
            lastRun = lastRun.takeIf { it > 0 }?.let { stringResource(R.string.vid_auto_backup_last_run, formatLastRun(it)) },
            running = operation is BackupOperation.Running,
            severalProfiles = severalProfiles,
            frequencyOptions =
                listOf(
                    FlowToggleOption(AutoBackupFrequency.NONE, stringResource(R.string.vid_auto_backup_frequency_none)),
                    FlowToggleOption(AutoBackupFrequency.DAILY, stringResource(R.string.vid_auto_backup_frequency_daily)),
                    FlowToggleOption(AutoBackupFrequency.WEEKLY, stringResource(R.string.vid_auto_backup_frequency_weekly)),
                    FlowToggleOption(AutoBackupFrequency.MONTHLY, stringResource(R.string.vid_auto_backup_frequency_monthly)),
                ),
            typeLabels =
                mapOf(
                    AutoBackupType.APP_DATA to stringResource(R.string.vid_auto_backup_type_app_data),
                    AutoBackupType.BRAIN to stringResource(R.string.vid_auto_backup_type_brain),
                    AutoBackupType.MASTER to stringResource(R.string.vid_auto_backup_type_master),
                ),
        )

    SettingsPage(
        title = stringResource(R.string.vid_settings_backup_title),
        onBack = onBack,
        highlight = highlight,
        snackbarHostState = snackbarHostState,
        header = {
            Column {
                FlowConnectedToggleGroup(
                    options =
                        listOf(
                            FlowToggleOption(
                                SettingsTabs.BACKUP_EXPORT,
                                stringResource(R.string.vid_settings_backup_tab_export),
                                Icons.Outlined.FileUpload,
                            ),
                            FlowToggleOption(
                                SettingsTabs.BACKUP_IMPORT,
                                stringResource(R.string.vid_settings_backup_tab_import),
                                Icons.Outlined.FileDownload,
                            ),
                            FlowToggleOption(
                                SettingsTabs.BACKUP_AUTO,
                                stringResource(R.string.vid_settings_backup_tab_auto),
                                Icons.Outlined.Schedule,
                            ),
                        ),
                    selected = selectedTab,
                    onSelected = { pickedTab ->
                        if (pickedTab == SettingsTabs.BACKUP_AUTO) {
                            onOpenCloudBackup()
                        } else {
                            selectedTab = pickedTab
                        }
                    },
                    modifier = Modifier.padding(bottom = HeaderSpacing),
                )
                (operation as? BackupOperation.Running)?.let { running ->
                    FlowProgressBanner(
                        headline = running.headline,
                        current = running.current,
                        total = running.total,
                        note = stringResource(R.string.vid_import_running_background),
                        modifier = Modifier.padding(bottom = HeaderSpacing),
                    )
                }
            }
        },
    ) {
        when {
            !canPickFile -> {
                notice("backup.no_picker", text = { stringResource(R.string.vid_backup_no_file_picker) }, icon = Icons.Outlined.Info)
            }

            selectedTab == SettingsTabs.BACKUP_IMPORT -> {
                importPage(
                    onImport = { kind ->
                        pendingImport = kind
                        if (kind.takesSeveralFiles) multiImportPicker.launch(kind.mimeTypes) else importPicker.launch(kind.mimeTypes)
                    },
                    onImportFromYouTubeAccount = {
                        scope.launch {
                            accountSignedIn = viewModel.isYouTubeSignedIn()
                            showAccountImportDialog = true
                        }
                    },
                )
            }

            selectedTab == SettingsTabs.BACKUP_AUTO -> {
                autoBackupPage(
                    state = autoState,
                    onFrequency = viewModel::setFrequency,
                    onType = viewModel::setType,
                    onPickFolder = { folderPicker.launch(folder?.let(Uri::parse)) },
                    onBackUpNow = viewModel::backUpNow,
                )
            }

            else -> {
                exportPage { kind ->
                    pendingExport = kind
                    if (kind.mimeType == "application/zip") zipExport.launch(kind.fileName()) else jsonExport.launch(kind.fileName())
                }
            }
        }
    }
}

private fun formatLastRun(epochMillis: Long): String =
    DateTimeFormatter
        .ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
        .withZone(ZoneId.systemDefault())
        .format(Instant.ofEpochMilli(epochMillis))
