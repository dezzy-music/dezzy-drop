/*
 * Dezzy Project Original (2026)
 * Dezzy (github.com/dezzy-music)
 * Licensed Under GPL-3.0 | see git history for contributors
 * Ported from OpenTune (ui/screens/settings/ThemeCreatorScreen.kt)
 */

@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.mochyy.mochymusic.ui.firma.settings

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.ColorUtils
import androidx.navigation.NavController
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.constants.FirmaCustomThemeKey
import com.mochyy.mochymusic.constants.FirmaDynamicThemeKey
import com.mochyy.mochymusic.constants.FirmaPaletteKey
import com.mochyy.mochymusic.ui.firma.theme.FirmaThemeSeedPalette
import com.mochyy.mochymusic.ui.firma.theme.FirmaThemeSeedPaletteCodec
import com.mochyy.mochymusic.ui.firma.theme.FirmaThemeSeedPaletteCodec.toFirmaColorOrNull
import com.mochyy.mochymusic.ui.firma.theme.FirmaThemeSeedPaletteCodec.toHexRgbString
import com.mochyy.mochymusic.ui.firma.theme.firmaColorSchemeFromSeed
import com.mochyy.mochymusic.utils.rememberPreference
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

const val FirmaThemeCreatorRoute = "firma/theme_creator"

private enum class FirmaSeedRole {
    PRIMARY,
    SECONDARY,
    BACKGROUND,
}

/**
 * Interactive theme creator for Dezzy Firma (Screen 5 of approved design).
 * Supports live component preview, tonal scale strip, 3 seed color cards, hue/intensity sliders,
 * hex input, SAF JSON export/import (no storage permissions required), and save to FirmaCustomThemeKey.
 */
@Composable
fun FirmaThemeCreatorScreen(navController: NavController) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val darkTheme = isSystemInDarkTheme()

    val (customThemeValue, setCustomThemeValue) = rememberPreference(FirmaCustomThemeKey, defaultValue = "")
    val (_, setSelectedPaletteId) = rememberPreference(FirmaPaletteKey, defaultValue = FirmaPalettes.Default.id)
    val (_, setDynamicEnabled) = rememberPreference(FirmaDynamicThemeKey, defaultValue = false)

    val initialSeed = remember(customThemeValue) {
        FirmaThemeSeedPaletteCodec.decodeFromPreference(customThemeValue)
            ?: FirmaThemeSeedPalette(
                primary = Color(0xFFC8A2FF),
                secondary = Color(0xFF6B5A8A),
                tertiary = Color(0xFFC8A2FF),
                neutral = Color(0xFF121016),
            )
    }

    var primaryColor by remember { mutableStateOf(initialSeed.primary) }
    var secondaryColor by remember { mutableStateOf(initialSeed.secondary) }
    var backgroundColor by remember { mutableStateOf(initialSeed.neutral) }
    var activeRole by remember { mutableStateOf(FirmaSeedRole.PRIMARY) }

    val selectedColor = when (activeRole) {
        FirmaSeedRole.PRIMARY -> primaryColor
        FirmaSeedRole.SECONDARY -> secondaryColor
        FirmaSeedRole.BACKGROUND -> backgroundColor
    }

    var hue by remember { mutableFloatStateOf(0f) }
    var saturation by remember { mutableFloatStateOf(0.5f) }
    var lightness by remember { mutableFloatStateOf(0.7f) }
    var hexInput by remember { mutableStateOf(selectedColor.toHexRgbString()) }

    fun syncSlidersFromColor(color: Color) {
        val hsl = FloatArray(3)
        ColorUtils.colorToHSL(color.toArgb(), hsl)
        hue = hsl[0]
        saturation = hsl[1]
        lightness = hsl[2]
        hexInput = color.toHexRgbString()
    }

    LaunchedEffect(activeRole) {
        syncSlidersFromColor(selectedColor)
    }

    fun applyColorToActiveRole(color: Color) {
        when (activeRole) {
            FirmaSeedRole.PRIMARY -> primaryColor = color
            FirmaSeedRole.SECONDARY -> secondaryColor = color
            FirmaSeedRole.BACKGROUND -> backgroundColor = color
        }
    }

    val liveSeed = remember(primaryColor, secondaryColor, backgroundColor) {
        FirmaThemeSeedPalette(
            primary = primaryColor,
            secondary = secondaryColor,
            tertiary = primaryColor,
            neutral = backgroundColor,
        )
    }
    val previewScheme = remember(liveSeed, darkTheme) {
        firmaColorSchemeFromSeed(liveSeed, isDark = darkTheme)
    }

    val savedMsg = stringResource(R.string.firma_theme_saved)
    val exportOkMsg = stringResource(R.string.firma_theme_export_success)
    val exportFailMsg = stringResource(R.string.firma_palette_export_failed_msg)
    val importOkMsg = stringResource(R.string.firma_theme_import_success)
    val importFailMsg = stringResource(R.string.firma_palette_import_failed_msg)
    val exportDefaultName = stringResource(R.string.firma_theme_export_name)

    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    val jsonText = FirmaThemeSeedPaletteCodec.encodeAsJson(liveSeed, "Dezzy Custom")
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(jsonText.toByteArray(Charsets.UTF_8))
                    } != null
                }.getOrDefault(false)
            }
            Toast.makeText(context, if (ok) exportOkMsg else exportFailMsg, Toast.LENGTH_SHORT).show()
        }
    }

    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val text = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                }.getOrNull()
            }
            val parsed = text?.let(FirmaThemeSeedPaletteCodec::decodeFromJson)
            if (parsed != null) {
                primaryColor = parsed.primary
                secondaryColor = parsed.secondary
                backgroundColor = parsed.neutral
                syncSlidersFromColor(
                    when (activeRole) {
                        FirmaSeedRole.PRIMARY -> parsed.primary
                        FirmaSeedRole.SECONDARY -> parsed.secondary
                        FirmaSeedRole.BACKGROUND -> parsed.neutral
                    },
                )
                Toast.makeText(context, importOkMsg, Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(context, importFailMsg, Toast.LENGTH_SHORT).show()
            }
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.firma_theme_creator_title),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = { navController.navigateUp() }) {
                        Icon(
                            painter = painterResource(R.drawable.arrow_back),
                            contentDescription = stringResource(R.string.firma_back),
                        )
                    }
                },
                actions = {
                    IconButton(onClick = { importLauncher.launch(arrayOf("application/json", "text/plain", "*/*")) }) {
                        Icon(
                            painter = painterResource(R.drawable.cloud),
                            contentDescription = stringResource(R.string.firma_import_theme),
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color.Transparent,
                    titleContentColor = MaterialTheme.colorScheme.onBackground,
                ),
            )
        },
        bottomBar = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                OutlinedButton(
                    onClick = { exportLauncher.launch(exportDefaultName) },
                    shape = CircleShape,
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(vertical = 14.dp),
                ) {
                    Text(
                        text = stringResource(R.string.firma_export_theme),
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                Button(
                    onClick = {
                        setCustomThemeValue(FirmaThemeSeedPaletteCodec.encodeForPreference(liveSeed, "Dezzy"))
                        setDynamicEnabled(false)
                        setSelectedPaletteId(FirmaPalettes.CustomId)
                        Toast.makeText(context, savedMsg, Toast.LENGTH_SHORT).show()
                        navController.navigateUp()
                    },
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = primaryColor,
                        contentColor = if (primaryColor.luminance() > 0.5f) Color.Black else Color.White,
                    ),
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(vertical = 14.dp),
                ) {
                    Text(
                        text = stringResource(R.string.firma_save),
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // Component preview card (Screen 5 of approved design)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(R.string.firma_theme_creator_components_header),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    letterSpacing = 0.8.sp,
                )
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(22.dp))
                        .background(previewScheme.surfaceContainerLow)
                        .border(1.dp, previewScheme.outlineVariant.copy(alpha = 0.4f), RoundedCornerShape(22.dp))
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = stringResource(R.string.firma_theme_creator_greeting_sample),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = previewScheme.onSurface,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(primaryColor)
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.firma_theme_creator_chip_for_you),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = if (primaryColor.luminance() > 0.5f) Color.Black else Color.White,
                            )
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(previewScheme.surfaceContainerHighest)
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.firma_theme_creator_chip_music),
                                style = MaterialTheme.typography.labelMedium,
                                color = previewScheme.onSurface,
                            )
                        }
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(38.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(previewScheme.surfaceContainerHigh),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(primaryColor)
                                .padding(horizontal = 18.dp, vertical = 8.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.firma_theme_creator_resume),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = if (primaryColor.luminance() > 0.5f) Color.Black else Color.White,
                            )
                        }
                    }
                }
            }

            // Tonal scale strip
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(R.string.firma_theme_creator_tones_header),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    letterSpacing = 0.8.sp,
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(34.dp)
                        .clip(RoundedCornerShape(10.dp)),
                ) {
                    val tones = listOf(0.08f, 0.16f, 0.28f, 0.42f, 0.56f, 0.70f, 0.82f, 0.92f)
                    tones.forEach { t ->
                        val hsl = floatArrayOf(hue, saturation.coerceAtLeast(0.1f), t)
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(34.dp)
                                .background(Color(ColorUtils.HSLToColor(hsl))),
                        )
                    }
                }
            }

            // Three seed color cards (Principal / Secundario / Fondo)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                FirmaSeedCard(
                    label = stringResource(R.string.firma_theme_creator_primary_short),
                    color = primaryColor,
                    selected = activeRole == FirmaSeedRole.PRIMARY,
                    onClick = { activeRole = FirmaSeedRole.PRIMARY },
                    modifier = Modifier.weight(1f),
                )
                FirmaSeedCard(
                    label = stringResource(R.string.firma_theme_creator_secondary_short),
                    color = secondaryColor,
                    selected = activeRole == FirmaSeedRole.SECONDARY,
                    onClick = { activeRole = FirmaSeedRole.SECONDARY },
                    modifier = Modifier.weight(1f),
                )
                FirmaSeedCard(
                    label = stringResource(R.string.firma_theme_creator_background_short),
                    color = backgroundColor,
                    selected = activeRole == FirmaSeedRole.BACKGROUND,
                    onClick = { activeRole = FirmaSeedRole.BACKGROUND },
                    modifier = Modifier.weight(1f),
                )
            }

            // Hue slider (rainbow bar)
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = stringResource(R.string.firma_theme_creator_hue),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Box(contentAlignment = Alignment.Center) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(10.dp)
                            .clip(CircleShape)
                            .background(
                                Brush.horizontalGradient(
                                    listOf(
                                        Color(0xFFFF0000),
                                        Color(0xFFFFFF00),
                                        Color(0xFF00FF00),
                                        Color(0xFF00FFFF),
                                        Color(0xFF0000FF),
                                        Color(0xFFFF00FF),
                                        Color(0xFFFF0000),
                                    ),
                                ),
                            ),
                    )
                    Slider(
                        value = hue,
                        onValueChange = { nextHue ->
                            hue = nextHue
                            val next = Color(ColorUtils.HSLToColor(floatArrayOf(hue, saturation, lightness)))
                            applyColorToActiveRole(next)
                            hexInput = next.toHexRgbString()
                        },
                        valueRange = 0f..360f,
                        colors = SliderDefaults.colors(
                            thumbColor = Color.White,
                            activeTrackColor = Color.Transparent,
                            inactiveTrackColor = Color.Transparent,
                        ),
                    )
                }
            }

            // Intensity (saturation) slider
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = stringResource(R.string.firma_theme_creator_intensity),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Box(contentAlignment = Alignment.Center) {
                    val lowSat = Color(ColorUtils.HSLToColor(floatArrayOf(hue, 0f, lightness)))
                    val highSat = Color(ColorUtils.HSLToColor(floatArrayOf(hue, 1f, lightness)))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(10.dp)
                            .clip(CircleShape)
                            .background(Brush.horizontalGradient(listOf(lowSat, highSat))),
                    )
                    Slider(
                        value = saturation,
                        onValueChange = { nextSat ->
                            saturation = nextSat
                            val next = Color(ColorUtils.HSLToColor(floatArrayOf(hue, saturation, lightness)))
                            applyColorToActiveRole(next)
                            hexInput = next.toHexRgbString()
                        },
                        valueRange = 0f..1f,
                        colors = SliderDefaults.colors(
                            thumbColor = Color.White,
                            activeTrackColor = Color.Transparent,
                            inactiveTrackColor = Color.Transparent,
                        ),
                    )
                }
            }

            // Hex input field
            OutlinedTextField(
                value = hexInput,
                onValueChange = { typed ->
                    hexInput = typed.take(9)
                    val parsed = typed.toFirmaColorOrNull()
                    if (parsed != null) {
                        val hsl = FloatArray(3)
                        ColorUtils.colorToHSL(parsed.toArgb(), hsl)
                        hue = hsl[0]
                        saturation = hsl[1]
                        lightness = hsl[2]
                        applyColorToActiveRole(parsed)
                    }
                },
                label = { Text(stringResource(R.string.firma_theme_editor_hex)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth(),
            )

            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
private fun FirmaSeedCard(
    label: String,
    color: Color,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier = modifier
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .border(
                width = if (selected) 2.dp else 1.dp,
                color = if (selected) Color.White else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
                shape = shape,
            )
            .clickable(onClick = onClick)
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(34.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(color),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = color.toHexRgbString(),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
    }
}
