// ListenTogetherPeopleScreen.kt: everyone around the song that plays (a list past six), the room code and the way out

package com.mochyy.mochymusic.ui.screens.listentogether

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
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.ui.player.share.item.ItemShare
import com.mochyy.mochymusic.ui.player.share.item.ShareItem
import com.mochyy.mochymusic.ui.player.share.item.ShareKind
import com.mochyy.mochymusic.listentogether.UserInfo
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private val OrbWidth = 112.dp
private val FaceSize = 76.dp
private const val CircleMax = 6

@Composable
fun ListenTogetherPeopleScreen(navController: NavController, viewModel: ListenTogetherViewModel = hiltViewModel()) {
    val room by viewModel.roomState.collectAsStateWithLifecycle()
    val buffering by viewModel.bufferingUsers.collectAsStateWithLifecycle()
    RoomGoneEffect(navController, room != null)
    val state = room ?: return
    val context = LocalContext.current
    // the host first, then the others as they came in
    val people = remember(state.users, state.hostId) {
        state.users.filter { it.isConnected }.sortedByDescending { it.userId == state.hostId || it.isHost }
    }
    fun isLoading(user: UserInfo) = user.userId in buffering || user.username in buffering

    ProvideLtAccent(state.currentTrack?.thumbnail) {
    Box(Modifier.fillMaxSize()) {
        CoverWash(state.currentTrack?.thumbnail)
        Column(Modifier.fillMaxSize()) {
            Row(
                Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = ltTopInset() + 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                LtIconButton(R.drawable.arrow_back, stringResource(R.string.lab_back), { navController.navigateUp() })
                LtText(
                    stringResource(R.string.lt_listening_count, people.size),
                    size = 17.sp,
                    weight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                Box(Modifier.size(48.dp))
            }

            Box(Modifier.weight(1f).fillMaxWidth()) {
                if (people.size <= CircleMax) {
                    PeopleCircle(people, state.currentTrack?.thumbnail, state.hostId, ::isLoading)
                } else {
                    LazyColumn(
                        Modifier.fillMaxSize(),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(people, key = { it.userId }) { user ->
                            PersonRow(user, isHost = user.userId == state.hostId || user.isHost, loading = isLoading(user))
                        }
                    }
                }
            }

            // the room code, big, with the share button
            val shareText = stringResource(R.string.lt_share_text, state.roomCode)
            Row(
                Modifier
                    .padding(horizontal = 16.dp)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(28.dp))
                    .background(LtGlass)
                    .padding(start = 20.dp, end = 16.dp, top = 14.dp, bottom = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    LtText(stringResource(R.string.lt_room_code_label), size = 13.sp, color = LtSoft)
                    LtText(state.roomCode, size = 32.sp, weight = FontWeight.ExtraBold, letterSpacing = 5.sp, maxLines = 1)
                }
                LtIconButton(
                    R.drawable.share,
                    stringResource(R.string.lt_share_code),
                    {
                        ItemShare.open(
                            ShareItem(
                                kind = ShareKind.ROOM,
                                title = context.getString(R.string.lt_title),
                                code = state.roomCode,
                                open = mapOf("c" to state.roomCode),
                                text = shareText,
                            ),
                        )
                    },
                    container = Color.White,
                    tint = Color.Black,
                )
            }
            Box(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp)
                    .clickable {
                        viewModel.leaveRoom()
                        navController.popBackStack(LtRoutes.Room, inclusive = true)
                    }
                    .padding(bottom = 0.dp),
                contentAlignment = Alignment.Center,
            ) {
                LtText(stringResource(R.string.listen_together_leave_room), size = 15.sp, weight = FontWeight.SemiBold, color = Color(0xFFFFB0B0))
            }
            androidx.compose.foundation.layout.Spacer(Modifier.height(ltBottomInset() + 8.dp))
        }
    }
    }
}

/** up to six people on an ellipse round the cover, the first (the host) at the top */
@Composable
private fun PeopleCircle(
    people: List<UserInfo>,
    cover: String?,
    hostId: String,
    isLoading: (UserInfo) -> Boolean,
) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val rx = maxWidth * 0.34f
        val ry = minOf(rx * 1.38f, (maxHeight - 150.dp) / 2f).coerceAtLeast(rx * 0.8f)
        val cx = maxWidth / 2f
        val cy = maxHeight / 2f - 10.dp
        // the two thin rings of the sketch
        Box(
            Modifier.fillMaxSize().drawBehind {
                val line = Color.White.copy(alpha = 0.14f)
                val c = androidx.compose.ui.geometry.Offset(cx.toPx(), cy.toPx())
                drawCircle(line, radius = rx.toPx() * 1.25f, center = c, style = Stroke(1.5.dp.toPx()))
                drawCircle(line, radius = rx.toPx() * 0.8f, center = c, style = Stroke(1.5.dp.toPx()))
            },
        )
        CoverArt(
            cover, 132.dp, CircleShape,
            Modifier.offset(x = cx - 66.dp, y = cy - 66.dp),
        )
        val count = people.size.coerceAtLeast(1)
        people.forEachIndexed { index, user ->
            val angle = -PI / 2 + 2 * PI * index / count
            val x = cx + rx * cos(angle).toFloat()
            val y = cy + ry * sin(angle).toFloat()
            Orb(
                user = user,
                isHost = user.userId == hostId || user.isHost,
                loading = isLoading(user),
                modifier = Modifier.offset(x = x - OrbWidth / 2f, y = y - FaceSize / 2f),
            )
        }
    }
}

@Composable
private fun Orb(user: UserInfo, isHost: Boolean, loading: Boolean, modifier: Modifier) {
    val status = statusText(isHost, loading)
    Column(
        modifier.width(OrbWidth).semantics(mergeDescendants = true) { contentDescription = "${user.username}, $status" },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        FaceWithState(user, FaceSize, isHost, loading)
        LtText(user.username, size = 15.sp, weight = FontWeight.SemiBold, maxLines = 1, modifier = Modifier.padding(top = 6.dp))
        LtText(status, size = 13.sp, color = LtSoft, maxLines = 1)
    }
}

@Composable
private fun statusText(isHost: Boolean, loading: Boolean): String = stringResource(
    when {
        isHost -> R.string.lt_role_host
        loading -> R.string.lt_role_loading
        else -> R.string.lt_role_listening
    },
)

/** the face; the host wears a warm ring and someone still loading a turning one */
@Composable
private fun FaceWithState(user: UserInfo, size: Dp, isHost: Boolean, loading: Boolean) {
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        Face(user.username, user.userId, size, ring = if (isHost) LtAccent else null)
        if (loading) LoadingRing(size)
    }
}

/** a quarter of a ring turning round the face; only composed while somebody really loads */
@Composable
private fun LoadingRing(size: Dp) {
    val turn = rememberInfiniteTransition(label = "loading").animateFloat(
        0f, 360f, infiniteRepeatable(tween(1200, easing = LinearEasing), RepeatMode.Restart), label = "turn",
    )
    Box(
        Modifier
            .size(size + 14.dp)
            .graphicsLayer { rotationZ = turn.value }
            .drawBehind {
                val stroke = 4.dp.toPx()
                drawCircle(Color.White.copy(alpha = 0.18f), style = Stroke(stroke))
                drawArc(
                    Color.White, startAngle = -90f, sweepAngle = 90f, useCenter = false,
                    style = Stroke(stroke, cap = androidx.compose.ui.graphics.StrokeCap.Round),
                    topLeft = androidx.compose.ui.geometry.Offset(stroke / 2, stroke / 2),
                    size = androidx.compose.ui.geometry.Size(this.size.width - stroke, this.size.height - stroke),
                )
            },
    )
}

@Composable
private fun PersonRow(user: UserInfo, isHost: Boolean, loading: Boolean) {
    val status = statusText(isHost, loading)
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(LtGlass)
            .padding(8.dp)
            .semantics(mergeDescendants = true) { contentDescription = "${user.username}, $status" },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        FaceWithState(user, 48.dp, isHost, loading)
        Column(Modifier.weight(1f)) {
            LtText(user.username, size = 16.sp, weight = FontWeight.SemiBold, maxLines = 1)
            LtText(status, size = 13.sp, color = LtSoft, maxLines = 1)
        }
    }
}
