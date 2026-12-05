// Adapted from Flow by A-EDev (https://github.com/Flow-Tube/Flow), GPL-3.0
package com.mochyy.mochymusic.video.ui.screens.settings.taste

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import com.mochyy.mochymusic.video.ui.components.settings.SettingsDestination
import com.mochyy.mochymusic.video.ui.components.settings.SettingsPage
import com.mochyy.mochymusic.video.ui.components.settings.SettingsTarget
import com.mochyy.mochymusic.video.ui.components.shared.FlowAlertDialog
import com.mochyy.mochymusic.video.ui.components.shared.FlowLoadingIndicator
import com.mochyy.mochymusic.video.ui.components.shared.deepFlowStatus
import com.mochyy.mochymusic.video.ui.utils.rememberDocumentPickerAvailable
import kotlinx.coroutines.launch
import java.time.LocalDate

private val LoadingHeight = 240.dp

private enum class ResetKind { VIDEO, MUSIC }

/** How Flow sees the viewer, with the levers that change it. */
@Composable
internal fun TasteScreen(
    onBack: (() -> Unit)?,
    highlight: String?,
    onNavigate: (SettingsTarget) -> Unit,
    onOpenRecap: () -> Unit,
    viewModel: TasteViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val deepFlow by viewModel.deepFlow.collectAsStateWithLifecycle()
    val operation by viewModel.operation.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var confirmReset by rememberSaveable { mutableStateOf<ResetKind?>(null) }
    val resetDone = stringResource(R.string.vid_taste_reset_done)
    val busy = stringResource(R.string.vid_backup_busy)
    var notice by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(operation) {
        val message =
            when (val current = operation) {
                is BackupOperation.Succeeded -> current.message
                is BackupOperation.Failed -> current.message
                else -> return@LaunchedEffect
            }
        viewModel.dismissOperation()
        viewModel.reload()
        // Dismissing changes this effect's key, which would cancel a snackbar shown from here.
        scope.launch { snackbarHostState.showSnackbar(message) }
    }
    LaunchedEffect(notice) {
        notice?.let {
            snackbarHostState.showSnackbar(it)
            notice = null
        }
    }

    val start: (Uri?, (Uri) -> Boolean) -> Unit = { uri, action -> if (uri != null && !action(uri)) notice = busy }
    val exportVideo =
        rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(JSON)) { uri -> start(uri, viewModel::exportVideoProfile) }
    val importVideo =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> start(uri, viewModel::importVideoProfile) }
    val hiddenLabel = hiddenCountLabel(state.hidden.count)
    val noQueriesLabel = stringResource(R.string.vid_diagnostics_engine_queries_none)
    val startersLabel =
        state.engine
            ?.starters
            ?.takeIf { it.isNotEmpty() }
            ?.let { stringResource(R.string.vid_taste_starter_searches_detail, it.joinToString(", ")) }
    val pausedLabel = stringResource(R.string.vid_taste_learning_paused)
    val pausedStatus = deepFlowStatus(deepFlow)

    val canPickFile = rememberDocumentPickerAvailable()
    val actions =
        remember(viewModel, canPickFile) {
            TasteActions(
                onTopicPreferred = viewModel::setTopicPreferred,
                onBlockTopic = viewModel::blockTopic,
                onBlockChannel = viewModel::blockChannel,
                onForgetChannel = viewModel::forgetChannel,
                onClearChannelMemory = viewModel::clearChannelMemory,
                onOpenHidden = { onNavigate(SettingsTarget(SettingsDestination.HIDDEN_CONTENT)) },
                onOpenFavouriteArtists = { onNavigate(SettingsTarget(SettingsDestination.FAVOURITE_ARTISTS)) },
                onOpenDiscoverChannels = { onNavigate(SettingsTarget(SettingsDestination.DISCOVER_CHANNELS)) },
                onOpenRecap = onOpenRecap,
                onExportVideo = { exportVideo.launch("flow_video_profile_${LocalDate.now()}.json") }.takeIf { canPickFile },
                onImportVideo = { importVideo.launch(arrayOf(JSON)) }.takeIf { canPickFile },
                onResetVideo = { confirmReset = ResetKind.VIDEO },
                onExportMusic = null,
                onImportMusic = null,
                onResetMusic = {},
            )
        }

    SettingsPage(
        title = stringResource(R.string.vid_taste_title),
        onBack = onBack,
        highlight = highlight,
        snackbarHostState = snackbarHostState,
    ) {
        if (state.loading) {
            item("taste.loading") { FlowLoadingIndicator(Modifier.fillMaxWidth().height(LoadingHeight)) }
        } else {
            pausedStatus?.let { learningPaused(pausedLabel, it) }
            tasteContent(state, hiddenLabel, noQueriesLabel, startersLabel, actions)
        }
    }

    confirmReset?.let { kind ->
        val video = kind == ResetKind.VIDEO
        val title = if (video) R.string.vid_reset_profile_dialog_title else R.string.vid_taste_reset_music_title
        val body = if (video) R.string.vid_taste_reset_video_body else R.string.vid_taste_reset_music_body
        FlowAlertDialog(
            onDismissRequest = { confirmReset = null },
            title = { Text(stringResource(title)) },
            text = { Text(stringResource(body)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.resetVideoProfile()
                        confirmReset = null
                        notice = resetDone
                    },
                ) { Text(stringResource(R.string.vid_reset_profile_confirm)) }
            },
            dismissButton = { TextButton(onClick = { confirmReset = null }) { Text(stringResource(R.string.vid_cancel)) } },
        )
    }
}

private const val JSON = "application/json"
