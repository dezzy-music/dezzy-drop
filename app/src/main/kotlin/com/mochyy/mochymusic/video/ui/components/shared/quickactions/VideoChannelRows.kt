// Adapted from Flow by A-EDev (https://github.com/Flow-Tube/Flow). SPDX-License-Identifier: GPL-3.0-only
package com.mochyy.mochymusic.video.ui.components.shared.quickactions

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.video.data.model.Video
import com.mochyy.mochymusic.video.data.model.VideoCollaborator
import com.mochyy.mochymusic.video.ui.components.layout.navigation.LocalMediaNavigator
import com.mochyy.mochymusic.video.ui.components.shared.ChannelAvatarStack
import com.mochyy.mochymusic.video.ui.components.shared.ChannelOrganizeTarget
import com.mochyy.mochymusic.video.ui.components.shared.FlowNavRow
import com.mochyy.mochymusic.video.ui.components.shared.FlowSubscribeButton
import com.mochyy.mochymusic.video.ui.components.shared.FlowSubscribeButtonSize
import com.mochyy.mochymusic.video.ui.components.shared.card.channelAvatarUrls
import com.mochyy.mochymusic.video.ui.components.shared.card.rememberCollaboratorChannelDisplayName
import com.mochyy.mochymusic.video.ui.components.shared.rememberChannelOrganizeActions
import com.mochyy.mochymusic.video.ui.components.shared.sharedSubscriptionBellViewModel

/** The channel as one row, avatars stacked like the card's for a collaboration, with its subscribe button. */
@Composable
internal fun channelRow(
    video: Video,
    collaborators: List<VideoCollaborator>,
    viewModel: QuickActionsViewModel,
    onDismiss: () -> Unit,
    onOpenCollaborators: () -> Unit,
): QuickActionRow {
    val channelLabel = rememberCollaboratorChannelDisplayName(video.channelName, collaborators)
    val subscribedChannelIds by viewModel.subscribedChannelIds.collectAsStateWithLifecycle()
    val bell = sharedSubscriptionBellViewModel()
    val notifyingChannelIds by bell.notifyingChannelIds.collectAsStateWithLifecycle()
    val navigator = LocalMediaNavigator.current
    val isCollaboration = collaborators.size > 1
    val ringColor = MaterialTheme.colorScheme.surfaceContainerHigh
    LaunchedEffect(video.channelId) { viewModel.loadSubscriptionState(video.channelId) }
    val knownAvatars = remember(video, collaborators) { video.channelAvatarUrls(collaborators) }
    // History, Liked and Downloads rows carry no avatar, so those look the channel up by id; the
    // repository caches each one.
    val avatars by produceState(knownAvatars, knownAvatars) {
        if (knownAvatars.isNotEmpty()) return@produceState
        val channelIds = if (isCollaboration) collaborators.map { it.channelId } else listOf(video.channelId)
        val fetched = viewModel.channelAvatars(channelIds)
        value = channelIds.mapNotNull { fetched[it]?.takeIf(String::isNotBlank) }
    }

    return QuickActionRow("channel") { shape ->
        FlowNavRow(
            title = channelLabel,
            onClick = {
                if (isCollaboration) {
                    onOpenCollaborators()
                } else {
                    navigator.openChannel(video.channelId)
                    onDismiss()
                }
            },
            shape = shape,
            leadingContent = {
                ChannelAvatarStack(
                    urls = avatars,
                    contentDescription = null,
                    avatarSize = QuickActionsDefaults.AvatarSize,
                    ringColor = ringColor,
                )
            },
            trailingContent =
                if (isCollaboration) {
                    { Icon(imageVector = Icons.Outlined.ChevronRight, contentDescription = null) }
                } else {
                    {
                        val toggle = { viewModel.toggleSubscription(video.channelId, video.channelName, video.channelThumbnailUrl) }
                        val isSubscribed = video.channelId in subscribedChannelIds
                        val organize =
                            rememberChannelOrganizeActions(
                                target =
                                    remember(video.channelId, video.channelName, avatars) {
                                        ChannelOrganizeTarget(
                                            channelId = video.channelId,
                                            title = video.channelName,
                                            avatarUrl = avatars.firstOrNull().orEmpty(),
                                        )
                                    },
                                isSubscribed = isSubscribed,
                                beforeOpen = onDismiss,
                            )
                        FlowSubscribeButton(
                            isSubscribed = isSubscribed,
                            onSubscribeClick = toggle,
                            onUnsubscribeClick = toggle,
                            isNotificationsEnabled = video.channelId in notifyingChannelIds,
                            onNotificationChange = { bell.setNotifications(video.channelId, it) },
                            size = FlowSubscribeButtonSize.Compact,
                            showSubscribedLabel = false,
                            onAddNote = organize.onAddNote,
                            onManageGroups = organize.onManageGroups,
                        )
                    }
                },
        )
    }
}

/**
 * One row per channel of a collaboration, for "Don't show this channel": a tap hides that channel
 * alone and closes the menu, so the snackbar's Undo takes back exactly one block.
 */
@Composable
internal fun blockChannelRows(
    video: Video,
    collaborators: List<VideoCollaborator>,
    viewModel: QuickActionsViewModel,
    onDismiss: () -> Unit,
): List<QuickActionRow> {
    val fallbackName = stringResource(R.string.vid_collaborator)
    val ringColor = MaterialTheme.colorScheme.surfaceContainerHigh
    return collaborators.filter { it.channelId.isNotBlank() }.map { collaborator ->
        QuickActionRow("block:${collaborator.channelId}") { shape ->
            FlowNavRow(
                title = collaborator.name.ifBlank { fallbackName },
                supportingText = collaborator.subscriberCountText.takeIf { it.isNotBlank() },
                onClick = {
                    viewModel.blockChannel(video, collaborator)
                    onDismiss()
                },
                showChevron = false,
                shape = shape,
                leadingContent = {
                    ChannelAvatarStack(
                        urls = listOf(collaborator.thumbnailUrl).filter { it.isNotBlank() },
                        contentDescription = null,
                        avatarSize = QuickActionsDefaults.AvatarSize,
                        ringColor = ringColor,
                    )
                },
            )
        }
    }
}
