// ConnectRadarScreen.kt: the radar where Dezzy Connect finds your other devices, and the screens for when there is nobody (or nothing it can do)

package com.mochyy.mochymusic.ui.screens.connect

import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.background
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberUpdatedState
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.animation.core.animateFloatAsState
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.connect.DezzyConnect
import com.mochyy.mochymusic.connect.DezzyConnectSession
import com.mochyy.mochymusic.link.AskForLocalNetwork
import com.mochyy.mochymusic.link.LocalNetworkAccess
import com.mochyy.mochymusic.ui.screens.listentogether.CoverArt
import com.mochyy.mochymusic.ui.screens.listentogether.DezzyGirl
import com.mochyy.mochymusic.ui.screens.listentogether.LtAccent
import com.mochyy.mochymusic.ui.screens.listentogether.LtGlass
import com.mochyy.mochymusic.ui.screens.listentogether.LtIconButton
import com.mochyy.mochymusic.ui.screens.listentogether.ProvideLtAccent
import com.mochyy.mochymusic.ui.screens.listentogether.ltBottomInset
import com.mochyy.mochymusic.ui.screens.listentogether.ltTopInset
import kotlin.math.roundToInt

private enum class Blocker { Room, Permission, Wifi, NoLinked }

private fun onWifi(manager: ConnectivityManager?): Boolean {
    val caps = manager?.getNetworkCapabilities(manager.activeNetwork ?: return false) ?: return false
    return caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) || caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
}

/** whether the phone is on wi-fi (or a cable); a hotspot host reads as "no" but only matters while nothing is found */
@Composable
private fun rememberWifiOn(): Boolean {
    val context = LocalContext.current
    var wifi by remember { mutableStateOf(onWifi(context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager)) }
    DisposableEffect(context) {
        val manager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) { wifi = onWifi(manager) }
            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) { wifi = onWifi(manager) }
            override fun onLost(network: Network) { wifi = false }
        }
        val registered = runCatching { manager?.registerDefaultNetworkCallback(callback) }.isSuccess
        onDispose { if (registered) runCatching { manager?.unregisterNetworkCallback(callback) } }
    }
    return wifi
}

private fun openSettings(context: Context, action: String, appDetails: Boolean = false) {
    val intent = Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    if (appDetails) intent.data = Uri.fromParts("package", context.packageName, null)
    runCatching { context.startActivity(intent) }
}

@Composable
fun ConnectRadarScreen(navController: NavController) {
    val context = LocalContext.current
    val devices by DezzyConnect.devices.collectAsStateWithLifecycle()
    val searching by DezzyConnect.searching.collectAsStateWithLifecycle()
    val roomActive by DezzyConnectSession.roomActive.collectAsStateWithLifecycle()
    val role by DezzyConnectSession.role.collectAsStateWithLifecycle()
    val cover = rememberSelfCover()
    val hasMusic = rememberHasMusic()
    val wifi = rememberWifiOn()
    var granted by remember { mutableStateOf(LocalNetworkAccess.granted(context)) }

    AskForLocalNetwork(onGranted = { granted = true; DezzyConnect.search() })

    // the radar is open (and searching) only while this screen is on show
    HoldRadarOpen(search = true, onResume = { granted = LocalNetworkAccess.granted(context) })

    val linked = remember(devices) { devices.isNotEmpty() || DezzyConnect.hasLinked(context) }
    val blocker = when {
        roomActive -> Blocker.Room
        !granted -> Blocker.Permission
        devices.isEmpty() && !wifi -> Blocker.Wifi
        !linked -> Blocker.NoLinked
        else -> null
    }
    val close = { navController.navigateUp(); Unit }
    val link = { navController.navigate(ConnectRoutes.Link); Unit }
    val again = { DezzyConnectSession.search() }

    ProvideLtAccent(cover) {
        Box(Modifier.fillMaxSize()) {
            if (blocker != null || (devices.isEmpty() && !searching)) {
                val text = when (blocker) {
                    Blocker.Room -> Triple(R.string.connect_room_title, R.string.connect_room_body, R.string.connect_room_button)
                    Blocker.Permission -> Triple(R.string.connect_perm_title, R.string.connect_perm_body, R.string.connect_open_settings)
                    Blocker.Wifi -> Triple(R.string.connect_wifi_title, R.string.connect_wifi_body, R.string.connect_open_settings)
                    Blocker.NoLinked -> Triple(R.string.connect_none_title, R.string.connect_none_body, R.string.connect_link_new)
                    null -> Triple(R.string.connect_silence_title, R.string.connect_silence_body, R.string.connect_search_again)
                }
                ConnectSilence(
                    cover = cover,
                    title = stringResource(text.first),
                    body = stringResource(text.second),
                    primary = stringResource(text.third),
                    onPrimary = {
                        when (blocker) {
                            Blocker.Room -> navController.navigate("listen_together/room")
                            Blocker.Permission -> openSettings(context, Settings.ACTION_APPLICATION_DETAILS_SETTINGS, appDetails = true)
                            Blocker.Wifi -> openSettings(context, Settings.ACTION_WIFI_SETTINGS)
                            Blocker.NoLinked -> link()
                            null -> again()
                        }
                    },
                    // the way to link another device is always at hand, unless that is already the main button
                    secondary = if (blocker == Blocker.NoLinked || blocker == Blocker.Room) null else stringResource(R.string.connect_link_new),
                    onSecondary = link,
                    onClose = close,
                )
            } else {
                RadarContent(
                    navController = navController,
                    cover = cover,
                    hasMusic = hasMusic,
                    devices = devices,
                    searching = searching,
                    sessionOffer = if (role != null) DezzyConnectSession.describe() else null,
                    onClose = close,
                    onAdd = link,
                )
            }
            ConnectNoticeHost(Modifier.align(Alignment.TopCenter).padding(top = ltTopInset() + 64.dp))
        }
    }
}

/* ---------------- nobody here (screen 9) ---------------- */

@Composable
private fun ConnectSilence(
    cover: String?,
    title: String,
    body: String,
    primary: String,
    onPrimary: () -> Unit,
    secondary: String?,
    onSecondary: () -> Unit,
    onClose: () -> Unit,
) {
    Box(Modifier.fillMaxSize()) {
        ConnectBackdrop(cover, vignette = 0.85f)
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val w = maxWidth
            val h = maxHeight
            DezzyGirl(
                modifier = Modifier.requiredWidth(w * 450f / 390f).offset(x = -(w * 30f / 390f), y = 34.dp),
                sleeping = true,
            )
            // she melts into black so the text under her reads
            Box(
                Modifier
                    .offset(y = h * 0.4f)
                    .fillMaxWidth()
                    .height(h * 0.3f)
                    .background(Brush.verticalGradient(0f to Color.Transparent, 0.8f to Color.Black, 1f to Color.Black)),
            )
            Box(Modifier.offset(y = h * 0.7f).fillMaxSize().background(Color.Black))
        }
        ConnectTopBar(start = { ConnectBack(onClose, close = true) })
        Column(
            Modifier
                .align(Alignment.BottomStart)
                .imePadding()
                .padding(horizontal = 16.dp)
                .padding(bottom = ltBottomInset() + 22.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ConnectTitle(title, body, Modifier.padding(bottom = 14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (secondary != null) ConnectButton(secondary, onSecondary, Modifier.weight(1f))
                ConnectButton(primary, onPrimary, Modifier.weight(1f), filled = true)
            }
        }
    }
}

/* ---------------- the radar (screens 3, 4 and 5) ---------------- */

private val ArtWidths = mapOf(
    com.mochyy.mochymusic.connect.DeviceForm.Desktop to 100f,
    com.mochyy.mochymusic.connect.DeviceForm.Laptop to 90f,
    com.mochyy.mochymusic.connect.DeviceForm.Phone to 46f,
    com.mochyy.mochymusic.connect.DeviceForm.Tablet to 64f,
    com.mochyy.mochymusic.connect.DeviceForm.Tv to 112f,
)

@Composable
private fun RadarContent(
    navController: NavController,
    cover: String?,
    hasMusic: Boolean,
    devices: List<DezzyConnect.Device>,
    searching: Boolean,
    sessionOffer: String?,
    onClose: () -> Unit,
    onAdd: () -> Unit,
) {
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val accent = LtAccent
    val sweep by rememberPhase(5_000)
    val pulse by rememberPhase(1_600, reverse = true)
    val ready = devices.count { it.available }
    val showTitle = devices.isNotEmpty()
    var dragging by remember { mutableStateOf(false) }
    var dragOffset by remember { mutableStateOf(Offset.Zero) }
    var hot by remember { mutableStateOf<String?>(null) }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val screenW = maxWidth
        val screenH = maxHeight
        val topBar = ltTopInset() + 64.dp
        val titleRoom = if (showTitle) 56.dp else 0.dp
        val bottomRoom = ltBottomInset() + 150.dp
        val fontScale = density.fontScale
        val dpScale = minOf(1f, screenW.value / 390f)
        val labelW = (112f * maxOf(1f, fontScale)).coerceAtMost(150f)

        val wPx = with(density) { screenW.toPx() }
        val hPx = with(density) { screenH.toPx() }
        val cx = wPx / 2f
        val topPx = with(density) { (topBar + titleRoom).toPx() }
        val bottomPx = with(density) { bottomRoom.toPx() }
        val cy = (topPx + (hPx - bottomPx)) / 2f
        val coverSize = screenW * (if (devices.isEmpty()) 0.38f else 0.32f)
        val coverPx = with(density) { coverSize.toPx() }

        val sizes = devices.map { d ->
            val art = (ArtWidths.getValue(d.form) * dpScale).dp
            val nodeW = maxOf(art.value, labelW).dp
            val nodeH = art * deviceArtRatio(d.form) + 6.dp
            val labelH = with(density) { 55.sp.toDp() }
            NodeSize(d.id, !d.available, with(density) { nodeW.toPx() }, with(density) { (nodeH + labelH).toPx() })
        }
        val gap = with(density) { 6.dp.toPx() }
        val rects = remember(sizes.map { Triple(it.id, it.asleep, it.w to it.h) }, wPx, hPx, topPx, bottomPx) {
            val edge = with(density) { 8.dp.toPx() }
            placeNodes(
                nodes = sizes,
                cx = cx,
                cy = cy,
                unit = wPx,
                bounds = Rect(edge, topPx, wPx - edge, hPx - bottomPx),
                keepOut = listOf(Rect(cx - coverPx / 2 - gap, cy - coverPx / 2 - gap, cx + coverPx / 2 + gap, cy + coverPx / 2 + gap)),
                gap = gap,
            )
        }

        // rings, the sweep in the cover's colour and the dots of "looking", all drawn without a live blur
        Box(
            Modifier.fillMaxSize().drawBehind {
                val ringColour = Color.White.copy(alpha = 0.16f)
                for (f in floatArrayOf(0.25f, 0.43f, 0.64f, 0.87f)) {
                    drawCircle(ringColour, radius = size.width * f, center = Offset(cx, cy), style = Stroke(1.5f))
                }
                rotate(sweep * 360f, Offset(cx, cy)) {
                    drawCircle(
                        Brush.sweepGradient(
                            0f to Color.Transparent,
                            0.55f to Color.Transparent,
                            0.62f to accent.copy(alpha = 0.05f),
                            0.88f to accent.copy(alpha = 0.3f),
                            0.997f to accent.copy(alpha = 0.8f),
                            1f to Color.Transparent,
                            center = Offset(cx, cy),
                        ),
                        radius = size.width * 0.87f,
                        center = Offset(cx, cy),
                    )
                }
                if (devices.isEmpty()) {
                    val dot = Color(0xFFFFE4D6).copy(alpha = 0.35f + 0.65f * pulse)
                    drawCircle(dot, radius = 7.dp.toPx() * (0.7f + 0.3f * pulse), center = Offset(cx + size.width * 0.25f, cy - size.width * 0.27f))
                    drawCircle(dot, radius = 7.dp.toPx() * (1f - 0.3f * pulse), center = Offset(cx - size.width * 0.28f, cy + size.width * 0.31f))
                }
            },
        )

        // the devices
        devices.forEach { d ->
            val rect = rects[d.id] ?: return@forEach
            val scale by animateFloatAsState(if (hot == d.id) 1.25f else 1f, label = "radarHot")
            val status = deviceStatus(d)
            val type = deviceTypeName(d.form)
            val description = "${d.name}, $type, $status"
            val pass = stringResource(R.string.connect_pass_music)
            Column(
                Modifier
                    .offset { IntOffset(rect.left.roundToInt(), rect.top.roundToInt()) }
                    .size(with(density) { rect.width.toDp() }, with(density) { rect.height.toDp() })
                    .graphicsLayer { scaleX = scale; scaleY = scale }
                    .clip(RoundedCornerShape(16.dp))
                    .clickable { navController.navigate(ConnectRoutes.device(d.id)) }
                    .semantics(mergeDescendants = true) {
                        contentDescription = description
                        customActions = listOf(
                            CustomAccessibilityAction(pass) {
                                if (hasMusic) { DezzyConnectSession.moveTo(d.id); true } else false
                            },
                        )
                    },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                ConnectDeviceArt(d.form, connectCoverUrl(d.now), (ArtWidths.getValue(d.form) * dpScale).dp, dimmed = !d.available, lit = hot == d.id)
                Spacer(Modifier.height(6.dp))
                // the name exactly as the device sent it
                ConnectText(d.name, Modifier.fillMaxWidth(), size = 14.sp, weight = FontWeight.SemiBold, maxLines = 2, align = TextAlign.Center, lineHeight = 18.sp)
                ConnectText(status, Modifier.fillMaxWidth(), size = 12.sp, color = Color.White.copy(alpha = 0.82f), maxLines = 1, align = TextAlign.Center, lineHeight = 16.sp)
            }
        }

        // the drag reads these fresh, so a device showing up halfway does not cut it
        val rectsNow by rememberUpdatedState(rects)
        val centreNow by rememberUpdatedState(Offset(cx, cy))
        LaunchedEffect(hasMusic) {
            dragging = false
            hot = null
        }

        // the cover in the middle: drag it onto a device to send the music there
        val centre = Modifier
            .offset { IntOffset((cx - coverPx / 2).roundToInt(), (cy - coverPx / 2).roundToInt()) }
            .size(coverSize)
        if (dragging) {
            Box(centre.border(2.dp, Color.White.copy(alpha = 0.35f), CircleShape).background(Color.Black.copy(alpha = 0.25f), CircleShape))
            floatArrayOf(0.4f, 0.7f, 1f).forEachIndexed { i, f ->
                CoverArt(
                    cover, coverSize, CircleShape,
                    Modifier
                        .offset { IntOffset((cx - coverPx / 2 + dragOffset.x * f).roundToInt(), (cy - coverPx / 2 + dragOffset.y * f).roundToInt()) }
                        .graphicsLayer { alpha = if (i == 2) 1f else 0.16f + 0.18f * i },
                )
            }
        }
        val passDescription = stringResource(if (hasMusic) R.string.connect_cover_cd else R.string.connect_cover_cd_empty)
        Box(
            centre
                .graphicsLayer { alpha = if (dragging) 0f else 1f }
                .semantics { contentDescription = passDescription }
                .pointerInput(hasMusic) {
                    if (!hasMusic) return@pointerInput
                    val reach = 16.dp.toPx()
                    detectDragGestures(
                        onDragStart = {
                            dragging = true
                            dragOffset = Offset.Zero
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        },
                        onDrag = { change, amount ->
                            change.consume()
                            dragOffset += amount
                            val at = centreNow + dragOffset
                            val over = rectsNow.entries.firstOrNull { it.value.inflate(reach).contains(at) }?.key
                            if (over != hot) {
                                hot = over
                                if (over != null) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            }
                        },
                        onDragEnd = {
                            val target = hot
                            dragging = false
                            dragOffset = Offset.Zero
                            hot = null
                            if (target != null) DezzyConnectSession.moveTo(target)
                        },
                        onDragCancel = {
                            dragging = false
                            dragOffset = Offset.Zero
                            hot = null
                        },
                    )
                },
        ) {
            CoverArt(
                cover, coverSize, CircleShape,
                Modifier.border(3.dp, Color.Black.copy(alpha = 0.3f), CircleShape),
            )
        }

        // top: close, the count, and the + that links a new device
        ConnectTopBar(
            start = { ConnectBack(onClose, close = true) },
            end = { LtIconButton(R.drawable.add, stringResource(R.string.connect_link_new), onAdd) },
        )
        if (showTitle) {
            ConnectText(
                if (ready > 0) pluralStringResource(R.plurals.connect_ready_count, ready, ready) else stringResource(R.string.connect_searching),
                Modifier.padding(top = ltTopInset() + 72.dp).padding(horizontal = 16.dp),
                size = 42.sp,
                weight = FontWeight.ExtraBold,
                lineHeight = 44.sp,
            )
        }

        // bottom: what to do, or what is about to happen
        val hotName = devices.firstOrNull { it.id == hot }?.name
        Column(
            Modifier.align(Alignment.BottomStart).padding(horizontal = 16.dp).padding(bottom = ltBottomInset() + 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (sessionOffer != null && !dragging) {
                Row(
                    Modifier
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .background(LtGlass)
                        .clickable { navController.navigate(ConnectRoutes.Session) }
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    ConnectText(sessionOffer, Modifier.weight(1f, fill = false), size = 14.sp, weight = FontWeight.SemiBold, maxLines = 2)
                    ConnectText(stringResource(R.string.connect_open_session), size = 14.sp, color = accent, weight = FontWeight.Bold)
                }
            }
            when {
                dragging && hotName != null -> ConnectTitle(stringResource(R.string.connect_drop_on, hotName), stringResource(R.string.connect_drop_sub), size = 40)
                dragging -> ConnectTitle(stringResource(R.string.connect_drag_on), size = 40)
                devices.isEmpty() -> ConnectTitle(stringResource(R.string.connect_looking_title), stringResource(R.string.connect_looking_sub))
                hasMusic -> ConnectText(stringResource(R.string.connect_drag_hint), size = 14.sp, color = Color.White.copy(alpha = 0.78f), lineHeight = 19.sp)
            }
        }
    }
}
