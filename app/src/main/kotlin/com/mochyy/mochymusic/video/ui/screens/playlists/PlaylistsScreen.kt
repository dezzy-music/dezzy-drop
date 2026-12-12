// Adapted from Flow by A-EDev (https://github.com/Flow-Tube/Flow), GPL-3.0
package com.mochyy.mochymusic.video.ui.screens.playlists

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.ViewAgenda
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.video.data.backup.ExportKind
import com.mochyy.mochymusic.video.data.model.PlaylistInfo
import com.mochyy.mochymusic.video.data.playlist.PlaylistImport
import com.mochyy.mochymusic.video.data.playlist.PlaylistListOrder
import com.mochyy.mochymusic.video.ui.components.layout.LocalFlowBottomInsets
import com.mochyy.mochymusic.video.ui.components.layout.floatAboveBottomChrome
import com.mochyy.mochymusic.video.ui.components.layout.topbar.FlowTopBar
import com.mochyy.mochymusic.video.ui.components.library.PlaylistCreationFabMenu
import com.mochyy.mochymusic.video.ui.components.library.PlaylistCreationTarget
import com.mochyy.mochymusic.video.ui.components.library.PlaylistLibraryFilterRow
import com.mochyy.mochymusic.video.ui.components.library.PlaylistOwnershipFilter
import com.mochyy.mochymusic.video.ui.components.library.message
import com.mochyy.mochymusic.video.ui.components.shared.CollectionEditDialog
import com.mochyy.mochymusic.video.ui.components.shared.DeleteCollectionDialog
import com.mochyy.mochymusic.video.ui.components.shared.MediaKind
import com.mochyy.mochymusic.video.ui.components.shared.quickactions.sharedQuickActionsViewModel
import com.mochyy.mochymusic.video.utils.PLAYLIST_FILE_MIME_TYPE
import kotlinx.coroutines.launch

private val FabMenuPadding = 16.dp

// Some file pickers label a .json file as plain text or a generic binary.
private val PlaylistFileTypes = arrayOf(PLAYLIST_FILE_MIME_TYPE, ExportKind.PLAYLISTS.mimeType, "text/plain", "application/octet-stream")

/** [fixedKind] opens the page on one kind only, for a Library that lists the two separately. */
@Composable
fun PlaylistsScreen(
    onBackClick: () -> Unit,
    onVideoPlaylistClick: (PlaylistInfo) -> Unit,
    onMusicPlaylistClick: (PlaylistInfo) -> Unit,
    modifier: Modifier = Modifier,
    fixedKind: MediaKind? = null,
    viewModel: PlaylistsViewModel = hiltViewModel(),
) {
    val videoState by viewModel.uiState.collectAsStateWithLifecycle()
    val listOrder by viewModel.listOrder.collectAsStateWithLifecycle()
    val compact by viewModel.compactLayout.collectAsStateWithLifecycle()
    val contentKind: MediaKind? = fixedKind ?: MediaKind.Videos
    var ownershipFilter by rememberSaveable { mutableStateOf(PlaylistOwnershipFilter.All) }
    var reordering by rememberSaveable { mutableStateOf(false) }
    var creationTarget by remember { mutableStateOf<PlaylistCreationTarget?>(null) }
    var videoToDelete by remember { mutableStateOf<PlaylistInfo?>(null) }

    val ownedPlaylists = videoState.playlists
    val savedPlaylists = videoState.savedPlaylists
    val visiblePlaylists =
        remember(ownedPlaylists, savedPlaylists, ownershipFilter, listOrder) {
            orderedPlaylists(ownedPlaylists, savedPlaylists, ownershipFilter, listOrder)
        }
    val ownedMusicPlaylistIds = emptySet<String>()
    val isLoading = videoState.isLoading
    val isReordering = reordering && listOrder == PlaylistListOrder.CUSTOM

    fun selectKind(kind: MediaKind) {
        viewModel.setShowMusic(kind == MediaKind.Music)
    }

    val context = LocalContext.current
    val quickActions = sharedQuickActionsViewModel()
    val scope = rememberCoroutineScope()
    val importLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
            if (uris.isEmpty()) return@rememberLauncherForActivityResult
            scope.launch {
                val result = viewModel.importPlaylists(uris, context.getString(R.string.vid_imported_playlist_default_name))
                quickActions.announce(result.message(context))
                if (result is PlaylistImport.Imported) {
                    val info =
                        PlaylistInfo(
                            id = result.playlistId,
                            name = result.name,
                            description = "",
                            videoCount = result.videoCount,
                            thumbnailUrl = "",
                            isPrivate = true,
                            createdAt = System.currentTimeMillis(),
                        )
                    if (fixedKind == null) selectKind(if (result.isMusic) MediaKind.Music else MediaKind.Videos)
                    if (result.isMusic) onMusicPlaylistClick(info) else onVideoPlaylistClick(info)
                }
            }
        }
    val exportLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(ExportKind.PLAYLISTS.mimeType)) { uri ->
            if (uri == null) return@rememberLauncherForActivityResult
            scope.launch {
                val count = viewModel.exportAll(uri)
                quickActions.announce(
                    if (count == null) {
                        context.getString(R.string.vid_playlists_export_failed)
                    } else {
                        context.resources.getQuantityString(R.plurals.vid_playlists_exported, count, count)
                    },
                )
            }
        }

    BackHandler(enabled = isReordering) { reordering = false }

    Scaffold(
        containerColor = androidx.compose.ui.graphics.Color.Transparent,
        contentWindowInsets = WindowInsets(0.dp),
        topBar = {
            FlowTopBar(
                title =
                    stringResource(
                        when {
                            isReordering -> R.string.vid_playlists_reorder
                            fixedKind == MediaKind.Videos -> R.string.vid_library_video_playlists
                            fixedKind == MediaKind.Music -> R.string.vid_library_music_playlists
                            else -> R.string.vid_library_playlists_label
                        },
                    ),
                onBack = if (isReordering) ({ reordering = false }) else onBackClick,
                actions = {
                    if (isReordering) {
                        TextButton(onClick = { reordering = false }) { Text(stringResource(R.string.vid_done)) }
                    } else {
                        if (listOrder == PlaylistListOrder.CUSTOM) {
                            IconButton(onClick = { reordering = true }) {
                                Icon(Icons.Rounded.SwapVert, contentDescription = stringResource(R.string.vid_playlists_reorder))
                            }
                        }
                        IconButton(onClick = { viewModel.setCompactLayout(!compact) }) {
                            Icon(
                                imageVector = if (compact) Icons.Rounded.GridView else Icons.Rounded.ViewAgenda,
                                contentDescription =
                                    stringResource(if (compact) R.string.vid_playlists_show_grid else R.string.vid_playlists_show_list),
                            )
                        }
                    }
                },
            )
        },
    ) { paddingValues ->
        Box(
            modifier =
                modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background)
                    .padding(paddingValues),
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                if (!isReordering && contentKind != null) {
                    PlaylistLibraryFilterRow(
                        selectedKind = contentKind,
                        onKindSelected = ::selectKind,
                        showKinds = fixedKind == null,
                        selectedOwnership = ownershipFilter,
                        onOwnershipSelected = { ownershipFilter = it },
                        selectedOrder = listOrder,
                        onOrderSelected = viewModel::setListOrder,
                    )
                }

                Box(modifier = Modifier.fillMaxSize()) {
                    when {
                        isLoading || contentKind == null -> {
                            CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
                        }

                        isReordering -> {
                            PlaylistsReorderList(
                                playlists =
                                    remember(ownedPlaylists, savedPlaylists) {
                                        orderedPlaylists(
                                            ownedPlaylists,
                                            savedPlaylists,
                                            PlaylistOwnershipFilter.All,
                                            PlaylistListOrder.CUSTOM,
                                        )
                                    },
                                isMusic = contentKind == MediaKind.Music,
                                onOrderChanged = viewModel::reorderPlaylists,
                            )
                        }

                        else -> {
                            PlaylistsGrid(
                                kind = contentKind,
                                playlists = visiblePlaylists,
                                ownedMusicIds = ownedMusicPlaylistIds,
                                compact = compact,
                                actions =
                                    remember(onVideoPlaylistClick, onMusicPlaylistClick) {
                                        PlaylistsGridActions(
                                            onVideoClick = onVideoPlaylistClick,
                                            onMusicClick = onMusicPlaylistClick,
                                            onVideoDelete = { videoToDelete = it },
                                            onMusicDownload = {},
                                            onMusicRename = {},
                                            onMusicDelete = {},
                                        )
                                    },
                            )
                        }
                    }
                }
            }

            if (!isReordering) {
                PlaylistCreationFabMenu(
                    onCreateVideo = { creationTarget = PlaylistCreationTarget.Video },
                    onCreateMusic = { creationTarget = PlaylistCreationTarget.Music },
                    onImport = { importLauncher.launch(PlaylistFileTypes) },
                    onExportAll = { exportLauncher.launch(ExportKind.PLAYLISTS.fileName()) },
                    modifier =
                        Modifier
                            .align(Alignment.BottomEnd)
                            .floatAboveBottomChrome(LocalFlowBottomInsets.current)
                            .padding(FabMenuPadding),
                )
            }
        }
    }

    creationTarget?.let { target ->
        val isVideo = target == PlaylistCreationTarget.Video
        CollectionEditDialog(
            title =
                stringResource(
                    if (isVideo) R.string.vid_create_new_playlist else R.string.vid_new_playlist_button,
                ),
            confirmLabel = stringResource(R.string.vid_create),
            icon = if (isVideo) Icons.Default.VideoLibrary else Icons.Default.MusicNote,
            onDismiss = { creationTarget = null },
            onConfirm = { name, description ->
                if (isVideo) {
                    viewModel.createPlaylist(name, description)
                }
                creationTarget = null
            },
        )
    }

    videoToDelete?.let { playlist ->
        DeleteCollectionDialog(
            collectionName = playlist.name,
            onDismiss = { videoToDelete = null },
            onConfirm = {
                viewModel.deletePlaylist(playlist.id)
                videoToDelete = null
            },
        )
    }
}
