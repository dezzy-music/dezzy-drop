package com.mochyy.mochymusic.radio

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.mochyy.mochymusic.constants.PlayerCoverStyle
import com.mochyy.mochymusic.ui.component.AlbumGradient
import com.mochyy.mochymusic.ui.component.GlassPillBackground
import com.mochyy.mochymusic.ui.component.GlassState
import com.mochyy.mochymusic.ui.component.coverTintBackground
import com.mochyy.mochymusic.ui.component.detail.DetailCoverBackground
import com.mochyy.mochymusic.ui.component.glassRoot
import com.mochyy.mochymusic.ui.player.customize.DiscCover
import com.mochyy.mochymusic.ui.screens.experiences.LocalExperienceWallpaper
import com.mochyy.mochymusic.ui.screens.experiences.rememberReduceMotion
import com.mochyy.mochymusic.ui.theme.CustomBackgroundOverlay
import com.mochyy.mochymusic.ui.theme.CustomBackgroundStore
import com.mochyy.mochymusic.ui.theme.LocalAppPalette
import com.mochyy.mochymusic.ui.theme.LookTheme
import com.mochyy.mochymusic.utils.rememberEnumPreference

internal data class RadioColors(
    val text: Color,
    val secondary: Color,
    val card: Color,
    val pill: Color,
    val accent: Color,
    val coverStyle: Boolean,
    val glass: GlassState?,
)

internal val LocalRadioColors = staticCompositionLocalOf<RadioColors> { error("Missing radio colors") }

@Composable
internal fun RadioBackdrop(
    station: RadioStation?,
    modifier: Modifier = Modifier,
    expanded: Boolean = false,
    playing: Boolean = false,
    artwork: String? = station?.logo,
    title: String? = station?.name,
    content: @Composable BoxScope.() -> Unit,
) {
    val palette = LocalAppPalette.current
    // Dezzy Firma wears these pages in its own colours: the Firma page, text and accent, with no cover tint behind
    val (appFace) = rememberEnumPreference(com.mochyy.mochymusic.constants.AppFaceKey, com.mochyy.mochymusic.constants.AppFace.DEZZY)
    val firma = appFace == com.mochyy.mochymusic.constants.AppFace.FIRMA
    val firmaColors = MaterialTheme.colorScheme
    val wallpaper by CustomBackgroundStore.config.collectAsState()
    val userImage = wallpaper.shows
    val imageStyle = userImage || LocalExperienceWallpaper.current != null
    // the song or a clip over a light page is washed bright, so there the letters go dark
    val brightImage = wallpaper.showsLive && !palette.isDark
    val light = brightImage || !imageStyle && MaterialTheme.colorScheme.background.luminance() > 0.5f
    val coverStyle = !firma && !imageStyle && !light && !palette.pureBlack && !LookTheme.noCoverTint && LookTheme.background == null
    val page = LookTheme.background ?: if (firma) firmaColors.background else if (light) Color(0xFFF4F2F3) else Color.Black
    val foreground = LookTheme.ink ?: if (firma) firmaColors.onBackground else if (light) Color(0xFF111111) else Color.White
    val logo = artwork
    val localGlass = remember { GlassState() }
    val glass = if (imageStyle) {
        if (expanded) localGlass else LocalExperienceWallpaper.current
    } else null
    var extracted by remember(logo) { mutableStateOf<Color?>(null) }
    val accent = LookTheme.accent ?: if (firma) firmaColors.primary else extracted?.takeUnless { light && it.luminance() > 0.42f }
        // no logo to take a colour from: each name has its own; with nothing chosen yet, the app's accent
        ?: title?.let { Color.hsl(radioHue(it), 0.78f, if (light) 0.41f else 0.65f) } ?: palette.accent
    val colors = RadioColors(
        text = foreground,
        secondary = foreground.copy(alpha = if (light) 0.68f else 0.72f),
        card = when {
            firma && !imageStyle -> firmaColors.surfaceContainer
            light -> Color.White.copy(alpha = 0.72f)
            imageStyle || coverStyle -> Color.Black.copy(alpha = 0.34f)
            else -> Color.White.copy(alpha = 0.08f)
        },
        pill = if (firma && !imageStyle) firmaColors.secondaryContainer else if (light) Color.Black.copy(alpha = 0.08f) else Color.White.copy(alpha = 0.12f),
        accent = accent,
        coverStyle = coverStyle,
        glass = glass,
    )

    Box(modifier.then(if (!imageStyle || expanded) Modifier.background(page) else Modifier)) {
        if (userImage && expanded) {
            CustomBackgroundOverlay({ playing }, Modifier.matchParentSize().glassRoot(localGlass))
        }
        if (imageStyle && !brightImage) {
            Box(Modifier.matchParentSize().background(Brush.verticalGradient(listOf(
                Color.Black.copy(alpha = 0.30f), Color.Black.copy(alpha = 0.62f),
            ))))
        }
        // Read the station palette even in the flat themes, where only the controls use it.
        DetailCoverBackground(logo, if (coverStyle) Modifier.matchParentSize() else Modifier.size(0.dp)) {
            extracted = it
        }
        if (coverStyle && title != null) {
            AlbumGradient(logo, Modifier.matchParentSize())
            if (logo != null) {
                AsyncImage(
                    model = logo,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    alpha = 0.48f,
                    modifier = Modifier.matchParentSize().blur(40.dp),
                )
            }
            Box(Modifier.matchParentSize().background(Brush.verticalGradient(
                0f to Color.Black.copy(alpha = 0.30f),
                0.35f to Color.Black.copy(alpha = 0.50f),
                0.78f to Color.Black,
            )))
        }
        CompositionLocalProvider(LocalRadioColors provides colors, LocalContentColor provides foreground) {
            content()
        }
    }
}

@Composable
internal fun RadioCard(
    modifier: Modifier,
    shape: Shape,
    station: RadioStation? = null,
    artwork: String? = station?.logo,
    title: String? = station?.name,
    content: @Composable BoxScope.() -> Unit,
) {
    val colors = LocalRadioColors.current
    val tint = if (colors.coverStyle && title != null) {
        Modifier.coverTintBackground(listOfNotNull(artwork), title, floatArrayOf(0.68f, 0.76f, 0.84f))
    } else Modifier
    Box(modifier.clip(shape).then(tint)) {
        if (colors.glass != null) {
            GlassPillBackground(
                state = colors.glass,
                blurRadius = { 22f },
                tint = colors.card,
                shape = shape,
                modifier = Modifier.matchParentSize(),
            )
        } else {
            Box(Modifier.matchParentSize().background(colors.card))
        }
        content()
    }
}

@Composable
internal fun StationLogo(
    station: RadioStation,
    modifier: Modifier,
    shape: Shape = CircleShape,
    lettering: Int = 21,
    contentScale: ContentScale = ContentScale.Crop,
) {
    val hue = remember(station.name) { radioHue(station.name) }
    Box(
        modifier.clip(shape).background(Brush.linearGradient(listOf(
            Color.hsl(hue, 0.78f, 0.47f), Color.hsl((hue + 46f) % 360f, 0.82f, 0.32f),
        ))),
        contentAlignment = Alignment.Center,
    ) {
        var logoLoaded by remember(station.logo) { mutableStateOf(false) }
        if (!logoLoaded) {
            Text(station.name.trim().take(1).uppercase(), color = Color.White,
                fontSize = lettering.sp, fontWeight = FontWeight.Black)
        }
        station.logo?.let { logo ->
            AsyncImage(
                model = logo,
                contentDescription = null,
                contentScale = contentScale,
                modifier = Modifier.fillMaxSize(),
                onSuccess = { logoLoaded = true },
                onError = { logoLoaded = false },
            )
        }
    }
}

@Composable
internal fun StationDisc(station: RadioStation, size: Dp, playing: Boolean, logoScale: ContentScale = ContentScale.Crop) {
    val rotation = if (playing && !rememberReduceMotion()) {
        rememberInfiniteTransition(label = "radioDisc").animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(tween(2500, easing = LinearEasing)),
            label = "rotation",
        )
    } else null
    DiscCover(
        style = PlayerCoverStyle.DISC_SMALL_LABEL,
        artworkUrl = null,
        discName = "",
        realistic = true,
        editMode = false,
        rotationProvider = { rotation?.value ?: 0f },
        modifier = Modifier.size(size),
        labelFraction = 0.526f,
        labelContent = {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                StationLogo(station, Modifier.fillMaxSize(), lettering = (size.value * 0.22f).toInt(), contentScale = logoScale)
                Box(Modifier.size((size.value / 28f).coerceAtLeast(6f).dp).background(Color(0xFF0B0B0D), CircleShape))
            }
        },
    )
}

internal fun radioHue(name: String): Float = Math.floorMod(name.hashCode(), 360).toFloat()
