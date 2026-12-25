// ConnectMiniChip.kt: the pill the mini player shows only while music is sounding through Dezzy Connect; same place and pattern as the Listen Together chip

package com.mochyy.mochymusic.ui.screens.connect

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.connect.DezzyConnectSession
import com.mochyy.mochymusic.ui.screens.listentogether.LtGlass

private val ChipWidth = 116.dp
private val ChipHeight = 32.dp
private val ChipTouch = 48.dp

/** what the mini player needs: nothing (width 0) without a session, otherwise the real name of the other device */
@Immutable
class MiniConnectChip(val width: Dp, val name: String)

private val NoConnectChip = MiniConnectChip(0.dp, "")

@Composable
fun rememberMiniConnectChip(): MiniConnectChip {
    val role by DezzyConnectSession.role.collectAsState()
    val members by DezzyConnectSession.members.collectAsState()
    val hub by DezzyConnectSession.hub.collectAsState()
    val name = when (role) {
        null -> null
        DezzyConnectSession.Role.HOST, DezzyConnectSession.Role.FOLLOWER -> hub?.name
        else -> members.firstOrNull()?.name
    } ?: return NoConnectChip
    return remember(name) { MiniConnectChip(ChipWidth + 4.dp, name) }
}

/** drawn over the pill at [x], fading out as the player opens; a tap opens the session */
@Composable
fun MiniConnectChipView(chip: MiniConnectChip, x: Dp, pillHeight: Dp, progress: () -> Float, onOpen: () -> Unit) {
    val shown by remember(progress) { derivedStateOf { progress() < 0.5f } }
    if (!shown) return
    val description = stringResource(R.string.connect_mini_cd, chip.name)
    Box(
        Modifier
            .offset(x = x, y = (pillHeight - ChipTouch) / 2)
            .width(ChipWidth)
            .height(ChipTouch)
            .graphicsLayer { alpha = (1f - progress() / 0.5f).coerceIn(0f, 1f) }
            .clip(CircleShape)
            .clickable(role = Role.Button, onClick = onOpen)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Row(
            Modifier.width(ChipWidth).height(ChipHeight).clip(CircleShape).background(LtGlass).padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(8.dp).clip(CircleShape).background(Color(0xFFFFC2A3)))
            ConnectText(chip.name, Modifier.padding(start = 8.dp), size = 12.sp, weight = FontWeight.SemiBold, color = Color.White, maxLines = 1)
        }
    }
}
