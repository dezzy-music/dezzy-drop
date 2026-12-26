/*
 * Dezzy Project Original (2026)
 * Dezzy (github.com/dezzy-music)
 * Licensed Under GPL-3.0 | see git history for contributors
 */

package com.mochyy.mochymusic.ui.player.styles

import android.net.ConnectivityManager
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.getSystemService
import coil3.compose.AsyncImage
import com.mochyy.mochymusic.LocalArtworkColor
import com.mochyy.mochymusic.LocalPlayerConnection
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.constants.CanvasWifiOnlyKey
import com.mochyy.mochymusic.constants.PlayerCoverStyle
import com.mochyy.mochymusic.constants.PlayerStyle
import com.mochyy.mochymusic.ui.component.PlayerTransportButtons
import com.mochyy.mochymusic.ui.component.TransportColors
import com.mochyy.mochymusic.ui.player.CanvasArtworkPlaybackCache
import com.mochyy.mochymusic.ui.player.CanvasArtworkPlayer
import com.mochyy.mochymusic.ui.player.PlayerVolumeBar
import com.mochyy.mochymusic.ui.player.SongCarousel
import com.mochyy.mochymusic.ui.player.customize.DiscCoverStack
import com.mochyy.mochymusic.ui.player.findCanvasCached
import com.mochyy.mochymusic.ui.player.pieces.LocalPlayerPieces
import com.mochyy.mochymusic.ui.player.pieces.PieceBackground
import com.mochyy.mochymusic.ui.player.pieces.PieceButtons
import com.mochyy.mochymusic.ui.player.pieces.PieceCover
import com.mochyy.mochymusic.ui.player.pieces.LocalPiecesEditor
import com.mochyy.mochymusic.ui.player.pieces.PlayerPieces
import com.mochyy.mochymusic.ui.player.pieces.piecesFor
import com.mochyy.mochymusic.ui.player.studio.PlayerMenuAction
import com.mochyy.mochymusic.ui.theme.ArtworkPalette
import com.mochyy.mochymusic.utils.rememberPreference
import kotlinx.coroutines.delay

// how the pieces a person swapped in are drawn, for the designs that wear them (the Open* kit reads these); nothing here runs for a design nobody edited

/** the selector's cards show a design still: no spinning, no lookups, no playing */
internal val LocalStylePreview = staticCompositionLocalOf { false }

/** set while a design is drawn as a neutral example (a shared card): the song shown is this one, never what is playing, and nothing is loaded */
internal val LocalStyleSample = staticCompositionLocalOf<StyleTrack?> { null }

private val SampleColor = Color(0xFF6C5CE7)

/** a soft gradient in place of a cover while the design is an example */
@Composable
internal fun SampleCoverFill(modifier: Modifier) {
    val accent = ArtworkPalette.from(LocalArtworkColor.current).accent
    Box(modifier.background(Brush.linearGradient(listOf(accent, lerp(accent, Color.Black, 0.65f)))))
}

/** the colour of the example song, over what a design lays under itself (which is dark, as it has no picture to blur) */
@Composable
internal fun BoxScope.SampleGlow() {
    val accent = ArtworkPalette.from(LocalArtworkColor.current).accent
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(accent.copy(alpha = 0.6f), Color.Transparent))))
}

/**
 * a design with some pieces, drawn still with an example song and its own gradient, as the card of a shared player shows it.
 * It reads nothing of what plays and loads nothing, so an export drawn off screen comes out the same as the preview.
 */
@Composable
fun PlayerDesignPreview(style: PlayerStyle, pieces: PlayerPieces, modifier: Modifier = Modifier) {
    val title = stringResource(R.string.pe_sample_title)
    val artist = stringResource(R.string.pe_sample_artist)
    val sample = remember(title, artist) { StyleTrack(title, artist, "", null) }
    val actions = remember { StyleActions(onOtherMenu = {}, onEditPlayer = {}) }
    val worn = remember(style, pieces) { pieces.only(piecesFor(style)) }
    CompositionLocalProvider(
        LocalPlayerConnection provides null,
        LocalStyleSample provides sample,
        LocalStyleShowing provides { false },
        LocalPlayerPieces provides worn,
        LocalPiecesEditor provides null,
        LocalArtworkColor provides SampleColor,
    ) {
        AlternatePlayerStyle(style = style, actions = actions, modifier = modifier, preview = true)
    }
}

/** the cover is the design's own square one */
@Composable
internal fun squareCover(): Boolean {
    val cover = LocalPlayerPieces.current.cover
    return cover == null || cover == PieceCover.SQUARE
}

/** [block] (a design's shadow and clip, made for a square) only while the cover is the square one, so a record's arm and edge are never cut */
@Composable
internal fun Modifier.squareOnly(block: Modifier.() -> Modifier): Modifier = if (squareCover()) block() else this

/** the song's loop, from the phone's cache at once or looked up from the canvas sources; null while there is none (or on a card, a metered link with wifi-only on) */
@Composable
internal fun rememberPieceCanvas(enabled: Boolean): String? {
    val context = LocalContext.current
    val connection = LocalPlayerConnection.current ?: return null
    val metadata by connection.mediaMetadata.collectAsState()
    val wifiOnly by rememberPreference(CanvasWifiOnlyKey, defaultValue = true)
    val id = metadata?.id
    var found by remember(id, enabled) {
        mutableStateOf(if (enabled && id != null) CanvasArtworkPlaybackCache.get(id)?.preferredAnimationUrl else null)
    }
    LaunchedEffect(id, enabled, wifiOnly) {
        if (!enabled || found != null) return@LaunchedEffect
        val now = metadata ?: return@LaunchedEffect
        val metered = context.getSystemService<ConnectivityManager>()?.isActiveNetworkMetered == true
        if (wifiOnly && metered) return@LaunchedEffect
        // songs skipped past are never looked up
        delay(600)
        found = findCanvasCached(context, now.id, now.title, now.artists.joinToString { it.name }, now.duration.takeIf { it > 0 })?.preferredAnimationUrl
    }
    return found
}

/** the cover swapped for a record, a turntable or the song's loop; [square] draws the design's own cover again when the song has no loop */
@Composable
internal fun PieceCoverBody(
    cover: PieceCover,
    carousel: SongCarousel?,
    url: String?,
    modifier: Modifier,
    square: @Composable () -> Unit,
) {
    val preview = LocalStylePreview.current
    val connection = LocalPlayerConnection.current
    val playing = connection?.uiState?.transportState?.collectAsState()?.value?.isPlaying ?: false
    val showing = rememberStyleShowing()
    // the record turns, and the loop plays, only while the player is on screen
    val visible by remember(showing) { derivedStateOf { showing() } }
    when (cover) {
        PieceCover.CANVAS -> {
            val loop = rememberPieceCanvas(enabled = !preview)
            if (loop != null) {
                CanvasArtworkPlayer(
                    primaryUrl = loop,
                    fallbackUrl = url,
                    isPlaying = playing && visible,
                    modifier = modifier.clip(RoundedCornerShape(20.dp)),
                )
            } else {
                Box(Modifier.clip(RoundedCornerShape(20.dp))) { square() }
            }
        }
        PieceCover.SQUARE -> square()
        else -> {
            val mediaId = connection?.mediaMetadata?.collectAsState()?.value?.id.orEmpty()
            DiscCoverStack(
                style = when (cover) {
                    PieceCover.ROUND_DISC -> PlayerCoverStyle.DISC_SMALL_LABEL
                    PieceCover.DISC_COVER -> PlayerCoverStyle.DISC_SMALL_FULL
                    else -> PlayerCoverStyle.TURNTABLE
                },
                artworkUrl = url,
                mediaId = mediaId,
                isPlaying = playing,
                spinActive = visible && !preview,
                // a card shows one record still, and its arm is never dragged
                editMode = preview,
                carousel = carousel,
                modifier = modifier,
            )
        }
    }
}

/** what lies under a design whose background was swapped: a dark veil keeps the white ink readable on all of them */
@Composable
internal fun BoxScope.PieceBackgroundLayer(kind: PieceBackground) {
    val preview = LocalStylePreview.current
    val artwork = rememberStyleTrack().artwork
    val accent = ArtworkPalette.from(LocalArtworkColor.current).accent
    Box(Modifier.fillMaxSize().background(Color(0xFF0B0B0D)))
    val connection = LocalPlayerConnection.current
    val playing = connection?.uiState?.transportState?.collectAsState()?.value?.isPlaying ?: false
    val showing = rememberStyleShowing()
    val visible by remember(showing) { derivedStateOf { showing() } }
    val loop = if (kind == PieceBackground.CANVAS) rememberPieceCanvas(enabled = !preview) else null
    when {
        kind == PieceBackground.BLACK -> Unit
        kind == PieceBackground.GRADIENT ->
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(lerp(accent, Color.Black, 0.55f), Color.Black))))
        loop != null -> {
            CanvasArtworkPlayer(primaryUrl = loop, fallbackUrl = artwork, isPlaying = playing && visible, modifier = Modifier.fillMaxSize())
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)))
        }
        else -> {
            // the blurred cover, also what a loop falls back on while the song has none
            artwork?.let { AsyncImage(it, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize().blur(60.dp)) }
            if (LocalStyleSample.current != null) SampleGlow()
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)))
        }
    }
}

/** Mochy's button styles in a design's ink */
@Composable
internal fun PieceTransport(buttons: PieceButtons, ink: Color, playFill: Color, playInk: Color, modifier: Modifier) {
    val style = buttons.style ?: return
    val connection = LocalPlayerConnection.current
    val transport = connection?.uiState?.transportState?.collectAsState()?.value
    PlayerTransportButtons(
        style = style,
        isPlaying = transport?.isPlaying ?: true,
        canSkipPrevious = transport?.canSkipPrevious ?: true,
        canSkipNext = transport?.canSkipNext ?: true,
        onPrevious = { connection?.seekToPrevious() },
        onPlayPause = { connection?.togglePlayPause() },
        onNext = { connection?.seekToNext() },
        colors = TransportColors(accent = playFill, onAccent = playInk, container = ink.copy(alpha = 0.15f), onContainer = ink),
        modifier = modifier,
    )
}

/** Mochy's volume line, with its lyrics and queue buttons, in place of the row of shortcuts */
@Composable
internal fun PieceVolumeExtras(ink: Color, actions: StyleActions, modifier: Modifier) {
    Box(modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
        PlayerVolumeBar(
            isActive = { false },
            onAction = { action ->
                when (action) {
                    PlayerMenuAction.LYRICS -> actions.onLyrics?.invoke()
                    PlayerMenuAction.QUEUE -> actions.onQueue?.invoke()
                    else -> Unit
                }
            },
            preview = LocalStylePreview.current,
            ink = ink,
        )
    }
}
