// DeviceIntegrationSheet.kt

package com.mochyy.mochymusic.ui.screens.devices

import android.text.format.DateUtils
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.link.phone.LiveDevice
import com.mochyy.mochymusic.link.phone.PairedDevice

// settings, the import page and the link's notification all open this: the one screen for every device
const val DeviceIntegrationRoute = "connect"

// opens the screen whenever requests goes up, for the link's notification
@Composable
fun DeviceIntegrationOpener(requests: Int, navController: androidx.navigation.NavController) {
    if (requests <= 0) return
    LaunchedEffect(requests) {
        navController.navigate(DeviceIntegrationRoute) { launchSingleTop = true }
    }
}

@Composable
internal fun statusOf(device: PairedDevice, live: LiveDevice?, steering: Boolean, now: Long): String {
    val synced = device.lastSyncAt.takeIf { it > 0 && device.kind.isTv && device.mirrorLibrary }
        ?.let { DateUtils.getRelativeTimeSpanString(it, now, DateUtils.MINUTE_IN_MILLIS).toString() }
    return when {
        steering && live != null -> stringResource(R.string.devices_status_controlling)
        live != null && synced != null -> stringResource(R.string.tv_link_status_open_synced, synced)
        live != null -> stringResource(R.string.tv_link_status_open)
        device.lastSeenAt > 0 -> stringResource(R.string.tv_link_status_seen, DateUtils.getRelativeTimeSpanString(device.lastSeenAt, now, DateUtils.MINUTE_IN_MILLIS).toString())
        else -> stringResource(R.string.tv_link_status_waiting)
    }
}

