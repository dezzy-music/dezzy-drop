package com.mochyy.mochymusic.ui.screens.experiences

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import com.mochyy.mochymusic.ui.component.GlassPillBackground
import com.mochyy.mochymusic.ui.component.GlassState
import com.mochyy.mochymusic.ui.theme.LocalAppPalette

// This glass captures the wallpaper alone, so animated pages never sample their own drawing.
internal val LocalExperienceWallpaper = staticCompositionLocalOf<GlassState?> { null }

@Composable
internal fun experiencePageColor(): Color =
    if (LocalExperienceWallpaper.current == null)
        com.mochyy.mochymusic.ui.theme.LookTheme.background ?: LocalAppPalette.current.page
    else Color.Transparent

@Composable
internal fun ExperienceSurface(
    modifier: Modifier = Modifier,
    shape: Shape = RectangleShape,
    surface: Color = Color.Unspecified,
    content: @Composable BoxScope.() -> Unit,
) {
    val wallpaper = LocalExperienceWallpaper.current
    val palette = LocalAppPalette.current
    val fill = if (surface == Color.Unspecified) palette.card else surface
    Box(modifier.clip(shape).then(if (wallpaper == null) Modifier.background(fill) else Modifier)) {
        if (wallpaper != null) {
            GlassPillBackground(
                state = wallpaper,
                tint = fill.copy(alpha = 0.96f),
                shape = shape,
                modifier = Modifier.matchParentSize(),
            )
        }
        content()
    }
}
