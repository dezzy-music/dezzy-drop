// Adapted from Flow by A-EDev (https://github.com/Flow-Tube/Flow), GPL-3.0
package com.mochyy.mochymusic.video.ui.screens.settings.notifications

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.video.ui.components.shared.FlowChoice
import com.mochyy.mochymusic.video.ui.components.shared.FlowChoiceDialog

private val IntervalOptions =
    listOf(
        15 to R.string.vid_notif_interval_15m,
        30 to R.string.vid_notif_interval_30m,
        60 to R.string.vid_notif_interval_1h,
        120 to R.string.vid_notif_interval_2h,
        180 to R.string.vid_notif_interval_3h,
        360 to R.string.vid_notif_interval_6h,
        720 to R.string.vid_notif_interval_12h,
        1440 to R.string.vid_notif_interval_24h,
    )

/** How often the subscription check runs, as its picker names it. */
@Composable
internal fun subscriptionCheckIntervalLabel(minutes: Int): String =
    IntervalOptions.firstOrNull { it.first == minutes }?.let { stringResource(it.second) }
        ?: stringResource(R.string.vid_duration_minutes_short, minutes)

/** The picker for the one subscription check interval that alerts and automatic downloads share. */
@Composable
internal fun SubscriptionCheckIntervalDialog(
    selected: Int,
    onSelect: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    FlowChoiceDialog(
        title = stringResource(R.string.vid_notif_check_interval_dialog_title),
        description = stringResource(R.string.vid_notif_check_interval_dialog_body),
        options = IntervalOptions.map { (minutes, label) -> FlowChoice(minutes, stringResource(label)) },
        selected = selected,
        onSelect = onSelect,
        onDismiss = onDismiss,
    )
}
