/*
 * Dezzy Project Original (2026)
 * Dezzy (github.com/dezzy-music)
 * Licensed Under GPL-3.0 | see git history for contributors
 * Ported from OpenTune (ui/theme/Theme.kt)
 */

package com.mochyy.mochymusic.ui.firma.theme

import android.os.Build
import android.util.Base64
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import com.materialkolor.hct.Hct
import com.materialkolor.scheme.SchemeMonochrome
import com.materialkolor.scheme.SchemeNeutral
import com.materialkolor.scheme.SchemeTonalSpot
import com.mochyy.mochymusic.ui.firma.settings.FirmaPalettes
import com.mochyy.mochymusic.ui.theme.AppPalette
import com.mochyy.mochymusic.ui.theme.ArtworkPalette
import com.mochyy.mochymusic.ui.theme.LocalAppPalette
import com.mochyy.mochymusic.ui.theme.pureBlack
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.random.Random

/** Default brand seed for Firma: monochrome Black & white (matches Screen 1 of the approved design). */
val FirmaDefaultSeedColor = Color(0xFF808080)

/** Light grey system bar scrim used on the Black & white default palette so dark icons remain crisp. */
val FirmaMonochromeBarColor = Color(0xFFE6E6E6)

data class FirmaThemeSeedPalette(
    val primary: Color,
    val secondary: Color,
    val tertiary: Color,
    val neutral: Color,
) {
    val isMonochrome: Boolean
        get() = Hct.fromInt(primary.toArgb()).chroma < 4.0 &&
            Hct.fromInt(secondary.toArgb()).chroma < 4.0 &&
            Hct.fromInt(neutral.toArgb()).chroma < 4.0
}

/** Provides the resolved brand scrim color painted behind status & navigation bars in Firma mode. */
val LocalFirmaSystemBarColor = staticCompositionLocalOf { FirmaMonochromeBarColor }

/** Process-scoped random palette id when FirmaRandomThemeKey is enabled. */
private object FirmaSessionRandomPalette {
    val id: String by lazy {
        val pool = FirmaPalettes.allPalettes.filter { it.id != FirmaPalettes.Default.id }
        pool.elementAt(Random.nextInt(pool.size)).id
    }
}

/**
 * Resolves the active Firma seed palette from dynamic cover/wallpaper color, random launch theme,
 * saved custom theme, or the selected preset palette (defaulting to Black & white).
 */
@Composable
fun FirmaTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    pureBlack: Boolean = false,
    paletteId: String = FirmaPalettes.Default.id,
    customThemeValue: String = "",
    dynamicColorEnabled: Boolean = false,
    coverThemeColor: Color? = null,
    randomThemeOnLaunch: Boolean = false,
    // the original uses the system's regular, light letters (Roboto), so that is what Firma starts with
    useSystemFont: Boolean = true,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val effectivePaletteId = remember(paletteId, randomThemeOnLaunch) {
        if (randomThemeOnLaunch) FirmaSessionRandomPalette.id else paletteId
    }

    val customSeed = remember(customThemeValue) {
        if (customThemeValue.isNotBlank()) FirmaThemeSeedPaletteCodec.decodeFromPreference(customThemeValue) else null
    }

    val activeSeed: FirmaThemeSeedPalette? = remember(
        effectivePaletteId,
        customSeed,
        dynamicColorEnabled,
        coverThemeColor,
    ) {
        when {
            dynamicColorEnabled && coverThemeColor != null -> {
                val art = ArtworkPalette.from(coverThemeColor)
                FirmaThemeSeedPalette(
                    primary = art.accent,
                    secondary = art.container,
                    tertiary = art.accent,
                    neutral = art.surface,
                )
            }
            dynamicColorEnabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> null // system wallpaper dynamic scheme
            effectivePaletteId == FirmaPalettes.CustomId && customSeed != null -> customSeed
            else -> {
                val preset = FirmaPalettes.findById(effectivePaletteId) ?: FirmaPalettes.Default
                FirmaThemeSeedPalette(
                    primary = preset.primary,
                    secondary = preset.secondary,
                    tertiary = preset.tertiary,
                    neutral = preset.neutral,
                )
            }
        }
    }

    val useSystemDynamic = dynamicColorEnabled && coverThemeColor == null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val baseColorScheme = remember(activeSeed, darkTheme, useSystemDynamic, context) {
        when {
            useSystemDynamic -> if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            activeSeed != null -> firmaColorSchemeFromSeed(activeSeed, darkTheme)
            else -> firmaColorSchemeFromSeed(
                FirmaThemeSeedPalette(
                    primary = FirmaPalettes.Default.primary,
                    secondary = FirmaPalettes.Default.secondary,
                    tertiary = FirmaPalettes.Default.tertiary,
                    neutral = FirmaPalettes.Default.neutral,
                ),
                darkTheme,
            )
        }
    }

    val colorScheme = remember(baseColorScheme, pureBlack, darkTheme) {
        if (darkTheme && pureBlack) baseColorScheme.pureBlack(true) else baseColorScheme
    }

    val animatedScheme = animateFirmaColorScheme(colorScheme)
    val isMonochromeDefault = activeSeed?.isMonochrome == true && !useSystemDynamic
    val systemBarColor = remember(animatedScheme.primary, animatedScheme.surfaceContainer, animatedScheme.background, isMonochromeDefault, darkTheme, pureBlack) {
        when {
            isMonochromeDefault && darkTheme -> FirmaMonochromeBarColor
            isMonochromeDefault -> FirmaMonochromeBarColor
            darkTheme && pureBlack -> Color.Black
            // like the original: colour palettes paint the bars with their primary colour
            else -> animatedScheme.primary
        }
    }

    val resolvedAppFonts = com.mochyy.mochymusic.ui.theme.AppFonts.resolvedFonts()
    val customFontActive = com.mochyy.mochymusic.ui.theme.AppFonts.state.config.global.fontId != com.mochyy.mochymusic.ui.theme.BuiltinSystemId &&
        com.mochyy.mochymusic.ui.theme.AppFonts.state.config.global.fontId != com.mochyy.mochymusic.ui.theme.BuiltinInterId
    val typography = remember(useSystemFont, resolvedAppFonts.global.family, customFontActive) {
        when {
            customFontActive -> buildFirmaTypography(resolvedAppFonts.global.family)
            useSystemFont -> FirmaSystemTypography
            else -> FirmaTypography
        }
    }

    // every Dezzy screen that paints with its own palette (Videos, Experiences, Settings, Library pages...) takes Firma's colours too,
    // so the whole app wears Firma without touching what those screens do
    val basePalette = LocalAppPalette.current
    val firmaPalette = remember(basePalette, colorScheme) { firmaAppPalette(basePalette, colorScheme) }

    CompositionLocalProvider(LocalFirmaSystemBarColor provides systemBarColor, LocalAppPalette provides firmaPalette) {
        MaterialTheme(
            colorScheme = animatedScheme,
            typography = typography,
            content = content,
        )
    }
}

/** Dezzy's own palette, repainted with Firma's colours (same fields, so every screen that reads it keeps working). */
fun firmaAppPalette(base: AppPalette, cs: ColorScheme): AppPalette = base.copy(
    page = cs.background,
    card = cs.surfaceContainer,
    cardBorderColor = Color.Transparent,
    row = cs.surfaceContainerHigh,
    rowSelected = cs.secondaryContainer,
    stage = cs.surfaceContainerLowest,
    stageLine = cs.outlineVariant,
    chip = cs.surfaceContainerHigh,
    field = cs.surfaceContainerHighest,
    fieldFocused = cs.surfaceContainerHighest,
    tile = cs.surfaceContainer,
    tileHigh = cs.surfaceContainerHigh,
    divider = cs.outlineVariant,
    menuSurface = cs.surfaceContainerHigh,
    menuRowSurface = cs.surfaceContainerHighest,
    primary = cs.onSurface,
    secondary = cs.onSurfaceVariant,
    faint = cs.outline,
    ink = cs.onSurfaceVariant,
    placeholder = cs.onSurfaceVariant,
    chromeGlass = cs.surfaceContainer,
    chromeOutline = cs.outlineVariant.copy(alpha = 0.4f),
    chromeHighlight = cs.onSurface.copy(alpha = 0.06f),
    pillActiveBg = cs.secondaryContainer,
    pillActiveText = cs.onSecondaryContainer,
    pillTrack = cs.surfaceContainerHigh,
    accent = cs.primary,
)

/** Builds a Material 3 ColorScheme for previewing any [FirmaThemeSeedPalette] without applying it globally. */
fun firmaColorSchemeFromSeed(
    palette: FirmaThemeSeedPalette,
    isDark: Boolean,
    contrastLevel: Double = 0.0,
): ColorScheme {
    val primaryScheme = firmaM3Scheme(palette.primary, isDark, contrastLevel)
    val secondaryScheme = firmaM3Scheme(palette.secondary, isDark, contrastLevel)
    val tertiaryScheme = firmaM3Scheme(palette.tertiary, isDark, contrastLevel)
    val neutralScheme = firmaM3Scheme(palette.neutral, isDark, contrastLevel)

    return ColorScheme(
        primary = primaryScheme.primary.toFirmaColor(),
        onPrimary = primaryScheme.onPrimary.toFirmaColor(),
        primaryContainer = primaryScheme.primaryContainer.toFirmaColor(),
        onPrimaryContainer = primaryScheme.onPrimaryContainer.toFirmaColor(),
        inversePrimary = primaryScheme.inversePrimary.toFirmaColor(),

        secondary = secondaryScheme.primary.toFirmaColor(),
        onSecondary = secondaryScheme.onPrimary.toFirmaColor(),
        secondaryContainer = secondaryScheme.primaryContainer.toFirmaColor(),
        onSecondaryContainer = secondaryScheme.onPrimaryContainer.toFirmaColor(),

        tertiary = tertiaryScheme.primary.toFirmaColor(),
        onTertiary = tertiaryScheme.onPrimary.toFirmaColor(),
        tertiaryContainer = tertiaryScheme.primaryContainer.toFirmaColor(),
        onTertiaryContainer = tertiaryScheme.onPrimaryContainer.toFirmaColor(),

        background = neutralScheme.background.toFirmaColor(),
        onBackground = neutralScheme.onBackground.toFirmaColor(),
        surface = neutralScheme.surface.toFirmaColor(),
        onSurface = neutralScheme.onSurface.toFirmaColor(),
        surfaceVariant = neutralScheme.surfaceVariant.toFirmaColor(),
        onSurfaceVariant = neutralScheme.onSurfaceVariant.toFirmaColor(),
        inverseSurface = neutralScheme.inverseSurface.toFirmaColor(),
        inverseOnSurface = neutralScheme.inverseOnSurface.toFirmaColor(),

        surfaceBright = neutralScheme.surfaceBright.toFirmaColor(),
        surfaceDim = neutralScheme.surfaceDim.toFirmaColor(),
        surfaceContainer = neutralScheme.surfaceContainer.toFirmaColor(),
        surfaceContainerLow = neutralScheme.surfaceContainerLow.toFirmaColor(),
        surfaceContainerLowest = neutralScheme.surfaceContainerLowest.toFirmaColor(),
        surfaceContainerHigh = neutralScheme.surfaceContainerHigh.toFirmaColor(),
        surfaceContainerHighest = neutralScheme.surfaceContainerHighest.toFirmaColor(),

        outline = neutralScheme.outline.toFirmaColor(),
        outlineVariant = neutralScheme.outlineVariant.toFirmaColor(),

        error = primaryScheme.error.toFirmaColor(),
        onError = primaryScheme.onError.toFirmaColor(),
        errorContainer = primaryScheme.errorContainer.toFirmaColor(),
        onErrorContainer = primaryScheme.onErrorContainer.toFirmaColor(),

        scrim = neutralScheme.scrim.toFirmaColor(),
        surfaceTint = primaryScheme.surfaceTint.toFirmaColor(),
    )
}

private fun firmaM3Scheme(seedColor: Color, isDark: Boolean, contrastLevel: Double) =
    Hct.fromInt(seedColor.toArgb()).let { hct ->
        when {
            hct.chroma < 4.0 -> SchemeMonochrome(hct, isDark, contrastLevel)
            hct.chroma < 12.0 -> SchemeNeutral(hct, isDark, contrastLevel)
            else -> SchemeTonalSpot(hct, isDark, contrastLevel)
        }
    }

private fun Int.toFirmaColor(): Color = Color(this.toLong() and 0xFFFFFFFFL)

@Composable
private fun animateFirmaColorScheme(target: ColorScheme): ColorScheme {
    val spec = spring<Color>(stiffness = Spring.StiffnessLow)
    return ColorScheme(
        primary = animateColorAsState(target.primary, spec, label = "firma_primary").value,
        onPrimary = animateColorAsState(target.onPrimary, spec, label = "firma_onPrimary").value,
        primaryContainer = animateColorAsState(target.primaryContainer, spec, label = "firma_primaryContainer").value,
        onPrimaryContainer = animateColorAsState(target.onPrimaryContainer, spec, label = "firma_onPrimaryContainer").value,
        inversePrimary = animateColorAsState(target.inversePrimary, spec, label = "firma_inversePrimary").value,
        secondary = animateColorAsState(target.secondary, spec, label = "firma_secondary").value,
        onSecondary = animateColorAsState(target.onSecondary, spec, label = "firma_onSecondary").value,
        secondaryContainer = animateColorAsState(target.secondaryContainer, spec, label = "firma_secondaryContainer").value,
        onSecondaryContainer = animateColorAsState(target.onSecondaryContainer, spec, label = "firma_onSecondaryContainer").value,
        tertiary = animateColorAsState(target.tertiary, spec, label = "firma_tertiary").value,
        onTertiary = animateColorAsState(target.onTertiary, spec, label = "firma_onTertiary").value,
        tertiaryContainer = animateColorAsState(target.tertiaryContainer, spec, label = "firma_tertiaryContainer").value,
        onTertiaryContainer = animateColorAsState(target.onTertiaryContainer, spec, label = "firma_onTertiaryContainer").value,
        background = animateColorAsState(target.background, spec, label = "firma_background").value,
        onBackground = animateColorAsState(target.onBackground, spec, label = "firma_onBackground").value,
        surface = animateColorAsState(target.surface, spec, label = "firma_surface").value,
        onSurface = animateColorAsState(target.onSurface, spec, label = "firma_onSurface").value,
        surfaceVariant = animateColorAsState(target.surfaceVariant, spec, label = "firma_surfaceVariant").value,
        onSurfaceVariant = animateColorAsState(target.onSurfaceVariant, spec, label = "firma_onSurfaceVariant").value,
        surfaceTint = animateColorAsState(target.surfaceTint, spec, label = "firma_surfaceTint").value,
        inverseSurface = animateColorAsState(target.inverseSurface, spec, label = "firma_inverseSurface").value,
        inverseOnSurface = animateColorAsState(target.inverseOnSurface, spec, label = "firma_inverseOnSurface").value,
        error = animateColorAsState(target.error, spec, label = "firma_error").value,
        onError = animateColorAsState(target.onError, spec, label = "firma_onError").value,
        errorContainer = animateColorAsState(target.errorContainer, spec, label = "firma_errorContainer").value,
        onErrorContainer = animateColorAsState(target.onErrorContainer, spec, label = "firma_onErrorContainer").value,
        outline = animateColorAsState(target.outline, spec, label = "firma_outline").value,
        outlineVariant = animateColorAsState(target.outlineVariant, spec, label = "firma_outlineVariant").value,
        scrim = animateColorAsState(target.scrim, spec, label = "firma_scrim").value,
        surfaceBright = animateColorAsState(target.surfaceBright, spec, label = "firma_surfaceBright").value,
        surfaceDim = animateColorAsState(target.surfaceDim, spec, label = "firma_surfaceDim").value,
        surfaceContainer = animateColorAsState(target.surfaceContainer, spec, label = "firma_surfaceContainer").value,
        surfaceContainerLow = animateColorAsState(target.surfaceContainerLow, spec, label = "firma_surfaceContainerLow").value,
        surfaceContainerLowest = animateColorAsState(target.surfaceContainerLowest, spec, label = "firma_surfaceContainerLowest").value,
        surfaceContainerHigh = animateColorAsState(target.surfaceContainerHigh, spec, label = "firma_surfaceContainerHigh").value,
        surfaceContainerHighest = animateColorAsState(target.surfaceContainerHighest, spec, label = "firma_surfaceContainerHighest").value,
    )
}

@Serializable
data class FirmaThemeExportV1(
    val version: Int = 1,
    val name: String? = null,
    val primary: String,
    val secondary: String,
    val tertiary: String,
    val neutral: String,
)

object FirmaThemeSeedPaletteCodec {
    private const val PreferencePrefix = "seedPalette:"
    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
        isLenient = true
    }

    fun encodeForPreference(palette: FirmaThemeSeedPalette, name: String? = null): String {
        val payload = json.encodeToString(
            FirmaThemeExportV1(
                name = name,
                primary = palette.primary.toHexArgbString(),
                secondary = palette.secondary.toHexArgbString(),
                tertiary = palette.tertiary.toHexArgbString(),
                neutral = palette.neutral.toHexArgbString(),
            ),
        )
        val b64 = Base64.encodeToString(payload.toByteArray(Charsets.UTF_8), Base64.URL_SAFE or Base64.NO_WRAP)
        return PreferencePrefix + b64
    }

    fun decodeFromPreference(value: String): FirmaThemeSeedPalette? {
        if (!value.startsWith(PreferencePrefix)) return null
        val b64 = value.removePrefix(PreferencePrefix)
        val decoded = runCatching {
            Base64.decode(b64, Base64.URL_SAFE or Base64.NO_WRAP).toString(Charsets.UTF_8)
        }.getOrNull() ?: return null
        return decodeFromJson(decoded)
    }

    fun encodeAsJson(palette: FirmaThemeSeedPalette, name: String? = null): String =
        json.encodeToString(
            FirmaThemeExportV1(
                name = name,
                primary = palette.primary.toHexArgbString(),
                secondary = palette.secondary.toHexArgbString(),
                tertiary = palette.tertiary.toHexArgbString(),
                neutral = palette.neutral.toHexArgbString(),
            ),
        )

    fun decodeFromJson(text: String): FirmaThemeSeedPalette? {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return null
        return runCatching {
            val element = json.parseToJsonElement(trimmed)
            val obj = element.jsonObject
            val version = obj["version"]?.jsonPrimitive?.content?.toIntOrNull() ?: 1
            if (version != 1) return@runCatching null

            fun getColor(key: String): Color? =
                obj[key]?.jsonPrimitive?.content?.toFirmaColorOrNull()

            val primary = getColor("primary") ?: return@runCatching null
            val secondary = getColor("secondary") ?: primary
            val tertiary = getColor("tertiary") ?: primary
            val neutral = getColor("neutral") ?: primary
            FirmaThemeSeedPalette(primary, secondary, tertiary, neutral)
        }.getOrNull()
    }

    fun extractNameFromJsonOrNull(text: String): String? {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return null
        return runCatching {
            val element: JsonElement = json.parseToJsonElement(trimmed)
            element.jsonObject["name"]?.jsonPrimitive?.content?.takeIf { it.isNotBlank() }
        }.getOrNull()
    }

    fun extractNameFromPreference(value: String): String? {
        if (!value.startsWith(PreferencePrefix)) return null
        val b64 = value.removePrefix(PreferencePrefix)
        val decoded = runCatching {
            Base64.decode(b64, Base64.URL_SAFE or Base64.NO_WRAP).toString(Charsets.UTF_8)
        }.getOrNull() ?: return null
        return extractNameFromJsonOrNull(decoded)
    }

    fun Color.toHexArgbString(): String = String.format("#%08X", this.toArgb())

    fun Color.toHexRgbString(): String = String.format("#%06X", this.toArgb() and 0xFFFFFF)

    fun String.toFirmaColorOrNull(): Color? {
        val normalized = trim()
        if (normalized.isEmpty()) return null
        return runCatching {
            val withHash = if (normalized.startsWith("#")) normalized else "#$normalized"
            Color(android.graphics.Color.parseColor(withHash))
        }.getOrNull()
    }
}
