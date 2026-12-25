/*
 * Dezzy Project Original (2026)
 * Dezzy (github.com/dezzy-music)
 * Licensed Under GPL-3.0 | see git history for contributors
 * Ported from OpenTune (ui/player/MiniPlayer.kt and MiniPlayerComponents.kt)
 */

package com.mochyy.mochymusic.ui.firma

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.mochyy.mochymusic.LocalPlayerConnection
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.ui.player.LikeBurstState
import com.mochyy.mochymusic.ui.player.LikeSlot
import com.mochyy.mochymusic.ui.player.likeButtonTarget
import com.mochyy.mochymusic.ui.theme.rememberCoverThemeColor

enum class FirmaMiniPlayerVariant {
    /** Floating light pill shown above the bottom navigation bar (Screens 1-3). */
    LIGHT_PILL,
    /** Dark bar with a subtle glow tinted from the playing cover (Screen 4). */
    DARK_GLOW,
}

/**
 * Dezzy Firma mini player wired to Dezzy's real [PlayerConnection].
 * Enforces single-line ellipsis on title and artist so text never overlaps controls.
 */
@Composable
fun FirmaMiniPlayer(
    variant: FirmaMiniPlayerVariant,
    onExpand: () -> Unit,
    modifier: Modifier = Modifier,
    likeBurst: LikeBurstState? = null,
) {
    val playerConnection = LocalPlayerConnection.current ?: return
    if (com.mochyy.mochymusic.ui.screens.dj.rememberDjHostOnAir(playerConnection)) {
        // the host is on air: who is talking and a skip button, nothing else to touch
        com.mochyy.mochymusic.ui.screens.dj.DjHostMiniRow(
            connection = playerConnection,
            ink = Color(0xFF141414),
            faint = Color(0xFF555555),
            onExpand = onExpand,
            modifier = modifier.padding(horizontal = 12.dp).clip(CircleShape).background(Color(0xFFF5F5F5)).height(60.dp),
        )
        return
    }
    val mediaMetadata by playerConnection.mediaMetadata.collectAsState()
    val isPlaying by playerConnection.isEffectivelyPlaying.collectAsState()
    val currentSong by playerConnection.currentSong.collectAsState(initial = null)
    val canSkipPrevious by playerConnection.canSkipPrevious.collectAsState()
    val canSkipNext by playerConnection.canSkipNext.collectAsState()
    val metadata = mediaMetadata ?: return

    val title = metadata.title.ifBlank { stringResource(R.string.firma_mini_nothing_playing) }
    val artist = metadata.artists.joinToString(", ") { it.name }
        .ifBlank { stringResource(R.string.firma_mini_unknown_artist) }
    val liked = currentSong?.song?.liked == true
    val coverTint by rememberCoverThemeColor(metadata.thumbnailUrl)
    val miniStyleRaw by com.mochyy.mochymusic.utils.rememberPreference(
        com.mochyy.mochymusic.constants.FirmaMiniPlayerStyleKey,
        defaultValue = com.mochyy.mochymusic.constants.FirmaMiniPlayerStyle.PILL.name,
    )
    val miniStyle = runCatching {
        com.mochyy.mochymusic.constants.FirmaMiniPlayerStyle.valueOf(miniStyleRaw)
    }.getOrDefault(com.mochyy.mochymusic.constants.FirmaMiniPlayerStyle.PILL)
    val dynamicMiniColor by com.mochyy.mochymusic.utils.rememberPreference(
        com.mochyy.mochymusic.constants.FirmaDynamicMiniPlayerColorKey,
        defaultValue = false,
    )
    val miniBgStyle by com.mochyy.mochymusic.utils.rememberPreference(
        com.mochyy.mochymusic.constants.MiniPlayerBackgroundStyleKey,
        defaultValue = "DEFAULT",
    )
    val effectiveVariant = when {
        miniStyle == com.mochyy.mochymusic.constants.FirmaMiniPlayerStyle.GLOW_ANIMATED -> FirmaMiniPlayerVariant.DARK_GLOW
        miniBgStyle == "GRADIENT" || dynamicMiniColor -> FirmaMiniPlayerVariant.DARK_GLOW
        else -> variant
    }
    val styleModifier = modifier.then(
        when (miniStyle) {
            com.mochyy.mochymusic.constants.FirmaMiniPlayerStyle.CARD ->
                Modifier.padding(horizontal = 4.dp)
            com.mochyy.mochymusic.constants.FirmaMiniPlayerStyle.COMPACT ->
                Modifier.height(52.dp)
            else -> Modifier
        },
    )

    when (effectiveVariant) {
        FirmaMiniPlayerVariant.LIGHT_PILL -> {
            FirmaLightPillMiniPlayer(
                title = title,
                artist = artist,
                artworkUrl = metadata.thumbnailUrl,
                isPlaying = isPlaying,
                liked = liked,
                canSkipPrevious = canSkipPrevious,
                canSkipNext = canSkipNext,
                onExpand = onExpand,
                onPrevious = { playerConnection.seekToPrevious() },
                onTogglePlay = { playerConnection.togglePlayPause() },
                onNext = { playerConnection.seekToNext() },
                onToggleLike = {
                    // Mochy's like animation: a heart flies out of the button, never a plain toggle
                    if (likeBurst != null) likeBurst.likeFromButton(LikeSlot.PLAYER, liked, playerConnection::toggleLike)
                    else playerConnection.toggleLike()
                },
                likeBurst = likeBurst,
                modifier = styleModifier,
            )
        }
        FirmaMiniPlayerVariant.DARK_GLOW -> {
            val glowColor by animateColorAsState(
                targetValue = coverTint ?: MaterialTheme.colorScheme.primary.copy(alpha = 0.35f),
                animationSpec = spring(stiffness = Spring.StiffnessLow),
                label = "firmaMiniGlow",
            )
            FirmaDarkGlowMiniPlayer(
                title = title,
                artist = artist,
                artworkUrl = metadata.thumbnailUrl,
                glowColor = glowColor,
                isPlaying = isPlaying,
                liked = liked,
                canSkipPrevious = canSkipPrevious,
                canSkipNext = canSkipNext,
                onExpand = onExpand,
                onPrevious = { playerConnection.seekToPrevious() },
                onTogglePlay = { playerConnection.togglePlayPause() },
                onNext = { playerConnection.seekToNext() },
                onToggleLike = {
                    // Mochy's like animation: a heart flies out of the button, never a plain toggle
                    if (likeBurst != null) likeBurst.likeFromButton(LikeSlot.PLAYER, liked, playerConnection::toggleLike)
                    else playerConnection.toggleLike()
                },
                likeBurst = likeBurst,
                modifier = styleModifier,
            )
        }
    }
}

@Composable
private fun FirmaLightPillMiniPlayer(
    title: String,
    artist: String,
    artworkUrl: String?,
    isPlaying: Boolean,
    liked: Boolean,
    canSkipPrevious: Boolean,
    canSkipNext: Boolean,
    onExpand: () -> Unit,
    onPrevious: () -> Unit,
    onTogglePlay: () -> Unit,
    onNext: () -> Unit,
    onToggleLike: () -> Unit,
    likeBurst: LikeBurstState? = null,
    modifier: Modifier = Modifier,
) {
    val pillBg = Color(0xFFF5F5F5)
    val ink = Color(0xFF141414)
    val mutedInk = Color(0xFF555555)
    val likeColor = if (liked) MaterialTheme.colorScheme.primary else mutedInk

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
            .clip(CircleShape)
            .clickable(onClick = onExpand),
        shape = CircleShape,
        color = pillBg,
        shadowElevation = 6.dp,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(60.dp)
                .padding(start = 8.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AsyncImage(
                model = artworkUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(Color(0xFFDADADA)),
            )
            Spacer(Modifier.width(10.dp))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.Center,
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = ink,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = artist,
                    style = MaterialTheme.typography.bodySmall,
                    color = mutedInk,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(4.dp))
            IconButton(
                onClick = onPrevious,
                enabled = canSkipPrevious,
                modifier = Modifier.size(36.dp),
            ) {
                Icon(
                    painter = painterResource(R.drawable.skip_previous),
                    contentDescription = stringResource(R.string.firma_mini_previous),
                    tint = ink.copy(alpha = if (canSkipPrevious) 1f else 0.35f),
                    modifier = Modifier.size(20.dp),
                )
            }
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(ink)
                    .clickable(onClick = onTogglePlay),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(if (isPlaying) R.drawable.pause else R.drawable.play),
                    contentDescription = stringResource(if (isPlaying) R.string.firma_mini_pause else R.string.firma_mini_play),
                    tint = Color.White,
                    modifier = Modifier.size(20.dp),
                )
            }
            IconButton(
                onClick = onNext,
                enabled = canSkipNext,
                modifier = Modifier.size(36.dp),
            ) {
                Icon(
                    painter = painterResource(R.drawable.skip_next),
                    contentDescription = stringResource(R.string.firma_mini_next),
                    tint = ink.copy(alpha = if (canSkipNext) 1f else 0.35f),
                    modifier = Modifier.size(20.dp),
                )
            }
            IconButton(
                onClick = onToggleLike,
                modifier = Modifier.size(36.dp).likeButtonTarget(likeBurst, LikeSlot.PLAYER),
            ) {
                Icon(
                    painter = painterResource(if (liked) R.drawable.favorite else R.drawable.favorite_border),
                    contentDescription = stringResource(if (liked) R.string.firma_mini_unlike else R.string.firma_mini_like),
                    tint = likeColor,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
private fun FirmaDarkGlowMiniPlayer(
    title: String,
    artist: String,
    artworkUrl: String?,
    glowColor: Color,
    isPlaying: Boolean,
    liked: Boolean,
    canSkipPrevious: Boolean,
    canSkipNext: Boolean,
    onExpand: () -> Unit,
    onPrevious: () -> Unit,
    onTogglePlay: () -> Unit,
    onNext: () -> Unit,
    onToggleLike: () -> Unit,
    likeBurst: LikeBurstState? = null,
    modifier: Modifier = Modifier,
) {
    val bgBrush = Brush.horizontalGradient(
        colors = listOf(
            glowColor.copy(alpha = 0.55f),
            Color(0xFF1A1A1A),
            Color(0xFF121212),
        ),
    )
    val ink = Color.White
    val mutedInk = Color.White.copy(alpha = 0.72f)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp))
            .background(Color(0xFF121212))
            .background(bgBrush)
            .clickable(onClick = onExpand)
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AsyncImage(
                model = artworkUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF2B2B2B)),
            )
            Spacer(Modifier.width(10.dp))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.Center,
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = ink,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = artist,
                    style = MaterialTheme.typography.bodySmall,
                    color = mutedInk,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(4.dp))
            IconButton(
                onClick = onPrevious,
                enabled = canSkipPrevious,
                modifier = Modifier.size(36.dp),
            ) {
                Icon(
                    painter = painterResource(R.drawable.skip_previous),
                    contentDescription = stringResource(R.string.firma_mini_previous),
                    tint = ink.copy(alpha = if (canSkipPrevious) 1f else 0.35f),
                    modifier = Modifier.size(20.dp),
                )
            }
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(Color.White)
                    .clickable(onClick = onTogglePlay),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(if (isPlaying) R.drawable.pause else R.drawable.play),
                    contentDescription = stringResource(if (isPlaying) R.string.firma_mini_pause else R.string.firma_mini_play),
                    tint = Color(0xFF121212),
                    modifier = Modifier.size(20.dp),
                )
            }
            IconButton(
                onClick = onNext,
                enabled = canSkipNext,
                modifier = Modifier.size(36.dp),
            ) {
                Icon(
                    painter = painterResource(R.drawable.skip_next),
                    contentDescription = stringResource(R.string.firma_mini_next),
                    tint = ink.copy(alpha = if (canSkipNext) 1f else 0.35f),
                    modifier = Modifier.size(20.dp),
                )
            }
            IconButton(
                onClick = onToggleLike,
                modifier = Modifier.size(36.dp).likeButtonTarget(likeBurst, LikeSlot.PLAYER),
            ) {
                Icon(
                    painter = painterResource(if (liked) R.drawable.favorite else R.drawable.favorite_border),
                    contentDescription = stringResource(if (liked) R.string.firma_mini_unlike else R.string.firma_mini_like),
                    tint = if (liked) MaterialTheme.colorScheme.primary else ink,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}
