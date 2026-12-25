/*
 * Dezzy Project Original (2026)
 * Dezzy (github.com/dezzy-music)
 * Licensed Under GPL-3.0 | see git history for contributors
 *
 * Ported from OpenTune: ui/player/RedesignedPlayers.kt (ExpressiveTypePlayer,
 * ExpressiveBentoHeader, ExpressiveBentoTile, TactileKeyButton, rememberAudioBands).
 * Connected to Dezzy's real PlayerConnection, AudioSpectrum FFT, and SheetKind.StreamInfo.
 */

package com.mochyy.mochymusic.ui.player.styles

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import com.mochyy.mochymusic.LocalPlayerConnection
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.modules.skin.SheetKind
import com.mochyy.mochymusic.playback.audio.AudioSpectrum
import com.mochyy.mochymusic.ui.component.SkeletonMark
import com.mochyy.mochymusic.ui.theme.AppThemeState
import com.mochyy.mochymusic.ui.theme.InterFontFamily
import kotlin.math.abs
import kotlin.math.sin
import kotlinx.coroutines.isActive

private data class MatrixPalette(
    val background: Color,
    val accent: Color,
    val onAccent: Color,
    val inkStrong: Color,
    val dim: Color,
    val tileBg: Color,
    val tileBorder: Color,
)

private fun buildMatrixPalette(dark: Boolean, tones: List<Color>): MatrixPalette {
    val vibrant = tones.getOrElse(0) { Color(0xFF4CAF93) }
    val light = lerp(vibrant, Color.White, 0.35f)
    val deep = tones.getOrElse(2) { Color(0xFF0A1412) }
    val background = if (dark) {
        lerp(Color(0xFF081210), deep, 0.48f)
    } else {
        lerp(Color.White, light, 0.24f)
    }
    val accent = if (dark) {
        lerp(light, Color.White, 0.22f)
    } else {
        lerp(vibrant, Color.Black, 0.42f)
    }
    val onAccent = if (accent.luminance() > 0.52f) Color(0xFF04241E) else Color.White
    val inkStrong = if (dark) Color.White else lerp(accent, Color.Black, 0.52f)
    val dim = inkStrong.copy(alpha = 0.72f)
    val tileBg = if (dark) Color.White.copy(alpha = 0.08f) else accent.copy(alpha = 0.09f)
    val tileBorder = accent.copy(alpha = if (dark) 0.24f else 0.22f)
    return MatrixPalette(background, accent, onAccent, inkStrong, dim, tileBg, tileBorder)
}

private fun matrixCodecLabel(mimeType: String?): String? {
    val codec = mimeType?.substringAfter("/")?.uppercase() ?: return null
    return when {
        codec.contains("FLAC") || codec.contains("ALAC") -> "FLAC"
        codec.contains("OPUS") -> "OPUS"
        codec.contains("MP4A") || codec.contains("AAC") -> "AAC"
        codec.contains("VORBIS") -> "Vorbis"
        codec.contains("MPEG") || codec.contains("MP3") -> "MP3"
        else -> codec.takeIf { it.isNotBlank() }
    }
}

@Composable
internal fun MatrixPlayerStyle(
    actions: StyleActions,
    modifier: Modifier,
    preview: Boolean,
) {
    val connection = LocalPlayerConnection.current
    val track = rememberStyleTrack()
    val carousel = rememberStyleCarousel(preview)
    val coverTones = rememberCoverPalette(track.artwork)
    val isDark = AppThemeState.palette.isDark
    val palette = remember(isDark, coverTones) { buildMatrixPalette(isDark, coverTones) }
    val tones = rememberStyleTones(isDarkSurface = isDark)

    val metadata = connection?.mediaMetadata?.collectAsState()?.value
    val transport = connection?.uiState?.transportState?.collectAsState()?.value
    val rawPlaybackState = connection?.playbackState?.collectAsState()?.value ?: Player.STATE_IDLE
    val isPlaying = if (preview) true else (transport?.isPlaying == true)
    val playbackState = if (preview) Player.STATE_READY else rawPlaybackState
    val repeatMode = transport?.repeatMode ?: Player.REPEAT_MODE_OFF
    val shuffle = transport?.shuffleModeEnabled == true
    val liked = rememberLiked()
    val currentSong = connection?.currentSong?.collectAsState(initial = null)?.value
    val currentFormat = connection?.currentFormat?.collectAsState(initial = null)?.value

    val (bands, frameVersion) = rememberMatrixAudioBands(active = !preview, isPlaying = isPlaying)

    val year = currentSong?.song?.year ?: currentSong?.album?.year
    val quality = matrixCodecLabel(currentFormat?.mimeType)
    val bitrateKbps = currentFormat?.bitrate?.takeIf { it > 0 }?.let { "${it / 1000}" }
    val audioFallback = stringResource(R.string.firma_matrix_audio)
    val matrixLink = stringResource(R.string.firma_matrix_link)
    val codecTitle = listOfNotNull(quality, bitrateKbps).joinToString(" · ").ifBlank { audioFallback }
    val codecSub = listOfNotNull(year?.toString(), matrixLink).joinToString(" · ")

    val openMatrixSheet: () -> Unit = {
        if (!preview) actions.onOpenSheet?.invoke(SheetKind.StreamInfo)
    }

    StyleFrame(
        preview = preview,
        modifier = modifier,
        tones = tones,
        background = { Box(Modifier.fillMaxSize().background(palette.background)) },
    ) { landscape, menuOpen, setMenuOpen ->
        val insets = styleInsets(landscape)

        val bentoHeader: @Composable (Modifier) -> Unit = { headerMod ->
            MatrixBentoHeader(
                carousel = carousel,
                artworkUrl = track.artwork,
                bands = bands,
                frameVersion = frameVersion,
                codecTitle = codecTitle,
                codecSub = codecSub,
                palette = palette,
                onSpectrumClick = openMatrixSheet,
                onCodecClick = openMatrixSheet,
                modifier = headerMod,
            )
        }

        val titleBlock: @Composable () -> Unit = {
            Column(modifier = Modifier.fillMaxWidth()) {
                MatrixAutoShrinkText(
                    text = track.title.ifBlank { metadata?.title.orEmpty() }.uppercase(),
                    maxSize = 50.sp,
                    minSize = 24.sp,
                    maxLines = 2,
                    style = TextStyle(
                        fontFamily = InterFontFamily,
                        fontWeight = FontWeight.Black,
                        letterSpacing = (-1.6).sp,
                    ),
                    color = palette.inkStrong,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val artistId = metadata?.artists?.firstOrNull()?.id
                    val albumId = metadata?.album?.id
                    val albumTitle = track.album.takeIf { it.isNotBlank() }
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = track.artist,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.dim,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .weight(1f, fill = false)
                                .clickable(enabled = !preview && !artistId.isNullOrBlank(), role = Role.Button) {
                                    if (!artistId.isNullOrBlank()) actions.onOpenArtist(artistId)
                                },
                        )
                        if (albumTitle != null) {
                            Text(
                                text = " · $albumTitle",
                                fontSize = 14.sp,
                                color = palette.dim.copy(alpha = palette.dim.alpha * 0.85f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .weight(1f, fill = false)
                                    .clickable(enabled = !preview && !albumId.isNullOrBlank(), role = Role.Button) {
                                        if (!albumId.isNullOrBlank()) actions.onOpenAlbum(albumId)
                                    },
                            )
                        }
                    }
                    val likeTarget = com.mochyy.mochymusic.ui.player.rememberLikeTarget()
                    MatrixIconButton(
                        iconRes = if (liked) R.drawable.favorite else R.drawable.favorite_border,
                        description = stringResource(if (liked) R.string.firma_matrix_unlike else R.string.firma_matrix_like),
                        tint = if (liked) palette.accent else palette.dim,
                        modifier = likeTarget.modifier,
                        onClick = { if (!preview) likeTarget.like(liked) { connection?.toggleLike() } },
                    )
                }
            }
        }

        val transportBlock: @Composable () -> Unit = {
            Column(modifier = Modifier.fillMaxWidth()) {
                OpenSeekBar(preview)
                Spacer(Modifier.height(14.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    MatrixTactileKey(
                        iconRes = R.drawable.skip_previous,
                        description = stringResource(R.string.firma_matrix_previous),
                        palette = palette,
                        onClick = { if (!preview) connection?.seekToPrevious() },
                    )
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(60.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(palette.accent)
                            .clickable(enabled = !preview, role = Role.Button) {
                                if (playbackState == Player.STATE_ENDED) {
                                    connection?.player?.seekTo(0L)
                                    connection?.player?.playWhenReady = true
                                } else {
                                    connection?.togglePlayPause()
                                }
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        if (!preview && playbackState == Player.STATE_BUFFERING) {
                            SkeletonMark(modifier = Modifier.size(26.dp), color = palette.onAccent)
                        } else {
                            val stateLabel = stringResource(
                                when {
                                    playbackState == Player.STATE_ENDED -> R.string.firma_matrix_replay
                                    isPlaying -> R.string.firma_matrix_playing
                                    else -> R.string.firma_matrix_paused
                                },
                            )
                            val iconRes = when {
                                playbackState == Player.STATE_ENDED -> R.drawable.repeat
                                isPlaying -> R.drawable.pause
                                else -> R.drawable.play
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(
                                    painter = painterResource(iconRes),
                                    contentDescription = stringResource(
                                        if (isPlaying) R.string.firma_matrix_pause else R.string.firma_matrix_play,
                                    ),
                                    tint = palette.onAccent,
                                    modifier = Modifier.size(26.dp),
                                )
                                Text(
                                    text = stateLabel,
                                    fontSize = 12.sp,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 1.sp,
                                    color = palette.onAccent,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                    MatrixTactileKey(
                        iconRes = R.drawable.skip_next,
                        description = stringResource(R.string.firma_matrix_next),
                        palette = palette,
                        onClick = { if (!preview) connection?.seekToNext() },
                    )
                }
            }
        }

        val secondaryRow: @Composable () -> Unit = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                MatrixIconButton(
                    iconRes = com.mochyy.mochymusic.ui.component.shuffleIcon(transport?.smartShuffle == true),
                    description = stringResource(
                        if (shuffle) R.string.firma_matrix_shuffle_on else R.string.firma_matrix_shuffle_off,
                    ),
                    tint = if (shuffle) palette.accent else palette.dim,
                    onClick = { if (!preview) connection?.toggleShuffle() },
                )
                MatrixIconButton(
                    iconRes = R.drawable.lyrics,
                    description = stringResource(R.string.firma_matrix_lyrics),
                    tint = palette.accent,
                    onClick = { if (!preview) actions.onLyrics?.invoke() },
                )
                com.mochyy.mochymusic.ui.component.DevicesButton(
                    onClick = { if (!preview) actions.onOpenSheet?.invoke(SheetKind.Output) },
                    tint = palette.accent,
                    box = 44.dp,
                )
                MatrixIconButton(
                    iconRes = R.drawable.queue_music,
                    description = stringResource(R.string.firma_matrix_queue),
                    tint = palette.accent,
                    onClick = { if (!preview) actions.onQueue?.invoke() },
                )
                MatrixIconButton(
                    iconRes = if (repeatMode == Player.REPEAT_MODE_ONE) R.drawable.repeat_one else R.drawable.repeat,
                    description = stringResource(
                        if (repeatMode == Player.REPEAT_MODE_ONE) R.string.firma_matrix_repeat_one else R.string.firma_matrix_repeat,
                    ),
                    tint = if (repeatMode != Player.REPEAT_MODE_OFF) palette.accent else palette.dim,
                    onClick = { if (!preview) connection?.toggleRepeat() },
                )
            }
        }

        if (landscape) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(
                        start = 20.dp + insets.start,
                        end = 20.dp + insets.end,
                        top = 18.dp,
                        bottom = 16.dp,
                    ),
                horizontalArrangement = Arrangement.spacedBy(24.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                bentoHeader(
                    Modifier
                        .weight(1f)
                        .height(210.dp),
                )
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    Spacer(Modifier.height(28.dp))
                    titleBlock()
                    transportBlock()
                    secondaryRow()
                }
            }
        } else {
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val bentoHeight = (maxHeight * 0.27f).coerceIn(156.dp, 224.dp)
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(
                            start = 20.dp + insets.start,
                            end = 20.dp + insets.end,
                            top = insets.top + 64.dp,
                            bottom = insets.bottom + 20.dp,
                        ),
                ) {
                    bentoHeader(
                        Modifier
                            .fillMaxWidth()
                            .height(bentoHeight),
                    )
                    Spacer(Modifier.height(22.dp))
                    titleBlock()
                    Spacer(Modifier.weight(1f))
                    transportBlock()
                    Spacer(Modifier.height(16.dp))
                    secondaryRow()
                }
            }
        }

        OpenMenu(menuOpen, setMenuOpen, tones, actions, insets)
    }
}

@Composable
private fun MatrixBentoHeader(
    carousel: com.mochyy.mochymusic.ui.player.SongCarousel?,
    artworkUrl: String?,
    bands: FloatArray,
    frameVersion: State<Int>,
    codecTitle: String,
    codecSub: String,
    palette: MatrixPalette,
    onSpectrumClick: () -> Unit,
    onCodecClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val artShape = RoundedCornerShape(22.dp)
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        OpenCover(
            carousel = carousel,
            url = artworkUrl,
            modifier = Modifier
                .weight(1.2f)
                .fillMaxHeight()
                .clip(artShape)
                .border(1.dp, palette.tileBorder, artShape)
                .background(palette.tileBg),
        )
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            MatrixBentoTile(
                palette = palette,
                onClick = onSpectrumClick,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            ) {
                Text(
                    text = stringResource(R.string.firma_matrix_spectrum),
                    fontSize = 10.sp,
                    fontFamily = FontFamily.Monospace,
                    letterSpacing = 1.sp,
                    color = palette.dim,
                    maxLines = 1,
                )
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(30.dp),
                ) {
                    // Read frame counter inside draw scope so only Canvas redraws each frame.
                    frameVersion.value
                    val count = bands.size
                    val gap = 4.dp.toPx()
                    val barW = ((size.width - gap * (count - 1)) / count).coerceAtLeast(3.dp.toPx())
                    val radius = CornerRadius(3.dp.toPx(), 3.dp.toPx())
                    for (i in 0 until count) {
                        val h = (size.height * bands[i]).coerceIn(4.dp.toPx(), size.height)
                        drawRoundRect(
                            color = palette.accent,
                            topLeft = Offset(i * (barW + gap), size.height - h),
                            size = Size(barW, h),
                            cornerRadius = radius,
                        )
                    }
                }
            }
            MatrixBentoTile(
                palette = palette,
                onClick = onCodecClick,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            ) {
                Text(
                    text = stringResource(R.string.firma_matrix_quality_year),
                    fontSize = 10.sp,
                    fontFamily = FontFamily.Monospace,
                    letterSpacing = 0.8.sp,
                    color = palette.dim,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Column {
                    Text(
                        text = codecTitle,
                        fontSize = 13.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        color = palette.accent,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = codecSub,
                        fontSize = 11.sp,
                        color = palette.dim,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun MatrixBentoTile(
    palette: MatrixPalette,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(18.dp)
    Box(
        modifier = modifier
            .clip(shape)
            .background(palette.tileBg)
            .border(1.dp, palette.tileBorder, shape)
            .clickable(role = Role.Button, onClick = onClick),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.SpaceBetween,
            content = content,
        )
    }
}

@Composable
private fun MatrixTactileKey(
    iconRes: Int,
    description: String,
    palette: MatrixPalette,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(16.dp)
    Box(
        modifier = Modifier
            .width(62.dp)
            .height(60.dp)
            .clip(shape)
            .background(palette.tileBg)
            .border(1.dp, palette.tileBorder, shape)
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = description,
            tint = palette.inkStrong,
            modifier = Modifier.size(26.dp),
        )
    }
}

@Composable
private fun MatrixIconButton(
    iconRes: Int,
    description: String,
    tint: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .size(44.dp)
            .clip(RoundedCornerShape(50))
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = description,
            tint = tint,
            modifier = Modifier.size(22.dp),
        )
    }
}

@Composable
private fun MatrixAutoShrinkText(
    text: String,
    maxSize: TextUnit,
    minSize: TextUnit,
    maxLines: Int,
    style: TextStyle,
    color: Color,
    modifier: Modifier = Modifier,
) {
    var fontSize by remember(text, maxSize) { mutableStateOf(maxSize) }
    Text(
        text = text,
        style = style.copy(fontSize = fontSize, lineHeight = fontSize * 0.92f),
        color = color,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
        onTextLayout = { result ->
            if (result.hasVisualOverflow && fontSize > minSize) {
                fontSize = (fontSize.value - 3f).coerceAtLeast(minSize.value).sp
            }
        },
        modifier = modifier,
    )
}

/**
 * 5 reactive spectrum bars driven by Dezzy's built-in decoded-PCM [AudioSpectrum]
 * (no RECORD_AUDIO permission required). When live FFT frames are unavailable
 * (e.g. Chromecast playback or buffering), falls back smoothly to rhythmic harmonic
 * motion so the bars never freeze while playing.
 */
@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun rememberMatrixAudioBands(
    active: Boolean,
    isPlaying: Boolean,
): Pair<FloatArray, State<Int>> {
    val connection = LocalPlayerConnection.current
    val bands = remember { floatArrayOf(0.28f, 0.44f, 0.34f, 0.50f, 0.26f) }
    val fftRaw = remember { FloatArray(AudioSpectrum.Bands) }
    val frameVersion = remember { mutableIntStateOf(0) }

    LaunchedEffect(active, isPlaying, connection) {
        if (!active) return@LaunchedEffect
        val rest = floatArrayOf(0.24f, 0.36f, 0.28f, 0.40f, 0.22f)
        if (!isPlaying) {
            var settled = false
            while (isActive && !settled) {
                withFrameNanos {
                    var maxDiff = 0f
                    for (i in bands.indices) {
                        bands[i] += (rest[i] - bands[i]) * 0.18f
                        maxDiff = maxOf(maxDiff, abs(rest[i] - bands[i]))
                    }
                    frameVersion.intValue++
                    if (maxDiff < 0.005f) settled = true
                }
            }
            return@LaunchedEffect
        }

        var time = 0f
        var last = 0L
        while (isActive) {
            withFrameNanos { now ->
                val dt = if (last == 0L) (1f / 60f) else ((now - last) / 1_000_000_000f).coerceIn(0.001f, 0.05f)
                last = now
                time += dt

                val spectrum = connection?.let { it.service.spectrumOf(it.player) }
                val posMs = connection?.player?.currentPosition ?: 0L
                val hasReal = spectrum != null && spectrum.read(posMs, fftRaw)

                for (i in bands.indices) {
                    val target = if (hasReal) {
                        val b0 = i * 8
                        var sum = 0f
                        val bEnd = minOf(b0 + 8, fftRaw.size)
                        for (j in b0 until bEnd) sum += fftRaw[j]
                        val avg = if (bEnd > b0) sum / (bEnd - b0) else 0f
                        (avg * 1.55f + 0.16f).coerceIn(0.16f, 1f)
                    } else {
                        val phase = time * (3.2f + i * 0.68f) + i * 1.15f
                        (0.28f + 0.58f * (0.5f + 0.5f * sin(phase)))
                    }
                    val k = if (target > bands[i]) 0.48f else 0.16f
                    bands[i] += (target - bands[i]) * k
                }
                frameVersion.intValue++
            }
        }
    }
    return bands to frameVersion
}
