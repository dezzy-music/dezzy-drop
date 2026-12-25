/*
 * Dezzy Project Original (2026)
 * Dezzy (github.com/dezzy-music)
 * Licensed Under GPL-3.0 | see git history for contributors
 */

// ViajeKit.kt: the texts, buttons and shades that sit on top of the 3D of the Roulette and Song DNA. They follow the app's theme.

package com.mochyy.mochymusic.ui.component.viaje

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.ui.component.pressBounce
import com.mochyy.mochymusic.ui.screens.experiences.LocalExperienceWallpaper
import com.mochyy.mochymusic.ui.screens.experiences.experiencePageColor
import com.mochyy.mochymusic.ui.theme.InterFontFamily
import com.mochyy.mochymusic.ui.theme.LocalAppPalette

@Composable
internal fun viajeLook(): ViajeLook = when {
    !LocalAppPalette.current.isDark -> ViajeLook.Light
    LocalExperienceWallpaper.current != null -> ViajeLook.Clear
    else -> ViajeLook.Dark
}

/** The colour the 3D fades into: the page's own, or a night blue / white over a wallpaper. */
@Composable
internal fun viajeShade(): Color {
    val page = experiencePageColor()
    return when {
        page.alpha > 0f -> page
        LocalAppPalette.current.isDark -> Color(0xFF0A111A)
        else -> Color.White
    }
}

/** Shade at the bottom ([up] = false) or at the top, so the texts read well over the 3D. [below] carries it on under the mini player and the tabs, so no edge shows there. [soft] = the page has its own glass behind the bars, so the colour stays thin and the picture shows through. */
@Composable
internal fun ViajeShade(height: Dp, modifier: Modifier = Modifier, up: Boolean = false, color: Color = viajeShade(), below: Dp = 0.dp, soft: Boolean = false) {
    val solid = LocalExperienceWallpaper.current == null
    val last = if (soft) 0.56f else if (solid) 1f else 0.82f
    val brush = if (up) {
        Brush.verticalGradient(0f to color.copy(alpha = 0.8f), 1f to color.copy(alpha = 0f))
    } else {
        Brush.verticalGradient(0f to color.copy(alpha = 0f), 0.62f to color.copy(alpha = if (soft) 0.6f else if (solid) 0.84f else 0.66f), 1f to color.copy(alpha = last))
    }
    val end = color.copy(alpha = last)
    Box(
        modifier.fillMaxWidth().height(height).background(brush).drawBehind {
            if (!up && below > 0.dp) drawRect(end, topLeft = Offset(0f, size.height), size = Size(size.width, below.toPx()))
        },
    )
}

internal fun viajeStyle(size: Int, weight: FontWeight, color: Color) =
    TextStyle(fontFamily = InterFontFamily, fontWeight = weight, fontSize = size.sp, color = color, lineHeight = (size * 1.3f).sp)

/** The big headline; long ones get smaller so they always fit. */
@Composable
internal fun ViajeTitle(text: String, modifier: Modifier = Modifier, size: Int = 50, color: Color = LocalAppPalette.current.primary, align: TextAlign = TextAlign.Start) {
    val fit = when {
        text.length <= 10 -> size
        text.length <= 16 -> minOf(size, 46)
        text.length <= 28 -> minOf(size, 38)
        else -> minOf(size, 30)
    }
    Text(
        text,
        style = viajeStyle(fit, FontWeight.ExtraBold, color).copy(letterSpacing = (-0.06).em, lineHeight = (fit * 1.02f).sp),
        textAlign = align,
        maxLines = 3,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier.semantics { heading() },
    )
}

@Composable
internal fun ViajeText(text: String, modifier: Modifier = Modifier, size: Int = 16, color: Color = LocalAppPalette.current.secondary, align: TextAlign = TextAlign.Start, maxLines: Int = 4) {
    Text(text, style = viajeStyle(size, FontWeight.Medium, color), textAlign = align, maxLines = maxLines, overflow = TextOverflow.Ellipsis, modifier = modifier)
}

@Composable
private fun Modifier.tap(enabled: Boolean, onClick: () -> Unit): Modifier {
    val source = remember { MutableInteractionSource() }
    return pressBounce(source).clickable(interactionSource = source, indication = null, enabled = enabled, role = Role.Button, onClick = onClick)
}

@Composable
internal fun ViajePill(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, icon: Int? = null, main: Boolean = false, enabled: Boolean = true) {
    val palette = LocalAppPalette.current
    val ink = if (main) palette.pillActiveText else palette.primary
    Row(
        modifier
            .tap(enabled, onClick)
            .graphicsLayer { alpha = if (enabled) 1f else 0.45f }
            .heightIn(min = 56.dp)
            .clip(CircleShape)
            .background(if (main) palette.pillActiveBg else palette.primary.copy(alpha = 0.13f))
            .padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(painterResource(icon), contentDescription = null, tint = ink, modifier = Modifier.size(24.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(text, style = viajeStyle(16, FontWeight.Bold, ink).copy(letterSpacing = (-0.02).em), textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
internal fun ViajeRound(icon: Int, description: String, onClick: () -> Unit, modifier: Modifier = Modifier, size: Dp = 56.dp, main: Boolean = false, tint: Color = Color.Unspecified, enabled: Boolean = true) {
    val palette = LocalAppPalette.current
    Box(
        modifier
            .tap(enabled, onClick)
            .size(size)
            .clip(CircleShape)
            .background(if (main) palette.pillActiveBg else palette.primary.copy(alpha = 0.13f))
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painterResource(icon),
            contentDescription = null,
            tint = if (tint != Color.Unspecified) tint else if (main) palette.pillActiveText else palette.primary,
            // the search drawing fills its whole box, the others leave air around them
            modifier = Modifier.size(if (icon == R.drawable.search_outline) 19.dp else 24.dp),
        )
    }
}

/** Which stop you are at: one short mark per stop, the current one longer. */
@Composable
internal fun ViajeRail(count: Int, current: Int, modifier: Modifier = Modifier) {
    if (count < 2) return
    val ink = LocalAppPalette.current.primary
    Column(modifier.padding(end = 9.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
        repeat(count) { i ->
            val tall by animateDpAsState(if (i == current) 30.dp else 12.dp, label = "railHeight")
            val light by animateFloatAsState(if (i == current) 1f else 0.28f, label = "railLight")
            Box(Modifier.width(4.dp).height(tall).clip(CircleShape).background(ink.copy(alpha = light)))
        }
    }
}

/** A grey bar that breathes where a text is still loading. */
@Composable
internal fun ViajeBone(modifier: Modifier = Modifier) {
    val ink = LocalAppPalette.current.primary
    val light by rememberInfiniteTransition(label = "bone").animateFloat(0.09f, 0.2f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "boneLight")
    Box(modifier.clip(CircleShape).drawBehind { drawRect(ink.copy(alpha = light)) })
}
