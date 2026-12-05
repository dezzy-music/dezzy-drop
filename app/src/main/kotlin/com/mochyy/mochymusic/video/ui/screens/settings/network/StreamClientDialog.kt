// Adapted from Flow by A-EDev (https://github.com/Flow-Tube/Flow), GPL-3.0
package com.mochyy.mochymusic.video.ui.screens.settings.network

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.video.data.local.StreamClient
import com.mochyy.mochymusic.video.ui.components.shared.FlowChoice
import com.mochyy.mochymusic.video.ui.components.shared.FlowChoiceDialog

@get:StringRes
internal val StreamClient.label: Int
    get() =
        when (this) {
            StreamClient.AUTOMATIC -> R.string.vid_stream_client_automatic
            StreamClient.VISIONOS -> R.string.vid_stream_client_visionos
            StreamClient.VISIONOS_EXPERIMENTAL -> R.string.vid_stream_client_visionos_experimental
            StreamClient.MOBILE_WEB -> R.string.vid_stream_client_mobile_web
            StreamClient.WEB -> R.string.vid_stream_client_web
            StreamClient.TV -> R.string.vid_stream_client_tv
            StreamClient.TV_SIMPLY -> R.string.vid_stream_client_tv_simply
            StreamClient.ANDROID_VR -> R.string.vid_stream_client_android_vr
        }

@get:StringRes
private val StreamClient.description: Int
    get() =
        when (this) {
            StreamClient.AUTOMATIC -> R.string.vid_stream_client_automatic_desc
            StreamClient.VISIONOS -> R.string.vid_stream_client_visionos_desc
            StreamClient.VISIONOS_EXPERIMENTAL -> R.string.vid_stream_client_visionos_experimental_desc
            StreamClient.MOBILE_WEB -> R.string.vid_stream_client_mobile_web_desc
            StreamClient.WEB -> R.string.vid_stream_client_web_desc
            StreamClient.TV -> R.string.vid_stream_client_tv_desc
            StreamClient.TV_SIMPLY -> R.string.vid_stream_client_tv_simply_desc
            StreamClient.ANDROID_VR -> R.string.vid_stream_client_android_vr_desc
        }

/** The client the video ladder asks first (#2235). */
@Composable
internal fun StreamClientDialog(
    selected: StreamClient,
    onSelect: (StreamClient) -> Unit,
    onDismiss: () -> Unit,
) {
    FlowChoiceDialog(
        title = stringResource(R.string.vid_settings_stream_client),
        description = stringResource(R.string.vid_settings_stream_client_dialog_body),
        options = StreamClient.entries.map { FlowChoice(it, stringResource(it.label), stringResource(it.description)) },
        selected = selected,
        onSelect = onSelect,
        onDismiss = onDismiss,
    )
}
