// DevicesSheet.kt: the list of devices that is pulled up over the radar, its rows, and the page with the options

package com.mochyy.mochymusic.ui.screens.connect

import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CastConnected
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Laptop
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.SettingsBluetooth
import androidx.compose.material.icons.rounded.SettingsRemote
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.TabletAndroid
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mochyy.mochymusic.LocalPlayerConnection
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.connect.DeviceForm
import com.mochyy.mochymusic.connect.DezzyConnect
import com.mochyy.mochymusic.connect.DezzyConnectSession
import com.mochyy.mochymusic.link.phone.PhoneLinkHost
import com.mochyy.mochymusic.playback.audio.AudioOutputs
import com.mochyy.mochymusic.ui.component.SkeletonRows
import com.mochyy.mochymusic.ui.screens.listentogether.ltBottomInset
import com.mochyy.mochymusic.ui.screens.listentogether.ltTopInset
import com.mochyy.mochymusic.ui.theme.AppThemeState
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/* ---------------- colours and rows ---------------- */

/** the sheet over the radar: solid on the plain themes, letting the person's picture through when there is one */
internal val ConnectSheetColor: Color
    @Composable get() = AppThemeState.palette.menuSurface.copy(alpha = if (rememberWallpaperOn()) 0.82f else 0.97f)

internal val DeviceForm.icon: ImageVector
    get() = when (this) {
        DeviceForm.Desktop -> Icons.Rounded.Computer
        DeviceForm.Laptop -> Icons.Rounded.Laptop
        DeviceForm.Phone -> Icons.Rounded.Smartphone
        DeviceForm.Tablet -> Icons.Rounded.TabletAndroid
        DeviceForm.Tv -> Icons.Rounded.Tv
    }

private val RowShape = RoundedCornerShape(22.dp)
private val Live = Color(0xFF4CC47A)

/** a card row: icon, name, a line under it (with a dot saying if it answers) and something at the end */
@Composable
internal fun HubRow(
    icon: ImageVector,
    title: String,
    detail: String?,
    modifier: Modifier = Modifier,
    dot: Boolean? = null,
    enabled: Boolean = true,
    onClick: (() -> Unit)? = null,
    end: (@Composable () -> Unit)? = null,
) {
    val ink = ConnectInk.copy(alpha = if (enabled) 1f else 0.45f)
    Row(
        modifier
            .fillMaxWidth()
            .clip(RowShape)
            .background(ConnectGlass)
            .then(if (onClick != null) Modifier.clickable(enabled = enabled, role = Role.Button, onClick = onClick) else Modifier)
            .heightIn(min = 60.dp)
            .padding(start = 16.dp, end = 12.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = ink, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            ConnectText(title, size = 15.sp, weight = FontWeight.SemiBold, color = ink, maxLines = 2, lineHeight = 19.sp)
            if (!detail.isNullOrBlank()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (dot != null) {
                        Box(Modifier.size(7.dp).clip(CircleShape).background(if (dot) Live else ink.copy(alpha = 0.4f)))
                        Spacer(Modifier.width(6.dp))
                    }
                    ConnectText(detail, size = 12.sp, color = ink.copy(alpha = ink.alpha * 0.7f), maxLines = 3, lineHeight = 16.sp)
                }
            }
        }
        if (end != null) {
            Spacer(Modifier.width(10.dp))
            end()
        }
    }
}

@Composable
internal fun HubArrow() = Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = ConnectInk.copy(alpha = 0.7f), modifier = Modifier.size(24.dp))

@Composable
internal fun HubPill(text: String, bright: Boolean = false, enabled: Boolean = true, onClick: () -> Unit) {
    Box(
        Modifier
            .heightIn(min = 40.dp)
            .clip(CircleShape)
            .background(if (bright) ConnectSolid else ConnectInk.copy(alpha = 0.16f))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 15.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        ConnectText(
            text, size = 13.sp, weight = FontWeight.SemiBold, maxLines = 1,
            color = (if (bright) ConnectOnSolid else ConnectInk).copy(alpha = if (enabled) 1f else 0.45f),
        )
    }
}

@Composable
internal fun HubSwitch(
    icon: ImageVector,
    title: String,
    detail: String?,
    checked: Boolean,
    enabled: Boolean = true,
    onChange: (Boolean) -> Unit,
) = HubRow(
    icon = icon,
    title = title,
    detail = detail,
    enabled = enabled,
    // the whole row turns it, not just the little switch
    modifier = Modifier.clip(RowShape).toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onChange),
    end = {
        Switch(
            checked = checked,
            onCheckedChange = null,
            enabled = enabled,
            colors = SwitchDefaults.colors(
                checkedTrackColor = ConnectSolid,
                checkedThumbColor = ConnectOnSolid,
                uncheckedTrackColor = ConnectInk.copy(alpha = 0.14f),
                uncheckedThumbColor = ConnectInk.copy(alpha = 0.8f),
                uncheckedBorderColor = Color.Transparent,
            ),
        )
    },
)

@Composable
internal fun HubLabel(text: String) =
    ConnectText(text, Modifier.padding(start = 4.dp, top = 12.dp, bottom = 2.dp), size = 13.sp, weight = FontWeight.SemiBold, color = ConnectInk.copy(alpha = 0.7f))

/** what a list is still looking for, in the shape it will have */
@Composable
internal fun HubSkeleton(count: Int = 1) {
    val ink = ConnectInk
    CompositionLocalProvider(LocalContentColor provides ink) {
        Box(Modifier.fillMaxWidth().clip(RowShape).background(ConnectGlass).padding(vertical = 10.dp)) { SkeletonRows(count = count, color = ink) }
    }
}

/* ---------------- one device in the list ---------------- */

@Composable
internal fun HubDeviceRow(hub: DevicesHub, device: HubDevice, onOpen: () -> Unit) {
    val busy by DezzyConnectSession.busy.collectAsState()
    val scope = rememberCoroutineScope()
    val waiting = device.connect != null && busy == device.connect.id
    val canWake = !device.ready && device.connect?.canWake == true
    HubRow(
        icon = device.form.icon,
        title = device.name,
        detail = hubStatus(hub, device),
        dot = device.ready,
        onClick = onOpen,
        end = when {
            device.active -> {
                { HubPill(stringResource(R.string.devices_controlling_button), bright = true, onClick = onOpen) }
            }
            canWake -> {
                {
                    HubPill(stringResource(if (waiting) R.string.connect_waking else R.string.connect_wake), enabled = !waiting) {
                        // the reason it could not, if any, shows on its own page
                        scope.launch { if (DezzyConnect.wakeAndOpen(device.connect!!.id) != null) onOpen() }
                    }
                }
            }
            device.ready -> {
                // with nothing to send or control yet, its page says what can be done
                { HubPill(stringResource(R.string.devices_control), enabled = !waiting) { if (!hub.control(device)) onOpen() } }
            }
            else -> {
                { HubArrow() }
            }
        },
    )
}

/* ---------------- the sheet ---------------- */

/** how far up the sheet is, 0 resting under the radar to 1 covering it */
@Stable
internal class SheetRaise {
    var value by mutableFloatStateOf(0f)
    private var settling: Job? = null

    fun moveBy(fraction: Float) {
        settling?.cancel()
        value = (value + fraction).coerceIn(0f, 1f)
    }

    fun settle(scope: kotlinx.coroutines.CoroutineScope, up: Boolean) {
        settling?.cancel()
        settling = scope.launch {
            animate(value, if (up) 1f else 0f, animationSpec = spring(stiffness = Spring.StiffnessMediumLow)) { v, _ -> value = v.coerceIn(0f, 1f) }
        }
    }
}

@Composable
internal fun DevicesSheet(
    hub: DevicesHub,
    raise: SheetRaise,
    /** the whole screen, where the top edge goes when it is up, and how much of it shows when it is not */
    screenHeight: Dp,
    top: Dp,
    peek: Dp,
    searching: Boolean,
    /** out of the way while the cover is being dragged */
    hidden: Boolean,
    sessionOffer: String?,
    onSession: () -> Unit,
    onDevice: (HubDevice) -> Unit,
    onAdd: () -> Unit,
    onOptions: () -> Unit,
) {
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val scroll = rememberScrollState()
    val travel = with(density) { (screenHeight - peek - top).toPx() }.coerceAtLeast(1f)
    val away by animateFloatAsState(if (hidden) 1f else 0f, label = "devicesSheetAway")
    val up = raise.value > 0.5f
    BackHandler(enabled = up) { raise.settle(scope, false) }

    // one finger does both: it raises the sheet first, then moves the list, and the other way round going down
    val pull = remember(travel, raise) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (available.y >= 0f || raise.value >= 1f) return Offset.Zero
                raise.moveBy(-available.y / travel)
                return Offset(0f, available.y)
            }

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (available.y <= 0f || source != NestedScrollSource.UserInput) return Offset.Zero
                raise.moveBy(-available.y / travel)
                return Offset(0f, available.y)
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (raise.value <= 0f || raise.value >= 1f) return Velocity.Zero
                raise.settle(scope, if (kotlin.math.abs(available.y) > 500f) available.y < 0f else raise.value > 0.5f)
                return available
            }
        }
    }

    Column(
        Modifier
            .offset {
                val rest = (screenHeight - peek).toPx()
                IntOffset(0, (rest - travel * raise.value + away * peek.toPx()).roundToInt())
            }
            .fillMaxWidth()
            .height(screenHeight - top)
            .clip(RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp))
            .background(ConnectSheetColor)
            .nestedScroll(pull)
            .verticalScroll(scroll)
            .padding(horizontal = 16.dp)
            .padding(bottom = ltBottomInset() + 20.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        val label = stringResource(if (up) R.string.connect_close else R.string.devices_mine)
        Box(
            Modifier.fillMaxWidth().height(28.dp).clickable(onClickLabel = label, role = Role.Button) { raise.settle(scope, !up) },
            contentAlignment = Alignment.Center,
        ) {
            Box(Modifier.size(44.dp, 5.dp).clip(CircleShape).background(ConnectInk.copy(alpha = 0.25f)))
        }
        if (up) {
            HubLabel(stringResource(R.string.devices_mine))
        } else {
            ConnectText(
                stringResource(
                    when {
                        hub.devices.isEmpty() -> R.string.connect_looking_sub
                        hub.hasMusic -> R.string.connect_drag_hint
                        else -> R.string.connect_cover_cd_empty
                    },
                ),
                Modifier.fillMaxWidth(), size = 13.sp, color = ConnectInk.copy(alpha = 0.75f), align = TextAlign.Center, lineHeight = 17.sp,
            )
        }
        if (sessionOffer != null) {
            HubRow(Icons.Rounded.CastConnected, sessionOffer, null, dot = null, onClick = onSession) {
                HubPill(stringResource(R.string.connect_open_session), bright = true, onClick = onSession)
            }
        }
        hub.devices.forEach { device ->
            androidx.compose.runtime.key(device.key) { HubDeviceRow(hub, device) { onDevice(device) } }
        }
        if (hub.devices.isEmpty() && searching) HubSkeleton(2)

        AddBox(full = (hub.link.host.devices.collectAsState().value.size) >= PhoneLinkHost.MaxDevices, onClick = onAdd)

        HubLabel(stringResource(R.string.devices_hub_bluetooth))
        BluetoothRows(hub)

        Spacer(Modifier.height(4.dp))
        HubRow(Icons.Rounded.Tune, stringResource(R.string.devices_options), null, onClick = onOptions) { HubArrow() }
    }
}

/** the dashed box that adds one more; it says so when the phone keeps all it can (computers linked by QR still fit) */
@Composable
private fun AddBox(full: Boolean, onClick: () -> Unit) {
    val edge = ConnectInk.copy(alpha = 0.45f)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RowShape)
            .drawBehind {
                drawRoundRect(
                    edge,
                    cornerRadius = CornerRadius(22.dp.toPx()),
                    style = Stroke(1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 5.dp.toPx()))),
                )
            }
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(Icons.Rounded.Add, null, tint = ConnectInk, modifier = Modifier.size(22.dp))
        ConnectText(stringResource(R.string.devices_add_title), size = 14.sp, weight = FontWeight.SemiBold)
        if (full) ConnectText(stringResource(R.string.devices_full), size = 12.sp, color = ConnectInk.copy(alpha = 0.7f), align = TextAlign.Center, lineHeight = 16.sp)
    }
}

@Composable
private fun BluetoothRows(hub: DevicesHub) {
    val context = LocalContext.current
    val service = LocalPlayerConnection.current?.service
    val outputs by remember(service) { service?.audioOutputs?.devices ?: MutableStateFlow(emptyList()) }.collectAsState()
    outputs.filter { it.kind == AudioOutputs.Kind.BLUETOOTH }.forEach { output ->
        HubRow(
            icon = Icons.Rounded.Headphones,
            title = output.name.ifBlank { stringResource(R.string.ps_device_bluetooth_device) },
            detail = stringResource(R.string.devices_hub_bluetooth_here),
            dot = true,
            onClick = {
                // what plays elsewhere comes back to this phone, which is what they are connected to
                hub.devices.filter { it.active }.forEach(hub::backHere)
                service?.setPreferredAudioDevice(output.id)
            },
        )
    }
    HubRow(
        icon = Icons.Rounded.SettingsBluetooth,
        title = stringResource(R.string.ps_device_pair_new),
        detail = stringResource(R.string.ps_device_opens_bluetooth),
        onClick = { runCatching { context.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } },
    ) { HubArrow() }
}

/* ---------------- options ---------------- */

/** how the link behaves, and with a [device] also what is only about it */
@Composable
internal fun DevicesOptions(
    hub: DevicesHub,
    device: HubDevice?,
    cover: String?,
    onBack: () -> Unit,
    onSync: () -> Unit = {},
    onUnlink: () -> Unit = {},
) {
    BackHandler(onBack = onBack)
    val host = hub.link.host
    val notify by host.notifyShown.collectAsState()
    val menuShown by host.menuShown.collectAsState()
    var stays by remember { mutableStateOf(host.staysReachable) }
    Box(
        Modifier
            .fillMaxSize()
            .background(AppThemeState.palette.page)
            // nothing under this page may be touched through it
            .clickable(interactionSource = null, indication = null) {},
    ) {
        ConnectBackdrop(cover, vignette = 0.75f)
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(top = ltTopInset() + 72.dp, bottom = ltBottomInset() + 22.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ConnectTitle(stringResource(R.string.devices_options), modifier = Modifier.padding(bottom = 8.dp), size = 40)
            HubSwitch(Icons.Rounded.CastConnected, stringResource(R.string.devices_stay_reachable), stringResource(R.string.devices_stay_reachable_detail), stays) {
                host.staysReachable = it
                stays = it
            }
            HubSwitch(
                Icons.AutoMirrored.Rounded.QueueMusic, stringResource(R.string.devices_in_player_menu),
                stringResource(R.string.devices_in_player_menu_detail), menuShown,
            ) { host.showInPlayerMenu = it }
            HubSwitch(Icons.Rounded.Notifications, stringResource(R.string.tv_link_notify), stringResource(R.string.tv_link_notify_detail), notify) { host.notifySync = it }

            val paired = device?.paired
            if (device != null && (paired != null || device.connect != null)) {
                HubLabel(device.name)
                if (paired != null) {
                    HubSwitch(
                        Icons.Rounded.SettingsRemote,
                        stringResource(R.string.devices_remote_control),
                        stringResource(
                            when (device.form) {
                                DeviceForm.Tv -> R.string.devices_remote_control_tv_detail
                                DeviceForm.Desktop, DeviceForm.Laptop -> R.string.devices_remote_control_computer_detail
                                else -> R.string.devices_remote_control_phone_detail
                            },
                        ),
                        paired.remoteControl,
                    ) { on -> host.update(paired.id) { it.copy(remoteControl = on, autoControl = it.autoControl && on) } }
                    if (paired.kind.isTv) {
                        HubSwitch(
                            Icons.Rounded.LibraryMusic, stringResource(R.string.devices_override_library),
                            stringResource(R.string.devices_override_library_detail), paired.mirrorLibrary,
                        ) { on -> host.update(paired.id) { it.copy(mirrorLibrary = on) } }
                    }
                }
                if (device.connect != null) {
                    HubRow(Icons.Rounded.Sync, stringResource(R.string.connect_sync_title), stringResource(R.string.connect_sync_hint), onClick = onSync) { HubArrow() }
                }
                HubRow(Icons.Rounded.Close, stringResource(R.string.tv_unlink), null, onClick = onUnlink)
            }
        }
        ConnectTopBar(start = { ConnectBack(onBack) })
    }
}
