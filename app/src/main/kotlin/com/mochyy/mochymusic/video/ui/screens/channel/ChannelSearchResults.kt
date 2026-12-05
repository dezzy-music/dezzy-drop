// Adapted from Flow by A-EDev (https://github.com/Flow-Tube/Flow), GPL-3.0
package com.mochyy.mochymusic.video.ui.screens.channel

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.video.data.local.HomeFeedColumns
import com.mochyy.mochymusic.video.data.model.Video
import com.mochyy.mochymusic.video.ui.components.PlaylistCard
import com.mochyy.mochymusic.video.ui.components.PlaylistCardLayout
import com.mochyy.mochymusic.video.ui.components.rememberFeedGridLayout
import com.mochyy.mochymusic.video.ui.components.shared.FlowEmptyState
import com.mochyy.mochymusic.video.ui.components.shared.FlowLoadingIndicator
import com.mochyy.mochymusic.video.ui.components.shared.card.MediaVideoCard
import com.mochyy.mochymusic.video.ui.components.shared.rememberFeedGridPlan

@Composable
internal fun ChannelSearchResults(
    uiState: ChannelUiState,
    listState: LazyGridState,
    contentPadding: PaddingValues,
    topInset: Dp,
    isGridView: Boolean,
    columnPreference: HomeFeedColumns,
    onVideoClick: (Video) -> Unit,
    onPlaylistClick: (String) -> Unit,
    onRetry: () -> Unit,
) {
    when {
        uiState.isSearching -> {
            Box(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .padding(top = topInset),
                contentAlignment = Alignment.Center,
            ) { FlowLoadingIndicator() }
        }

        uiState.searchErrorLog != null -> {
            Box(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .padding(top = topInset),
                contentAlignment = Alignment.Center,
            ) {
                ChannelRequestErrorState(
                    message = stringResource(R.string.vid_channel_search_failed),
                    errorLog = uiState.searchErrorLog,
                    onRetry = onRetry,
                )
            }
        }

        uiState.searchResults.isEmpty() && uiState.searchPlaylists.isEmpty() -> {
            Box(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .padding(top = topInset),
                contentAlignment = Alignment.Center,
            ) {
                FlowEmptyState(title = stringResource(R.string.vid_channel_search_no_results, uiState.searchQuery))
            }
        }

        else -> {
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val feedLayout = rememberFeedGridLayout(maxWidth, columnPreference)
                val playlists = uiState.searchPlaylists
                val videos = uiState.searchResults
                val plan =
                    rememberFeedGridPlan(
                        layout = feedLayout,
                        listMode = !isGridView,
                        itemCount = playlists.size + videos.size,
                        spansOwnRow = { false },
                        includeLastRun = true,
                        itemsKey = playlists to videos,
                    )
                val padding =
                    remember(contentPadding, plan.horizontalPadding) {
                        plan.contentPadding(
                            top = contentPadding.calculateTopPadding(),
                            bottom = contentPadding.calculateBottomPadding(),
                        )
                    }
                LazyVerticalGrid(
                    columns = plan.cells,
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = padding,
                    verticalArrangement = Arrangement.spacedBy(plan.rowSpacing),
                ) {
                    itemsIndexed(
                        items = playlists,
                        key = { _, item -> "pl:${item.playlist.id}" },
                        contentType = { _, _ -> "playlist" },
                        span = { index, _ -> plan.span(index, spansOwnRow = false, maxLineSpan = maxLineSpan) },
                    ) { index, item ->
                        val asRow = plan.isListCard(index) || feedLayout.isCompact
                        PlaylistCard(
                            playlist = item.playlist,
                            onClick = { onPlaylistClick(item.playlist.id) },
                            layout = if (asRow) PlaylistCardLayout.LIST else PlaylistCardLayout.SHELF,
                            modifier = if (asRow) Modifier else Modifier.padding(horizontal = plan.cardInset),
                        )
                    }
                    itemsIndexed(
                        items = videos,
                        key = { _, video -> "search_${video.id}" },
                        contentType = { _, _ -> "video" },
                        span = { index, _ -> plan.span(playlists.size + index, spansOwnRow = false, maxLineSpan = maxLineSpan) },
                    ) { index, video ->
                        MediaVideoCard(
                            video = video,
                            spec = plan.videoCard(playlists.size + index),
                            showChannel = false,
                            onClick = { onVideoClick(video) },
                        )
                    }
                    item(key = "bottom_gap", span = { GridItemSpan(maxLineSpan) }) { Spacer(Modifier.height(16.dp)) }
                }
            }
        }
    }
}
