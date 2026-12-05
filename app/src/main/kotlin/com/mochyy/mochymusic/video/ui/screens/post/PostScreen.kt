// Adapted from Flow by A-EDev (https://github.com/Flow-Tube/Flow), GPL-3.0
package com.mochyy.mochymusic.video.ui.screens.post

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.video.data.model.Video
import com.mochyy.mochymusic.video.ui.components.layout.topbar.FlowTopBar
import com.mochyy.mochymusic.video.ui.components.shared.FlowErrorState
import com.mochyy.mochymusic.video.ui.components.shared.FlowLoadingIndicator
import com.mochyy.mochymusic.video.ui.components.shared.MediaPostCard
import com.mochyy.mochymusic.video.ui.components.shared.MediaPostCommentsSheet
import com.mochyy.mochymusic.video.ui.components.shared.rememberPostShareAction

private val PostMaxWidth = 760.dp

/** A single community post opened from a `/post/` link, in the same card and comments sheet as the posts lists. */
@Composable
internal fun PostScreen(
    onBack: () -> Unit,
    onVideoClick: (Video) -> Unit,
    onChannelClick: (String) -> Unit,
    viewModel: PostViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val share = rememberPostShareAction()
    LaunchedEffect(Unit) { viewModel.load() }

    Scaffold(
        topBar = { FlowTopBar(title = stringResource(R.string.vid_post_title), onBack = onBack) },
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            when (val current = state) {
                PostUiState.Loading -> {
                    FlowLoadingIndicator()
                }

                PostUiState.Failed -> {
                    FlowErrorState(error = stringResource(R.string.vid_post_load_failed), onRetry = viewModel::load)
                }

                is PostUiState.Loaded -> {
                    val post = current.post
                    LazyColumn(modifier = Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                        item(key = post.id) {
                            MediaPostCard(
                                post = post,
                                onAuthorClick = { post.authorChannelId?.let(onChannelClick) },
                                onCommentsClick = { viewModel.comments.open(post) },
                                onShareClick = { share(post) },
                                onVideoClick = onVideoClick,
                                showDivider = false,
                                modifier = Modifier.fillMaxWidth().widthIn(max = PostMaxWidth),
                            )
                        }
                    }
                }
            }
        }
    }

    MediaPostCommentsSheet(loader = viewModel.comments, onAuthorClick = onChannelClick)
}
