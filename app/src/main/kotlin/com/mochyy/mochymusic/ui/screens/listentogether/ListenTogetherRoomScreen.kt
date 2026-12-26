// ListenTogetherRoomScreen.kt: the room: the cover is the page, the chat floats over it and fades, the song's controls sit below

package com.mochyy.mochymusic.ui.screens.listentogether

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.NavController
import com.mochyy.mochymusic.LocalPlayerConnection
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.ui.player.share.item.ItemShare
import com.mochyy.mochymusic.ui.player.share.item.ShareItem
import com.mochyy.mochymusic.ui.player.share.item.ShareKind
import com.mochyy.mochymusic.listentogether.ChatMessagePayload
import com.mochyy.mochymusic.listentogether.RoomRole
import kotlinx.coroutines.delay

/** how long a chat line floats over the cover before it fades */
private const val FloatMs = 7_000L

@Composable
fun ListenTogetherRoomScreen(navController: NavController, viewModel: ListenTogetherViewModel = hiltViewModel()) {
    val room by viewModel.roomState.collectAsStateWithLifecycle()
    val role by viewModel.role.collectAsStateWithLifecycle()
    val messages by viewModel.messages.collectAsStateWithLifecycle()
    val suggestions by viewModel.pendingSuggestions.collectAsStateWithLifecycle()
    RoomGoneEffect(navController, room != null)
    val state = room ?: return
    val track = state.currentTrack
    val isHost = role == RoomRole.HOST
    val canControl = isHost || state.settings?.allowGuestsToControlPlayback == true
    val context = LocalContext.current
    val pc = LocalPlayerConnection.current
    val playing = pc?.isPlaying?.collectAsStateWithLifecycle()?.value ?: state.isPlaying

    ProvideLtAccent(track?.thumbnail) {
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        CoverHero(track?.thumbnail, 520.dp)
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
        ) {
            Spacer(Modifier.height(282.dp))
            FloatingChat(messages)
            Spacer(Modifier.height(18.dp))
            LtText(
                track?.title?.ifBlank { null } ?: stringResource(R.string.lt_nothing_playing),
                size = 52.sp,
                weight = FontWeight.ExtraBold,
                letterSpacing = (-2.5).sp,
                lineHeight = 56.sp,
                maxLines = 2,
            )
            if (!track?.artist.isNullOrBlank()) {
                LtText(track?.artist.orEmpty(), size = 18.sp, color = LtSoft, maxLines = 1)
            }
            Spacer(Modifier.height(16.dp))
            RoomProgress(durationFallback = track?.duration ?: 0L, playing = playing)
            Controls(
                playing = playing,
                enabled = canControl && pc != null,
                onPrevious = { pc?.seekToPrevious() },
                onPlayPause = { pc?.togglePlayPause() },
                onNext = { pc?.seekToNext() },
            )
            if (!canControl) {
                LtText(
                    stringResource(R.string.lt_host_only_controls),
                    size = 13.sp,
                    color = LtSoft,
                    modifier = Modifier.padding(top = 4.dp).align(Alignment.CenterHorizontally),
                )
            }
            Spacer(Modifier.height(18.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val code = state.roomCode
                val shareText = stringResource(R.string.lt_share_text, code)
                LtPill(
                    text = code,
                    icon = R.drawable.share,
                    onClick = {
                        ItemShare.open(
                            ShareItem(
                                kind = ShareKind.ROOM,
                                title = context.getString(R.string.lt_title),
                                code = code,
                                open = mapOf("c" to code),
                                text = shareText,
                            ),
                        )
                    },
                    modifier = Modifier.weight(1f).semantics { contentDescription = shareText },
                )
                if (isHost) {
                    LtPill(
                        text = stringResource(R.string.lt_proposals),
                        icon = R.drawable.queue_music,
                        onClick = { navController.navigate(LtRoutes.Proposals) },
                        modifier = Modifier.weight(1f),
                        trailing = { if (suggestions.isNotEmpty()) CountBadge(suggestions.size) },
                    )
                }
            }
            Spacer(Modifier.height(16.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val openChat = { navController.navigate(LtRoutes.Chat); Unit }
                Row(
                    Modifier
                        .weight(1f)
                        .heightIn(min = 56.dp)
                        .clip(RoundedCornerShape(28.dp))
                        .background(LtGlass)
                        .clickable(onClick = openChat)
                        .padding(horizontal = 18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    LtText(stringResource(R.string.lt_write_to_room), size = 15.sp, color = LtSoft, maxLines = 1)
                }
                LtIconButton(
                    icon = R.drawable.social_messages,
                    description = stringResource(R.string.lt_open_chat),
                    onClick = openChat,
                    size = 56.dp,
                    container = Color.White,
                    tint = Color.Black,
                )
            }
            Spacer(Modifier.height(ltBottomInset() + 22.dp))
        }
        Row(
            Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, top = ltTopInset() + 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            LtIconButton(R.drawable.arrow_back, stringResource(R.string.lab_back), { navController.navigateUp() })
            val peopleCd = stringResource(R.string.lt_people_cd)
            Row(
                Modifier
                    .height(48.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(LtGlass)
                    .clickable { navController.navigate(LtRoutes.People) }
                    .semantics { contentDescription = "$peopleCd, ${state.users.size}" }
                    .padding(start = 9.dp, end = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Faces(state.users.take(4).map { it.username to it.userId }, 30.dp)
                LtText(state.users.size.toString(), size = 15.sp, weight = FontWeight.SemiBold)
            }
        }
    }
    }
}

/** leaves every room page when the room is gone (left, kicked, ended) */
@Composable
internal fun RoomGoneEffect(navController: NavController, inRoom: Boolean) {
    LaunchedEffect(inRoom) {
        if (!inRoom) navController.popBackStack(LtRoutes.Room, inclusive = true)
    }
}

@Composable
private fun CountBadge(count: Int) {
    Box(
        Modifier
            .size(width = if (count > 9) 28.dp else 22.dp, height = 22.dp)
            .clip(RoundedCornerShape(11.dp))
            .background(LtAccent),
        contentAlignment = Alignment.Center,
    ) {
        LtText(count.toString(), size = 13.sp, weight = FontWeight.SemiBold, color = LtAccentInk)
    }
}

/** the last two lines of chat over the cover; they fade after a few seconds and come back with the next message */
@Composable
private fun FloatingChat(messages: List<ChatMessagePayload>) {
    var visible by remember { mutableStateOf(false) }
    val last = messages.lastOrNull()?.messageId
    LaunchedEffect(last) {
        if (last == null) return@LaunchedEffect
        visible = true
        delay(FloatMs)
        visible = false
    }
    val alpha by animateFloatAsState(if (visible) 1f else 0f, tween(600), label = "floatingChat")
    Column(
        Modifier.heightIn(min = 96.dp).alpha(alpha),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (alpha > 0f) {
            val shown = messages.takeLast(2)
            shown.forEachIndexed { index, message ->
                val older = shown.size == 2 && index == 0
                Row(
                    Modifier
                        .alpha(if (older) 0.55f else 1f)
                        .clip(RoundedCornerShape(20.dp))
                        .background(Color.Black.copy(alpha = 0.38f))
                        .padding(start = 6.dp, end = 14.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Face(message.username, message.userId, 28.dp)
                    LtText(
                        message.username + " " + chatPreview(message),
                        size = 14.sp,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

/** the bar and its two times: the position is read while drawing, so the page itself does not recompose every tick */
@Composable
private fun RoomProgress(durationFallback: Long, playing: Boolean) {
    val pc = LocalPlayerConnection.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val position = remember { mutableLongStateOf(0L) }
    val duration = remember { mutableLongStateOf(durationFallback) }
    LaunchedEffect(pc, playing, durationFallback) {
        if (pc == null) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                position.longValue = pc.effectivePositionMs
                duration.longValue = pc.effectiveDurationMs.takeIf { it > 0 } ?: durationFallback
                delay(if (playing) 250 else 1000)
            }
        }
    }
    val progressCd = stringResource(R.string.lt_progress_cd)
    val accent = LtAccent
    Box(
        Modifier
            .fillMaxWidth()
            .height(6.dp)
            .semantics { contentDescription = progressCd }
            .drawBehind {
                val radius = CornerRadius(3.dp.toPx())
                drawRoundRect(Color.White.copy(alpha = 0.2f), size = size, cornerRadius = radius)
                val total = duration.longValue
                val fraction = if (total > 0) (position.longValue.toFloat() / total).coerceIn(0f, 1f) else 0f
                drawRoundRect(accent, size = Size(size.width * fraction, size.height), cornerRadius = radius)
            },
    )
    val seconds by remember { derivedStateOf { position.longValue / 1000L } }
    Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        LtText(formatMs(seconds * 1000L), size = 13.sp, color = LtSoft)
        LtText(formatMs(duration.longValue), size = 13.sp, color = LtSoft)
    }
}

@Composable
private fun Controls(
    playing: Boolean,
    enabled: Boolean,
    onPrevious: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().padding(top = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(34.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LtIconButton(R.drawable.skip_previous, stringResource(R.string.lt_previous), onPrevious, size = 56.dp, glass = false, iconSize = 38.dp, enabled = enabled)
        Box(
            Modifier
                .size(84.dp)
                .clip(RoundedCornerShape(30.dp))
                .background(if (enabled) LtAccent else LtAccent.copy(alpha = 0.35f))
                .clickable(enabled = enabled, onClick = onPlayPause),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(if (playing) R.drawable.pause else R.drawable.play),
                contentDescription = stringResource(if (playing) R.string.lt_pause else R.string.lt_play),
                tint = LtAccentInk,
                modifier = Modifier.size(38.dp),
            )
        }
        LtIconButton(R.drawable.skip_next, stringResource(R.string.lt_next), onNext, size = 56.dp, glass = false, iconSize = 38.dp, enabled = enabled)
    }
}
