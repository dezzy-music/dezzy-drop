// Adapted from Flow by A-EDev (https://github.com/Flow-Tube/Flow), GPL-3.0
package com.mochyy.mochymusic.video.ui.screens.settings.home

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.video.data.local.DEEP_FLOW_NEVER_EXPIRES_HOURS

/** How long Deep Flow can stay on before it turns itself off. */
internal val DeepFlowDurations = listOf(DEEP_FLOW_NEVER_EXPIRES_HOURS, 1, 2, 4, 6, 8, 12, 24)

@Composable
internal fun deepFlowDurationLabel(hours: Int): String =
    when (hours) {
        DEEP_FLOW_NEVER_EXPIRES_HOURS -> stringResource(R.string.vid_deep_flow_duration_never)
        1 -> stringResource(R.string.vid_deep_flow_duration_1h)
        2 -> stringResource(R.string.vid_deep_flow_duration_2h)
        4 -> stringResource(R.string.vid_deep_flow_duration_4h)
        6 -> stringResource(R.string.vid_deep_flow_duration_6h)
        8 -> stringResource(R.string.vid_deep_flow_duration_8h)
        12 -> stringResource(R.string.vid_deep_flow_duration_12h)
        24 -> stringResource(R.string.vid_deep_flow_duration_24h)
        else -> pluralStringResource(R.plurals.vid_deep_flow_duration_hours, hours, hours)
    }
