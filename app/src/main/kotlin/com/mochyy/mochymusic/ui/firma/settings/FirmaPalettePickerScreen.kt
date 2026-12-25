/*
 * Dezzy Project Original (2026)
 * Dezzy (github.com/dezzy-music)
 * Licensed Under GPL-3.0 | see git history for contributors
 * Ported from OpenTune (ui/screens/settings/PalettePickerScreen.kt)
 */

@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.mochyy.mochymusic.ui.firma.settings

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.constants.FirmaCustomThemeKey
import com.mochyy.mochymusic.constants.FirmaDynamicThemeKey
import com.mochyy.mochymusic.constants.FirmaPaletteKey
import com.mochyy.mochymusic.ui.firma.FirmaMiniPlayer
import com.mochyy.mochymusic.ui.firma.FirmaMiniPlayerVariant
import com.mochyy.mochymusic.ui.firma.theme.FirmaThemeSeedPalette
import com.mochyy.mochymusic.ui.firma.theme.FirmaThemeSeedPaletteCodec
import com.mochyy.mochymusic.ui.firma.theme.firmaColorSchemeFromSeed
import com.mochyy.mochymusic.utils.rememberPreference
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

const val FirmaPalettePickerRoute = "firma/palettes"

/**
 * Palette picker screen for Dezzy Firma (Screen 4 of approved design).
 * Displays the live preview card, all ~70 palettes (Black & white first), carousel dots,
 * Customize & Import pill buttons, and the dark cover-glow Firma mini player.
 */
@Composable
fun FirmaPalettePickerScreen(
    navController: NavController,
    onOpenPlayer: () -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val darkTheme = isSystemInDarkTheme()

    val (selectedPaletteId, setSelectedPaletteId) = rememberPreference(FirmaPaletteKey, defaultValue = FirmaPalettes.Default.id)
    val (customThemeValue, setCustomThemeValue) = rememberPreference(FirmaCustomThemeKey, defaultValue = "")
    val (_, setDynamicEnabled) = rememberPreference(FirmaDynamicThemeKey, defaultValue = false)

    val customSeed = remember(customThemeValue) {
        if (customThemeValue.isNotBlank()) FirmaThemeSeedPaletteCodec.decodeFromPreference(customThemeValue) else null
    }

    val palettes = remember(customSeed) {
        if (customSeed != null) {
            listOf(
                FirmaPalettes.Default,
                FirmaThemePalette(
                    id = FirmaPalettes.CustomId,
                    nameResId = R.string.firma_palette_custom,
                    primary = customSeed.primary,
                    secondary = customSeed.secondary,
                    tertiary = customSeed.tertiary,
                    neutral = customSeed.neutral,
                ),
            ) + FirmaPalettes.allPalettes.drop(1)
        } else {
            FirmaPalettes.allPalettes
        }
    }

    val activePalette = remember(palettes, selectedPaletteId) {
        palettes.firstOrNull { it.id == selectedPaletteId } ?: palettes.first()
    }
    val previewScheme = remember(activePalette, darkTheme) {
        firmaColorSchemeFromSeed(
            FirmaThemeSeedPalette(
                primary = activePalette.primary,
                secondary = activePalette.secondary,
                tertiary = activePalette.tertiary,
                neutral = activePalette.neutral,
            ),
            isDark = darkTheme,
        )
    }

    val importFailedMsg = stringResource(R.string.firma_palette_import_failed_msg)
    val importSuccessMsg = stringResource(R.string.firma_theme_import_success)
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
                val name = FirmaThemeSeedPaletteCodec.extractNameFromJsonOrNull(text)
                setCustomThemeValue(FirmaThemeSeedPaletteCodec.encodeForPreference(parsed, name))
                setDynamicEnabled(false)
                setSelectedPaletteId(FirmaPalettes.CustomId)
                Toast.makeText(context, importSuccessMsg, Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(context, importFailedMsg, Toast.LENGTH_SHORT).show()
            }
        }
    }

    val listState = rememberLazyListState()
    LaunchedEffect(Unit) {
        val index = palettes.indexOfFirst { it.id == selectedPaletteId }
        if (index > 0) listState.scrollToItem(index)
    }
    val activeDot by remember(palettes.size) {
        derivedStateOf {
            val total = palettes.size.coerceAtLeast(1)
            val first = listState.firstVisibleItemIndex.coerceIn(0, total - 1)
            first
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.firma_color_palette),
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
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color.Transparent,
                    titleContentColor = MaterialTheme.colorScheme.onBackground,
                ),
            )
        },
        bottomBar = {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.navigationBars),
            ) {
                FirmaMiniPlayer(
                    variant = FirmaMiniPlayerVariant.DARK_GLOW,
                    onExpand = onOpenPlayer,
                )
            }
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Top live theme preview card (Screen 4 of approved design)
            FirmaPalettePreviewCard(
                palette = activePalette,
                scheme = previewScheme,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
            )

            Spacer(Modifier.height(22.dp))

            // Horizontal palette carousel (Black & white first)
            LazyRow(
                state = listState,
                contentPadding = PaddingValues(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                itemsIndexed(palettes, key = { _, item -> item.id }) { _, palette ->
                    val selected = palette.id == activePalette.id
                    FirmaPaletteCircleChip(
                        palette = palette,
                        selected = selected,
                        onClick = {
                            setDynamicEnabled(false)
                            setSelectedPaletteId(palette.id)
                        },
                    )
                }
            }

            Spacer(Modifier.height(14.dp))

            // Compact dot indicator representing position across all palettes
            val dotCount = 12.coerceAtMost(palettes.size)
            val currentDot = if (palettes.size <= 1) 0 else {
                ((activeDot.toFloat() / (palettes.size - 1)) * (dotCount - 1)).toInt().coerceIn(0, dotCount - 1)
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                repeat(dotCount) { i ->
                    val active = i == currentDot
                    val size by animateDpAsState(if (active) 7.dp else 5.dp, label = "firmaDotSize")
                    Box(
                        modifier = Modifier
                            .size(size)
                            .clip(CircleShape)
                            .background(
                                if (active) MaterialTheme.colorScheme.onBackground
                                else MaterialTheme.colorScheme.onBackground.copy(alpha = 0.28f),
                            ),
                    )
                }
            }

            Spacer(Modifier.height(10.dp))

            Text(
                text = stringResource(activePalette.nameResId),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Text(
                text = stringResource(R.string.firma_palette_count, palettes.size),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Spacer(Modifier.height(24.dp))

            // Customize & Import pill buttons
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Button(
                    onClick = { navController.navigate(FirmaThemeCreatorRoute) },
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color.White,
                        contentColor = Color(0xFF141414),
                    ),
                    contentPadding = PaddingValues(horizontal = 24.dp, vertical = 14.dp),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.palette),
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = stringResource(R.string.firma_theme_creator_title),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                    )
                }

                Button(
                    onClick = { importLauncher.launch(arrayOf("application/json", "text/plain", "*/*")) },
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color.White,
                        contentColor = Color(0xFF141414),
                    ),
                    contentPadding = PaddingValues(horizontal = 24.dp, vertical = 14.dp),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.cloud),
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = stringResource(R.string.firma_import_theme),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }

            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun FirmaPalettePreviewCard(
    palette: FirmaThemePalette,
    scheme: androidx.compose.material3.ColorScheme,
    modifier: Modifier = Modifier,
) {
    val bg by animateColorAsState(scheme.surfaceContainer, spring(stiffness = Spring.StiffnessLow), label = "prevBg")
    val card by animateColorAsState(scheme.surfaceContainerHighest, spring(stiffness = Spring.StiffnessLow), label = "prevCard")
    val p1 by animateColorAsState(palette.primary, spring(stiffness = Spring.StiffnessLow), label = "prevP1")
    val p2 by animateColorAsState(palette.secondary, spring(stiffness = Spring.StiffnessLow), label = "prevP2")
    val p3 by animateColorAsState(palette.tertiary, spring(stiffness = Spring.StiffnessLow), label = "prevP3")

    val onPrimary = if (p1.luminance() > 0.5f) Color.Black else Color.White

    Box(
        modifier = modifier
            .height(260.dp)
            .clip(RoundedCornerShape(28.dp))
            .background(bg)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f), RoundedCornerShape(28.dp))
            .padding(20.dp),
    ) {
        // Mini card top-left
        Box(
            modifier = Modifier
                .size(width = 132.dp, height = 104.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(card)
                .padding(14.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color.White.copy(alpha = 0.9f)),
            )
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth(0.7f)
                    .height(6.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.25f)),
            )
        }

        // Play circle top-right
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = 18.dp, end = 6.dp)
                .size(56.dp)
                .clip(CircleShape)
                .background(p1),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(R.drawable.play),
                contentDescription = null,
                tint = onPrimary,
                modifier = Modifier.size(22.dp),
            )
        }

        // Overlapping seed circles center
        Box(
            modifier = Modifier
                .align(Alignment.Center)
                .padding(top = 34.dp)
                .width(120.dp)
                .height(60.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .align(Alignment.CenterStart)
                    .clip(CircleShape)
                    .background(p1),
            )
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .align(Alignment.Center)
                    .clip(CircleShape)
                    .background(p2),
            )
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .align(Alignment.CenterEnd)
                    .clip(CircleShape)
                    .background(p3),
            )
        }

        // Three outlined pills bottom
        Row(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            repeat(3) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(34.dp)
                        .clip(CircleShape)
                        .border(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.22f), CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .size(5.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)),
                    )
                }
            }
        }
    }
}

@Composable
private fun FirmaPaletteCircleChip(
    palette: FirmaThemePalette,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val isBw = palette.id == FirmaPalettes.Default.id
    val shape = RoundedCornerShape(18.dp)
    Box(
        modifier = Modifier
            .size(68.dp)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .border(
                width = if (selected) 2.dp else 1.dp,
                color = if (selected) Color.White else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f),
                shape = shape,
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(
            modifier = Modifier
                .size(46.dp)
                .clip(CircleShape),
        ) {
            val leftColor = if (isBw) Color(0xFF424242) else palette.primary
            val rightColor = if (isBw) Color(0xFFFAFAFA) else palette.secondary
            drawRect(color = leftColor, topLeft = Offset.Zero, size = Size(size.width / 2f, size.height))
            drawRect(color = rightColor, topLeft = Offset(size.width / 2f, 0f), size = Size(size.width / 2f, size.height))
        }
    }
}
