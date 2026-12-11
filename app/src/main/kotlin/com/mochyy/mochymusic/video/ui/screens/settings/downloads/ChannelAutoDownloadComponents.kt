// Adapted from Flow by A-EDev (https://github.com/Flow-Tube/Flow), GPL-3.0
package com.mochyy.mochymusic.video.ui.screens.settings.downloads

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.video.data.local.ChannelSubscription
import com.mochyy.mochymusic.video.data.video.DownloadBatchQuality
import com.mochyy.mochymusic.video.ui.components.shared.ChannelAvatarImage
import com.mochyy.mochymusic.video.ui.components.shared.FlowChoice
import com.mochyy.mochymusic.video.ui.components.shared.FlowChoiceDialog
import com.mochyy.mochymusic.video.ui.components.shared.FlowSwitchRow

private val AvatarSize = 40.dp

@StringRes
internal fun downloadBatchQualityLabel(quality: DownloadBatchQuality): Int =
    when (quality) {
        DownloadBatchQuality.SAME_AS_DOWNLOADS -> R.string.vid_channel_auto_download_quality_same
        DownloadBatchQuality.BEST -> R.string.vid_download_quality_best
        DownloadBatchQuality.Q_2160P -> R.string.vid_quality_2160p_4k
        DownloadBatchQuality.Q_1440P -> R.string.vid_quality_1440p_qhd
        DownloadBatchQuality.Q_1080P -> R.string.vid_quality_1080p_full_hd
        DownloadBatchQuality.Q_720P -> R.string.vid_quality_720p_hd
        DownloadBatchQuality.Q_480P -> R.string.vid_quality_480p
        DownloadBatchQuality.AUDIO_ONLY -> R.string.vid_ui_audio_only
    }

@Composable
internal fun ChannelAutoDownloadQualityDialog(
    selected: DownloadBatchQuality,
    onSelect: (DownloadBatchQuality) -> Unit,
    onDismiss: () -> Unit,
) {
    FlowChoiceDialog(
        title = stringResource(R.string.vid_channel_auto_download_quality),
        options = DownloadBatchQuality.entries.map { FlowChoice(it, stringResource(downloadBatchQualityLabel(it))) },
        selected = selected,
        onSelect = onSelect,
        onDismiss = onDismiss,
    )
}

/** One subscription in the channel list, switched on when its new uploads download. */
@Composable
internal fun ChannelAutoDownloadRow(
    channel: ChannelSubscription,
    checked: Boolean,
    enabled: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    shape: Shape,
) {
    FlowSwitchRow(
        title = channel.channelName,
        checked = checked,
        onCheckedChange = onCheckedChange,
        enabled = enabled,
        shape = shape,
        leadingContent = {
            ChannelAvatarImage(
                url = channel.channelThumbnail,
                contentDescription = null,
                modifier =
                    Modifier
                        .size(AvatarSize)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceVariant),
            )
        },
    )
}
