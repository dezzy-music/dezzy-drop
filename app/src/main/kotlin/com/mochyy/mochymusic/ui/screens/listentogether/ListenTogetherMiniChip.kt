// ListenTogetherMiniChip.kt: the faces and the chat button the mini player shows only while you are in a room

package com.mochyy.mochymusic.ui.screens.listentogether

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.background
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mochyy.mochymusic.R

private val ChipFace = 22.dp
private val ChipButton = 48.dp

/** what the mini player needs to know: nothing (width 0) without a room, otherwise who is there */
@Immutable
class MiniRoomChip(val width: Dp, val people: List<Pair<String, String>>, val count: Int)

private val NoRoomChip = MiniRoomChip(0.dp, emptyList(), 0)

/** Without a room this reads one flow that holds null and does nothing else. */
@Composable
fun rememberMiniRoomChip(): MiniRoomChip {
    val client = rememberListenTogetherClient()
    val room by client.roomState.collectAsState()
    val state = room ?: return NoRoomChip
    val shown = state.users.take(2).map { it.username to it.userId }
    return remember(shown, state.users.size) {
        MiniRoomChip(facesWidth(shown.size, ChipFace) + 4.dp + ChipButton, shown, state.users.size)
    }
}

/** drawn over the pill at [x], fading out as the player opens; a tap opens the room */
@Composable
fun MiniRoomChipView(chip: MiniRoomChip, x: Dp, pillHeight: Dp, progress: () -> Float, onOpen: () -> Unit) {
    // gone (and no longer tappable) by halfway open, like the mini player's own title
    val shown by remember(progress) { androidx.compose.runtime.derivedStateOf { progress() < 0.5f } }
    if (!shown) return
    val description = stringResource(R.string.lt_mini_cd, chip.count)
    val chatDescription = stringResource(R.string.lt_open_chat)
    Row(
        Modifier
            .offset(x = x, y = (pillHeight - ChipButton) / 2)
            .graphicsLayer { alpha = (1f - progress() / 0.5f).coerceIn(0f, 1f) }
            .semantics { contentDescription = description },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Faces(chip.people, ChipFace)
        Box(
            Modifier
                .size(ChipButton)
                .clip(CircleShape)
                .clickable(role = Role.Button, onClick = onOpen)
                .semantics { contentDescription = chatDescription },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(R.drawable.chat_msg),
                contentDescription = null,
                tint = androidx.compose.material3.MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(22.dp),
            )
        }
    }
}
