// FirmaPreviewKit.kt
// Encargo 76, Parte D2: Medidas, reloj consciente de pantalla/AppMotion y portada de muestra
// para las vistas animadas de Personalizar en la cara Dezzy Firma.

package com.mochyy.mochymusic.ui.firma.settings

import androidx.compose.animation.core.withInfiniteAnimationFrameNanos
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.mochyy.mochymusic.LocalPlayerConnection
import com.mochyy.mochymusic.ui.component.damageBoundary
import com.mochyy.mochymusic.ui.screens.audiolab.rememberOnScreen
import com.mochyy.mochymusic.ui.screens.audiolab.rememberPicturesHeld
import com.mochyy.mochymusic.ui.screens.audiolab.trackOnScreen
import com.mochyy.mochymusic.ui.utils.AppMotion
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged

internal val FirmaCardRadius = 28.dp
internal val FirmaStyleCardHeight = 187.dp
internal val FirmaCardTextInset = 22.dp
internal val FirmaPreviewWidth = 133.dp
internal val FirmaPreviewTopOffset = 50.dp
internal val FirmaCardShape = RoundedCornerShape(FirmaCardRadius)
internal val FirmaPreviewShape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)

/** Portada del tema que suena; si no hay nada en reproducción devuelve null y la miniatura usa degradado de muestra. */
@Composable
internal fun rememberFirmaSampleCover(): String? {
    val connection = LocalPlayerConnection.current ?: return null
    val meta = connection.mediaMetadata.collectAsState().value
    return meta?.thumbnailUrl
}

/** Reloj cíclico [0..1) que solo avanza cuando la vista está en pantalla, no se está desplazando y AppMotion está activo. */
@Composable
internal fun rememberFirmaPreviewPhase(
    visible: Boolean,
    periodSeconds: Float = 3.2f,
    stillPhase: Float = 0.42f,
): State<Float> {
    val held = rememberPicturesHeld(rememberUpdatedState(visible))
    val phase = remember(stillPhase) { mutableFloatStateOf(stillPhase) }
    LaunchedEffect(visible, held, periodSeconds, stillPhase) {
        if (!visible || !AppMotion.enabled) {
            phase.floatValue = stillPhase
            return@LaunchedEffect
        }
        snapshotFlow { AppMotion.enabled && !held.value }
            .combine(snapshotFlow { visible }) { active, onScreen -> active && onScreen }
            .distinctUntilChanged()
            .collectLatest { running ->
                if (!running) return@collectLatest
                var startNanos = -1L
                val speed = AppMotion.speed.coerceAtLeast(0.25f)
                while (true) {
                    withInfiniteAnimationFrameNanos { nanos ->
                        if (startNanos < 0L) startNanos = nanos
                        val elapsedSec = ((nanos - startNanos) / 1_000_000_000.0).toFloat() * speed
                        phase.floatValue = (elapsedSec / periodSeconds) % 1f
                    }
                }
            }
    }
    return phase
}

/** Marco de teléfono en miniatura que asoma abajo a la derecha dentro de una tarjeta Firma, con tracking de pantalla. */
@Composable
internal fun FirmaPreviewFrame(
    modifier: Modifier = Modifier,
    width: Dp = FirmaPreviewWidth,
    top: Dp = FirmaPreviewTopOffset,
    floating: Boolean = false,
    content: @Composable BoxScope.(onScreen: Boolean) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val onScreen = rememberOnScreen()
    val frameShape = if (floating) RoundedCornerShape(18.dp) else FirmaPreviewShape
    Box(
        modifier = modifier
            .padding(end = if (floating) 14.dp else 16.dp, top = top, bottom = if (floating) 14.dp else 0.dp)
            .width(width)
            .height(FirmaStyleCardHeight - top - if (floating) 14.dp else 0.dp)
            .trackOnScreen(onScreen)
            .damageBoundary()
            .clip(frameShape)
            .background(scheme.surfaceContainerHighest)
            .border(1.dp, scheme.outlineVariant.copy(alpha = 0.55f), frameShape),
        contentAlignment = Alignment.TopCenter,
    ) {
        content(onScreen.value)
    }
}

/** Muestra la portada real si hay canción sonando o un degradado limpio derivado de la paleta activa. */
@Composable
internal fun FirmaCoverArt(
    coverUrl: String?,
    modifier: Modifier = Modifier,
    fallbackColors: List<Color> = listOf(
        MaterialTheme.colorScheme.primary,
        MaterialTheme.colorScheme.tertiary,
        MaterialTheme.colorScheme.secondaryContainer,
    ),
) {
    if (!coverUrl.isNullOrBlank()) {
        AsyncImage(
            model = coverUrl,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = modifier,
        )
    } else {
        Box(
            modifier = modifier.background(Brush.linearGradient(fallbackColors)),
        )
    }
}

/** Pequeña barra de estado/cápsula decorativa para que cada miniatura parezca una pantalla real de Firma. */
@Composable
internal fun FirmaMiniPhonePill(
    color: Color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.3f),
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .width(26.dp)
            .height(3.dp)
            .clip(RoundedCornerShape(2.dp))
            .background(color),
    )
}
