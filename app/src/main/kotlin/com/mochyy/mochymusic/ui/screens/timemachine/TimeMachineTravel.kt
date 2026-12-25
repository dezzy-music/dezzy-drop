// TimeMachineTravel.kt: the journey, under a second. The year rolls like an odometer while the ruler winds into rings around the device;
// a flash, then the colour of the month floods the screen and the story starts under it. A vibration lands it; "Skip" cuts it short.
// With reduced motion the screen never shows this (the caller changes screen straight away).

package com.mochyy.mochymusic.ui.screens.timemachine

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.timemachine.TimeMachineRules.Era
import com.mochyy.mochymusic.ui.screens.recap.OdometerText
import com.mochyy.mochymusic.ui.screens.social.socialTextStyle
import com.mochyy.mochymusic.ui.screens.songdna.DnaPill
import com.mochyy.mochymusic.ui.screens.songdna.Emphasized
import com.mochyy.mochymusic.ui.component.viaje.ViajePill
import com.mochyy.mochymusic.ui.theme.LocalAppPalette
import kotlin.math.PI
import kotlin.math.sin

private const val TravelMs = 900

/**
 * @param flood the colour that floods the screen at the end
 * @param flat the 3D page underneath draws the journey (the month tunnel flying by): no rings, device or black, and the texts follow the theme
 * @param monthLabel the month going to ("march"), or null when travelling to a whole year
 * @param onArrive the moment to change the screen underneath (the flood hides the swap)
 * @param onDone the overlay can go
 * @param onSkip cut the journey short (the caller does what [onArrive] and [onDone] do)
 */
@Composable
internal fun TimeMachineTravel(
    era: Era,
    tint: Color,
    flood: Color,
    year: Int,
    flat: Boolean,
    monthLabel: String?,
    onSkip: () -> Unit,
    onArrive: () -> Unit,
    onDone: () -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    val ink = if (flat) LocalAppPalette.current.primary else Color.White
    val t = remember { Animatable(0f) }
    val fade = remember { Animatable(0f) }
    val arrive = rememberUpdatedState(onArrive)
    val done = rememberUpdatedState(onDone)
    LaunchedEffect(Unit) {
        t.animateTo(1f, tween(TravelMs, easing = Emphasized))
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        arrive.value()
        fade.animateTo(1f, tween(220))
        done.value()
    }
    Box(
        Modifier
            .fillMaxSize()
            .graphicsLayer { alpha = 1f - fade.value }
            .background(if (flat) Color.Transparent else Color.Black)
            // nothing underneath can be touched during the journey
            .pointerInput(Unit) { detectTapGestures { } }
            .drawWithContent {
                drawContent()
                // the flash as the year lands, then the colour of the month floods in
                val f = ((t.value - 0.6f) / 0.3f).coerceIn(0f, 1f)
                if (f > 0f) {
                    drawRect(
                        Brush.radialGradient(
                            listOf(Color.White.copy(alpha = 0.9f * sin(f * PI.toFloat())), Color.Transparent),
                            Offset(size.width / 2f, size.height * 0.36f),
                            size.maxDimension * 0.7f,
                        ),
                    )
                }
                val flow = ((t.value - 0.82f) / 0.18f).coerceIn(0f, 1f)
                if (flow > 0f) drawRect(flood.copy(alpha = flow))
            },
    ) {
        if (!flat) Box(
            Modifier
                .fillMaxSize()
                .drawBehind {
                    drawRect(
                        Brush.radialGradient(
                            listOf(tint.copy(alpha = 0.55f), Color.Transparent),
                            Offset(size.width / 2f, size.height * 0.32f),
                            size.maxDimension * 0.6f,
                        ),
                    )
                },
        )
        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(
                Modifier.fillMaxWidth().padding(top = tmTopInset() + 8.dp, start = 16.dp, end = 16.dp),
                horizontalArrangement = Arrangement.End,
            ) {
                if (flat) {
                    ViajePill(stringResource(R.string.timemachine_skip), onSkip)
                } else {
                    DnaPill(stringResource(R.string.timemachine_skip), onSkip, solid = false, minHeight = 48.dp)
                }
            }
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                // the ruler winds in: rings turn and draw close around the device
                if (!flat) TimeMachineRings(
                    tint = tint,
                    modifier = Modifier.fillMaxSize(),
                    count = 8,
                    first = 56.dp,
                    gap = 25.dp,
                    alpha = 0.9f,
                    spin = { t.value * 220f },
                    spread = { 1.35f - 0.95f * t.value },
                )
                if (!flat) TimeMachineDevice(
                    era = era,
                    tint = tint,
                    glow = 0.5f,
                    modifier = Modifier
                        .size(150.dp)
                        .graphicsLayer {
                            val s = 1f - 0.45f * t.value
                            scaleX = s
                            scaleY = s
                        },
                )
            }
            Text(stringResource(R.string.timemachine_traveling_to), style = socialTextStyle(13, FontWeight.Bold, ink.copy(alpha = 0.85f)))
            OdometerText(
                text = year.toString(),
                style = tmGiantStyle(124, ink),
                progress = { (t.value / 0.9f).coerceIn(0f, 1f) },
                modifier = Modifier.padding(top = 4.dp),
            )
            if (monthLabel != null) {
                Text(monthLabel, style = tmGiantStyle(40, ink), modifier = Modifier.padding(top = 2.dp))
            } else {
                androidx.compose.foundation.layout.Spacer(Modifier.height(40.dp))
            }
            Box(
                Modifier
                    .padding(start = 36.dp, end = 36.dp, top = 22.dp, bottom = tmBottomInset() + 22.dp)
                    .fillMaxWidth()
                    .height(4.dp)
                    .drawBehind {
                        drawRoundRect(ink.copy(alpha = 0.18f), cornerRadius = androidx.compose.ui.geometry.CornerRadius(2.dp.toPx()))
                        drawRoundRect(
                            tint,
                            size = androidx.compose.ui.geometry.Size(size.width * t.value, size.height),
                            cornerRadius = androidx.compose.ui.geometry.CornerRadius(2.dp.toPx()),
                        )
                    },
            )
        }
    }
}
