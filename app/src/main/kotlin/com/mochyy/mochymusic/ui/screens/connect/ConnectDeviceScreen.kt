// ConnectDeviceScreen.kt: one device, whatever way it is reached, and what can be done with it

package com.mochyy.mochymusic.ui.screens.connect

import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.mochyy.mochymusic.cast.TvStyle
import com.mochyy.mochymusic.constants.CastTvStyleKey
import com.mochyy.mochymusic.link.DeviceKind
import com.mochyy.mochymusic.link.phone.ComputerFiles
import com.mochyy.mochymusic.link.phone.PairedDevice
import com.mochyy.mochymusic.ui.component.LocalZoomOutOverlayState
import com.mochyy.mochymusic.ui.component.SettingsHighlight
import com.mochyy.mochymusic.ui.component.TopToaster
import com.mochyy.mochymusic.ui.screens.devices.showComputerSongs
import com.mochyy.mochymusic.ui.screens.gesture.TvStylesHighlightKey
import com.mochyy.mochymusic.ui.screens.listentogether.ltTopInset
import com.mochyy.mochymusic.utils.rememberPreference
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONObject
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
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CastConnected
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SettingsRemote
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material3.AlertDialog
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
import com.mochyy.mochymusic.ui.screens.listentogether.ProvideLtAccent
import com.mochyy.mochymusic.ui.screens.listentogether.ltBottomInset
import kotlinx.coroutines.launch

@Composable
fun ConnectDeviceScreen(navController: NavController, deviceId: String) {
    HoldRadarOpen()
    val hub = rememberDevicesHub()
    val members by DezzyConnectSession.members.collectAsStateWithLifecycle()
    val busyId by DezzyConnectSession.busy.collectAsStateWithLifecycle()
    val roomActive by DezzyConnectSession.roomActive.collectAsStateWithLifecycle()
    val hasMusic = hub.hasMusic
    val found = hub.find(deviceId)
    // a tv blinks out of the list for a moment while it connects; its page waits instead of saying it is gone
    var last by remember(deviceId) { mutableStateOf(found) }
    var gone by remember(deviceId) { mutableStateOf(false) }
    LaunchedEffect(found) {
        if (found != null) {
            last = found
            gone = false
        } else {
            delay(8_000)
            gone = true
        }
    }
    val device = found ?: last.takeIf { !gone }
    val selfCover = rememberSelfCover()
    val cover = if (device?.active == true) selfCover else connectCoverUrl(device?.connect?.now)
    val scope = rememberCoroutineScope()
    var options by rememberSaveable { mutableStateOf(false) }
    var syncing by rememberSaveable { mutableStateOf(false) }
    var forgetting by remember { mutableStateOf(false) }
    var wakeProblem by remember { mutableStateOf<String?>(null) }
    val back = { navController.navigateUp(); Unit }

    ProvideLtAccent(cover) {
        Box(Modifier.fillMaxSize()) {
            ConnectBackdrop(cover, vignette = 0.6f)
            if (device == null) {
                ConnectTopBar(start = { ConnectBack(back) })
                // forgotten, or not seen any more
                if (gone) {
                    ConnectTitle(
                        stringResource(R.string.connect_device_gone),
                        modifier = Modifier.align(Alignment.Center).padding(horizontal = 24.dp),
                        size = 34,
                    )
                } else {
                    Box(Modifier.align(Alignment.Center).padding(horizontal = 16.dp)) { HubSkeleton(3) }
                }
                return@Box
            }
            val connect = device.connect
            val paired = device.paired
            val busy = connect != null && busyId == connect.id
            val now = connect?.now
            val ring = ConnectInk.copy(alpha = 0.13f)

            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val ratio = deviceArtRatio(device.form)
                    val artW = minOf(maxWidth * 0.74f, 280.dp / ratio)
                    Box(
                        Modifier.fillMaxWidth().padding(top = ltTopInset() + 72.dp, bottom = 8.dp).drawBehind {
                            val c = Offset(size.width / 2, size.height / 2)
                            for (f in floatArrayOf(0.4f, 0.62f, 0.86f)) {
                                drawCircle(ring, radius = size.width * f, center = c, style = Stroke(1.5f))
                            }
                        },
                        contentAlignment = Alignment.Center,
                    ) {
                        ConnectDeviceArt(device.form, cover, artW, dimmed = !device.ready, lit = device.active || now?.playing == true)
                    }
                }
                Spacer(Modifier.height(2.dp))
                Column(Modifier.padding(bottom = 8.dp)) {
                    // the name exactly as the device sent it
                    ConnectText(device.name, size = 40.sp, weight = FontWeight.ExtraBold, lineHeight = 42.sp, maxLines = 2)
                    if (!device.active && now != null && now.artists.isNotBlank()) {
                        ConnectText(
                            stringResource(R.string.connect_sub_playing_by, now.title, now.artists),
                            size = 17.sp, color = ConnectInk.copy(alpha = 0.78f), lineHeight = 23.sp, modifier = Modifier.padding(top = 6.dp),
                        )
                    } else {
                        ConnectText(hubStatus(hub, device), size = 17.sp, color = ConnectInk.copy(alpha = 0.78f), lineHeight = 23.sp, modifier = Modifier.padding(top = 6.dp))
                    }
                    ConnectText(deviceTypeName(device.form), size = 13.sp, color = ConnectInk.copy(alpha = 0.6f), modifier = Modifier.padding(top = 2.dp))
                }

                if (!device.ready && connect?.canWake == true) {
                    ConnectButton(
                        text = if (busy) stringResource(R.string.connect_waking) else stringResource(R.string.connect_wake),
                        onClick = {
                            wakeProblem = null
                            scope.launch { wakeProblem = DezzyConnect.wakeAndOpen(connect.id) }
                        },
                        enabled = !busy,
                        filled = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                wakeProblem?.let { ConnectText(it, size = 14.sp, color = MaterialTheme.colorScheme.error, lineHeight = 19.sp) }

                if (device.active) {
                    ActiveControls(hub, device, onSession = { navController.navigate(ConnectRoutes.Session) })
                }
                val steering by hub.link.remote.target.collectAsStateWithLifecycle()
                when {
                    connect != null -> ConnectTiles(hub, device, connect, hasMusic, roomActive, busy)
                    paired != null && !device.active -> PairedTiles(hub, device, hasMusic)
                    device.tv != null && !device.active -> ConnectButton(
                        text = stringResource(R.string.connect_act_put),
                        onClick = { hub.put(device) },
                        filled = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                if (device.tv != null) TvStyleRow {
                    SettingsHighlight.pending = TvStylesHighlightKey
                    navController.navigate("customisation_settings")
                }
                if (paired != null) PairedRows(hub, paired)
                if (connect?.kind == "pc") BackupPanel()
                if (syncing && connect != null) SyncPanel(connect.id, members.firstOrNull { it.id == connect.id }?.offset ?: 0)
                if (device.active) {
                    ConnectButton(
                        text = stringResource(R.string.devices_hub_back_here),
                        onClick = { hub.backHere(device) },
                        filled = steering != null || device.tv != null,
                        modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                    )
                }
                Spacer(Modifier.height(ltBottomInset() + 22.dp))
            }

            ConnectTopBar(
                start = { ConnectBack(back) },
                end = { ConnectIconButton(R.drawable.more_horiz, stringResource(R.string.devices_options)) { options = true } },
            )
            if (options) {
                DevicesOptions(
                    hub, device, cover,
                    onBack = { options = false },
                    onSync = { syncing = true; options = false },
                    onUnlink = { forgetting = true },
                )
            }
            ConnectNoticeHost(Modifier.align(Alignment.TopCenter).padding(top = ltTopInset() + 64.dp))

            if (forgetting) {
                AlertDialog(
                    onDismissRequest = { forgetting = false },
                    title = { Text(stringResource(R.string.devices_unlink_question, device.name)) },
                    text = if (connect != null) { { Text(stringResource(R.string.connect_forget_body)) } } else null,
                    confirmButton = {
                        TextButton(onClick = {
                            forgetting = false
                            // the same device can be linked in both ways: unlinking it undoes both
                            if (paired != null) {
                                if (hub.link.remote.isSteering(paired.id)) hub.link.remote.stop()
                                hub.link.host.unlink(paired.id)
                            }
                            if (connect != null) DezzyConnectSession.forget(connect.id)
                            navController.navigateUp()
                        }) { Text(stringResource(R.string.tv_unlink)) }
                    },
                    dismissButton = { TextButton(onClick = { forgetting = false }) { Text(stringResource(R.string.connect_cancel)) } },
                )
            }
        }
    }
}

/** the four things Dezzy Connect can do with another Dezzy, each saying why when it can't */
@Composable
private fun ConnectTiles(hub: DevicesHub, device: HubDevice, connect: DezzyConnect.Device, hasMusic: Boolean, roomActive: Boolean, busy: Boolean) {
    val now = connect.now
    val noReason: String? = when {
        roomActive -> stringResource(R.string.connect_leave_room_reason)
        busy -> stringResource(R.string.connect_busy)
        !connect.available -> stringResource(R.string.connect_why_unavailable)
        else -> null
    }
    val canPut = noReason == null && hasMusic && !device.active
    val canBoth = noReason == null && (hasMusic || now?.playing == true)
    val canGet = noReason == null && now != null
    val canRemote = noReason == null && now != null
    val noMusic = stringResource(R.string.connect_why_nomusic)
    val nothingThere = stringResource(R.string.connect_why_nothing_there)
    Row(Modifier.height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ActionCard(
            Icons.Rounded.FileUpload, stringResource(R.string.connect_act_put),
            when {
                canPut -> stringResource(R.string.connect_act_put_sub)
                noReason != null -> noReason
                device.active -> stringResource(R.string.devices_hub_here)
                else -> noMusic
            },
            enabled = canPut, primary = true, modifier = Modifier.weight(1f).fillMaxHeight(),
        ) { hub.put(device) }
        ActionCard(
            Icons.Rounded.FastForward, stringResource(R.string.connect_act_both),
            if (canBoth) stringResource(R.string.connect_act_both_sub) else noReason ?: noMusic,
            enabled = canBoth, modifier = Modifier.weight(1f).fillMaxHeight(),
        ) {
            // nothing here but music there: join what plays there instead
            if (hasMusic) DezzyConnectSession.connectTo(connect.id, DezzyConnectSession.Mode.BOTH) else DezzyConnectSession.followDevice(connect.id)
        }
    }
    Row(Modifier.height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ActionCard(
            Icons.Rounded.FileDownload, stringResource(R.string.connect_act_get),
            if (canGet) stringResource(R.string.connect_act_get_sub) else noReason ?: nothingThere,
            enabled = canGet, modifier = Modifier.weight(1f).fillMaxHeight(),
        ) { DezzyConnectSession.pullFrom(connect.id) }
        ActionCard(
            Icons.Rounded.SettingsRemote, stringResource(R.string.connect_act_remote),
            if (canRemote) stringResource(R.string.connect_act_remote_sub) else noReason ?: nothingThere,
            enabled = canRemote, modifier = Modifier.weight(1f).fillMaxHeight(),
        ) { DezzyConnectSession.joinRemote(connect.id) }
    }
}

/** a device paired by code takes the music or is controlled; it can't play in time with this phone, so that isn't offered */
@Composable
private fun PairedTiles(hub: DevicesHub, device: HubDevice, hasMusic: Boolean) {
    val paired = device.paired ?: return
    val able = device.pairedLive && paired.remoteControl
    val reason = stringResource(if (device.pairedLive) R.string.devices_hub_remote_off else R.string.connect_why_unavailable)
    Row(Modifier.height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ActionCard(
            Icons.Rounded.FileUpload, stringResource(R.string.connect_act_put),
            when {
                !able -> reason
                hasMusic -> stringResource(R.string.connect_act_put_sub)
                else -> stringResource(R.string.connect_why_nomusic)
            },
            enabled = able && hasMusic, primary = true, modifier = Modifier.weight(1f).fillMaxHeight(),
        ) { hub.put(device) }
        ActionCard(
            Icons.Rounded.SettingsRemote, stringResource(R.string.connect_act_remote),
            if (able) stringResource(R.string.connect_act_remote_sub) else reason,
            enabled = able, modifier = Modifier.weight(1f).fillMaxHeight(),
        ) { hub.steerOnly(device) }
    }
}

/** what only a device paired by code has: taking control by itself, a computer's songs, and a tv's downloads and library */
@Composable
private fun PairedRows(hub: DevicesHub, paired: PairedDevice) {
    val host = hub.link.host
    val sheets = LocalZoomOutOverlayState.current
    HubSwitch(
        Icons.Rounded.Bolt, stringResource(R.string.devices_auto_control), stringResource(R.string.devices_auto_control_detail),
        checked = paired.autoControl && paired.remoteControl, enabled = paired.remoteControl,
    ) { on -> host.update(paired.id) { it.copy(autoControl = on) } }
    if (paired.kind == DeviceKind.Desktop) {
        val shared by ComputerFiles.songs.collectAsStateWithLifecycle()
        val count = remember(shared, paired.id) { shared.values.count { it.deviceId == paired.id } }
        HubRow(
            Icons.Rounded.LibraryMusic, stringResource(R.string.computer_songs_title, paired.name), count.toString(),
            onClick = { sheets.showComputerSongs(paired.id, paired.name) },
        ) { HubArrow() }
    }
    if (paired.kind.isTv) {
        HubSwitch(
            Icons.Rounded.Smartphone, stringResource(R.string.devices_stream_local), stringResource(R.string.devices_stream_local_detail),
            checked = paired.streamLocal,
        ) { on -> host.update(paired.id) { it.copy(streamLocal = on) } }
        if (paired.mirrorLibrary) {
            val context = LocalContext.current
            val scope = rememberCoroutineScope()
            HubRow(Icons.Rounded.Sync, stringResource(R.string.devices_sync_now), null, onClick = {
                scope.launch {
                    val asked = host.liveDevice(paired.id)?.let { host.tell(it, "/control", JSONObject().put("action", "sync")) }
                    if (asked != null) {
                        TopToaster.show(context.getString(R.string.devices_sync_asked, paired.name), iconRes = R.drawable.sync)
                    } else {
                        TopToaster.error(context.getString(R.string.tv_menu_unreachable, paired.name))
                    }
                }
            })
        }
    }
}

@Composable
private fun TvStyleRow(onOpen: () -> Unit) {
    val chosen by rememberPreference(CastTvStyleKey, TvStyle.COVER.name)
    val name = when (TvStyle.of(chosen)) {
        TvStyle.LYRICS -> R.string.tvc_style_lyrics
        TvStyle.COVER -> R.string.tvc_style_cover
        TvStyle.POLAROID -> R.string.tvc_style_polaroid
        TvStyle.VIDEO -> R.string.tvc_style_video
        TvStyle.RING -> R.string.tv_style_ring
        TvStyle.PULSE -> R.string.tv_style_pulse
    }
    HubRow(Icons.Rounded.Tv, stringResource(R.string.tvc_tv_style), stringResource(name), onClick = onOpen) { HubArrow() }
}

/** the buttons and the volume of whatever plays on the device now */
@Composable
private fun ActiveControls(hub: DevicesHub, device: HubDevice, onSession: () -> Unit) {
    val remote = hub.link.remote
    val target by remote.target.collectAsStateWithLifecycle()
    val cast = hub.cast
    val castName by remember(cast) { cast?.castDeviceName ?: MutableStateFlow(null) }.collectAsStateWithLifecycle()
    when {
        target != null && target?.id == device.paired?.id -> {
            val now by remote.now.collectAsStateWithLifecycle()
            ControlsCard(now?.playing == true, { remote.previous() }, { remote.toggle() }, { remote.next() }, now?.volume, { remote.setVolume(it) })
        }
        cast != null && castName == device.name -> {
            val playing by cast.castIsPlaying.collectAsStateWithLifecycle()
            val volume by cast.castVolume.collectAsStateWithLifecycle()
            val canVolume by cast.canControlVolume.collectAsStateWithLifecycle()
            val steps by cast.isRelativeVolume.collectAsStateWithLifecycle()
            ControlsCard(
                playing, { cast.skipToPrevious() }, { if (playing) cast.pause() else cast.play() }, { cast.skipToNext() },
                volume.takeIf { canVolume && !steps }, { cast.setVolume(it) },
                onStep = if (steps) cast::volumeStep else null,
            )
        }
        // Dezzy Connect has a page of its own, with everyone in the session
        else -> HubRow(
            Icons.Rounded.CastConnected, DezzyConnectSession.describe() ?: stringResource(R.string.devices_hub_here), null, onClick = onSession,
        ) { HubPill(stringResource(R.string.connect_open_session), bright = true, onClick = onSession) }
    }
}

@Composable
private fun ControlsCard(
    playing: Boolean,
    onPrevious: () -> Unit,
    onToggle: () -> Unit,
    onNext: () -> Unit,
    volume: Float?,
    onVolume: (Float) -> Unit,
    /** a roku only knows louder and quieter */
    onStep: ((Boolean) -> Unit)? = null,
) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(ConnectGlass).padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(22.dp)) {
            IconButton(onPrevious) { Icon(Icons.Rounded.SkipPrevious, stringResource(R.string.previous), tint = ConnectInk, modifier = Modifier.size(32.dp)) }
            Box(
                Modifier.size(60.dp).clip(CircleShape).background(ConnectSolid).clickable(role = Role.Button, onClick = onToggle),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    stringResource(if (playing) R.string.pause else R.string.play),
                    tint = ConnectOnSolid, modifier = Modifier.size(32.dp),
                )
            }
            IconButton(onNext) { Icon(Icons.Rounded.SkipNext, stringResource(R.string.next), tint = ConnectInk, modifier = Modifier.size(32.dp)) }
        }
        val label = stringResource(R.string.tvc_volume)
        if (volume != null) {
            // the finger leads while it is down, the device's own answer after that
            var held by remember { mutableStateOf<Float?>(null) }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 6.dp)) {
                Icon(painterResource(R.drawable.volume_down), null, tint = ConnectInk.copy(alpha = 0.7f), modifier = Modifier.size(20.dp))
                Slider(
                    value = (held ?: volume).coerceIn(0f, 1f),
                    onValueChange = { held = it; onVolume(it) },
                    onValueChangeFinished = { held = null },
                    colors = SliderDefaults.colors(thumbColor = ConnectInk, activeTrackColor = ConnectInk, inactiveTrackColor = ConnectInk.copy(alpha = 0.2f)),
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp).semantics { contentDescription = label },
                )
                Icon(painterResource(R.drawable.volume_up), null, tint = ConnectInk.copy(alpha = 0.7f), modifier = Modifier.size(20.dp))
            }
        } else if (onStep != null) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(top = 10.dp)) {
                ConnectText(label, Modifier.weight(1f), size = 14.sp)
                IconButton({ onStep(false) }) { Icon(painterResource(R.drawable.volume_down), "$label −", tint = ConnectInk) }
                IconButton({ onStep(true) }) { Icon(painterResource(R.drawable.volume_up), "$label +", tint = ConnectInk) }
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
    val fg = if (on) ConnectOnSolid else ConnectInk
    Column(
        modifier
            .heightIn(min = 112.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(if (on) ConnectSolid else ConnectGlass)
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
        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(ConnectGlass).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        ConnectText(stringResource(R.string.connect_sync_title), size = 16.sp, weight = FontWeight.Bold)
        ConnectText(stringResource(R.string.connect_sync_hint), size = 13.sp, color = ConnectInk.copy(alpha = 0.72f), lineHeight = 18.sp)
        Slider(
            value = value,
            onValueChange = { value = it },
            onValueChangeFinished = { DezzyConnectSession.setOffset(id, value.toInt()) },
            valueRange = -500f..500f,
            colors = SliderDefaults.colors(thumbColor = ConnectInk, activeTrackColor = LtAccent, inactiveTrackColor = ConnectInk.copy(alpha = 0.2f)),
            modifier = Modifier.heightIn(min = 48.dp),
        )
        ConnectText(stringResource(R.string.connect_ms, value.toInt()), size = 13.sp, color = ConnectInk.copy(alpha = 0.72f))
    }
}

/** the real state of the automatic copy of this phone on the computer: switch, last copy, copy now */
@Composable
private fun BackupPanel() {
    val context = androidx.compose.ui.platform.LocalContext.current
    val status by DezzyBackup.status.collectAsStateWithLifecycle()
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(ConnectGlass).padding(16.dp),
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
                ConnectText(line, size = 13.sp, color = ConnectInk.copy(alpha = 0.78f), lineHeight = 18.sp)
                if (status.enabled && status.lastAt != 0L) {
                    ConnectText(
                        stringResource(R.string.copia_counts, status.playlists, status.songs),
                        size = 13.sp,
                        color = ConnectInk.copy(alpha = 0.6f),
                    )
                }
            }
            androidx.compose.material3.Switch(
                checked = status.enabled,
                onCheckedChange = { DezzyBackup.setEnabled(context, it) },
                colors = androidx.compose.material3.SwitchDefaults.colors(checkedTrackColor = ConnectSolid, checkedThumbColor = ConnectOnSolid),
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
