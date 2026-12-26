// Theme.kt

package com.mochyy.mochymusic.ui.theme

import android.graphics.Bitmap
import android.os.Build
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.SaverScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.palette.graphics.Palette
import com.materialkolor.score.Score
import com.mochyy.mochymusic.constants.DarkModeKey
import com.mochyy.mochymusic.ui.screens.DarkMode
import com.mochyy.mochymusic.utils.rememberEnumPreference
import com.mochyy.mochymusic.modules.skin.ActiveSkin
import com.mochyy.mochymusic.modules.skin.ActiveTheme
import com.mochyy.mochymusic.ui.component.FlickerTap

val DefaultThemeColor = Color(0xFF8E8E8E)

const val ForceDarkTheme = false

@Immutable
data class AppPalette(
    val isDark: Boolean,
    val pureBlack: Boolean,
    val warmPaper: Boolean,
    val cardBorder: Boolean,
    val page: Color,
    val card: Color,
    val cardBorderColor: Color,
    val row: Color,
    val rowSelected: Color,
    val stage: Color,
    val stageLine: Color,
    val chip: Color,
    val field: Color,
    val fieldFocused: Color,
    val tile: Color,
    val tileHigh: Color,
    val divider: Color,
    val menuSurface: Color,
    val menuRowSurface: Color,
    val primary: Color,
    val secondary: Color,
    val faint: Color,
    val ink: Color,
    val placeholder: Color,
    val chromeGlass: Color,
    val chromeOutline: Color,
    val chromeHighlight: Color,
    val pillActiveBg: Color,
    val pillActiveText: Color,
    val pillTrack: Color,
    val accent: Color,
) {
    companion object {
        val Dark = AppPalette(
            isDark = true,
            pureBlack = false,
            warmPaper = false,
            cardBorder = false,
            page = Color.Black,
            card = Color(0xFF1C1C1E),
            cardBorderColor = Color.Transparent,
            row = Color(0xFF26262A),
            rowSelected = Color(0xFF34343A),
            stage = Color(0xFF0E0E10),
            stageLine = Color(0xFF2E2E32),
            chip = Color(0xFF232327),
            field = Color(0xFF141416),
            fieldFocused = Color(0xFF1E1E21),
            tile = Color(0xFF121214),
            tileHigh = Color(0xFF1C1C1F),
            divider = Color(0xFF232326),
            menuSurface = Color(0xFF0B0B0C),
            menuRowSurface = Color(0xFF161619),
            primary = Color.White,
            secondary = Color(0xFF9A9AA0),
            faint = Color(0xFF5C5C63),
            ink = Color(0xFF8A8A92),
            placeholder = Color(0xFF77777D),
            chromeGlass = Color(0xFF131313),
            chromeOutline = Color.White.copy(alpha = 0.05f),
            chromeHighlight = Color.White.copy(alpha = 0.10f),
            pillActiveBg = Color.White,
            pillActiveText = Color.Black,
            pillTrack = Color(0xFF1C1C1E),
            accent = Color(0xFFA78BFA),
        )

        fun create(
            darkTheme: Boolean,
            pureBlack: Boolean,
            warmPaper: Boolean,
            cardBorder: Boolean,
        ): AppPalette {
            if (darkTheme) {
                return Dark.copy(
                    pureBlack = pureBlack,
                    card = if (pureBlack) Color(0xFF141416) else Dark.card,
                    menuSurface = if (pureBlack) Color.Black else Dark.menuSurface,
                    chromeGlass = if (pureBlack) Color.Black else Dark.chromeGlass,
                )
            }
            val bg = if (warmPaper) Color(0xFFF6F5F2) else Color.White
            val cardBg = if (warmPaper) Color.White else Color(0xFFF3F4F6)
            val rowBg = if (warmPaper) Color(0xFFEFECE6) else Color(0xFFE7E9EE)
            val rowSel = if (warmPaper) Color(0xFFE3DFD7) else Color(0xFFDADDE5)
            val fieldBg = if (warmPaper) Color(0xFFEAE7E0) else Color(0xFFF0F1F4)
            val fieldFocus = if (warmPaper) Color(0xFFE1DDD4) else Color(0xFFE5E7EC)
            return AppPalette(
                isDark = false,
                pureBlack = false,
                warmPaper = warmPaper,
                cardBorder = cardBorder,
                page = bg,
                card = cardBg,
                cardBorderColor = if (cardBorder) Color(0x170F0F14) else Color.Transparent,
                row = rowBg,
                rowSelected = rowSel,
                stage = if (warmPaper) Color(0xFFECE9E2) else Color(0xFFECEEF2),
                stageLine = if (warmPaper) Color(0xFFDAD6CC) else Color(0xFFD5D8E0),
                chip = fieldBg,
                field = fieldBg,
                fieldFocused = fieldFocus,
                tile = cardBg,
                tileHigh = rowBg,
                divider = if (warmPaper) Color(0xFFE2DFD7) else Color(0xFFE2E4EA),
                menuSurface = bg,
                menuRowSurface = cardBg,
                primary = Color(0xFF111216),
                secondary = Color(0xFF5D606B),
                faint = Color(0xFF8E929E),
                ink = Color(0xFF6B6E78),
                placeholder = Color(0xFF7D808B),
                chromeGlass = if (warmPaper) Color(0xFFF9F8F5) else Color(0xFFF7F8FA),
                chromeOutline = Color.Black.copy(alpha = 0.08f),
                chromeHighlight = Color.Black.copy(alpha = 0.07f),
                pillActiveBg = Color(0xFF111216),
                pillActiveText = Color.White,
                pillTrack = if (warmPaper) Color(0xFFE3E1DB) else Color(0xFFE5E7EB),
                accent = Color(0xFF7C3AED),
            )
        }
    }
}

object AppThemeState {
    var palette by mutableStateOf(AppPalette.Dark)
        internal set
}

val LocalAppPalette = staticCompositionLocalOf { AppPalette.Dark }

@Composable
fun rememberUseDarkTheme(): Boolean {
    val (darkMode) = rememberEnumPreference(DarkModeKey, defaultValue = DarkMode.AUTO)
    val systemDark = isSystemInDarkTheme()
    return when (darkMode) {
        DarkMode.ON -> true
        DarkMode.OFF -> false
        DarkMode.AUTO -> systemDark
    }
}

@Composable
fun MochyTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    pureBlack: Boolean = false,
    warmPaper: Boolean = true,
    cardBorder: Boolean = true,
    content: @Composable () -> Unit,
) {
    // over the user's wallpaper the small grey texts get lost, so there they come closer to the main text
    val wallpaper by CustomBackgroundStore.config.collectAsState()
    val overWallpaper = wallpaper.shows
    val tint = rememberWallpaperTint(wallpaper)
    val palette = remember(darkTheme, pureBlack, warmPaper, cardBorder, overWallpaper, tint) {
        val base = AppPalette.create(
            darkTheme = darkTheme,
            pureBlack = pureBlack,
            warmPaper = warmPaper,
            cardBorder = cardBorder,
        ).let { if (tint == null) it else it.copy(accent = accentFrom(tint, darkTheme)) }
        when {
            !overWallpaper -> base
            darkTheme -> base.copy(secondary = Color(0xFFC8C8CE), faint = Color(0xFFA0A0A8))
            else -> base.copy(secondary = Color(0xFF42454F), faint = Color(0xFF666A76))
        }
    }
    AppThemeState.palette = palette

    val baseColorScheme = remember(darkTheme, palette) {
        if (darkTheme) {
            darkColorScheme(
                primary = Color(0xFFE0E0E0),
                onPrimary = Color.Black,
                primaryContainer = Color(0xFF333333),
                onPrimaryContainer = Color.White,
                secondary = Color(0xFFB0B0B0),
                onSecondary = Color.Black,
                secondaryContainer = Color(0xFF2C2C2C),
                onSecondaryContainer = Color.White,
                background = palette.page,
                onBackground = palette.primary,
                surface = palette.page,
                onSurface = palette.primary,
                surfaceVariant = palette.card,
                onSurfaceVariant = palette.secondary,
                surfaceTint = palette.page,
            )
        } else {
            lightColorScheme(
                primary = palette.primary,
                onPrimary = Color.White,
                primaryContainer = palette.row,
                onPrimaryContainer = palette.primary,
                secondary = palette.secondary,
                onSecondary = Color.White,
                secondaryContainer = palette.rowSelected,
                onSecondaryContainer = palette.primary,
                background = palette.page,
                onBackground = palette.primary,
                surface = palette.page,
                onSurface = palette.primary,
                surfaceVariant = palette.card,
                onSurfaceVariant = palette.secondary,
                surfaceTint = palette.page,
            )
        }
    }

    val look = ActiveSkin.theme
    val colorScheme = remember(baseColorScheme, pureBlack, darkTheme, look) {
        if (darkTheme && pureBlack) {
            baseColorScheme.pureBlack(true)
        } else {
            baseColorScheme
        }.withLook(look)
    }

    val resolvedFonts = AppFonts.resolvedFonts()
    val typography = remember(resolvedFonts) { appTypography(resolvedFonts) }
    CompositionLocalProvider(LocalAppPalette provides palette) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = typography,
            shapes = if (LookShapes.square) SquareShapes else DefaultShapes,
        ) {
            // material put its ripple here; a theme that flickers taps puts its flash on every plain tap instead
            if (look?.flickerPress == true) {
                CompositionLocalProvider(LocalIndication provides FlickerTap) {
                    ProvideTextStyle(value = typography.bodyLarge, content = content)
                }
            } else {
                ProvideTextStyle(
                    value = typography.bodyLarge,
                    content = content
                )
            }
        }
    }
}

fun Bitmap.extractThemeColor(): Color {
    val colorsToPopulation = Palette.from(this)
        .maximumColorCount(8)
        .generate()
        .swatches
        .associate { it.rgb to it.population }
    val rankedColors = Score.score(colorsToPopulation)
    return Color(rankedColors.first())
}

fun Bitmap.extractGradientColors(): List<Color> {
    val extractedColors = Palette.from(this)
        .maximumColorCount(64)
        .generate()
        .swatches
        .associate { it.rgb to it.population }

    val orderedColors = Score.score(extractedColors, 2, 0xff4285f4.toInt(), true)
        .sortedByDescending { Color(it).luminance() }

    return if (orderedColors.size >= 2)
        listOf(Color(orderedColors[0]), Color(orderedColors[1]))
    else
        listOf(Color(0xFF595959), Color(0xFF0D0D0D))
}

private val DefaultShapes = Shapes()

// material's own cards, sheets, fields and dialogs under a theme that squares every corner
private val SquareShapes = Shapes(
    extraSmall = RoundedCornerShape(0),
    small = RoundedCornerShape(0),
    medium = RoundedCornerShape(0),
    large = RoundedCornerShape(0),
    extraLarge = RoundedCornerShape(0),
)

// a look's theme colours laid over mochy's dark scheme, each one it leaves out stays mochy's
private fun ColorScheme.withLook(look: ActiveTheme?): ColorScheme {
    look ?: return this
    // the locals are named apart from the theme's colours, or the lambdas below would read a local instead of the theme
    val paper = look.color { background } ?: background
    val sheet = look.color { surface } ?: look.color { background } ?: surface
    val text = look.color { ink } ?: onSurface
    val soft = look.color { muted } ?: onSurfaceVariant
    val lit = look.color { accent } ?: primary
    val edge = look.color { line } ?: outline
    // containers stay pure surface when pure outline is on (no grey wash), or low-alpha ink over surface otherwise
    val pureOutline = look.theme.outline.value > 0f
    val container = if (pureOutline) sheet else text.copy(alpha = 0.16f).compositeOver(sheet)
    return copy(
        primary = lit,
        onPrimary = paper,
        primaryContainer = container,
        onPrimaryContainer = text,
        secondary = soft,
        onSecondary = paper,
        secondaryContainer = container,
        onSecondaryContainer = text,
        tertiary = lit,
        onTertiary = paper,
        background = paper,
        onBackground = text,
        surface = sheet,
        onSurface = text,
        surfaceVariant = sheet,
        onSurfaceVariant = soft,
        surfaceTint = sheet,
        surfaceContainerLowest = sheet,
        surfaceContainerLow = sheet,
        surfaceContainer = sheet,
        surfaceContainerHigh = container,
        surfaceContainerHighest = container,
        inverseSurface = text,
        inverseOnSurface = paper,
        outline = edge,
        outlineVariant = if (pureOutline) edge else soft,
    )
}

fun ColorScheme.pureBlack(apply: Boolean) =
    if (apply) copy(
        surface = Color.Black,
        background = Color.Black,
    ) else this

val ColorSaver = object : Saver<Color, Int> {
    override fun restore(value: Int): Color = Color(value)
    override fun SaverScope.save(value: Color): Int = value.toArgb()
}
