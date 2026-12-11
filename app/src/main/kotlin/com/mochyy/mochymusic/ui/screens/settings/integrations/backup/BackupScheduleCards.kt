// the backup page's two cards: back up on a schedule and how often, then how many backups the cloud keeps

package com.mochyy.mochymusic.ui.screens.settings.integrations.backup

import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.backup.CloudAccount
import com.mochyy.mochymusic.backup.CloudBackupSchedule
import com.mochyy.mochymusic.backup.CloudBackupStep
import com.mochyy.mochymusic.backup.CloudKind
import com.mochyy.mochymusic.constants.CloudBackupAutoKey
import com.mochyy.mochymusic.constants.CloudBackupDownloadsKey
import com.mochyy.mochymusic.constants.CloudBackupEveryMinutesKey
import com.mochyy.mochymusic.constants.CloudBackupKeepKey
import com.mochyy.mochymusic.constants.CloudBackupWifiChargingKey
import com.mochyy.mochymusic.ui.component.AppSwitch
import com.mochyy.mochymusic.ui.screens.settings.storage.StepSlider
import com.mochyy.mochymusic.ui.screens.settings.storage.StorageCard
import com.mochyy.mochymusic.ui.screens.settings.storage.StorageCardColumn
import com.mochyy.mochymusic.ui.screens.settings.storage.StorageMuted
import com.mochyy.mochymusic.ui.screens.settings.storage.formatSize
import com.mochyy.mochymusic.ui.screens.settings.storage.storageText
import com.mochyy.mochymusic.utils.rememberPreference

private const val MinutesInHour = 60
private const val MinutesInDay = 24 * MinutesInHour
private const val MinutesInWeek = 7 * MinutesInDay

@Composable
internal fun WhatToBackUpCard(
    account: CloudAccount?,
    step: CloudBackupStep,
    songsBytes: Long,
    videosBytes: Long,
    downloadsRestoreOffer: Boolean,
    needsRestartForDownloads: Boolean,
    onRestoreDownloads: () -> Unit,
    onRestartForDownloads: () -> Unit,
) {
    val (includeDownloads, onIncludeDownloadsChange) = rememberPreference(CloudBackupDownloadsKey, defaultValue = false)
    val isWebDav = account?.kind == CloudKind.WebDav
    val downloadsActive = includeDownloads && isWebDav
    val dataBytes = account?.lastBackupBytes ?: 0L
    val totalBytes = dataBytes + if (downloadsActive) songsBytes + videosBytes else 0L

    StorageCardColumn {
        CardHeader(icon = R.drawable.backup, title = stringResource(R.string.backup_what_title)) {
            if (totalBytes > 0L) {
                Text(formatSize(totalBytes), style = storageText(15f, FontWeight.Bold))
            }
        }
        Spacer(Modifier.height(16.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF2C2C2E)),
            ) {
                Icon(
                    painterResource(R.drawable.music_note),
                    contentDescription = null,
                    tint = Color(0xFFDADADA),
                    modifier = Modifier.size(16.dp),
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.backup_what_data_title), style = storageText(15f, FontWeight.SemiBold))
                Spacer(Modifier.height(2.dp))
                Text(
                    stringResource(R.string.backup_what_data_music),
                    style = storageText(12.5f, FontWeight.Medium, StorageMuted, -0.2f),
                )
                Text(
                    stringResource(R.string.backup_what_data_videos),
                    style = storageText(12.5f, FontWeight.Medium, StorageMuted, -0.2f),
                )
            }
            if (dataBytes > 0L) {
                Spacer(Modifier.width(8.dp))
                Text(formatSize(dataBytes), style = storageText(13.5f, FontWeight.SemiBold, StorageMuted))
            }
        }

        Spacer(Modifier.height(16.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.alpha(if (isWebDav) 1f else 0.45f),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF2C2C2E)),
            ) {
                Icon(
                    painterResource(R.drawable.download),
                    contentDescription = null,
                    tint = Color(0xFFDADADA),
                    modifier = Modifier.size(16.dp),
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.backup_what_downloads_title), style = storageText(15f, FontWeight.SemiBold))
                Spacer(Modifier.height(2.dp))
                Text(
                    stringResource(
                        R.string.backup_what_downloads_sizes,
                        formatSize(songsBytes),
                        formatSize(videosBytes),
                    ),
                    style = storageText(12.5f, FontWeight.Medium, StorageMuted, -0.2f),
                )
            }
            Spacer(Modifier.width(8.dp))
            AppSwitch(
                checked = downloadsActive,
                onCheckedChange = onIncludeDownloadsChange,
                enabled = isWebDav,
            )
        }

        if (!isWebDav) {
            Text(
                stringResource(R.string.backup_what_downloads_webdav_only),
                style = storageText(12.5f, FontWeight.Medium, StorageMuted, -0.2f),
                modifier = Modifier.padding(top = 12.dp),
            )
        }

        val transfer = when (step) {
            is CloudBackupStep.UploadingDownloads -> TransferDisplay(
                title = stringResource(R.string.backup_uploading_downloads),
                doneBytes = step.doneBytes,
                totalBytes = step.totalBytes,
                doneFiles = step.doneFiles,
                totalFiles = step.totalFiles,
            )
            is CloudBackupStep.DownloadingDownloads -> TransferDisplay(
                title = stringResource(R.string.backup_downloading_downloads),
                doneBytes = step.doneBytes,
                totalBytes = step.totalBytes,
                doneFiles = step.doneFiles,
                totalFiles = step.totalFiles,
            )
            else -> null
        }
        if (transfer != null) {
            HorizontalDivider(modifier = Modifier.padding(vertical = 14.dp), color = Color.White.copy(alpha = 0.08f))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(transfer.title, style = storageText(14f, FontWeight.SemiBold), modifier = Modifier.weight(1f))
                Text(
                    stringResource(
                        R.string.backup_downloads_bytes,
                        formatSize(transfer.doneBytes),
                        formatSize(transfer.totalBytes),
                    ),
                    style = storageText(14f, FontWeight.Bold),
                )
            }
            Spacer(Modifier.height(8.dp))
            val fraction = if (transfer.totalBytes > 0L) (transfer.doneBytes.toFloat() / transfer.totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
            LinearProgressIndicator(
                progress = { fraction },
                color = MaterialTheme.colorScheme.primary,
                trackColor = Color.White.copy(alpha = 0.12f),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp)),
            )
            Spacer(Modifier.height(8.dp))
            Text(
                stringResource(R.string.backup_downloads_progress, transfer.doneFiles, transfer.totalFiles),
                style = storageText(12.5f, FontWeight.Medium, StorageMuted, -0.2f),
            )
        }

        if (downloadsRestoreOffer && isWebDav && transfer == null) {
            HorizontalDivider(modifier = Modifier.padding(vertical = 14.dp), color = Color.White.copy(alpha = 0.08f))
            Text(stringResource(R.string.backup_downloads_restore_offer_title), style = storageText(14f, FontWeight.SemiBold))
            Text(
                stringResource(R.string.backup_downloads_restore_offer_desc),
                style = storageText(12.5f, FontWeight.Medium, StorageMuted, -0.2f),
                modifier = Modifier.padding(top = 4.dp),
            )
            TextButton(onClick = onRestoreDownloads, modifier = Modifier.padding(top = 4.dp)) {
                Text(stringResource(R.string.backup_downloads_restore_offer_btn))
            }
        }

        if (needsRestartForDownloads) {
            HorizontalDivider(modifier = Modifier.padding(vertical = 14.dp), color = Color.White.copy(alpha = 0.08f))
            Text(stringResource(R.string.backup_downloads_notif_restart), style = storageText(14f, FontWeight.SemiBold))
            TextButton(onClick = onRestartForDownloads, modifier = Modifier.padding(top = 4.dp)) {
                Text(stringResource(R.string.backup_restore_this))
            }
        }
    }
}

private data class TransferDisplay(
    val title: String,
    val doneBytes: Long,
    val totalBytes: Long,
    val doneFiles: Int,
    val totalFiles: Int,
)

@Composable
internal fun BackupScheduleCards(connected: Boolean) {
    val (auto, onAutoChange) = rememberPreference(CloudBackupAutoKey, defaultValue = false)
    val (everyMinutes, onEveryMinutesChange) = rememberPreference(CloudBackupEveryMinutesKey, CloudBackupSchedule.DefaultEveryMinutes)
    val (keep, onKeepChange) = rememberPreference(CloudBackupKeepKey, CloudBackupSchedule.DefaultKeep)
    val (wifiCharging, onWifiChargingChange) = rememberPreference(CloudBackupWifiChargingKey, defaultValue = true)
    val scheduled = auto && connected

    StorageCardColumn {
        CardHeader(icon = R.drawable.update, title = stringResource(R.string.backup_auto_title)) {
            AppSwitch(checked = scheduled, onCheckedChange = onAutoChange, enabled = connected)
        }
        Text(
            stringResource(R.string.backup_auto_desc),
            style = storageText(13f, FontWeight.Medium, StorageMuted, -0.2f),
            modifier = Modifier.padding(top = 8.dp),
        )
        AnimatedVisibility(visible = scheduled) {
            Column {
                Spacer(Modifier.height(18.dp))
                ValueRow(stringResource(R.string.backup_every), everyLabel(everyMinutes))
                Spacer(Modifier.height(12.dp))
                StepSlider(steps = CloudBackupSchedule.EveryMinutesSteps, value = everyMinutes, onValueChange = onEveryMinutesChange)
                EndLabels(everyLabel(CloudBackupSchedule.EveryMinutesSteps.first()), everyLabel(CloudBackupSchedule.EveryMinutesSteps.last()))
                Spacer(Modifier.height(16.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.backup_wifi_charging_title), style = storageText(14f, FontWeight.SemiBold))
                        Text(
                            stringResource(R.string.backup_wifi_charging_desc),
                            style = storageText(12.5f, FontWeight.Medium, StorageMuted, -0.2f),
                            modifier = Modifier.padding(top = 2.dp),
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    AppSwitch(checked = wifiCharging, onCheckedChange = onWifiChargingChange, enabled = scheduled)
                }
            }
        }
    }
    Spacer(Modifier.height(12.dp))
    StorageCardColumn {
        CardHeader(icon = R.drawable.history, title = stringResource(R.string.backup_keep)) {
            Text(pluralStringResource(R.plurals.backup_keep_count, keep, keep), style = storageText(15f, FontWeight.Bold))
        }
        Spacer(Modifier.height(12.dp))
        StepSlider(steps = CloudBackupSchedule.KeepSteps, value = keep, onValueChange = onKeepChange)
        EndLabels(CloudBackupSchedule.KeepSteps.first().toString(), CloudBackupSchedule.KeepSteps.last().toString())
        Text(
            stringResource(R.string.backup_keep_note),
            style = storageText(13f, FontWeight.Medium, StorageMuted, -0.2f),
            modifier = Modifier.padding(top = 12.dp),
        )
    }
}

// the same header the storage page's cache card has: a small light disc with the icon, the title, then whatever sits on the right
@Composable
private fun CardHeader(@DrawableRes icon: Int, title: String, trailing: @Composable () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(26.dp)
                .clip(CircleShape)
                .background(Color(0xFFDADADA)),
        ) {
            Icon(painterResource(icon), contentDescription = null, tint = StorageCard, modifier = Modifier.size(16.dp))
        }
        Spacer(Modifier.width(12.dp))
        Text(title, style = storageText(15f, FontWeight.SemiBold), modifier = Modifier.weight(1f))
        trailing()
    }
}

@Composable
private fun ValueRow(label: String, value: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = storageText(14f, FontWeight.Medium, StorageMuted, -0.2f), modifier = Modifier.weight(1f))
        Text(value, style = storageText(15f, FontWeight.Bold))
    }
}

@Composable
private fun EndLabels(start: String, end: String) {
    Row(Modifier.padding(top = 4.dp, start = 4.dp, end = 4.dp)) {
        Text(start, style = storageText(10f, FontWeight.Medium, StorageMuted, 0f), modifier = Modifier.weight(1f))
        Text(end, style = storageText(10f, FontWeight.Medium, StorageMuted, 0f))
    }
}

// the biggest whole unit the step fits, so 4320 minutes reads as every 3 days
@Composable
private fun everyLabel(minutes: Int): String = when {
    minutes % MinutesInWeek == 0 -> (minutes / MinutesInWeek).let { pluralStringResource(R.plurals.backup_every_weeks, it, it) }
    minutes % MinutesInDay == 0 -> (minutes / MinutesInDay).let { pluralStringResource(R.plurals.backup_every_days, it, it) }
    minutes % MinutesInHour == 0 -> (minutes / MinutesInHour).let { pluralStringResource(R.plurals.backup_every_hours, it, it) }
    else -> pluralStringResource(R.plurals.backup_every_minutes, minutes, minutes)
}
