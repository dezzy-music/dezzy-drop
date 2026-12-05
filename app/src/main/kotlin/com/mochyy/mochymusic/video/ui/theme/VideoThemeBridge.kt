// Adapted from Flow by A-EDev (https://github.com/Flow-Tube/Flow), GPL-3.0
package com.mochyy.mochymusic.video.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.sp

val DescriptionLinkBlue = Color(0xFF3EA6FF)
val YouTubeRed = Color(0xFFFF0000)

private val NewBadgeOnDark = Color(0xFF3DDC84)
private val NewBadgeOnLight = Color(0xFF12782F)
private const val NEW_BADGE_DARK_SURFACE_LUMINANCE = 0.5f

fun newBadgeColor(surface: Color): Color = if (surface.luminance() < NEW_BADGE_DARK_SURFACE_LUMINANCE) NewBadgeOnDark else NewBadgeOnLight

data class ExtendedColors(
    val textSecondary: Color,
    val border: Color,
    val success: Color,
    val shortsAccent: Color,
    val creatorHeart: Color,
)

val MaterialTheme.extendedColors: ExtendedColors
    @Composable
    @ReadOnlyComposable
    get() =
        ExtendedColors(
            textSecondary = colorScheme.onSurfaceVariant,
            border = colorScheme.outlineVariant,
            success = Color(0xFF4CAF50),
            shortsAccent = colorScheme.primary,
            creatorHeart = Color(0xFFE53935),
        )

val Typography.cardTitle: TextStyle
    get() = titleMedium.copy(lineHeight = 20.sp)

val Typography.cardTitleSmall: TextStyle
    get() = titleSmall.copy(lineHeight = 18.sp)

