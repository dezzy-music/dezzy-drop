// ConnectKit.kt: the pieces every Dezzy Connect screen shares (routes, backdrop, buttons, notices), on top of the Listen Together kit

package com.mochyy.mochymusic.ui.screens.connect

import android.provider.Settings
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import com.mochyy.mochymusic.LocalPlayerConnection
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.connect.DeviceForm
import com.mochyy.mochymusic.connect.DezzyConnect
import com.mochyy.mochymusic.connect.DezzyConnectSession
import com.mochyy.mochymusic.models.MediaMetadata
import com.mochyy.mochymusic.ui.screens.listentogether.CoverWash
import com.mochyy.mochymusic.ui.screens.listentogether.LtGlass
import com.mochyy.mochymusic.ui.screens.listentogether.LtIconButton
import com.mochyy.mochymusic.ui.screens.listentogether.LtText
import com.mochyy.mochymusic.ui.screens.listentogether.ltTopInset
import com.mochyy.mochymusic.ui.screens.listentogether.rememberCoverRequest
import com.mochyy.mochymusic.ui.theme.AppThemeState
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow

internal object ConnectRoutes {
    const val Radar = "connect"
    const val Device = "connect/device/{id}"
    const val Session = "connect/session"
    const val Link = "connect/link"
    const val Scan = "connect/scan"
    // a tv's id has colons and dots in it, so it goes escaped
    fun device(id: String) = "connect/device/${android.net.Uri.encode(id)}"

    /** where the scanner leaves the code it read, for the link screen to pick up */
    const val ScannedKey = "connect_scanned"

    /** set by the scanner when the person chose to write the code instead */
    const val TypeKey = "connect_type"
}

/* ---------------- animation: only while the screen is visible and the system allows it ---------------- */

@Composable
internal fun rememberAnimationsOn(): Boolean {
    val context = LocalContext.current
    val state by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val scale = remember(state) { Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) }
    return state.isAtLeast(Lifecycle.State.STARTED) && scale > 0f
}

/** 0 to 1 over [periodMs], read in the draw phase; stays at 0 when animation is off */
@Composable
internal fun rememberPhase(periodMs: Int, reverse: Boolean = false): State<Float> {
    if (!rememberAnimationsOn()) return remember { mutableFloatStateOf(0f) }
    return rememberInfiniteTransition(label = "connectPhase").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(periodMs, easing = LinearEasing), if (reverse) RepeatMode.Reverse else RepeatMode.Restart),
        label = "connectPhase",
    )
}

/* ---------------- looks ---------------- */

/** on for the screens drawn over the camera, which stay dark whatever the theme is */
internal val LocalConnectAlwaysDark = androidx.compose.runtime.staticCompositionLocalOf { false }

/** the light theme is on (and this screen follows it) */
internal val ConnectLight: Boolean
    @Composable get() = !LocalConnectAlwaysDark.current && !AppThemeState.palette.isDark

/** text and icons on the page */
internal val ConnectInk: Color
    @Composable get() = if (LocalConnectAlwaysDark.current) Color.White else AppThemeState.palette.primary

/** the see-through box behind a row, a tile or a round button */
internal val ConnectGlass: Color
    @Composable get() = if (ConnectLight) Color.White.copy(alpha = 0.72f) else LtGlass

/** the one solid button: white on dark, dark on light */
internal val ConnectSolid: Color @Composable get() = if (ConnectLight) AppThemeState.palette.primary else Color.White
internal val ConnectOnSolid: Color @Composable get() = if (ConnectLight) Color.White else Color(0xFF1A0A04)

/** is the person's own picture behind the whole app */
@Composable
internal fun rememberWallpaperOn(): Boolean {
    val wallpaper by com.mochyy.mochymusic.ui.theme.CustomBackgroundStore.config.collectAsState()
    return wallpaper.enabled && !wallpaper.localFilePath.isNullOrBlank()
}

/** the page's colours from a cover's 24 px copy, darkened (or washed out, in the light theme) so the text reads; the person's own picture is left to show */
@Composable
internal fun ConnectBackdrop(coverUrl: String?, vignette: Float = 0.7f) {
    val page = AppThemeState.palette.page
    when {
        !LocalConnectAlwaysDark.current && rememberWallpaperOn() -> Box(Modifier.fillMaxSize().background(page.copy(alpha = 0.58f)))
        ConnectLight -> Box(Modifier.fillMaxSize().background(page)) {
            val tiny = rememberCoverRequest(coverUrl, 64, fixed = 24)
            if (tiny != null) {
                coil3.compose.AsyncImage(
                    tiny, null,
                    contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                    alpha = 0.34f,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(page.copy(alpha = 0.35f), page.copy(alpha = 0.2f), page.copy(alpha = 0.75f)))))
        }
        else -> Box(Modifier.fillMaxSize()) {
            CoverWash(coverUrl, Modifier.fillMaxSize())
            Box(
                Modifier.fillMaxSize().background(
                    Brush.radialGradient(
                        0.12f to Color.Transparent,
                        0.58f to Color.Black.copy(alpha = vignette * 0.7f),
                        1f to Color.Black.copy(alpha = vignette),
                    ),
                ),
            )
        }
    }
}

/** the round glass button of these screens, in the theme's ink */
@Composable
internal fun ConnectIconButton(icon: Int, description: String, onClick: () -> Unit) =
    LtIconButton(icon = icon, description = description, onClick = onClick, container = ConnectGlass, tint = ConnectInk)

@Composable
internal fun ConnectTopBar(
    modifier: Modifier = Modifier,
    start: @Composable () -> Unit,
    center: (@Composable () -> Unit)? = null,
    end: (@Composable () -> Unit)? = null,
) {
    Box(modifier.fillMaxWidth().padding(top = ltTopInset() + 8.dp).padding(horizontal = 16.dp).heightIn(min = 48.dp)) {
        Box(Modifier.align(Alignment.CenterStart)) { start() }
        if (center != null) Box(Modifier.align(Alignment.Center)) { center() }
        if (end != null) Box(Modifier.align(Alignment.CenterEnd)) { end() }
    }
}

@Composable
internal fun ConnectBack(onClick: () -> Unit, close: Boolean = false) =
    ConnectIconButton(
        icon = if (close) R.drawable.close else R.drawable.arrow_back,
        description = stringResource(if (close) R.string.connect_close else R.string.connect_back),
        onClick = onClick,
    )

@Composable
internal fun ConnectTitle(text: String, sub: String? = null, modifier: Modifier = Modifier, size: Int = 46) {
    Column(modifier) {
        LtText(
            text,
            size = size.sp,
            weight = FontWeight.ExtraBold,
            color = ConnectInk,
            letterSpacing = (-size * 0.015f).sp,
            lineHeight = (size * 1.12f).sp,
        )
        if (sub != null) {
            LtText(sub, size = 16.sp, color = ConnectInk.copy(alpha = 0.78f), lineHeight = 22.sp, modifier = Modifier.padding(top = 8.dp))
        }
    }
}

/** a 56 dp pill: white when [filled], soft glass otherwise */
@Composable
internal fun ConnectButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    filled: Boolean = false,
    enabled: Boolean = true,
    icon: ImageVector? = null,
) {
    val fg = if (filled) ConnectOnSolid else ConnectInk
    Row(
        modifier
            .heightIn(min = 56.dp)
            .clip(RoundedCornerShape(28.dp))
            .background(if (filled) ConnectSolid.copy(alpha = if (enabled) 1f else 0.4f) else ConnectGlass)
            .clickable(enabled = enabled, role = androidx.compose.ui.semantics.Role.Button, onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) Icon(icon, null, tint = fg.copy(alpha = if (enabled) 1f else 0.5f), modifier = Modifier.size(20.dp))
        LtText(text, size = 15.sp, weight = FontWeight.SemiBold, color = if (enabled) fg else fg.copy(alpha = 0.5f))
    }
}

/** the short message from Connect (a refusal, a lost link), cleared by itself after a few seconds */
@Composable
internal fun ConnectNoticeHost(modifier: Modifier = Modifier) {
    val notice by DezzyConnectSession.notice.collectAsState()
    val error by DezzyConnect.error.collectAsState()
    val message = notice ?: error
    LaunchedEffect(message) {
        if (message == null) return@LaunchedEffect
        delay(5_000)
        DezzyConnectSession.clearNotice()
        DezzyConnect.clearError()
    }
    if (message != null) {
        Box(
            modifier
                .padding(horizontal = 16.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(Color(0xE6222224))
                .clickable {
                    DezzyConnectSession.clearNotice()
                    DezzyConnect.clearError()
                }
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .semantics { liveRegion = LiveRegionMode.Polite },
        ) {
            LtText(message, color = Color.White, size = 14.sp, lineHeight = 19.sp)
        }
    }
}

/* ---------------- state ---------------- */

private fun videoCover(id: String?): String? = connectCoverUrl(id?.let { DezzyConnect.Now(it, "", "", false) })

/** the cover of what this phone is on (or what it controls elsewhere); null when nothing is on */
@Composable
internal fun rememberSelfCover(): String? {
    val empty = remember { MutableStateFlow<MediaMetadata?>(null) }
    val meta by (LocalPlayerConnection.current?.mediaMetadata ?: empty).collectAsState()
    val remote by DezzyConnectSession.remote.collectAsState()
    return videoCover(remote?.track?.id) ?: meta?.thumbnailUrl
}

/** is anything on to hand over: a song here, or one that this phone is controlling elsewhere */
@Composable
internal fun rememberHasMusic(): Boolean {
    val empty = remember { MutableStateFlow<MediaMetadata?>(null) }
    val meta by (LocalPlayerConnection.current?.mediaMetadata ?: empty).collectAsState()
    val remote by DezzyConnectSession.remote.collectAsState()
    return meta != null || remote != null
}

/** a device's type as a word (the picture says it already; this is for screen readers and labels) */
@Composable
internal fun deviceTypeName(form: DeviceForm): String = stringResource(
    when (form) {
        DeviceForm.Desktop -> R.string.connect_type_desktop
        DeviceForm.Laptop -> R.string.connect_type_laptop
        DeviceForm.Phone -> R.string.connect_type_phone
        DeviceForm.Tablet -> R.string.connect_type_tablet
        DeviceForm.Tv -> R.string.connect_type_tv
    },
)

/** what a device is doing, in a few words: what plays there, ready, or asleep */
@Composable
internal fun deviceStatus(device: DezzyConnect.Device): String = when {
    device.now != null && device.available -> stringResource(R.string.connect_status_playing, device.now.title)
    device.available -> stringResource(R.string.connect_status_ready)
    else -> stringResource(R.string.connect_status_asleep)
}

/** [LtText] with a text alignment (it has none); the same 12 sp floor */
@Composable
internal fun ConnectText(
    text: String,
    modifier: Modifier = Modifier,
    size: androidx.compose.ui.unit.TextUnit = 15.sp,
    weight: FontWeight = FontWeight.Medium,
    color: Color = ConnectInk,
    maxLines: Int = Int.MAX_VALUE,
    align: androidx.compose.ui.text.style.TextAlign = androidx.compose.ui.text.style.TextAlign.Start,
    lineHeight: androidx.compose.ui.unit.TextUnit = androidx.compose.ui.unit.TextUnit.Unspecified,
) {
    androidx.compose.material3.Text(
        text = text,
        modifier = modifier,
        fontFamily = com.mochyy.mochymusic.ui.theme.InterFontFamily,
        fontSize = if (size.value < 12f) 12.sp else size,
        fontWeight = weight,
        color = color,
        maxLines = maxLines,
        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
        textAlign = align,
        lineHeight = lineHeight,
    )
}

private var radarHolds = 0

/**
 * Keeps Dezzy Connect's radar open while this screen is on show (and optionally searches when it opens).
 * Several screens can hold it at once, so going from one to the next does not close it.
 */
@Composable
internal fun HoldRadarOpen(search: Boolean = false, onResume: () -> Unit = {}) {
    val owner = LocalLifecycleOwner.current
    val resumed by androidx.compose.runtime.rememberUpdatedState(onResume)
    DisposableEffect(owner) {
        var held = false
        fun hold(on: Boolean) {
            if (on == held) return
            held = on
            radarHolds += if (on) 1 else -1
            DezzyConnect.setRadarOpen(radarHolds > 0)
        }
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> {
                    hold(true)
                    if (search) DezzyConnectSession.search()
                }
                Lifecycle.Event.ON_RESUME -> resumed()
                Lifecycle.Event.ON_STOP -> hold(false)
                else -> Unit
            }
        }
        owner.lifecycle.addObserver(observer)
        onDispose {
            owner.lifecycle.removeObserver(observer)
            hold(false)
        }
    }
}

/**
 * A `dezzy://link?c=CODE` link only left its code in [com.mochyy.mochymusic.connect.link.DesktopLink.pendingCode]:
 * this opens the link screen, which shows the code and waits for the person to tap Link.
 */
@Composable
fun ConnectLinkOpener(navController: androidx.navigation.NavController) {
    val pending by com.mochyy.mochymusic.connect.link.DesktopLink.pendingCode.collectAsState()
    LaunchedEffect(pending) {
        if (pending != null && navController.currentDestination?.route != ConnectRoutes.Link) {
            navController.navigate(ConnectRoutes.Link) { launchSingleTop = true }
        }
    }
}
