// FirmaLivePreviews.kt
// Encargo 76, Parte D2: Vistas en miniatura animadas de pantallas reales de Dezzy Firma
// (Inicio, Mini reproductor, Barra inferior, Reproductor, Barra de progreso, Carátula,
// Letras V2, Visualizador, Biblioteca y Perfil de artista).

package com.mochyy.mochymusic.ui.firma.settings

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mochyy.mochymusic.constants.FirmaLyricsV2Style
import com.mochyy.mochymusic.constants.FirmaMiniPlayerStyle
import com.mochyy.mochymusic.constants.FirmaPlayerBackgroundStyle
import com.mochyy.mochymusic.constants.FirmaSliderStyle
import com.mochyy.mochymusic.constants.FirmaVisualizerStyle
import com.mochyy.mochymusic.constants.GridItemSize
import com.mochyy.mochymusic.ui.screens.LyricsPosition
import com.mochyy.mochymusic.constants.PlayerButtonsStyle
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

@Composable
internal fun FirmaColorPreview(dynamic: Boolean, coverUrl: String?, onScreen: Boolean) {
    val scheme = MaterialTheme.colorScheme
    val phase by rememberFirmaPreviewPhase(onScreen, periodSeconds = 3.6f)
    val accent by animateColorAsState(
        targetValue = if (dynamic) Color(0xFF7B61FF) else scheme.primary,
        animationSpec = spring(stiffness = 300f),
        label = "firmaColorAccent",
    )
    Column(
        modifier = Modifier.fillMaxSize().background(scheme.surface).padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        FirmaMiniPhonePill(modifier = Modifier.align(Alignment.CenterHorizontally))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(Modifier.size(26.dp).clip(RoundedCornerShape(8.dp)).background(accent)) {
                FirmaCoverArt(coverUrl, Modifier.fillMaxSize())
            }
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Box(Modifier.size(width = 50.dp, height = 6.dp).clip(CircleShape).background(accent))
                Box(Modifier.size(width = 34.dp, height = 4.dp).clip(CircleShape).background(scheme.onSurfaceVariant.copy(alpha = 0.4f)))
            }
        }
        Box(
            Modifier.fillMaxWidth().height(42.dp).clip(RoundedCornerShape(10.dp))
                .background(
                    Brush.horizontalGradient(
                        listOf(
                            accent.copy(alpha = if (dynamic) 0.55f + 0.25f * sin(phase * 2f * PI.toFloat()) else 0.28f),
                            scheme.secondaryContainer,
                        ),
                    ),
                ),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(5.dp), modifier = Modifier.fillMaxWidth()) {
            Box(Modifier.weight(1f).height(24.dp).clip(RoundedCornerShape(8.dp)).background(accent.copy(alpha = 0.22f)))
            Box(Modifier.weight(1f).height(24.dp).clip(RoundedCornerShape(8.dp)).background(scheme.surfaceContainerHigh))
        }
    }
}

@Composable
internal fun FirmaDarkPreview(isDark: Boolean, pureBlack: Boolean, onScreen: Boolean) {
    val bg by animateColorAsState(
        targetValue = when {
            isDark && pureBlack -> Color.Black
            isDark -> Color(0xFF141318)
            else -> Color(0xFFF6F5FA)
        },
        animationSpec = spring(stiffness = 280f),
        label = "firmaDarkBg",
    )
    val card by animateColorAsState(
        targetValue = if (isDark) Color(0xFF211F26) else Color(0xFFE7E4EE),
        label = "firmaDarkCard",
    )
    val ink = if (isDark) Color.White else Color(0xFF1C1B1F)
    val phase by rememberFirmaPreviewPhase(onScreen, periodSeconds = 4f)
    Column(
        modifier = Modifier.fillMaxSize().background(bg).padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        FirmaMiniPhonePill(ink.copy(alpha = 0.3f), Modifier.align(Alignment.CenterHorizontally))
        Box(Modifier.size(width = 56.dp, height = 7.dp).clip(CircleShape).background(ink.copy(alpha = 0.85f)))
        Box(Modifier.fillMaxWidth().height(34.dp).clip(RoundedCornerShape(10.dp)).background(card)) {
            Box(
                Modifier
                    .fillMaxWidth(0.35f + 0.25f * abs(sin(phase * PI.toFloat())))
                    .height(6.dp)
                    .align(Alignment.CenterStart)
                    .padding(start = 8.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary),
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(Modifier.weight(1f).height(26.dp).clip(RoundedCornerShape(8.dp)).background(card))
            Box(Modifier.weight(1f).height(26.dp).clip(RoundedCornerShape(8.dp)).background(card))
        }
    }
}

@Composable
internal fun FirmaBlurPreview(disabled: Boolean, onScreen: Boolean) {
    val scheme = MaterialTheme.colorScheme
    val phase by rememberFirmaPreviewPhase(onScreen, periodSeconds = 3.2f)
    val barAlpha by animateFloatAsState(if (disabled) 1f else 0.72f, label = "firmaBlurBar")
    Box(Modifier.fillMaxSize().background(scheme.surface)) {
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.linearGradient(
                        listOf(
                            scheme.primary.copy(alpha = 0.55f),
                            scheme.tertiary.copy(alpha = 0.45f),
                            scheme.surface,
                        ),
                    ),
                ),
        )
        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(8.dp)
                .height(34.dp + (4f * sin(phase * 2f * PI.toFloat())).dp)
                .clip(RoundedCornerShape(17.dp))
                .background(scheme.surfaceContainer.copy(alpha = barAlpha))
                .border(0.8.dp, scheme.outlineVariant.copy(alpha = if (disabled) 0.5f else 0.25f), RoundedCornerShape(17.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                repeat(3) {
                    Box(Modifier.size(8.dp).clip(CircleShape).background(if (it == 1) scheme.primary else scheme.onSurfaceVariant.copy(alpha = 0.5f)))
                }
            }
        }
    }
}

@Composable
internal fun FirmaInactivityPreview(enabled: Boolean, onScreen: Boolean) {
    val scheme = MaterialTheme.colorScheme
    val phase by rememberFirmaPreviewPhase(onScreen, periodSeconds = 3.4f)
    val dim = if (enabled) 0.45f + 0.55f * abs(sin(phase * PI.toFloat())) else 1f
    Column(
        modifier = Modifier.fillMaxSize().background(scheme.surface).padding(8.dp).graphicsLayer { alpha = dim },
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        FirmaMiniPhonePill(modifier = Modifier.align(Alignment.CenterHorizontally))
        Box(Modifier.size(width = 48.dp, height = 7.dp).clip(CircleShape).background(scheme.onSurface))
        Box(Modifier.fillMaxWidth().height(40.dp).clip(RoundedCornerShape(10.dp)).background(scheme.primaryContainer))
        Box(Modifier.fillMaxWidth().height(18.dp).clip(RoundedCornerShape(9.dp)).background(scheme.surfaceContainerHigh))
    }
}

@Composable
internal fun FirmaNavBarPreview(unifiedDock: Boolean, slim: Boolean, onScreen: Boolean) {
    val scheme = MaterialTheme.colorScheme
    val gap by animateDpAsState(if (unifiedDock) 0.dp else 7.dp, spring(stiffness = 380f), label = "dockGap")
    val barH by animateDpAsState(if (slim) 20.dp else 28.dp, spring(stiffness = 380f), label = "barH")
    val phase by rememberFirmaPreviewPhase(onScreen, periodSeconds = 3f)
    Box(Modifier.fillMaxSize().background(scheme.surface).padding(8.dp)) {
        Column(
            modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(gap),
        ) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(22.dp)
                    .clip(if (unifiedDock) RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp) else RoundedCornerShape(11.dp))
                    .background(scheme.primaryContainer),
            ) {
                Box(
                    Modifier
                        .padding(6.dp)
                        .fillMaxWidth(0.35f + 0.4f * phase)
                        .height(4.dp)
                        .align(Alignment.CenterStart)
                        .clip(CircleShape)
                        .background(scheme.primary),
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(barH)
                    .clip(if (unifiedDock) RoundedCornerShape(bottomStart = 12.dp, bottomEnd = 12.dp) else RoundedCornerShape(14.dp))
                    .background(scheme.surfaceContainerHigh),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                repeat(4) { i ->
                    Box(Modifier.size(if (i == 0) 8.dp else 6.dp).clip(CircleShape).background(if (i == 0) scheme.primary else scheme.onSurfaceVariant.copy(alpha = 0.45f)))
                }
            }
        }
    }
}

@Composable
internal fun FirmaMiniPlayerPreview(style: FirmaMiniPlayerStyle, dynamicColor: Boolean, coverUrl: String?, onScreen: Boolean) {
    val scheme = MaterialTheme.colorScheme
    val phase by rememberFirmaPreviewPhase(onScreen, periodSeconds = 2.8f)
    val radius = when (style) {
        FirmaMiniPlayerStyle.PILL -> 16.dp
        FirmaMiniPlayerStyle.CARD -> 10.dp
        FirmaMiniPlayerStyle.GLASS -> 16.dp
        FirmaMiniPlayerStyle.COMPACT -> 12.dp
        FirmaMiniPlayerStyle.GLOW_ANIMATED -> 16.dp
    }
    val container = when {
        style == FirmaMiniPlayerStyle.GLASS -> scheme.surfaceContainerHigh.copy(alpha = 0.65f)
        dynamicColor -> scheme.primaryContainer
        else -> scheme.surfaceContainerHigh
    }
    Box(Modifier.fillMaxSize().background(scheme.surface).padding(8.dp)) {
        FirmaMiniPhonePill(modifier = Modifier.align(Alignment.TopCenter))
        Box(
            modifier = Modifier
                .align(Alignment.Center)
                .fillMaxWidth()
                .height(if (style == FirmaMiniPlayerStyle.COMPACT) 26.dp else 36.dp)
                .clip(RoundedCornerShape(radius))
                .background(
                    if (style == FirmaMiniPlayerStyle.GLOW_ANIMATED) {
                        Brush.horizontalGradient(
                            listOf(
                                scheme.primary.copy(alpha = 0.45f + 0.3f * sin(phase * 2f * PI.toFloat())),
                                scheme.tertiary.copy(alpha = 0.45f),
                                container,
                            ),
                        )
                    } else {
                        Brush.horizontalGradient(listOf(container, container))
                    },
                )
                .then(
                    if (style == FirmaMiniPlayerStyle.GLASS) Modifier.border(1.dp, Color.White.copy(alpha = 0.35f), RoundedCornerShape(radius))
                    else Modifier,
                )
                .padding(horizontal = 6.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FirmaCoverArt(coverUrl, Modifier.size(if (style == FirmaMiniPlayerStyle.COMPACT) 16.dp else 24.dp).clip(RoundedCornerShape(6.dp)))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Box(Modifier.fillMaxWidth(0.75f).height(4.dp).clip(CircleShape).background(scheme.onSurface))
                    if (style != FirmaMiniPlayerStyle.COMPACT) {
                        Box(Modifier.fillMaxWidth(0.45f).height(3.dp).clip(CircleShape).background(scheme.onSurfaceVariant.copy(alpha = 0.5f)))
                    }
                }
                Box(Modifier.size(12.dp).clip(CircleShape).background(scheme.primary))
            }
        }
    }
}

@Composable
internal fun FirmaPlayerBgPreview(style: FirmaPlayerBackgroundStyle, coverUrl: String?, onScreen: Boolean) {
    val scheme = MaterialTheme.colorScheme
    val phase by rememberFirmaPreviewPhase(onScreen, periodSeconds = 3.8f)
    val bgBrush = when (style) {
        FirmaPlayerBackgroundStyle.DEFAULT -> Brush.verticalGradient(listOf(scheme.surface, scheme.surface))
        FirmaPlayerBackgroundStyle.GRADIENT -> Brush.verticalGradient(listOf(scheme.primary.copy(alpha = 0.7f), scheme.surface))
        FirmaPlayerBackgroundStyle.CUSTOM -> Brush.linearGradient(listOf(scheme.tertiaryContainer, scheme.secondaryContainer))
        FirmaPlayerBackgroundStyle.BLUR -> Brush.verticalGradient(listOf(scheme.secondary.copy(alpha = 0.65f), scheme.primaryContainer, scheme.surface))
        FirmaPlayerBackgroundStyle.COLORING -> Brush.verticalGradient(listOf(scheme.primary, scheme.primary.copy(alpha = 0.75f)))
        FirmaPlayerBackgroundStyle.BLUR_GRADIENT -> Brush.verticalGradient(listOf(scheme.tertiary.copy(alpha = 0.75f), scheme.surface))
        FirmaPlayerBackgroundStyle.GLOW -> Brush.radialGradient(listOf(scheme.primary.copy(alpha = 0.7f), scheme.surface))
        FirmaPlayerBackgroundStyle.GLOW_ANIMATED -> Brush.radialGradient(
            listOf(
                scheme.primary.copy(alpha = 0.55f + 0.3f * sin(phase * 2f * PI.toFloat())),
                scheme.tertiary.copy(alpha = 0.35f),
                scheme.surface,
            ),
        )
    }
    Column(
        modifier = Modifier.fillMaxSize().background(bgBrush).padding(10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        FirmaMiniPhonePill(Color.White.copy(alpha = 0.4f))
        FirmaCoverArt(coverUrl, Modifier.size(54.dp).clip(RoundedCornerShape(10.dp)))
        Box(Modifier.fillMaxWidth().height(4.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.55f)))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            repeat(3) {
                Box(Modifier.size(if (it == 1) 14.dp else 9.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.85f)))
            }
        }
    }
}

/** The real bar, drawn by the player's own SeekBarTrack, gliding along while the card is on screen. */
@Composable
internal fun FirmaSeekBarPreview(style: com.mochyy.mochymusic.ui.component.SeekBarStyle, onScreen: Boolean) {
    val scheme = MaterialTheme.colorScheme
    val phase = rememberFirmaPreviewPhase(onScreen, periodSeconds = 2.6f)
    Box(Modifier.fillMaxSize().background(scheme.surface).padding(10.dp), contentAlignment = Alignment.Center) {
        com.mochyy.mochymusic.ui.component.SeekBarTrack(
            style = style,
            fractionProvider = { 0.25f + 0.55f * phase.value },
            activeColor = scheme.primary,
            inactiveColor = scheme.onSurface.copy(alpha = 0.24f),
            animateWave = onScreen,
            clockRunning = onScreen,
        )
    }
}

@Composable
internal fun FirmaSliderPreview(style: FirmaSliderStyle, onScreen: Boolean) {
    val scheme = MaterialTheme.colorScheme
    val phase by rememberFirmaPreviewPhase(onScreen, periodSeconds = 2.6f)
    val progress = 0.25f + 0.55f * phase
    Box(Modifier.fillMaxSize().background(scheme.surface).padding(10.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxWidth().height(54.dp)) {
            val cy = size.height / 2f
            val xEnd = size.width * progress
            val active = scheme.primary
            val track = scheme.surfaceContainerHighest
            when (style) {
                FirmaSliderStyle.Standard, FirmaSliderStyle.Simple -> {
                    drawLine(track, Offset(0f, cy), Offset(size.width, cy), strokeWidth = 4.dp.toPx(), cap = StrokeCap.Round)
                    drawLine(active, Offset(0f, cy), Offset(xEnd, cy), strokeWidth = 4.dp.toPx(), cap = StrokeCap.Round)
                    if (style == FirmaSliderStyle.Standard) drawCircle(active, radius = 5.dp.toPx(), center = Offset(xEnd, cy))
                }
                FirmaSliderStyle.Thick, FirmaSliderStyle.Capsule -> {
                    val h = if (style == FirmaSliderStyle.Capsule) 12.dp.toPx() else 8.dp.toPx()
                    drawRoundRect(track, Offset(0f, cy - h / 2f), Size(size.width, h), CornerRadius(h / 2f))
                    drawRoundRect(active, Offset(0f, cy - h / 2f), Size(xEnd, h), CornerRadius(h / 2f))
                }
                FirmaSliderStyle.Wavy, FirmaSliderStyle.Waveform -> {
                    val p = Path()
                    val step = 6.dp.toPx()
                    var x = 0f
                    while (x <= xEnd) {
                        val amp = if (style == FirmaSliderStyle.Waveform) ((sin(x * 0.28f + phase * 6f) * 0.5f + 0.5f) * 14.dp.toPx()) else sin(x * 0.16f + phase * 6f) * 5.dp.toPx()
                        if (x == 0f) p.moveTo(x, cy + amp) else p.lineTo(x, cy + amp)
                        x += step
                    }
                    drawPath(p, active, style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round))
                    drawLine(track, Offset(xEnd, cy), Offset(size.width, cy), strokeWidth = 3.dp.toPx(), cap = StrokeCap.Round)
                }
                FirmaSliderStyle.Circular -> {
                    drawArc(track, 0f, 360f, false, style = Stroke(5.dp.toPx(), cap = StrokeCap.Round), size = Size(44.dp.toPx(), 44.dp.toPx()), topLeft = Offset((size.width - 44.dp.toPx()) / 2f, cy - 22.dp.toPx()))
                    drawArc(active, -90f, 360f * progress, false, style = Stroke(5.dp.toPx(), cap = StrokeCap.Round), size = Size(44.dp.toPx(), 44.dp.toPx()), topLeft = Offset((size.width - 44.dp.toPx()) / 2f, cy - 22.dp.toPx()))
                }
                FirmaSliderStyle.NeonGlow, FirmaSliderStyle.Aurora -> {
                    val brush = Brush.horizontalGradient(listOf(active, scheme.tertiary, Color.White))
                    drawLine(active.copy(alpha = 0.28f), Offset(0f, cy), Offset(xEnd, cy), strokeWidth = 10.dp.toPx(), cap = StrokeCap.Round)
                    drawLine(brush, Offset(0f, cy), Offset(xEnd, cy), strokeWidth = 4.dp.toPx(), cap = StrokeCap.Round)
                }
                FirmaSliderStyle.DoubleLine -> {
                    drawLine(track, Offset(0f, cy - 4.dp.toPx()), Offset(size.width, cy - 4.dp.toPx()), 2.dp.toPx(), StrokeCap.Round)
                    drawLine(active, Offset(0f, cy + 4.dp.toPx()), Offset(xEnd, cy + 4.dp.toPx()), 2.dp.toPx(), StrokeCap.Round)
                }
                FirmaSliderStyle.Dotted -> {
                    val count = 12
                    for (i in 0 until count) {
                        val x = i * (size.width / (count - 1))
                        drawCircle(if (x <= xEnd) active else track, radius = 3.dp.toPx(), center = Offset(x, cy))
                    }
                }
                FirmaSliderStyle.ShootingStar -> {
                    drawLine(Brush.horizontalGradient(listOf(Color.Transparent, active), startX = (xEnd - 40.dp.toPx()).coerceAtLeast(0f), endX = xEnd), Offset(0f, cy), Offset(xEnd, cy), 4.dp.toPx(), StrokeCap.Round)
                    drawCircle(Color.White, radius = 4.dp.toPx(), center = Offset(xEnd, cy))
                }
            }
        }
    }
}

@Composable
internal fun FirmaButtonsPreview(style: PlayerButtonsStyle, onScreen: Boolean) {
    val scheme = MaterialTheme.colorScheme
    val phase by rememberFirmaPreviewPhase(onScreen, periodSeconds = 2.4f)
    val tint = when (style) {
        PlayerButtonsStyle.DEFAULT -> scheme.onSurface
        PlayerButtonsStyle.PRIMARY -> scheme.primary
        PlayerButtonsStyle.TERTIARY -> scheme.tertiary
    }
    val beat = 1f + 0.1f * sin(phase * 2f * PI.toFloat())
    Box(Modifier.fillMaxSize().background(scheme.surface), contentAlignment = Alignment.Center) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(16.dp).clip(CircleShape).background(tint.copy(alpha = 0.55f)))
            Box(
                Modifier
                    .size(34.dp)
                    .graphicsLayer { scaleX = beat; scaleY = beat }
                    .clip(CircleShape)
                    .background(tint),
            )
            Box(Modifier.size(16.dp).clip(CircleShape).background(tint.copy(alpha = 0.55f)))
        }
    }
}

@Composable
internal fun FirmaArtworkPreview(
    hidden: Boolean,
    rotating: Boolean,
    cropSquare: Boolean,
    cornerRadiusDp: Float,
    coverUrl: String?,
    onScreen: Boolean,
) {
    val scheme = MaterialTheme.colorScheme
    val phase by rememberFirmaPreviewPhase(onScreen, periodSeconds = 4f)
    Box(Modifier.fillMaxSize().background(scheme.surface), contentAlignment = Alignment.Center) {
        if (hidden) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(Modifier.size(width = 64.dp, height = 6.dp).clip(CircleShape).background(scheme.onSurfaceVariant.copy(alpha = 0.4f)))
                Box(Modifier.size(width = 44.dp, height = 5.dp).clip(CircleShape).background(scheme.onSurfaceVariant.copy(alpha = 0.25f)))
            }
        } else {
            val shape = if (rotating) CircleShape else RoundedCornerShape(cornerRadiusDp.coerceIn(0f, 36f).dp)
            val width = if (cropSquare || rotating) 68.dp else 80.dp
            val height = if (cropSquare || rotating) 68.dp else 56.dp
            FirmaCoverArt(
                coverUrl = coverUrl,
                modifier = Modifier
                    .size(width = width, height = height)
                    .graphicsLayer { rotationZ = if (rotating) phase * 360f else 0f }
                    .clip(shape),
            )
        }
    }
}

@Composable
internal fun FirmaLyricsV2Preview(
    style: FirmaLyricsV2Style,
    alignment: LyricsPosition,
    textSizeSp: Float,
    onScreen: Boolean,
) {
    val scheme = MaterialTheme.colorScheme
    val phase by rememberFirmaPreviewPhase(onScreen, periodSeconds = 3f)
    val horiz = when (alignment) {
        LyricsPosition.LEFT -> Alignment.Start
        LyricsPosition.CENTER -> Alignment.CenterHorizontally
        LyricsPosition.RIGHT -> Alignment.End
    }
    val activeColor = when (style) {
        FirmaLyricsV2Style.CHROMATIC -> Color(0xFFB388FF)
        FirmaLyricsV2Style.HEAT_MAP -> Color(0xFFFFA726)
        FirmaLyricsV2Style.SPOTLIGHT -> Color.White
        else -> scheme.primary
    }
    val bg = when (style) {
        FirmaLyricsV2Style.SPOTLIGHT -> Color(0xFF0B0B10)
        else -> scheme.surface
    }
    Column(
        modifier = Modifier.fillMaxSize().background(bg).padding(10.dp),
        horizontalAlignment = horiz,
        verticalArrangement = Arrangement.Center,
    ) {
        val scale = (textSizeSp / 26f).coerceIn(0.75f, 1.3f)
        val lines = listOf("♪", "Dezzy", "♫")
        lines.forEachIndexed { idx, txt ->
            val isActive = idx == 1
            val bounce = if (style == FirmaLyricsV2Style.BOUNCE && isActive) 1f + 0.14f * sin(phase * 2f * PI.toFloat()) else 1f
            val cardMod = if (style == FirmaLyricsV2Style.GLASS_CARDS && isActive) {
                Modifier.clip(RoundedCornerShape(8.dp)).background(scheme.primaryContainer.copy(alpha = 0.6f)).padding(horizontal = 8.dp, vertical = 2.dp)
            } else Modifier
            val alpha = when {
                isActive -> 1f
                style == FirmaLyricsV2Style.MINIMAL_FADE -> 0.18f
                else -> 0.4f
            }
            Box(cardMod) {
                Text(
                    text = if (style == FirmaLyricsV2Style.TYPEWRITER && isActive) txt.take((txt.length * (0.3f + 0.7f * phase)).toInt().coerceAtLeast(1)) else txt,
                    fontSize = ((if (isActive) 15f else 11f) * scale).sp,
                    fontWeight = if (isActive) FontWeight.Medium else FontWeight.Normal,
                    color = if (isActive) activeColor else scheme.onSurface.copy(alpha = alpha),
                    modifier = Modifier.graphicsLayer {
                        scaleX = bounce
                        scaleY = bounce
                        if (style == FirmaLyricsV2Style.DEPTH_3D && !isActive) {
                            scaleX = 0.82f
                            scaleY = 0.82f
                        }
                    },
                )
            }
            if (idx < 2) Spacer(Modifier.height(4.dp))
        }
    }
}

@Composable
internal fun FirmaVisualizerPreview(style: FirmaVisualizerStyle, onScreen: Boolean) {
    val scheme = MaterialTheme.colorScheme
    val phase by rememberFirmaPreviewPhase(onScreen, periodSeconds = 2f)
    Box(Modifier.fillMaxSize().background(scheme.surface).padding(10.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val count = 10
            val barW = size.width / (count * 1.6f)
            val gap = (size.width - count * barW) / (count - 1).coerceAtLeast(1)
            for (i in 0 until count) {
                val hFrac = 0.2f + 0.7f * abs(sin(phase * 2f * PI.toFloat() + i * 0.65f))
                val x = i * (barW + gap)
                when (style) {
                    FirmaVisualizerStyle.BARS -> {
                        val h = size.height * hFrac
                        drawRoundRect(scheme.primary, Offset(x, size.height - h), Size(barW, h), CornerRadius(barW / 2f))
                    }
                    FirmaVisualizerStyle.MIRROR -> {
                        val h = size.height * hFrac * 0.48f
                        drawRoundRect(scheme.primary, Offset(x, size.height / 2f - h), Size(barW, h * 2f), CornerRadius(barW / 2f))
                    }
                    FirmaVisualizerStyle.DOTS -> {
                        drawCircle(scheme.primary, radius = barW * 0.55f, center = Offset(x + barW / 2f, size.height * (1f - hFrac)))
                    }
                    FirmaVisualizerStyle.WAVE -> {
                        val y = size.height * (1f - hFrac)
                        drawCircle(scheme.tertiary, radius = 3.dp.toPx(), center = Offset(x + barW / 2f, y))
                    }
                }
            }
        }
    }
}

@Composable
internal fun FirmaGridPreview(size: GridItemSize, onScreen: Boolean) {
    val scheme = MaterialTheme.colorScheme
    val cols = if (size == GridItemSize.BIG) 2 else 3
    val phase by rememberFirmaPreviewPhase(onScreen, periodSeconds = 3.5f)
    Column(
        modifier = Modifier.fillMaxSize().background(scheme.surface).padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        FirmaMiniPhonePill(modifier = Modifier.align(Alignment.CenterHorizontally))
        repeat(2) { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp), modifier = Modifier.fillMaxWidth().weight(1f)) {
                repeat(cols) { col ->
                    val highlight = ((row * cols + col) == (phase * 4).toInt() % 4)
                    Box(
                        Modifier
                            .weight(1f)
                            .fillMaxSize()
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (highlight) scheme.primaryContainer else scheme.surfaceContainerHigh),
                    )
                }
            }
        }
    }
}

@Composable
internal fun FirmaSimpleTogglePreview(active: Boolean, coverUrl: String?, onScreen: Boolean) {
    val scheme = MaterialTheme.colorScheme
    val phase by rememberFirmaPreviewPhase(onScreen, periodSeconds = 3f)
    Box(Modifier.fillMaxSize().background(scheme.surface).padding(10.dp)) {
        FirmaMiniPhonePill(modifier = Modifier.align(Alignment.TopCenter))
        Box(
            Modifier
                .align(Alignment.Center)
                .fillMaxWidth()
                .height(48.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(if (active) scheme.primaryContainer else scheme.surfaceContainerHigh)
                .padding(8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FirmaCoverArt(
                    coverUrl,
                    Modifier.size(30.dp).clip(RoundedCornerShape(8.dp)).graphicsLayer {
                        alpha = if (active) 0.8f + 0.2f * sin(phase * 2f * PI.toFloat()) else 0.35f
                    },
                )
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Box(Modifier.size(width = 44.dp, height = 5.dp).clip(CircleShape).background(if (active) scheme.primary else scheme.onSurfaceVariant.copy(alpha = 0.35f)))
                    Box(Modifier.size(width = 28.dp, height = 4.dp).clip(CircleShape).background(scheme.onSurfaceVariant.copy(alpha = 0.3f)))
                }
            }
        }
    }
}
