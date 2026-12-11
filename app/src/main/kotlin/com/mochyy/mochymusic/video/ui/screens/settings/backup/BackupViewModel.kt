// Adapted from Flow by A-EDev (https://github.com/Flow-Tube/Flow), GPL-3.0
package com.mochyy.mochymusic.video.ui.screens.settings.backup

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import com.mochyy.mochymusic.video.data.backup.BackupCoordinator
import com.mochyy.mochymusic.video.data.local.LocalDataManager
import com.mochyy.mochymusic.video.data.local.LocalDataManager.AutoBackupFrequency
import com.mochyy.mochymusic.video.data.local.LocalDataManager.AutoBackupType
import com.mochyy.mochymusic.video.data.local.PlayerPreferences
import com.mochyy.mochymusic.video.data.profile.ProfileRepository
import com.mochyy.mochymusic.video.notification.AutoBackupWorker
import com.mochyy.mochymusic.video.notification.periodDays
import com.mochyy.mochymusic.video.ui.screens.settings.SettingsViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Backup & restore: manual exports and imports through the coordinator, and the automatic schedule. */
@HiltViewModel
class BackupViewModel
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        val coordinator: BackupCoordinator,
        private val preferences: PlayerPreferences,
        localDataManager: LocalDataManager,
        profiles: ProfileRepository,
        private val accountImport: com.mochyy.mochymusic.video.data.backup.YouTubeAccountImportUseCase,
    ) : SettingsViewModel() {
        val accountImportBusy = kotlinx.coroutines.flow.MutableStateFlow(false)
        val accountImportResult = kotlinx.coroutines.flow.MutableStateFlow<com.mochyy.mochymusic.video.data.backup.AccountImportResult?>(null)

        suspend fun isYouTubeSignedIn(): Boolean = accountImport.isSignedIn()

        fun importFromYouTubeAccount(selection: com.mochyy.mochymusic.video.data.backup.AccountImportSelection) {
            if (accountImportBusy.value) return
            viewModelScope.launch {
                accountImportBusy.value = true
                try {
                    accountImportResult.value = accountImport.importSelected(selection)
                } finally {
                    accountImportBusy.value = false
                }
            }
        }

        fun consumeAccountImportResult() {
            accountImportResult.value = null
        }
        val operation = coordinator.operation
        val frequency = preferences.autoBackupFrequency.asState(AutoBackupFrequency.NONE)
        val type = preferences.autoBackupType.asState(AutoBackupType.APP_DATA)
        val folder = preferences.autoBackupFolderUri.asState(null)
        val lastRun = localDataManager.autoBackupLastRun.asState(0L)

        /** Two or more profiles: only a master backup holds them all, so the type is fixed. */
        val severalProfiles = profiles.state.map { it.profiles.size >= 2 }.asState(false)

        fun dismiss() = coordinator.dismiss()

        /** Re-picking the current schedule would restart its period, so it is a no-op. */
        fun setFrequency(value: AutoBackupFrequency) {
            if (value == frequency.value) return
            write {
                preferences.setAutoBackupFrequency(value)
                val days = value.periodDays()
                if (days == null) AutoBackupWorker.cancelBackup(context) else AutoBackupWorker.scheduleBackup(context, days)
            }
        }

        fun setType(value: AutoBackupType) = write { preferences.setAutoBackupType(value) }

        /** Keeps access to the new folder across restarts and gives up the old folder's grant. */
        fun setFolder(uri: Uri) =
            write {
                val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                val previous = folder.value?.let(Uri::parse)
                context.contentResolver.takePersistableUriPermission(uri, flags)
                if (previous != null && previous != uri) {
                    runCatching { context.contentResolver.releasePersistableUriPermission(previous, flags) }
                }
                preferences.setAutoBackupFolderUri(uri.toString())
            }

        fun folderName(folder: String): String? =
            folderDisplayName(
                runCatching {
                    DocumentsContract.getTreeDocumentId(Uri.parse(folder))
                }.getOrNull(),
            )

        fun backUpNow() {
            val target = folder.value?.let(Uri::parse) ?: return
            coordinator.backUpNow(AutoBackupWorker.effectiveType(type.value, if (severalProfiles.value) 2 else 1), target)
        }
    }
