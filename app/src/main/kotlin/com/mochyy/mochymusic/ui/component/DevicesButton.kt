// DevicesButton.kt: the player's "where does it play" button, one flat icon for every player style and the 3-dot menu.
// Off it is the plain cast icon, searching it blinks softly, connected it takes the cover's colour (and says the device where there's room),
// and when the connection drops it carries a warning. Tapping it calls [onClick] (the device screen opens from there), or sends the song again when it was lost.

package com.mochyy.mochymusic.ui.component

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mochyy.mochymusic.LocalArtworkColor
import com.mochyy.mochymusic.LocalPlayerConnection
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.ui.screens.calls.reducedMotion
import com.mochyy.mochymusic.ui.screens.devices.rememberDevicesLink
import com.mochyy.mochymusic.ui.theme.CircleShape
import kotlinx.coroutines.flow.MutableStateFlow

internal enum class DevicesPhase { Off, Searching, Connected, Lost }

/** Where the song sounds right now: [name] is the device when [phase] is Connected or Lost, null for this phone. */
@Immutable
internal class DevicesNow(val phase: DevicesPhase, val name: String?)

@Composable
internal fun rememberDevicesNow(): DevicesNow {
    val cast = LocalPlayerConnection.current?.service?.castConnectionHandler
    val castingTo by remember(cast) { cast?.castDeviceName ?: MutableStateFlow(null) }.collectAsState()
    val isCasting by remember(cast) { cast?.isCasting ?: MutableStateFlow(false) }.collectAsState()
    val isConnecting by remember(cast) { cast?.isConnecting ?: MutableStateFlow(false) }.collectAsState()
    val isReconnecting by remember(cast) { cast?.isReconnecting ?: MutableStateFlow(false) }.collectAsState()
    val castFailed by remember(cast) { cast?.castFailed ?: MutableStateFlow(false) }.collectAsState()
    val steering by rememberDevicesLink().remote.target.collectAsState()
    val name = steering?.name ?: castingTo?.takeIf { isCasting }
    val phase = when {
        steering != null -> DevicesPhase.Connected
        isCasting && castFailed && !isReconnecting -> DevicesPhase.Lost
        isConnecting || isReconnecting -> DevicesPhase.Searching
        isCasting -> DevicesPhase.Connected
        else -> DevicesPhase.Off
    }
    return remember(phase, name) { DevicesNow(phase, name) }
}

/** The drawable for places that only take an icon (custom skins): the plain cast icon, or the connected one while it sounds elsewhere. */
@Composable
internal fun devicesIconRes(): Int =
    if (rememberDevicesNow().phase == DevicesPhase.Connected) R.drawable.cast_connected else R.drawable.cast

@Composable
internal fun DevicesButton(
    onClick: () -> Unit,
    tint: Color,
    modifier: Modifier = Modifier,
    box: Dp = 40.dp,
    glyph: Dp = 22.dp,
    // connected, the device's name is written beside the icon, only where the caller has room
    showName: Boolean = false,
    accent: Color = LocalArtworkColor.current,
) {
    val now = rememberDevicesNow()
    val cast = LocalPlayerConnection.current?.service?.castConnectionHandler
    val reduced = reducedMotion(LocalContext.current)
    // only while looking: the blink keeps redrawing, so a resting button doesn't run it
    val blink = if (now.phase == DevicesPhase.Searching && !reduced) {
        val t by rememberInfiniteTransition(label = "devices").animateFloat(
            initialValue = 1f,
            targetValue = 0.3f,
            animationSpec = infiniteRepeatable(tween(750), RepeatMode.Reverse),
            label = "blink",
        )
        t
    } else {
        1f
    }
    val warn = Color(0xFFFF5A45)
    val color = when (now.phase) {
        DevicesPhase.Connected -> accent
        DevicesPhase.Lost -> warn
        else -> tint
    }
    val label = when (now.phase) {
        DevicesPhase.Connected -> stringResource(R.string.dispositivos_btn_connected, now.name.orEmpty())
        DevicesPhase.Lost -> stringResource(R.string.dispositivos_btn_lost)
        DevicesPhase.Searching -> stringResource(R.string.dispositivos_btn_searching)
        DevicesPhase.Off -> stringResource(R.string.dispositivos_btn_desc)
    }
    val text = when {
        !showName -> null
        now.phase == DevicesPhase.Connected -> now.name
        now.phase == DevicesPhase.Lost -> stringResource(R.string.dispositivos_retry)
        else -> null
    }
    Row(
        modifier
            .defaultMinSize(minWidth = box, minHeight = box)
            .clip(CircleShape)
            .clickable(role = Role.Button) {
                // the tv is still ours but the song didn't get there: it is sent again. Anything else opens the devices
                if (now.phase == DevicesPhase.Lost && cast != null && !cast.externalActive.value) cast.loadCurrentMedia() else onClick()
            }
            .padding(horizontal = if (text != null) 8.dp else 0.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(glyph + 2.dp), contentAlignment = Alignment.Center) {
            Icon(
                painter = painterResource(if (now.phase == DevicesPhase.Connected) R.drawable.cast_connected else R.drawable.cast),
                contentDescription = label,
                tint = color,
                modifier = Modifier.size(glyph).alpha(blink),
            )
            if (now.phase == DevicesPhase.Lost) {
                Icon(
                    painter = painterResource(R.drawable.warning),
                    contentDescription = null,
                    tint = warn,
                    modifier = Modifier.size(glyph * 0.5f).align(Alignment.TopEnd),
                )
            }
        }
        if (text != null) {
            Text(
                text = text,
                color = color,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 6.dp).widthIn(max = 140.dp),
            )
        }
    }
}
