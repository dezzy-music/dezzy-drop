// ConnectSessionScreen.kt: the music sounding on several devices at once (or controlled from another), with a volume for each

package com.mochyy.mochymusic.ui.screens.connect

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.mochyy.mochymusic.LocalPlayerConnection
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.connect.DeviceForm
import com.mochyy.mochymusic.connect.DezzyConnect
import com.mochyy.mochymusic.connect.DezzyConnectSession
import com.mochyy.mochymusic.ui.screens.listentogether.CoverArt
import com.mochyy.mochymusic.ui.screens.listentogether.LtAccent
import com.mochyy.mochymusic.ui.screens.listentogether.LtGlass
import com.mochyy.mochymusic.ui.screens.listentogether.LtIconButton
import com.mochyy.mochymusic.ui.screens.listentogether.ProvideLtAccent
import com.mochyy.mochymusic.ui.screens.listentogether.ltBottomInset
import com.mochyy.mochymusic.ui.screens.listentogether.ltTopInset
import kotlin.math.roundToInt

/** one device in the session, as the screen draws it */
private class Seat(val id: String, val name: String, val form: DeviceForm, val drift: Int?, val volume: Float?, val cover: String?)

@Composable
fun ConnectSessionScreen(navController: NavController) {
    val role by DezzyConnectSession.role.collectAsStateWithLifecycle()
    val members by DezzyConnectSession.members.collectAsStateWithLifecycle()
    val hub by DezzyConnectSession.hub.collectAsStateWithLifecycle()
    val drift by DezzyConnectSession.drift.collectAsStateWithLifecycle()
    val controlAll by DezzyConnectSession.controlAll.collectAsStateWithLifecycle()
    val remote by DezzyConnectSession.remote.collectAsStateWithLifecycle()
    val devices by DezzyConnect.devices.collectAsStateWithLifecycle()
    val peers by DezzyConnect.peers.collectAsStateWithLifecycle()
    val connection = LocalPlayerConnection.current
    val localPlaying by (connection?.isPlaying ?: remember { kotlinx.coroutines.flow.MutableStateFlow(false) }).collectAsStateWithLifecycle()
    val meta by (connection?.mediaMetadata ?: remember { kotlinx.coroutines.flow.MutableStateFlow<com.mochyy.mochymusic.models.MediaMetadata?>(null) }).collectAsStateWithLifecycle()
    val cover = rememberSelfCover()

    // nothing to show once the session is over
    LaunchedEffect(role) { if (role == null) navController.navigateUp() }
    if (role == null) return

    val isCenter = role == DezzyConnectSession.Role.REMOTE || role == DezzyConnectSession.Role.LEADER
    val playing = if (role == DezzyConnectSession.Role.REMOTE) remote?.playing == true else localPlaying
    val title = if (role == DezzyConnectSession.Role.REMOTE) remote?.track?.title else meta?.title
    val seats: List<Seat> = if (isCenter) {
        members.map { m -> Seat(m.id, m.name, m.form, m.drift, m.volume, connectCoverUrl(devices.firstOrNull { it.id == m.id }?.now)) }
    } else {
        hub?.let { h ->
            val form = peers.firstOrNull { it.id == h.id }?.form ?: devices.firstOrNull { it.id == h.id }?.form ?: DeviceForm.Desktop
            listOf(Seat(h.id, h.name, form, drift, null, connectCoverUrl(devices.firstOrNull { it.id == h.id }?.now)))
        }.orEmpty()
    }

    ProvideLtAccent(cover) {
        Box(Modifier.fillMaxSize()) {
            ConnectBackdrop(cover, vignette = 0.75f)
            Column(Modifier.fillMaxSize()) {
                SessionRadar(seats, cover, playing, Modifier.weight(1f).fillMaxWidth())
                SessionSheet(seats, isCenter, controlAll, hub?.name, hub?.controlAll == true)
            }
            ConnectTopBar(
                start = { ConnectBack({ navController.navigateUp() }) },
                center = {
                    ConnectText(
                        title.orEmpty(), Modifier.padding(horizontal = 64.dp), size = 16.sp, weight = FontWeight.SemiBold,
                        maxLines = 1, align = TextAlign.Center,
                    )
                },
                end = {
                    LtIconButton(
                        icon = if (playing) R.drawable.pause else R.drawable.play,
                        description = stringResource(if (playing) R.string.connect_pause else R.string.connect_play),
                        onClick = {
                            if (role == DezzyConnectSession.Role.REMOTE) DezzyConnectSession.remoteToggle() else connection?.togglePlayPause()
                        },
                    )
                },
            )
            ConnectNoticeHost(Modifier.align(Alignment.TopCenter).padding(top = ltTopInset() + 64.dp))
            // "Sigue en la PC": the song went to the computer; one tap brings it back to this phone
            SigueRegresoPill(Modifier.align(Alignment.TopCenter).padding(top = ltTopInset() + 112.dp))
        }
    }
}

@Composable
private fun SessionRadar(seats: List<Seat>, cover: String?, playing: Boolean, modifier: Modifier) {
    val density = LocalDensity.current
    val beat by rememberPhase(600, reverse = true)
    val accent = LtAccent
    BoxWithConstraints(modifier) {
        val w = maxWidth
        val h = maxHeight
        val wPx = with(density) { w.toPx() }
        val hPx = with(density) { h.toPx() }
        val topPx = with(density) { (ltTopInset() + 64.dp).toPx() }
        val coverSize = minOf(w * 0.3f, h * 0.3f)
        val coverPx = with(density) { coverSize.toPx() }
        val cx = wPx / 2f
        val cy = (topPx + hPx) / 2f
        val gap = with(density) { 6.dp.toPx() }
        val dpScale = minOf(1f, w.value / 390f)
        val sizes = seats.map { s ->
            val art = (ArtWidth(s.form) * dpScale).dp
            val nodeW = maxOf(art.value, 112f * maxOf(1f, density.fontScale).coerceAtMost(1.3f)).dp
            val label = with(density) { 72.sp.toDp() }
            NodeSize(s.id, false, with(density) { nodeW.toPx() }, with(density) { (art * deviceArtRatio(s.form) + 6.dp + label).toPx() })
        }
        val rects = remember(sizes.map { Triple(it.id, it.w, it.h) }, wPx, hPx, topPx) {
            val edge = with(density) { 8.dp.toPx() }
            placeNodes(
                sizes, cx, cy, minOf(wPx, hPx * 1.1f), Rect(edge, topPx, wPx - edge, hPx - edge),
                listOf(Rect(cx - coverPx / 2 - gap, cy - coverPx / 2 - gap, cx + coverPx / 2 + gap, cy + coverPx / 2 + gap)), gap,
            )
        }
        Box(
            Modifier.fillMaxSize().drawBehind {
                for (f in floatArrayOf(0.25f, 0.43f, 0.64f)) {
                    drawCircle(Color.White.copy(alpha = 0.14f), radius = size.width * f, center = Offset(cx, cy), style = Stroke(1.5f))
                }
                // the beams only beat while something sounds
                rects.values.forEach { r ->
                    drawLine(
                        accent.copy(alpha = if (playing) 0.35f + 0.5f * beat else 0.25f),
                        Offset(cx, cy), r.center, strokeWidth = 3.dp.toPx(), cap = StrokeCap.Round,
                    )
                }
            },
        )
        seats.forEach { s ->
            val r = rects[s.id] ?: return@forEach
            val dpArt = (ArtWidth(s.form) * dpScale).dp
            Column(
                Modifier
                    .offset { IntOffset(r.left.roundToInt(), r.top.roundToInt()) }
                    .size(with(density) { r.width.toDp() }, with(density) { r.height.toDp() })
                    .semantics(mergeDescendants = true) { contentDescription = s.name },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                ConnectDeviceArt(s.form, s.cover, dpArt, lit = playing)
                Spacer(Modifier.height(6.dp))
                // the real name; 2 lines at most
                ConnectText(s.name, Modifier.fillMaxWidth(), size = 14.sp, weight = FontWeight.SemiBold, maxLines = 2, align = TextAlign.Center, lineHeight = 18.sp)
                // only a measured number is shown, never a made-up one
                if (s.drift != null) {
                    ConnectText(stringResource(R.string.connect_ms, s.drift), Modifier.fillMaxWidth(), size = 12.sp, color = Color.White.copy(alpha = 0.82f), align = TextAlign.Center, lineHeight = 16.sp)
                }
            }
        }
        CoverArt(
            cover, coverSize, CircleShape,
            Modifier.offset { IntOffset((cx - coverPx / 2).roundToInt(), (cy - coverPx / 2).roundToInt()) },
        )
    }
}

private fun ArtWidth(form: DeviceForm): Float = when (form) {
    DeviceForm.Desktop -> 84f
    DeviceForm.Laptop -> 78f
    DeviceForm.Phone -> 38f
    DeviceForm.Tablet -> 56f
    DeviceForm.Tv -> 92f
}

@Composable
private fun SessionSheet(seats: List<Seat>, isCenter: Boolean, controlAll: Boolean, hubName: String?, hubControlAll: Boolean) {
    val context = LocalContext.current
    BoxWithConstraints {
        val limit = maxHeight * 0.55f
        Column(
            Modifier
                .fillMaxWidth()
                .heightIn(max = limit)
                .clip(RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp))
                .background(Color.Black.copy(alpha = 0.55f))
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(top = 12.dp, bottom = ltBottomInset() + 16.dp),
        ) {
            if (isCenter) {
                seats.forEach { s -> VolumeRow(s) }
                Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
                    ConnectText(stringResource(R.string.connect_everyone_controls), Modifier.weight(1f), size = 15.sp, weight = FontWeight.SemiBold)
                    Switch(
                        checked = controlAll,
                        onCheckedChange = { DezzyConnectSession.setControlAll(it) },
                        colors = SwitchDefaults.colors(checkedTrackColor = LtAccent, checkedThumbColor = Color.Black),
                    )
                }
                // everyone goes away and the music stays here (when this phone was only the control, it comes back)
                ConnectButton(stringResource(R.string.connect_separate_all), { DezzyConnectSession.dropPeer() }, Modifier.fillMaxWidth())
            } else {
                // somebody else is in charge: who, and the way out
                ConnectText(
                    stringResource(if (hubControlAll) R.string.connect_hub_all else R.string.connect_hub_only, hubName.orEmpty()),
                    size = 15.sp, lineHeight = 21.sp, modifier = Modifier.padding(vertical = 8.dp),
                )
                ConnectButton(stringResource(R.string.connect_leave), { DezzyConnectSession.release() }, Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
private fun VolumeRow(seat: Seat) {
    var value by remember(seat.id) { mutableStateOf(seat.volume ?: 1f) }
    var sent by remember(seat.id) { mutableStateOf(0L) }
    val label = stringResource(R.string.connect_volume_of, seat.name)
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        ConnectText(seat.name, Modifier.weight(0.42f), size = 15.sp, weight = FontWeight.SemiBold, maxLines = 2, lineHeight = 19.sp)
        Slider(
            value = value,
            onValueChange = {
                value = it
                val t = System.currentTimeMillis()
                if (t - sent > 120) { sent = t; DezzyConnectSession.setMemberVolume(seat.id, it) }
            },
            onValueChangeFinished = { DezzyConnectSession.setMemberVolume(seat.id, value) },
            colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = LtAccent, inactiveTrackColor = Color.White.copy(alpha = 0.2f)),
            modifier = Modifier.weight(0.58f).heightIn(min = 48.dp).semantics { contentDescription = label },
        )
    }
}
