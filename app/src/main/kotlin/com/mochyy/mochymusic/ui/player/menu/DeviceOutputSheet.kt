// DeviceOutputSheet.kt

package com.mochyy.mochymusic.ui.player.menu

import android.media.AudioManager
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoMode
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material.icons.rounded.CastConnected
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.SettingsBluetooth
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mochyy.mochymusic.LocalPlayerConnection
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.cast.TvStyle
import com.mochyy.mochymusic.constants.CastTvStyleKey
import com.mochyy.mochymusic.constants.UsbPassthroughKey
import com.mochyy.mochymusic.link.DeviceKind
import com.mochyy.mochymusic.playback.CastConnectionHandler
import com.mochyy.mochymusic.ui.screens.devices.DevicesLink
import com.mochyy.mochymusic.ui.screens.devices.icon
import kotlinx.coroutines.delay
import androidx.compose.runtime.produceState
import androidx.compose.foundation.layout.widthIn
import com.mochyy.mochymusic.playback.audio.AudioOutputs
import com.mochyy.mochymusic.ui.component.RemoteFocus
import com.mochyy.mochymusic.ui.component.SheetIcon
import com.mochyy.mochymusic.ui.theme.CircleShape
import com.mochyy.mochymusic.ui.theme.RoundedCornerShape
import androidx.datastore.preferences.core.edit
import com.mochyy.mochymusic.utils.dataStore
import com.mochyy.mochymusic.utils.rememberPreference
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import com.mochyy.mochymusic.ui.component.sheetHandleRoom
import com.mochyy.mochymusic.ui.screens.devices.rememberDevicesLink

/** "change playback": the volumes, then every output and paired device; picking one moves the song there, cast receivers and steered devices play it themselves */
@Composable
fun DeviceOutputSheet(
    onDismiss: () -> Unit,
    onOpenConnect: (() -> Unit)? = null,
    // opens the customisation page at the TV section; the "TV style" row only shows when this is given
    onOpenTvStyle: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val playerConnection = LocalPlayerConnection.current
    val service = playerConnection?.service
    val audioManager =
        remember {
            context.getSystemService(android.content.Context.AUDIO_SERVICE) as AudioManager
        }
    val maxVolume =
        remember {
            audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        }

    val deviceVolume =
        remember {
            mutableFloatStateOf(
                audioManager.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / maxVolume,
            )
        }
    // the service's saved volume, not the player's: every song change set the player back to it
    val musicVolume by remember(service) { service?.playerVolume ?: MutableStateFlow(1f) }.collectAsState()

    val devices by remember { service?.audioOutputs?.devices ?: MutableStateFlow(emptyList()) }.collectAsState()
    val cast = service?.castConnectionHandler
    val castTargets by remember { cast?.targets ?: MutableStateFlow(emptyList()) }.collectAsState()
    val castingTo by remember { cast?.castDeviceName ?: MutableStateFlow(null) }.collectAsState()
    val isCasting by remember { cast?.isCasting ?: MutableStateFlow(false) }.collectAsState()
    val isConnecting by remember { cast?.isConnecting ?: MutableStateFlow(false) }.collectAsState()
    val isReconnecting by remember { cast?.isReconnecting ?: MutableStateFlow(false) }.collectAsState()
    val castFailed by remember { cast?.castFailed ?: MutableStateFlow(false) }.collectAsState()
    // the receiver tapped last, so its row can say it's connecting (a tv launching its player takes a few seconds)
    var tappedTarget by remember { mutableStateOf<String?>(null) }
    val (passthrough) = rememberPreference(UsbPassthroughKey, false)
    val anyChosen = devices.any { it.isChosen }
    // larping, whatever is really playing turns into the level's dac, fed straight from mochy
    val larp =
        com.mochyy.mochymusic.ui.player
            .rememberLarpMode()
    val larping = larp != null
    val larpName =
        larp
            ?.let {
                androidx.compose.ui.res
                    .stringResource(it.dac)
            }.orEmpty()
    val larpDetail =
        larp
            ?.let {
                com.mochyy.mochymusic.ui.player
                    .larpDacDetail(it)
            }.orEmpty()

    // a device this phone steers plays the song now, so its volume is the one that matters and picking an output here takes the song back
    val link = rememberDevicesLink()
    val steering by link.remote.target.collectAsState()
    val linkOutputs = rememberLinkOutputs(link)
    val steeringId = steering?.id
    val playingHere = steeringId == null && !isCasting

    // receivers are only looked for while this is open: discovery keeps the wifi radio busy
    DisposableEffect(cast) {
        cast?.startDiscovery()
        onDispose { cast?.stopDiscovery() }
    }

    // what "this phone" does from a tv or another Dezzy: the song carries on here, from the same second
    val backToPhone: () -> Unit = {
        if (isCasting) cast?.disconnect(keepPlaying = true)
        if (steeringId != null) link.remote.stop()
        service?.setPreferredAudioDevice(null)
    }
    val connected = steeringId != null || isCasting
    val tvScreens by remember { cast?.tvScreens ?: MutableStateFlow(false) }.collectAsState()
    val (tvStyleName) = rememberPreference(CastTvStyleKey, TvStyle.COVER.name)

    // the other places to play: the receiver or Dezzy already playing is the card above, so it isn't repeated here
    val networkRows: @Composable () -> Unit = {
        linkOutputs.filter { it.id != steeringId }.forEach { device -> LinkOutputRow(link, device, steered = false, cast = cast) }
        castTargets.filter { it.name != castingTo }.forEach { target ->
            val connecting = isConnecting && tappedTarget == target.id
            DeviceRow(
                label = target.name,
                detail =
                    if (connecting) {
                        stringResource(R.string.cast_connecting)
                    } else {
                        target.detail
                            ?: stringResource(R.string.ps_device_cast)
                    },
                icon = if (target.id.startsWith("roku:")) Icons.Rounded.Tv else Icons.Rounded.Cast,
                onClick = {
                    tappedTarget = target.id
                    if (steeringId != null) link.remote.stop()
                    cast?.connectTo(target.id)
                },
            )
        }
    }
    val hasNetworkRows = linkOutputs.any { it.id != steeringId } || castTargets.any { it.name != castingTo }

    MenuSheetSurface(onDismiss = onDismiss, halfDetent = 0.92f, fullDetent = 0.92f) { _ ->
        Column(
            modifier =
                Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(top = sheetHandleRoom())
                    .padding(horizontal = 20.dp)
                    .padding(top = 10.dp, bottom = 28.dp),
        ) {
            SectionLabel(stringResource(R.string.menu_change_output))
            DevicesStageFor(
                link = link,
                cast = cast,
                steeringId = steeringId,
                steeringName = steering?.name,
                steeringKind = steering?.kind,
                linkOutputs = linkOutputs,
                castTargets = castTargets,
                castingTo = castingTo,
                isCasting = isCasting,
                connecting = isConnecting || isReconnecting,
                phoneActive = playingHere && !devices.any { it.isChosen && it.kind != AudioOutputs.Kind.PHONE },
                audio = devices.filter { it.kind != AudioOutputs.Kind.PHONE }.map { it to deviceLabel(it) },
                playingHere = playingHere,
                backToPhone = backToPhone,
                onPickAudio = { device ->
                    if (isCasting) cast?.disconnect(keepPlaying = true)
                    if (steeringId != null) link.remote.stop()
                    service?.setPreferredAudioDevice(device.id)
                },
                onTappedTarget = { tappedTarget = it },
                cover = playerConnection?.mediaMetadata?.collectAsState()?.value,
            )

            if (steeringId != null) {
                SteeredControl(link = link, name = steering?.name.orEmpty(), kind = steering?.kind)
            } else if (isCasting && cast != null) {
                CastControl(
                    cast = cast,
                    name = castingTo ?: stringResource(R.string.ps_device_cast_device),
                    status =
                        when (castStatusKind(isReconnecting = isReconnecting, isConnecting = isConnecting, castFailed = castFailed)) {
                            CastStatusKind.RECONNECTING -> stringResource(R.string.cast_reconnecting, castingTo.orEmpty())
                            CastStatusKind.CONNECTING -> stringResource(R.string.cast_connecting)
                            CastStatusKind.FAILED -> stringResource(
                                R.string.cast_tv_external_failed,
                                castingTo ?: stringResource(R.string.ps_device_cast_device),
                            )
                            CastStatusKind.PLAYING -> stringResource(R.string.tvc_playing_here_now)
                        },
                )
                if (tvScreens && onOpenTvStyle != null) {
                    Spacer(modifier = Modifier.height(10.dp))
                    val style = TvStyle.of(tvStyleName)
                    val styleName =
                        stringResource(
                            when (style) {
                                TvStyle.LYRICS -> R.string.tvc_style_lyrics
                                TvStyle.COVER -> R.string.tvc_style_cover
                                TvStyle.POLAROID -> R.string.tvc_style_polaroid
                                TvStyle.VIDEO -> R.string.tvc_style_video
                                TvStyle.RING -> R.string.tv_style_ring
                                TvStyle.PULSE -> R.string.tv_style_pulse
                            },
                        )
                    TvStyleRow(
                        summary = styleName,
                        onClick = {
                            onDismiss()
                            onOpenTvStyle()
                        },
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    val quickContext = androidx.compose.ui.platform.LocalContext.current
                    val quickScope = androidx.compose.runtime.rememberCoroutineScope()
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        TvStyle.choices.forEach { option ->
                            val isSelected = if (style == TvStyle.LYRICS) option == TvStyle.COVER else style == option
                            val optionLabel = stringResource(
                                when (option) {
                                    TvStyle.COVER -> R.string.tvc_style_cover
                                    TvStyle.POLAROID -> R.string.tvc_style_polaroid
                                    TvStyle.RING -> R.string.tv_style_ring
                                    TvStyle.PULSE -> R.string.tv_style_pulse
                                    TvStyle.LYRICS -> R.string.tvc_style_lyrics
                                    TvStyle.VIDEO -> R.string.tvc_style_video
                                },
                            )
                            androidx.compose.material3.FilterChip(
                                selected = isSelected,
                                onClick = {
                                    quickScope.launch {
                                        quickContext.dataStore.edit { it[CastTvStyleKey] = option.name }
                                    }
                                },
                                label = { Text(optionLabel, maxLines = 1, fontSize = 11.sp) },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            } else {
                VolumeCard(
                    icon = R.drawable.volume_up,
                    title = android.os.Build.MODEL ?: stringResource(R.string.ps_device_this_device),
                    value = deviceVolume.floatValue,
                    onValueChange = { next ->
                        deviceVolume.floatValue = next
                        audioManager.setStreamVolume(
                            AudioManager.STREAM_MUSIC,
                            (next * maxVolume).toInt(),
                            0,
                        )
                    },
                )

                Spacer(modifier = Modifier.height(10.dp))

                VolumeCard(
                    icon = R.drawable.music_note,
                    title = stringResource(R.string.ps_device_music_volume),
                    value = musicVolume,
                    onValueChange = { next -> service?.playerVolume?.value = next },
                )
            }

            Spacer(modifier = Modifier.height(22.dp))

            if (connected) {
                SectionLabel(stringResource(R.string.tvc_switch_to))
                Column(modifier = Modifier.animateContentSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    DeviceRow(
                        label = stringResource(R.string.ps_device_this_phone),
                        detail = stringResource(R.string.tvc_this_phone_detail),
                        icon = Icons.Rounded.Smartphone,
                        onClick = backToPhone,
                    )
                    networkRows()
                }
            } else {
                SectionLabel(stringResource(R.string.ps_device_play_on))

                Column(modifier = Modifier.animateContentSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    DeviceRow(
                        label = stringResource(R.string.ps_device_automatic),
                        detail = stringResource(R.string.ps_device_automatic_desc),
                        icon = Icons.Rounded.AutoMode,
                        selected = !anyChosen && playingHere,
                        onClick = backToPhone,
                    )
                    devices.forEach { device ->
                        val larpRow = larping && device.isActive && !isCasting
                        DeviceRow(
                            label = if (larpRow) larpName else deviceLabel(device),
                            detail = if (larpRow) larpDetail else deviceDetail(device, passthrough),
                            icon = if (larpRow) AudioOutputs.Kind.USB.icon() else device.kind.icon(),
                            selected = device.isChosen && playingHere,
                            playing = device.isActive && playingHere,
                            onClick = {
                                if (isCasting) cast?.disconnect(keepPlaying = true)
                                if (steeringId != null) link.remote.stop()
                                service?.setPreferredAudioDevice(device.id)
                            },
                        )
                    }
                }

                if (hasNetworkRows) {
                    Spacer(modifier = Modifier.height(22.dp))
                    SectionLabel(stringResource(R.string.ps_device_other_devices))
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { networkRows() }
                }
            }

            // Dezzy Connect: the radar for the other phones and computers running Dezzy on this wi-fi
            if (onOpenConnect != null) {
                Spacer(modifier = Modifier.height(8.dp))
                DeviceRow(
                    label = stringResource(R.string.connect_title),
                    detail = stringResource(R.string.connect_sheet_detail),
                    icon = Icons.Rounded.Devices,
                    onClick = {
                        onDismiss()
                        onOpenConnect()
                    },
                )
            }

            Spacer(modifier = Modifier.height(8.dp))
            DeviceRow(
                label = stringResource(R.string.ps_device_pair_new),
                detail = stringResource(R.string.ps_device_opens_bluetooth),
                icon = Icons.Rounded.SettingsBluetooth,
                onClick = {
                    runCatching {
                        context.startActivity(
                            android.content
                                .Intent(android.provider.Settings.ACTION_BLUETOOTH_SETTINGS)
                                .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK),
                        )
                    }
                },
            )
        }
    }
}

internal enum class CastStatusKind { RECONNECTING, CONNECTING, FAILED, PLAYING }

internal fun castStatusKind(
    isReconnecting: Boolean,
    isConnecting: Boolean,
    castFailed: Boolean,
): CastStatusKind = when {
    isReconnecting -> CastStatusKind.RECONNECTING
    isConnecting -> CastStatusKind.CONNECTING
    castFailed -> CastStatusKind.FAILED
    else -> CastStatusKind.PLAYING
}

/** The control card for a tv this phone casts to: what it plays comes from the handler, and so do the buttons. */
@Composable
private fun CastControl(cast: CastConnectionHandler, name: String, status: String) {
    val now by cast.castNow.collectAsState()
    val position by cast.castPosition.collectAsState()
    val duration by cast.castDuration.collectAsState()
    val playing by cast.castIsPlaying.collectAsState()
    val volume by cast.castVolume.collectAsState()
    val canControlVolume by cast.canControlVolume.collectAsState()
    val isRelativeVolume by cast.isRelativeVolume.collectAsState()
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    TvControlCard(
        deviceIcon = Icons.Rounded.Tv,
        name = name,
        status = status,
        onDisconnect = { cast.disconnect(keepPlaying = cast.newCastEngineEnabled) },
        title = now?.title,
        subtitle = now?.subtitle,
        artworkUrl = now?.artworkUrl,
        playing = playing,
        positionMs = position,
        durationMs = duration,
        live = now?.live == true,
        canSkip = now?.canSkip != false,
        onPrevious = { cast.skipToPrevious() },
        onToggle = { if (playing) cast.pause() else cast.play() },
        onNext = { cast.skipToNext() },
        onSeek = { cast.seekTo(it) },
        volume = if (canControlVolume && !isRelativeVolume) volume else null,
        onVolume = { cast.setVolume(it) },
    )
    if (isRelativeVolume) {
        Spacer(modifier = Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            androidx.compose.material3.FilledTonalButton(
                onClick = {
                    haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                    cast.volumeStep(up = false)
                },
                modifier = Modifier.weight(1f),
            ) {
                Text(stringResource(R.string.cast_volume_down), maxLines = 1, fontSize = 12.sp)
            }
            androidx.compose.material3.FilledTonalButton(
                onClick = {
                    haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                    cast.toggleMute()
                },
                modifier = Modifier.weight(1f),
            ) {
                Text(stringResource(R.string.cast_mute), maxLines = 1, fontSize = 12.sp)
            }
            androidx.compose.material3.FilledTonalButton(
                onClick = {
                    haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                    cast.volumeStep(up = true)
                },
                modifier = Modifier.weight(1f),
            ) {
                Text(stringResource(R.string.cast_volume_up), maxLines = 1, fontSize = 12.sp)
            }
        }
    }
}

/**
 * The control card for a Dezzy this phone steers. It only offers what that device answers: the bar needs a duration, and the volume
 * needs the device to report one (an older Dezzy doesn't).
 */
@Composable
private fun SteeredControl(link: DevicesLink, name: String, kind: DeviceKind?) {
    val now by link.remote.now.collectAsState()
    val current = now
    val position by produceState(current?.position ?: 0L, current) {
        while (true) {
            value = current?.positionAt(System.currentTimeMillis()) ?: 0L
            delay(500)
        }
    }
    val song = current?.song
    TvControlCard(
        deviceIcon = kind?.icon ?: Icons.Rounded.Devices,
        name = name,
        status = stringResource(R.string.tvc_playing_here_now),
        onDisconnect = { link.remote.stop() },
        title = song?.title,
        subtitle = song?.artists?.joinToString { it.name },
        artworkUrl = song?.thumbnailUrl,
        playing = current?.playing == true,
        positionMs = position,
        durationMs = current?.duration ?: 0L,
        live = false,
        canSkip = true,
        onPrevious = { link.remote.previous() },
        onToggle = { link.remote.toggle() },
        onNext = { link.remote.next() },
        onSeek = { link.remote.seek(it) },
        volume = current?.volume,
        onVolume = { link.remote.setVolume(it) },
    )
}

/** The right side of the player menu's "Devices" button: where the song sounds now. */
@Composable
internal fun DevicesButtonTrailing() {
    val cast = LocalPlayerConnection.current?.service?.castConnectionHandler
    val castingTo by remember { cast?.castDeviceName ?: MutableStateFlow(null) }.collectAsState()
    val isCasting by remember { cast?.isCasting ?: MutableStateFlow(false) }.collectAsState()
    val steering by rememberDevicesLink().remote.target.collectAsState()
    val name = steering?.name ?: castingTo.takeIf { isCasting } ?: stringResource(R.string.ps_device_this_phone)
    DevicesButtonName(name)
}

@Composable
internal fun DevicesButtonName(name: String) {
    Text(
        text = name,
        color = com.mochyy.mochymusic.ui.theme.AppThemeState.palette.secondary,
        fontSize = 13.sp,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.widthIn(max = 160.dp),
    )
}

@Composable
private fun deviceLabel(device: AudioOutputs.Device): String =
    device.name.ifBlank {
        when (device.kind) {
            AudioOutputs.Kind.PHONE -> stringResource(R.string.ps_device_this_phone)
            AudioOutputs.Kind.WIRED -> stringResource(R.string.ps_device_wired_headphones)
            AudioOutputs.Kind.USB -> stringResource(R.string.ps_device_usb_audio)
            AudioOutputs.Kind.BLUETOOTH -> stringResource(R.string.ps_device_bluetooth_device)
            AudioOutputs.Kind.HDMI -> stringResource(R.string.hdmi)
        }
    }

// a dac says what it takes, so that's shown; the rest just say what they are
@Composable
private fun deviceDetail(
    device: AudioOutputs.Device,
    passthrough: Boolean,
): String {
    val kind =
        when (device.kind) {
            AudioOutputs.Kind.PHONE -> stringResource(R.string.ps_device_speaker)
            AudioOutputs.Kind.WIRED -> stringResource(R.string.ps_device_headphone_jack)
            AudioOutputs.Kind.USB -> stringResource(R.string.ps_device_usb_dac)
            AudioOutputs.Kind.BLUETOOTH -> stringResource(R.string.pc_stat_bluetooth)
            AudioOutputs.Kind.HDMI -> stringResource(R.string.hdmi)
        }
    val takes =
        listOfNotNull(
            device.maxSampleRate?.let { stringResource(R.string.ps_device_up_to_khz, it / 1000) },
            device.bitDepths.maxOrNull()?.let { "$it-bit" },
        ).takeIf { device.kind == AudioOutputs.Kind.USB }.orEmpty()
    val bypass =
        stringResource(R.string.ps_device_passthrough_on).takeIf {
            passthrough && device.kind == AudioOutputs.Kind.USB &&
                android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.UPSIDE_DOWN_CAKE
        }
    return (
        listOf(kind) + takes + listOfNotNull(bypass) +
            listOfNotNull(stringResource(R.string.ps_device_playing).takeIf { device.isActive })
    ).joinToString(" · ")
}

private fun AudioOutputs.Kind.icon(): ImageVector =
    when (this) {
        AudioOutputs.Kind.PHONE -> Icons.Rounded.Smartphone
        AudioOutputs.Kind.WIRED -> Icons.Rounded.Headphones
        AudioOutputs.Kind.USB -> Icons.Rounded.Usb
        AudioOutputs.Kind.BLUETOOTH -> Icons.Rounded.Bluetooth
        AudioOutputs.Kind.HDMI -> Icons.Rounded.Tv
    }

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        color = com.mochyy.mochymusic.ui.theme.AppThemeState.palette.secondary,
        fontSize = 13.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(bottom = 10.dp),
    )
}

@Composable
internal fun VolumeCard(
    icon: Int,
    title: String,
    value: Float,
    onValueChange: (Float) -> Unit,
) {
    val palette = com.mochyy.mochymusic.ui.theme.AppThemeState.palette
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(MenuRowSurface)
                .padding(horizontal = 14.dp, vertical = 14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SheetIcon(icon, tint = palette.primary)
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                text = title,
                color = palette.primary,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(modifier = Modifier.height(12.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                painter = painterResource(R.drawable.volume_down),
                contentDescription = null,
                tint = palette.secondary,
                modifier = Modifier.size(16.dp),
            )
            LineSlider(
                value = value,
                onValueChange = onValueChange,
                modifier = Modifier.weight(1f),
            )
            Icon(
                painter = painterResource(R.drawable.volume_up),
                contentDescription = null,
                tint = palette.secondary,
                modifier = Modifier.size(16.dp),
            )
        }
    }
}

@Composable
internal fun DeviceRow(
    label: String,
    detail: String?,
    icon: ImageVector,
    onClick: () -> Unit,
    selected: Boolean = false,
    playing: Boolean = false,
) {
    val palette = com.mochyy.mochymusic.ui.theme.AppThemeState.palette
    val checkAlpha by animateFloatAsState(if (selected) 1f else 0f, label = "deviceCheck")
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(if (selected || playing) palette.rowSelected else MenuRowSurface)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = RemoteFocus,
                    onClick = onClick,
                ).padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Icon(imageVector = icon, contentDescription = null, tint = palette.primary, modifier = Modifier.size(22.dp))
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                color = palette.primary,
                fontSize = 14.sp,
                lineHeight = 18.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (detail != null) {
                // a dac's line (kind, rates, bit depth, passthrough) runs long: it wraps instead of losing its end
                Text(
                    text = detail,
                    color = palette.secondary,
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                )
            }
        }
        Box(
            contentAlignment = Alignment.Center,
            modifier =
                Modifier
                    .size(22.dp)
                    .graphicsLayer { alpha = checkAlpha }
                    .clip(CircleShape)
                    .background(palette.pillActiveBg),
        ) {
            Icon(Icons.Rounded.Check, contentDescription = null, tint = palette.pillActiveText, modifier = Modifier.size(15.dp))
        }
    }
}
