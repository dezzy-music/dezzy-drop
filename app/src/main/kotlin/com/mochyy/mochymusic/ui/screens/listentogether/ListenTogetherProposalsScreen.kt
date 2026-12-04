// ListenTogetherProposalsScreen.kt: the host's stack of suggested songs, one card at a time: discard or accept

package com.mochyy.mochymusic.ui.screens.listentogether

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.listentogether.RoomRole

@Composable
fun ListenTogetherProposalsScreen(navController: NavController, viewModel: ListenTogetherViewModel = hiltViewModel()) {
    val room by viewModel.roomState.collectAsStateWithLifecycle()
    val role by viewModel.role.collectAsStateWithLifecycle()
    val suggestions by viewModel.pendingSuggestions.collectAsStateWithLifecycle()
    RoomGoneEffect(navController, room != null)
    val isHost = role == RoomRole.HOST
    val top = suggestions.firstOrNull()

    ProvideLtAccent(room?.currentTrack?.thumbnail) {
    Box(Modifier.fillMaxSize()) {
        CoverWash(top?.trackInfo?.thumbnail ?: room?.currentTrack?.thumbnail)
        Column(Modifier.fillMaxSize()) {
            Row(
                Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = ltTopInset() + 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                LtIconButton(R.drawable.arrow_back, stringResource(R.string.lab_back), { navController.navigateUp() })
                LtText(
                    stringResource(R.string.lt_proposals),
                    size = 17.sp,
                    weight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f).padding(start = 12.dp),
                )
                Box(Modifier.size(48.dp))
            }

            if (top == null || !isHost) {
                Box(Modifier.weight(1f).fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                    LtText(
                        stringResource(if (isHost) R.string.lt_no_proposals else R.string.lt_proposals_guest),
                        size = 16.sp,
                        color = LtSoft,
                    )
                }
            } else {
                BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                    val cardHeight = minOf(maxHeight - 56.dp, (maxWidth - 48.dp) * 440f / 342f)
                    val cardWidth = cardHeight * 342f / 440f
                    Box(Modifier.fillMaxSize().padding(top = 40.dp), contentAlignment = Alignment.TopCenter) {
                        // the two cards waiting behind, peeking over the top
                        suggestions.drop(1).take(2).withIndex().reversed().forEach { (i, next) ->
                            val depth = i + 1
                            CoverFill(
                                next.trackInfo.thumbnail,
                                Modifier
                                    .size(cardWidth, cardHeight)
                                    .graphicsLayer {
                                        transformOrigin = TransformOrigin(0.5f, 0f)
                                        val s = 1f - 0.08f * depth
                                        scaleX = s
                                        scaleY = s
                                        translationY = -17.dp.toPx() * depth
                                    }
                                    .alpha(if (depth == 1) 0.8f else 0.5f)
                                    .clip(RoundedCornerShape(40.dp)),
                            )
                        }
                        val track = top.trackInfo
                        Box(Modifier.size(cardWidth, cardHeight).clip(RoundedCornerShape(40.dp))) {
                            CoverFill(track.thumbnail, Modifier.fillMaxSize())
                            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.5f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.85f))))
                            Row(
                                Modifier
                                    .padding(16.dp)
                                    .clip(RoundedCornerShape(24.dp))
                                    .background(Color.Black.copy(alpha = 0.45f))
                                    .padding(start = 6.dp, end = 16.dp, top = 6.dp, bottom = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Face(top.fromUsername, top.fromUserId, 28.dp)
                                LtText(stringResource(R.string.lt_suggests, top.fromUsername), size = 15.sp, weight = FontWeight.SemiBold, maxLines = 1)
                            }
                            Column(Modifier.align(Alignment.BottomStart).padding(22.dp)) {
                                LtText(track.title, size = 38.sp, weight = FontWeight.ExtraBold, letterSpacing = (-1.5).sp, lineHeight = 42.sp, maxLines = 2)
                                LtText(track.artist, size = 18.sp, color = LtSoft, maxLines = 1)
                            }
                        }
                    }
                }
                Row(
                    Modifier.fillMaxWidth().padding(top = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(28.dp, Alignment.CenterHorizontally),
                ) {
                    LtIconButton(
                        R.drawable.close, stringResource(R.string.lt_discard),
                        { viewModel.rejectSuggestion(top.suggestionId) },
                        size = 84.dp, iconSize = 34.dp,
                    )
                    LtIconButton(
                        R.drawable.check, stringResource(R.string.lt_accept),
                        { viewModel.approveSuggestion(top.suggestionId) },
                        size = 84.dp, iconSize = 34.dp, container = LtAccent, tint = LtAccentInk,
                    )
                }
                Box(Modifier.fillMaxWidth().padding(top = 14.dp), contentAlignment = Alignment.Center) {
                    if (suggestions.size > 1) {
                        LtText(stringResource(R.string.lt_more_left, suggestions.size - 1), size = 15.sp, color = LtSoft)
                    }
                }
            }
            androidx.compose.foundation.layout.Spacer(Modifier.height(ltBottomInset() + 12.dp))
        }
    }
    }
}
