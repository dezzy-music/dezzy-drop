// Adapted from Flow by A-EDev (https://github.com/Flow-Tube/Flow), GPL-3.0
package com.mochyy.mochymusic.video.ui.screens.library

import com.mochyy.mochymusic.video.ui.theme.flowPageBackground
import android.app.Activity
import android.widget.Toast
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.rememberCoroutineScope
import com.mochyy.mochymusic.downloader.importVideoSelection
import com.mochyy.mochymusic.ui.component.LocalBottomSheetPageState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ViewList
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.QueuePlayNext
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.video.data.localmedia.LocalMediaItem
import com.mochyy.mochymusic.video.data.localmedia.toVideo
import com.mochyy.mochymusic.video.ui.components.layout.navigation.FlowTab
import com.mochyy.mochymusic.video.ui.components.layout.topbar.FlowTopBar
import com.mochyy.mochymusic.video.ui.components.library.LibraryKindHeader
import com.mochyy.mochymusic.video.ui.components.library.LibrarySelection
import com.mochyy.mochymusic.video.ui.components.shared.FlowErrorState
import com.mochyy.mochymusic.video.ui.components.shared.FlowLoadingIndicator
import com.mochyy.mochymusic.video.ui.components.shared.FlowSelectionAction
import com.mochyy.mochymusic.video.ui.components.shared.FlowSelectionToolbar
import com.mochyy.mochymusic.video.ui.components.shared.FlowSidePanes
import com.mochyy.mochymusic.video.ui.components.shared.MediaKind
import com.mochyy.mochymusic.video.ui.components.shared.dismissKeyboardOnPress
import com.mochyy.mochymusic.video.ui.components.shared.flowGridColumns
import com.mochyy.mochymusic.video.ui.components.shared.quickactions.QuickActionUndo
import com.mochyy.mochymusic.video.ui.components.shared.quickactions.sharedQuickActionsViewModel
import com.mochyy.mochymusic.video.ui.components.shared.rememberFlowPaneState
import com.mochyy.mochymusic.video.ui.components.shared.shareMediaFiles

private val FolderPaneWidth = 360.dp

@Composable
fun LocalMediaScreen(
    onBackClick: (() -> Unit)?,
    onPlayVideos: (items: List<LocalMediaItem>, startIndex: Int, shuffle: Boolean) -> Unit,
    onPlayMusic: (items: List<LocalMediaItem>, startIndex: Int, shuffle: Boolean) -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: LocalMediaViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val isRefreshing by viewModel.isRefreshing.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val quickActions = sharedQuickActionsViewModel()
    val isVideos = state.selection.kind == MediaKind.Videos

    var accessCheck by remember { mutableIntStateOf(0) }
    var askedOnce by rememberSaveable { mutableStateOf(false) }
    val videoAccess = remember(accessCheck) { context.videoAccess() }
    val musicAccess = remember(accessCheck) { context.musicAccess() }
    val access = if (isVideos) videoAccess else musicAccess
    val permissionLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            askedOnce = true
            accessCheck++
            viewModel.refresh()
        }
    val askForAccess = { permissionLauncher.launch(localMediaPermissions(isVideos)) }
    val scope = rememberCoroutineScope()
    val sheet = LocalBottomSheetPageState.current
    var importing by remember { mutableStateOf(false) }
    fun importPicked(files: List<Uri>, folder: Uri? = null) {
        if ((files.isEmpty() && folder == null) || importing) return
        scope.launch {
            importing = true
            try {
                importVideoSelection(context, files, folder)
                Toast.makeText(context, R.string.link_download_copied, Toast.LENGTH_SHORT).show()
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                Toast.makeText(context, R.string.link_download_storage, Toast.LENGTH_SHORT).show()
            } finally {
                viewModel.refresh()
                importing = false
            }
        }
    }
    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { importPicked(it) }
    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { folder ->
        if (folder != null) importPicked(emptyList(), folder)
    }
    val showImport = {
        sheet.show {
            TextButton(onClick = {
                sheet.dismiss()
                if (access == MediaAccess.NONE) askForAccess() else viewModel.refresh()
            }) { Text(stringResource(R.string.link_download_scan)) }
            TextButton(onClick = {
                sheet.dismiss()
                folderPicker.launch(null)
            }) { Text(stringResource(R.string.link_download_pick_folder)) }
            TextButton(onClick = {
                sheet.dismiss()
                filePicker.launch(arrayOf("video/*"))
            }) { Text(stringResource(R.string.link_download_pick_files)) }
        }
    }
    // Access granted in app settings arrives while this screen is paused; look again on return.
    LifecycleResumeEffect(Unit) {
        val before = context.videoAccess() to context.musicAccess()
        if (before != (videoAccess to musicAccess)) {
            accessCheck++
            viewModel.refresh()
        }
        onPauseOrDispose {}
    }

    var menuItem by remember { mutableStateOf<LocalMediaItem?>(null) }
    var selectionMode by remember { mutableStateOf(false) }
    var selectedIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    val exitSelection = {
        selectionMode = false
        selectedIds = emptySet()
    }
    var pendingDelete by remember { mutableStateOf<List<String>>(emptyList()) }
    val deleteLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
            if (result.resultCode == Activity.RESULT_OK) {
                exitSelection()
                if (deleteMovesToTrash) {
                    quickActions.announce(
                        context.resources.getQuantityString(R.plurals.vid_local_files_trashed, pendingDelete.size, pendingDelete.size),
                        QuickActionUndo.RestoreFromTrash(pendingDelete),
                    )
                } else {
                    // On Android 10 the prompt only grants access; the delete itself runs again now.
                    val outcome = context.contentResolver.requestDelete(pendingDelete.map(Uri::parse))
                    if (outcome is LocalDeleteOutcome.Deleted) {
                        quickActions.announce(
                            context.resources.getQuantityString(R.plurals.vid_local_files_deleted, outcome.count, outcome.count),
                        )
                    }
                }
            }
            pendingDelete = emptyList()
        }
    val deleteFiles = { items: List<LocalMediaItem> ->
        when (val outcome = context.contentResolver.requestDelete(items.map { Uri.parse(it.contentUri) })) {
            is LocalDeleteOutcome.NeedsConsent -> {
                pendingDelete = items.map { it.contentUri }
                deleteLauncher.launch(IntentSenderRequest.Builder(outcome.request).build())
            }

            is LocalDeleteOutcome.Deleted -> {
                quickActions.announce(
                    context.resources.getQuantityString(R.plurals.vid_local_files_deleted, outcome.count, outcome.count),
                )
            }

            LocalDeleteOutcome.Failed -> {
                quickActions.announce(context.getString(R.string.vid_local_delete_failed))
            }
        }
    }
    val shareFiles = { items: List<LocalMediaItem> ->
        val mime =
            if (items.all { it.isVideo }) {
                "video/*"
            } else if (items.none { it.isVideo }) {
                "audio/*"
            } else {
                "*/*"
            }
        context.shareMediaFiles(items.map { Uri.parse(it.contentUri) }, mime)
    }
    val moveToVault = com.mochyy.mochymusic.video.vault.rememberVaultMove { quickActions.announce(it) }
    val fileActions =
        LocalFileActions(
            onPlayNext = { if (it.isVideo) quickActions.playVideoNext(it.toVideo()) },
            onAddToQueue = { if (it.isVideo) quickActions.addVideoToQueue(it.toVideo()) },
            onShare = shareFiles,
            onHideFolder = { item ->
                viewModel.hideFolder(item.folderId)
                quickActions.announce(context.getString(R.string.vid_local_folder_hidden, item.folderName))
            },
            onMoveToVault = { item ->
                moveToVault(Uri.parse(item.contentUri), item.title, item.mimeType.ifBlank { "video/mp4" }, item.durationMs)
            },
            onDelete = deleteFiles,
            deleteMovesToTrash = deleteMovesToTrash,
        )

    val openFolder = state.openFolder
    BackHandler(enabled = selectionMode || openFolder != null) {
        if (selectionMode) exitSelection() else viewModel.openFolder(null)
    }

    val panes = rememberFlowPaneState()
    val twoPaneFolders = state.selection.view == LocalView.FOLDERS && panes.showsSidePane
    val searching =
        state.selection.filters.query
            .isNotBlank()
    // Beside the folder pane a search covers every folder, not the one opened for the viewer.
    LaunchedEffect(twoPaneFolders, state.folders, searching) {
        when {
            !twoPaneFolders -> Unit
            searching -> if (openFolder != null) viewModel.openFolder(null)
            openFolder == null -> state.folders.firstOrNull()?.let { viewModel.openFolder(it.id) }
        }
    }
    val wideWindow = flowGridColumns(compact = 1, medium = 2, expanded = 2) > 1
    val asGrid = isVideos && (state.settings.videosAsGrid ?: wideWindow)
    val selection =
        LibrarySelection(selectionMode, selectedIds) { id ->
            selectedIds =
                if (id in selectedIds) selectedIds - id else selectedIds + id
        }
    val contentActions =
        LocalContentActions(
            onPlay = { items, index, shuffle -> if (isVideos) onPlayVideos(items, index, shuffle) else onPlayMusic(items, index, shuffle) },
            onLongClick = { menuItem = it },
            onOpenFolder = viewModel::openFolder,
            onManageHidden = onOpenSettings,
        )

    Scaffold(
        modifier = modifier.fillMaxSize(),
        contentWindowInsets = WindowInsets(0.dp),
        topBar = {
            LocalMediaTopBar(
                title =
                    when {
                        selectionMode -> pluralStringResource(R.plurals.vid_selected_count_template, selectedIds.size, selectedIds.size)
                        openFolder != null && !twoPaneFolders -> openFolder.name
                        else -> stringResource(if (isVideos) R.string.link_download_your_videos else R.string.vid_local_media_title)
                    },
                onBack =
                    when {
                        selectionMode -> exitSelection
                        openFolder != null && !twoPaneFolders -> ({ viewModel.openFolder(null) })
                        else -> onBackClick
                    },
                selectionMode = selectionMode,
                canSelect = state.items.isNotEmpty() && access != MediaAccess.NONE,
                showGridToggle = isVideos && access != MediaAccess.NONE,
                asGrid = asGrid,
                onSelect = { selectionMode = true },
                onSelectAll = {
                    val shown = state.items.mapTo(HashSet()) { it.mediaId }
                    selectedIds = if (selectedIds.containsAll(shown)) emptySet() else shown
                },
                onToggleGrid = { viewModel.setVideosAsGrid(!asGrid) },
                onOpenSettings = onOpenSettings,
            )
        },
        containerColor = flowPageBackground(),
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            Column(Modifier.fillMaxSize()) {
                LibraryKindHeader(
                    query = state.selection.filters.query,
                    onQueryChange = { query -> viewModel.updateFilters { it.copy(query = query) } },
                    placeholder = stringResource(R.string.vid_local_search_hint),
                    selectedKind = state.selection.kind,
                    onKindSelected = {
                        exitSelection()
                        viewModel.selectKind(it)
                    },
                )
                if (isVideos && !selectionMode) {
                    TextButton(onClick = showImport, enabled = !importing) {
                        Text(stringResource(R.string.link_download_import_video))
                    }
                }
                if (access != MediaAccess.NONE || state.items.isNotEmpty()) {
                    LocalMediaFilterBar(
                        isVideos = isVideos,
                        view = state.selection.view,
                        filters = state.selection.filters,
                        onViewChange = viewModel::selectView,
                        onFiltersChange = viewModel::updateFilters,
                        modifier = Modifier.padding(bottom = 4.dp),
                    )
                }
                Crossfade(
                    targetState = state.selection.kind,
                    animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
                    label = "local_kind",
                    modifier = Modifier.weight(1f).dismissKeyboardOnPress { focusManager.clearFocus() },
                ) {
                    when {
                        access == MediaAccess.NONE && state.items.isEmpty() && state.folders.isEmpty() -> {
                            val activity = context as? Activity
                            LocalMediaPermissionState(
                                canAsk = !askedOnce || activity?.canStillAsk() == true,
                                onGrant = askForAccess,
                                onOpenSettings = context::openAppPermissionSettings,
                            )
                        }

                        state.isLoading -> {
                            FlowLoadingIndicator()
                        }

                        state.failed -> {
                            FlowErrorState(error = stringResource(R.string.vid_local_load_failed), onRetry = viewModel::refresh)
                        }

                        else -> {
                            val banner: (@Composable () -> Unit)? =
                                if (isVideos &&
                                    access == MediaAccess.PARTIAL
                                ) {
                                    ({ PartialAccessBanner(onManage = askForAccess) })
                                } else {
                                    null
                                }
                            val content: @Composable () -> Unit = {
                                LocalMediaContent(
                                    state = state,
                                    showFolders = state.listsFolders && !twoPaneFolders,
                                    asGrid = asGrid,
                                    selection = selection,
                                    actions = contentActions,
                                    isRefreshing = isRefreshing,
                                    onRefresh = viewModel::refresh,
                                    banner = banner,
                                    scrollToTopRoute = if (onBackClick == null) FlowTab.LocalMedia.route else null,
                                )
                            }
                            if (twoPaneFolders) {
                                FlowSidePanes(
                                    panes = panes,
                                    sidePaneWidth = FolderPaneWidth,
                                    sidePane = { LocalFolderList(state, isVideos, onOpenFolder = viewModel::openFolder) },
                                    mainPane = content,
                                )
                            } else {
                                content()
                            }
                        }
                    }
                }
            }
            FlowSelectionToolbar(
                visible = selectionMode && selectedIds.isNotEmpty(),
                summary = pluralStringResource(R.plurals.vid_selected_count_template, selectedIds.size, selectedIds.size),
                actions =
                    listOf(
                        FlowSelectionAction(Icons.Outlined.QueuePlayNext, stringResource(R.string.vid_add_to_queue)) {
                            state.items.filter { it.mediaId in selectedIds }.forEach(fileActions.onAddToQueue)
                            exitSelection()
                        },
                        FlowSelectionAction(Icons.Outlined.Share, stringResource(R.string.vid_share)) {
                            shareFiles(state.items.filter { it.mediaId in selectedIds })
                        },
                        FlowSelectionAction(Icons.Outlined.Delete, stringResource(R.string.vid_action_delete)) {
                            deleteFiles(state.items.filter { it.mediaId in selectedIds })
                        },
                    ),
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }
    }

    menuItem?.let { item -> LocalFileMenu(item = item, actions = fileActions, onDismiss = { menuItem = null }) }
}

@Composable
private fun LocalMediaTopBar(
    title: String,
    onBack: (() -> Unit)?,
    selectionMode: Boolean,
    canSelect: Boolean,
    showGridToggle: Boolean,
    asGrid: Boolean,
    onSelect: () -> Unit,
    onSelectAll: () -> Unit,
    onToggleGrid: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    FlowTopBar(
        title = title,
        onBack = onBack,
        crowded = true,
        actions = {
            if (selectionMode) {
                IconButton(
                    onClick = onSelectAll,
                ) { Icon(Icons.Default.SelectAll, contentDescription = stringResource(R.string.vid_select_all)) }
                return@FlowTopBar
            }
            if (showGridToggle) {
                IconButton(onClick = onToggleGrid) {
                    Icon(
                        imageVector = if (asGrid) Icons.AutoMirrored.Outlined.ViewList else Icons.Outlined.GridView,
                        contentDescription = stringResource(if (asGrid) R.string.vid_local_list_view else R.string.vid_local_grid_view),
                    )
                }
            }
            if (canSelect) {
                IconButton(
                    onClick = onSelect,
                ) { Icon(Icons.Default.Checklist, contentDescription = stringResource(R.string.vid_select_videos)) }
            }
            IconButton(onClick = onOpenSettings) {
                Icon(Icons.Outlined.Settings, contentDescription = stringResource(R.string.vid_settings_local_media_title))
            }
        },
    )
}
