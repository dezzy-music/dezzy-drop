// DevicesStage.kt: the 3D top of the "where does it play" sheet (assets/viaje3d/dispositivos.js). A turntable with the devices around, the one
// sounding in the light, swipe to turn it, tap to play there; when the sounding one is a tv the scene is that tv instead. Choosing shows
// "switching to" for about two seconds and, if the connection doesn't hold, says so and goes back. It never blocks: everything stays usable.

package com.mochyy.mochymusic.ui.player.menu

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.ui.component.viaje.Viaje3d
import com.mochyy.mochymusic.ui.component.viaje.ViajePhase
import com.mochyy.mochymusic.ui.component.viaje.rememberViaje3d
import com.mochyy.mochymusic.ui.component.viaje.viajeLook
import com.mochyy.mochymusic.ui.screens.calls.reducedMotion
import com.mochyy.mochymusic.ui.theme.LocalAppPalette
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

/** [type] is one of tele, bocina, laptop, audifonos, telefono; [network] is a tv or Dezzy that can fail to connect. */
@Immutable
internal class StageDevice(val key: String, val type: String, val name: String, val active: Boolean, val network: Boolean, val pick: () -> Unit)

@Composable
internal fun DevicesStage(
    devices: List<StageDevice>,
    coverId: String?,
    coverUrl: String?,
    connecting: Boolean,
    modifier: Modifier = Modifier,
) {
    if (devices.isEmpty()) return
    val viaje = rememberViaje3d()
    val ready = viaje.phase == ViajePhase.Ready
    if (viaje.phase == ViajePhase.Failed) return
    val reduced = reducedMotion(LocalContext.current)
    val scope = rememberCoroutineScope()
    val palette = LocalAppPalette.current
    val latest by rememberUpdatedState(devices)
    val busy by rememberUpdatedState(connecting)
    var switching by remember { mutableStateOf<StageDevice?>(null) }
    var from by remember { mutableStateOf("telefono") }
    var lost by remember { mutableStateOf<Pair<String, String>?>(null) }
    val turn = remember { Animatable(0f) }
    val count = devices.size
    val front = ((Math.round(turn.value) % count) + count) % count
    val active = devices.firstOrNull { it.active }
    val onTv = active?.type == "tele"
    val sceneKey = devices.joinToString { "${it.type}${it.active}" }

    // chosen from the rows below instead of the turntable: the same trip, only to look at
    var seen by remember { mutableStateOf(active) }
    LaunchedEffect(active?.key) {
        val before = seen
        seen = active
        if (before != null && active != null && before.key != active.key && switching == null && lost == null) {
            from = before.type
            switching = active
        }
    }
    // a pick: "switching to" for about two seconds, then the new one in the light, or the way back when it didn't connect
    LaunchedEffect(switching) {
        val target = switching ?: return@LaunchedEffect
        val before = latest.firstOrNull { it.active }
        delay(2000)
        var waited = 0
        while (busy && waited < 80) {
            delay(100)
            waited++
        }
        switching = null
        if (target.network && latest.firstOrNull { it.name == target.name }?.active != true) {
            lost = target.name to (before ?: latest.firstOrNull { it.key == "phone" })?.name.orEmpty()
            before?.takeIf { !it.active }?.pick?.invoke()
            delay(4000)
            lost = null
        }
    }
    LaunchedEffect(ready, coverId, coverUrl) {
        if (!ready) return@LaunchedEffect
        if (coverId != null && coverUrl != null) {
            viaje.covers[coverId] = coverUrl
            viaje.call("cancion(${JSONObject.quote(coverId)})")
        } else {
            viaje.call("tinta('120,130,160')")
        }
    }
    // while the song travels the list may change under it; the scene waits for the arrival
    LaunchedEffect(ready, if (switching == null) sceneKey else null, coverId, switching) {
        if (!ready) return@LaunchedEffect
        val id = coverId?.let { JSONObject.quote(it) } ?: "null"
        val to = switching
        when {
            to != null -> viaje.call("va('pasa',{id:$id,de:${JSONObject.quote(from)},a:${JSONObject.quote(to.type)}})")
            onTv -> viaje.call("va('sala',{id:$id})")
            else -> {
                viaje.call("va('elige',{id:$id,tipos:${JSONArray(devices.map { it.type })}})")
                viaje.call("p(${turn.value})")
            }
        }
    }
    LaunchedEffect(ready, turn) {
        if (ready) snapshotFlow { turn.value }.collect { viaje.call("p($it)") }
    }

    val shown = devices[front]
    val shownNow by rememberUpdatedState(shown)
    Column(modifier.fillMaxWidth()) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(300.dp)
                .pointerInput(count, onTv, reduced) {
                    if (onTv) return@pointerInput
                    detectDragGestures(
                        onDragEnd = { scope.launch { turn.animateTo(Math.round(turn.value).toFloat()) } },
                        onDragCancel = { scope.launch { turn.animateTo(Math.round(turn.value).toFloat()) } },
                    ) { change, drag ->
                        change.consume()
                        scope.launch { turn.snapTo(turn.value - drag.x / 140f) }
                    }
                }
                .pointerInput(count, onTv) {
                    detectTapGestures {
                        if (!onTv && !shownNow.active) {
                            from = latest.firstOrNull { it.active }?.type ?: "telefono"
                            switching = shownNow
                            shownNow.pick()
                        }
                    }
                }
                .semantics { contentDescription = shown.name },
        ) {
            Viaje3d("dispositivos", viaje, viajeLook(), reduced, Modifier.fillMaxWidth().height(300.dp))
            val to = switching
            if (to != null) {
                Column(
                    Modifier
                        .align(Alignment.BottomStart)
                        .clickable { switching = null }
                        .padding(horizontal = 4.dp, vertical = 6.dp),
                ) {
                    Text(stringResource(R.string.dispositivos_switching, to.name), color = palette.primary, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(stringResource(R.string.dispositivos_switch_note), color = palette.secondary, fontSize = 13.sp, maxLines = 2)
                }
            }
        }
        val failedText = lost?.let { stringResource(R.string.dispositivos_failed, it.first, it.second) }
        when {
            failedText != null -> Text(failedText, color = Color(0xFFFF5A45), fontSize = 14.sp, modifier = Modifier.padding(top = 6.dp))
            !onTv && switching == null -> Text(
                if (shown.active) stringResource(R.string.dispositivos_here) + " · " + shown.name else stringResource(R.string.dispositivos_play_on, shown.name),
                color = if (shown.active) palette.primary else palette.secondary,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
    }
}

private fun stageType(kind: com.mochyy.mochymusic.link.DeviceKind?): String = when (kind) {
    com.mochyy.mochymusic.link.DeviceKind.Tv -> "tele"
    com.mochyy.mochymusic.link.DeviceKind.Desktop -> "laptop"
    com.mochyy.mochymusic.link.DeviceKind.Car -> "bocina"
    else -> "telefono"
}

/** The real list of the sheet (this phone, audio outputs, Dezzy devices, tvs) as the stage's devices: the sounding one first, six at most. Each pick does what its row does. */
@Composable
internal fun DevicesStageFor(
    link: com.mochyy.mochymusic.ui.screens.devices.DevicesLink,
    cast: com.mochyy.mochymusic.playback.CastConnectionHandler?,
    steeringId: String?,
    steeringName: String?,
    steeringKind: com.mochyy.mochymusic.link.DeviceKind?,
    linkOutputs: List<com.mochyy.mochymusic.link.phone.PairedDevice>,
    castTargets: List<com.mochyy.mochymusic.playback.CastConnectionHandler.CastTarget>,
    castingTo: String?,
    isCasting: Boolean,
    connecting: Boolean,
    phoneActive: Boolean,
    audio: List<Pair<com.mochyy.mochymusic.playback.audio.AudioOutputs.Device, String>>,
    playingHere: Boolean,
    backToPhone: () -> Unit,
    onPickAudio: (com.mochyy.mochymusic.playback.audio.AudioOutputs.Device) -> Unit,
    onTappedTarget: (String) -> Unit,
    cover: com.mochyy.mochymusic.models.MediaMetadata?,
) {
    val scope = rememberCoroutineScope()
    val phone = stringResource(R.string.ps_device_this_phone)
    val castName = castingTo ?: stringResource(R.string.ps_device_cast_device)
    val all = buildList {
        add(StageDevice("phone", "telefono", phone, phoneActive, false, backToPhone))
        audio.forEach { (device, label) ->
            val type = when (device.kind) {
                com.mochyy.mochymusic.playback.audio.AudioOutputs.Kind.USB -> "bocina"
                com.mochyy.mochymusic.playback.audio.AudioOutputs.Kind.HDMI -> "tele"
                else -> "audifonos"
            }
            add(StageDevice("audio${device.id}", type, label, device.isChosen && playingHere, false) { onPickAudio(device) })
        }
        if (steeringId != null) add(StageDevice("link$steeringId", stageType(steeringKind), steeringName.orEmpty(), true, true) {})
        linkOutputs.filter { it.id != steeringId }.forEach { device ->
            add(
                StageDevice("link${device.id}", stageType(device.kind), device.name, false, true) {
                    scope.launch {
                        if (cast?.isCasting?.value == true) {
                            cast.disconnect()
                            kotlinx.coroutines.withTimeoutOrNull(5_000L) { cast.isCasting.first { !it } }
                        }
                        link.remote.start(device, handOver = false)
                        link.remote.handOver()
                    }
                },
            )
        }
        if (isCasting && steeringId == null) add(StageDevice("cast:$castName", "tele", castName, true, true) {})
        castTargets.filter { it.name != castingTo }.forEach { target ->
            add(
                StageDevice("cast${target.id}", "tele", target.name, false, true) {
                    onTappedTarget(target.id)
                    if (steeringId != null) link.remote.stop()
                    cast?.connectTo(target.id)
                },
            )
        }
    }
    val ordered = all.sortedByDescending { it.active }.take(6)
    DevicesStage(ordered, cover?.id, cover?.thumbnailUrl, connecting, Modifier.padding(top = 4.dp, bottom = 10.dp))
}
