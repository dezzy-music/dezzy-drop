// ConnectDeviceScreen.kt: one device and the four things Dezzy Connect can do with it

package com.mochyy.mochymusic.ui.screens.connect

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.SettingsRemote
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.connect.DezzyBackup
import com.mochyy.mochymusic.connect.DezzyConnect
import com.mochyy.mochymusic.connect.DezzyConnectSession
import com.mochyy.mochymusic.ui.screens.listentogether.LtAccent
import com.mochyy.mochymusic.ui.screens.listentogether.LtGlass
import com.mochyy.mochymusic.ui.screens.listentogether.LtIconButton
import com.mochyy.mochymusic.ui.screens.listentogether.ProvideLtAccent
import com.mochyy.mochymusic.ui.screens.listentogether.ltBottomInset
import kotlinx.coroutines.launch

@Composable
fun ConnectDeviceScreen(navController: NavController, deviceId: String) {
    HoldRadarOpen()
    val devices by DezzyConnect.devices.collectAsStateWithLifecycle()
    val members by DezzyConnectSession.members.collectAsStateWithLifecycle()
    val busyId by DezzyConnectSession.busy.collectAsStateWithLifecycle()
    val roomActive by DezzyConnectSession.roomActive.collectAsStateWithLifecycle()
    val hasMusic = rememberHasMusic()
    val device = devices.firstOrNull { it.id == deviceId }
    val cover = connectCoverUrl(device?.now)
    val scope = rememberCoroutineScope()
    var menu by remember { mutableStateOf(false) }
    var syncing by rememberSaveable { mutableStateOf(false) }
    var forgetting by remember { mutableStateOf(false) }
    var wakeProblem by remember { mutableStateOf<String?>(null) }
    val back = { navController.navigateUp(); Unit }

    ProvideLtAccent(cover) {
        Box(Modifier.fillMaxSize()) {
            ConnectBackdrop(cover, vignette = 0.6f)
            if (device == null) {
                // forgotten, or not seen any more
                ConnectTopBar(start = { ConnectBack(back) })
                ConnectTitle(
                    stringResource(R.string.connect_device_gone),
                    modifier = Modifier.align(Alignment.Center).padding(horizontal = 24.dp),
                    size = 34,
                )
                return@Box
            }
            val busy = busyId == device.id
            val now = device.now
            val reachable = device.available
            val hereMusicOnly = hasMusic && !roomActive
            val noReason: String? = when {
                roomActive -> stringResource(R.string.connect_leave_room_reason)
                busy -> stringResource(R.string.connect_busy)
                !reachable -> stringResource(R.string.connect_why_unavailable)
                else -> null
            }
            val canPut = noReason == null && hereMusicOnly
            val canBoth = noReason == null && (hasMusic || now?.playing == true)
            val canGet = noReason == null && now != null
            val canRemote = noReason == null && now != null
            val noMusic = stringResource(R.string.connect_why_nomusic)
            val nothingThere = stringResource(R.string.connect_why_nothing_there)

            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val ratio = deviceArtRatio(device.form)
                    val artW = minOf(maxWidth * 0.74f, 280.dp / ratio)
                    val topSpace = com.mochyy.mochymusic.ui.screens.listentogether.ltTopInset() + 72.dp
                    Box(
                        Modifier.fillMaxWidth().padding(top = topSpace, bottom = 8.dp).drawBehind {
                            val c = Offset(size.width / 2, size.height / 2)
                            for (f in floatArrayOf(0.4f, 0.62f, 0.86f)) {
                                drawCircle(Color.White.copy(alpha = 0.13f), radius = size.width * f, center = c, style = Stroke(1.5f))
                            }
                        },
                        contentAlignment = Alignment.Center,
                    ) {
                        ConnectDeviceArt(device.form, cover, artW, dimmed = !reachable, lit = now?.playing == true)
                    }
                }
                Spacer(Modifier.height(16.dp))
                // the name exactly as the device sent it
                ConnectText(device.name, size = 40.sp, weight = FontWeight.ExtraBold, lineHeight = 42.sp, maxLines = 2)
                val sub = when {
                    now != null && now.artists.isNotBlank() -> stringResource(R.string.connect_sub_playing_by, now.title, now.artists)
                    else -> deviceStatus(device)
                }
                ConnectText(sub, size = 17.sp, color = Color.White.copy(alpha = 0.78f), lineHeight = 23.sp, modifier = Modifier.padding(top = 6.dp))
                ConnectText(deviceTypeName(device.form), size = 13.sp, color = Color.White.copy(alpha = 0.6f), modifier = Modifier.padding(top = 2.dp))

                if (!reachable && device.canWake) {
                    Spacer(Modifier.height(14.dp))
                    ConnectButton(
                        text = if (busy) stringResource(R.string.connect_waking) else stringResource(R.string.connect_wake),
                        onClick = {
                            wakeProblem = null
                            scope.launch { wakeProblem = DezzyConnect.wakeAndOpen(device.id) }
                        },
                        enabled = !busy,
                        filled = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                wakeProblem?.let { ConnectText(it, size = 14.sp, color = Color(0xFFFFB4A8), lineHeight = 19.sp, modifier = Modifier.padding(top = 8.dp)) }

                Spacer(Modifier.height(22.dp))
                Row(Modifier.height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ActionCard(
                        Icons.Rounded.FileUpload, stringResource(R.string.connect_act_put),
                        if (canPut) stringResource(R.string.connect_act_put_sub) else noReason ?: noMusic,
                        enabled = canPut, primary = true, modifier = Modifier.weight(1f).fillMaxHeight(),
                    ) { DezzyConnectSession.moveTo(device.id) }
                    ActionCard(
                        Icons.Rounded.FastForward, stringResource(R.string.connect_act_both),
                        if (canBoth) stringResource(R.string.connect_act_both_sub) else noReason ?: noMusic,
                        enabled = canBoth, modifier = Modifier.weight(1f).fillMaxHeight(),
                    ) {
                        // nothing here but music there: join what plays there instead
                        if (hasMusic) DezzyConnectSession.connectTo(device.id, DezzyConnectSession.Mode.BOTH) else DezzyConnectSession.followDevice(device.id)
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(Modifier.height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ActionCard(
                        Icons.Rounded.FileDownload, stringResource(R.string.connect_act_get),
                        if (canGet) stringResource(R.string.connect_act_get_sub) else noReason ?: nothingThere,
                        enabled = canGet, modifier = Modifier.weight(1f).fillMaxHeight(),
                    ) { DezzyConnectSession.pullFrom(device.id) }
                    ActionCard(
                        Icons.Rounded.SettingsRemote, stringResource(R.string.connect_act_remote),
                        if (canRemote) stringResource(R.string.connect_act_remote_sub) else noReason ?: nothingThere,
                        enabled = canRemote, modifier = Modifier.weight(1f).fillMaxHeight(),
                    ) { DezzyConnectSession.joinRemote(device.id) }
                }
                if (device.kind == "pc") {
                    Spacer(Modifier.height(16.dp))
                    BackupPanel()
                }
                if (syncing) {
                    Spacer(Modifier.height(16.dp))
                    SyncPanel(device.id, members.firstOrNull { it.id == device.id }?.offset ?: 0)
                }
                Spacer(Modifier.height(ltBottomInset() + 22.dp))
            }

            ConnectTopBar(
                start = { ConnectBack(back) },
                end = {
                    Box {
                        LtIconButton(R.drawable.settings, stringResource(R.string.connect_device_options), { menu = true })
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.connect_sync_title)) },
                                onClick = { menu = false; syncing = !syncing },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.connect_forget)) },
                                onClick = { menu = false; forgetting = true },
                            )
                        }
                    }
                },
            )
            ConnectNoticeHost(Modifier.align(Alignment.TopCenter).padding(top = com.mochyy.mochymusic.ui.screens.listentogether.ltTopInset() + 64.dp))

            if (forgetting) {
                AlertDialog(
                    onDismissRequest = { forgetting = false },
                    title = { Text(stringResource(R.string.connect_forget_title, device.name)) },
                    text = { Text(stringResource(R.string.connect_forget_body)) },
                    confirmButton = {
                        TextButton(onClick = {
                            forgetting = false
                            DezzyConnectSession.forget(device.id)
                            navController.navigateUp()
                        }) { Text(stringResource(R.string.connect_forget)) }
                    },
                    dismissButton = { TextButton(onClick = { forgetting = false }) { Text(stringResource(R.string.connect_cancel)) } },
                )
            }
        }
    }
}

@Composable
private fun ActionCard(
    icon: ImageVector,
    title: String,
    sub: String,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    primary: Boolean = false,
    onClick: () -> Unit,
) {
    val on = primary && enabled
    val fg = if (on) Color(0xFF1A0A04) else Color.White
    Column(
        modifier
            .heightIn(min = 112.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(if (on) Color.White else LtGlass)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(icon, null, tint = fg.copy(alpha = if (enabled) 1f else 0.4f), modifier = Modifier.size(26.dp))
        Spacer(Modifier.weight(1f, fill = true).heightIn(min = 6.dp))
        ConnectText(title, size = 17.sp, weight = FontWeight.Bold, color = if (enabled) fg else fg.copy(alpha = 0.5f), lineHeight = 21.sp)
        ConnectText(sub, size = 12.sp, color = fg.copy(alpha = if (enabled) 0.7f else 0.5f), lineHeight = 16.sp)
    }
}

/** the fine adjustment of how early or late this device plays, in ms */
@Composable
private fun SyncPanel(id: String, current: Int) {
    var value by remember(id) { mutableStateOf(current.toFloat()) }
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(LtGlass).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        ConnectText(stringResource(R.string.connect_sync_title), size = 16.sp, weight = FontWeight.Bold)
        ConnectText(stringResource(R.string.connect_sync_hint), size = 13.sp, color = Color.White.copy(alpha = 0.72f), lineHeight = 18.sp)
        Slider(
            value = value,
            onValueChange = { value = it },
            onValueChangeFinished = { DezzyConnectSession.setOffset(id, value.toInt()) },
            valueRange = -500f..500f,
            colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = LtAccent, inactiveTrackColor = Color.White.copy(alpha = 0.2f)),
            modifier = Modifier.heightIn(min = 48.dp),
        )
        ConnectText(stringResource(R.string.connect_ms, value.toInt()), size = 13.sp, color = Color.White.copy(alpha = 0.72f))
    }
}

/** the real state of the automatic copy of this phone on the computer: switch, last copy, copy now */
@Composable
private fun BackupPanel() {
    val context = androidx.compose.ui.platform.LocalContext.current
    val status by DezzyBackup.status.collectAsStateWithLifecycle()
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(LtGlass).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                ConnectText(stringResource(R.string.copia_toggle_title), size = 16.sp, weight = FontWeight.Bold)
                val line = when {
                    !status.enabled -> stringResource(R.string.copia_off)
                    status.running -> stringResource(R.string.copia_running, status.sent, status.total)
                    status.failed -> stringResource(R.string.copia_failed)
                    status.lastAt == 0L -> stringResource(R.string.copia_never)
                    else -> stringResource(
                        R.string.copia_last,
                        android.text.format.DateUtils.getRelativeDateTimeString(
                            context, status.lastAt, android.text.format.DateUtils.MINUTE_IN_MILLIS,
                            android.text.format.DateUtils.WEEK_IN_MILLIS, 0,
                        ).toString(),
                    )
                }
                ConnectText(line, size = 13.sp, color = Color.White.copy(alpha = 0.78f), lineHeight = 18.sp)
                if (status.enabled && status.lastAt != 0L) {
                    ConnectText(
                        stringResource(R.string.copia_counts, status.playlists, status.songs),
                        size = 13.sp,
                        color = Color.White.copy(alpha = 0.6f),
                    )
                }
            }
            androidx.compose.material3.Switch(
                checked = status.enabled,
                onCheckedChange = { DezzyBackup.setEnabled(context, it) },
            )
        }
        if (status.enabled) {
            ConnectButton(
                text = stringResource(R.string.copia_now),
                onClick = { DezzyBackup.syncAll() },
                enabled = !status.running,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}
