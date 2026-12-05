// Adapted from Flow by A-EDev (https://github.com/Flow-Tube/Flow), GPL-3.0
package com.mochyy.mochymusic.video.ui.screens.home.chips

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.video.data.model.PlaylistInfo
import com.mochyy.mochymusic.video.data.model.Video
import com.mochyy.mochymusic.video.ui.components.FeedGridLayout
import com.mochyy.mochymusic.video.ui.components.PlaylistCard
import com.mochyy.mochymusic.video.ui.components.PlaylistCardLayout
import com.mochyy.mochymusic.video.ui.components.layout.flowBottomContentPadding
import com.mochyy.mochymusic.video.ui.components.shared.FeedGridSkeleton
import com.mochyy.mochymusic.video.ui.components.shared.FlowEmptyState
import com.mochyy.mochymusic.video.ui.components.shared.FlowErrorState
import com.mochyy.mochymusic.video.ui.components.shared.dpadFocusGroup
import com.mochyy.mochymusic.video.ui.screens.home.HomeFeedGrid
import com.mochyy.mochymusic.video.ui.screens.home.HomeUiState

private const val SKELETON_CARDS = 6
private val MixGridTopPadding = 4.dp

/** What the selected chip shows, in the same grid the All feed uses. */
@Composable
internal fun HomeChipContent(
    state: HomeChipsState,
    feedLayout: FeedGridLayout,
    isListView: Boolean,
    gridState: LazyGridState,
    onVideoClick: (Video) -> Unit,
    onPlayMix: (HomeMix) -> Unit,
    onRefresh: () -> Unit,
    onEnrichVideo: (Video) -> Unit,
    modifier: Modifier = Modifier,
    topPadding: Dp = 0.dp,
) {
    val belowHeader = modifier.padding(top = topPadding)
    when (val feed = state.feed) {
        null, ChipFeed.Loading -> {
            FeedGridSkeleton(
                layout = feedLayout,
                listMode = isListView,
                placeholderCount = SKELETON_CARDS,
                modifier = belowHeader,
            )
        }

        is ChipFeed.Videos -> {
            HomeFeedGrid(
                uiState = HomeUiState(videos = feed.videos, hasMorePages = false, isFlowFeed = true),
                feedLayout = feedLayout,
                isListView = isListView,
                gridState = gridState,
                onVideoClick = onVideoClick,
                onEnrichChannelMetadata = onEnrichVideo,
                onContinueWatchingClick = {},
                onContinueWatchingRemove = {},
                onShortClick = { _, _ -> },
                onSeeAllHistory = {},
                onOpenShortsFeed = {},
                onShortsShown = {},
                onRefresh = onRefresh,
                modifier = modifier,
                topPadding = topPadding,
            )
        }

        is ChipFeed.Mixes -> {
            HomeMixGrid(feed.mixes, feedLayout, isListView, gridState, onPlayMix, modifier, topPadding)
        }

        ChipFeed.Empty -> {
            FlowEmptyState(
                title = stringResource(R.string.vid_home_chip_empty_title),
                subtitle = stringResource(R.string.vid_home_chip_empty_body),
                icon = Icons.Outlined.VideoLibrary,
                modifier = belowHeader.fillMaxSize(),
            )
        }

        ChipFeed.Failed -> {
            FlowErrorState(
                error = stringResource(R.string.vid_home_chip_failed),
                onRetry = onRefresh,
                modifier = belowHeader,
            )
        }
    }
}

@Composable
private fun HomeMixGrid(
    mixes: List<HomeMix>,
    feedLayout: FeedGridLayout,
    isListView: Boolean,
    gridState: LazyGridState,
    onPlayMix: (HomeMix) -> Unit,
    modifier: Modifier = Modifier,
    topPadding: Dp = 0.dp,
) {
    val horizontalPadding = if (isListView) feedLayout.listContentPadding else feedLayout.contentPadding
    LazyVerticalGrid(
        columns = feedLayout.cells,
        state = gridState,
        modifier = modifier.fillMaxSize().dpadFocusGroup(),
        contentPadding =
            PaddingValues(
                start = horizontalPadding,
                end = horizontalPadding,
                top = MixGridTopPadding + topPadding,
                bottom = flowBottomContentPadding(),
            ),
        verticalArrangement = Arrangement.spacedBy(feedLayout.cardSpacing),
    ) {
        items(mixes, key = { it.seed.id }) { mix ->
            PlaylistCard(
                playlist =
                    PlaylistInfo(
                        id = mix.seed.id,
                        name = stringResource(R.string.vid_home_mix_title, mix.seed.title),
                        description = mix.seed.channelName,
                        videoCount = mix.videos.size,
                        thumbnailUrl = mix.seed.thumbnailUrl,
                        isPrivate = false,
                        createdAt = 0L,
                    ),
                onClick = { onPlayMix(mix) },
                layout = if (isListView) PlaylistCardLayout.LIST else PlaylistCardLayout.SHELF,
            )
        }
    }
}
