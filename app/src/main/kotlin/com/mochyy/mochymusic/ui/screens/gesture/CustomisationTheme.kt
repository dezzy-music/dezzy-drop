// customisation's dynamic theme card: System / Light / Dark + contextual Light/Dark options and a live mini preview

package com.mochyy.mochymusic.ui.screens.gesture

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import coil3.compose.AsyncImage
import com.mochyy.mochymusic.ui.theme.CustomBackgroundConfig
import com.mochyy.mochymusic.ui.theme.CustomBackgroundStore
import java.io.File
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.constants.DarkModeKey
import com.mochyy.mochymusic.constants.LightCardBorderKey
import com.mochyy.mochymusic.constants.LightWarmPaperKey
import com.mochyy.mochymusic.constants.PureBlackKey
import com.mochyy.mochymusic.ui.component.AppSwitch
import com.mochyy.mochymusic.ui.component.rememberAppMarkPainter
import com.mochyy.mochymusic.ui.screens.DarkMode
import com.mochyy.mochymusic.ui.screens.audiolab.LabColors
import com.mochyy.mochymusic.ui.theme.AppPalette
import com.mochyy.mochymusic.ui.theme.globalTextStyle
import com.mochyy.mochymusic.utils.rememberEnumPreference
import com.mochyy.mochymusic.utils.rememberPreference

private val ThemePillShape = RoundedCornerShape(14.dp)
private val ThemePillTextStyleCache = globalTextStyle(
    TextStyleFactory.pill(),
)
private val ThemePillTextStyle get() = ThemePillTextStyleCache.current()

private object TextStyleFactory {
    fun pill() = androidx.compose.ui.text.TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 11.sp,
        letterSpacing = (-0.02).em,
    )
}

@Composable
internal fun ThemeSection(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    LaunchedEffect(Unit) { CustomBackgroundStore.init(context) }
    val customBgCfg by CustomBackgroundStore.config.collectAsState()
    val isDezzy = customBgCfg.enabled

    val (darkMode, onDarkMode) = rememberEnumPreference(DarkModeKey, defaultValue = DarkMode.AUTO)
    val (pureBlack, onPureBlack) = rememberPreference(PureBlackKey, defaultValue = false)
    val (warmPaper, onWarmPaper) = rememberPreference(LightWarmPaperKey, defaultValue = true)
    val (cardBorder, onCardBorder) = rememberPreference(LightCardBorderKey, defaultValue = true)
    val systemDark = isSystemInDarkTheme()
    val effectiveDark = if (isDezzy) true else when (darkMode) {
        DarkMode.ON -> true
        DarkMode.OFF -> false
        DarkMode.AUTO -> systemDark
    }
    val changed = isDezzy || darkMode != DarkMode.AUTO || pureBlack || !warmPaper || !cardBorder
    val previewPalette = remember(effectiveDark, pureBlack, warmPaper, cardBorder) {
        AppPalette.create(
            darkTheme = effectiveDark,
            pureBlack = pureBlack && effectiveDark,
            warmPaper = warmPaper,
            cardBorder = cardBorder,
        )
    }

    val cardShape = CardShape
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(cardShape)
            .background(LabColors.Card)
            .then(
                if (LabColors.CardBorder.alpha > 0f) Modifier.border(1.dp, LabColors.CardBorder, cardShape)
                else Modifier
            )
            .padding(bottom = 18.dp),
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            CardTitle(
                title = stringResource(R.string.customise_theme),
                canReset = changed,
                onReset = {
                    CustomBackgroundStore.update(context) { it.copy(enabled = false) }
                    onDarkMode(DarkMode.AUTO)
                    onPureBlack(false)
                    onWarmPaper(true)
                    onCardBorder(true)
                },
            )
            Text(
                text = stringResource(
                    if (isDezzy) R.string.customise_theme_dezzy
                    else when (darkMode) {
                        DarkMode.AUTO -> R.string.customise_theme_system
                        DarkMode.OFF -> R.string.customise_theme_light
                        DarkMode.ON -> R.string.customise_theme_dark
                    },
                ),
                style = ThemePillTextStyle,
                color = LabColors.Secondary,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 20.dp, end = CardTextInset)
                    .clip(CircleShape)
                    .background(LabColors.Row)
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            )
        }

        Spacer(Modifier.height(14.dp))

        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = CardTextInset),
        ) {
            ThemeLiveMiniPreview(palette = previewPalette, customBg = if (isDezzy) customBgCfg else null)

            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(ThemePillShape)
                        .background(LabColors.Row)
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                ) {
                    Text(
                        text = stringResource(R.string.customise_theme_mode),
                        style = ThemePillTextStyle,
                        color = LabColors.Primary,
                    )
                    Spacer(Modifier.height(6.dp))
                    ThemeModeSegmented(
                        selected = darkMode,
                        isDezzy = isDezzy,
                        onSelect = { mode ->
                            CustomBackgroundStore.update(context) { it.copy(enabled = false) }
                            onDarkMode(mode)
                        },
                        onSelectDezzy = {
                            CustomBackgroundStore.update(context) { it.copy(enabled = true) }
                            onDarkMode(DarkMode.ON)
                        },
                    )
                }

                // Dynamic contextual switch: OLED pure black when Dark, Warm paper when Light
                if (!isDezzy) {
                    ThemePillSwitchRow(
                        title = stringResource(
                            if (effectiveDark) R.string.customise_theme_pure_black else R.string.customise_theme_warm_paper,
                        ),
                        subtitle = stringResource(
                            if (effectiveDark) R.string.customise_theme_pure_black_desc else R.string.customise_theme_warm_paper_desc,
                        ),
                        checked = if (effectiveDark) pureBlack else warmPaper,
                        onCheckedChange = { checked ->
                            if (effectiveDark) onPureBlack(checked) else onWarmPaper(checked)
                        },
                    )

                    if (!effectiveDark) {
                        ThemePillSwitchRow(
                            title = stringResource(R.string.customise_theme_card_border),
                            subtitle = stringResource(R.string.customise_theme_card_border_desc),
                            checked = cardBorder,
                            onCheckedChange = onCardBorder,
                        )
                    }
                }
            }
        }

        AnimatedVisibility(visible = isDezzy) {
            CustomBackgroundSection(embedded = true)
        }
    }
}

@Composable
private fun ThemeLiveMiniPreview(
    palette: AppPalette,
    customBg: CustomBackgroundConfig? = null,
) {
    val bg by animateColorAsState(palette.page, tween(240), label = "themePreviewBg")
    val cardAlpha = if (customBg != null) (1f - customBg.glassStrength * 0.65f).coerceIn(0.24f, 0.92f) else 1f
    val cardBase = if (customBg != null) Color(0xFF16161A).copy(alpha = cardAlpha) else palette.card
    val card by animateColorAsState(cardBase, tween(240), label = "themePreviewCard")
    val rowBase = if (customBg != null) Color(0xFF1C1C22).copy(alpha = cardAlpha) else palette.row
    val row by animateColorAsState(rowBase, tween(240), label = "themePreviewRow")
    val fg by animateColorAsState(if (customBg != null) Color.White else palette.primary, tween(240), label = "themePreviewFg")
    val muted by animateColorAsState(if (customBg != null) Color.White.copy(alpha = 0.72f) else palette.secondary, tween(240), label = "themePreviewMuted")
    val border by animateColorAsState(
        if (palette.isDark || customBg != null) Color.White.copy(alpha = 0.14f) else Color.Black.copy(alpha = 0.12f),
        tween(240),
        label = "themePreviewBorder",
    )

    Box(
        modifier = Modifier
            .width(102.dp)
            .height(148.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(bg)
            .border(1.dp, border, RoundedCornerShape(18.dp)),
    ) {
        val bgPath = customBg?.localFilePath
        if (customBg != null && !bgPath.isNullOrBlank() && File(bgPath).exists()) {
            AsyncImage(
                model = File(bgPath),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.matchParentSize(),
            )
            val scrim = customBg.scrimStrength.coerceIn(0f, 0.85f)
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(
                        Brush.verticalGradient(
                            0.0f to Color.Black.copy(alpha = (scrim + 0.18f).coerceAtMost(0.9f)),
                            0.45f to Color.Black.copy(alpha = scrim * 0.25f),
                            1.0f to Color.Black.copy(alpha = (scrim + 0.14f).coerceAtMost(0.88f)),
                        )
                    )
            )
        } else if (customBg != null) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(
                        Brush.linearGradient(
                            listOf(Color(0xFF1D5D82), Color(0xFF2B6F63), Color(0xFF121824))
                        )
                    )
            )
        }

        Column(
            verticalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .matchParentSize()
                .padding(10.dp),
        ) {
        Row(
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Icon(
                painter = rememberAppMarkPainter(),
                contentDescription = null,
                tint = fg,
                modifier = Modifier.size(14.dp),
            )
            Box(
                Modifier
                    .size(12.dp)
                    .clip(CircleShape)
                    .background(row),
            )
        }

        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Box(
                Modifier
                    .width(44.dp)
                    .height(6.dp)
                    .clip(CircleShape)
                    .background(fg.copy(alpha = 0.85f)),
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(card)
                    .then(
                        if (palette.cardBorderColor.alpha > 0f) Modifier.border(1.dp, palette.cardBorderColor, RoundedCornerShape(10.dp))
                        else Modifier
                    )
                    .padding(6.dp),
            ) {
                Box(
                    Modifier
                        .size(18.dp)
                        .clip(RoundedCornerShape(5.dp))
                        .background(Brush.linearGradient(listOf(Color(0xFF7C3AED), Color(0xFFED5564)))),
                )
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Box(Modifier.width(34.dp).height(4.dp).clip(CircleShape).background(fg.copy(alpha = 0.8f)))
                    Box(Modifier.width(22.dp).height(4.dp).clip(CircleShape).background(muted.copy(alpha = 0.6f)))
                }
            }
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .fillMaxWidth()
                .height(22.dp)
                .clip(CircleShape)
                .background(row)
                .padding(horizontal = 8.dp),
        ) {
            Box(Modifier.size(7.dp).clip(CircleShape).background(palette.accent))
            Box(Modifier.width(34.dp).height(4.dp).clip(CircleShape).background(fg.copy(alpha = 0.7f)))
            Box(Modifier.size(6.dp).clip(CircleShape).background(fg))
        }
        }
    }
}

@Composable
private fun ThemeModeSegmented(
    selected: DarkMode,
    isDezzy: Boolean,
    onSelect: (DarkMode) -> Unit,
    onSelectDezzy: () -> Unit,
) {
    val modes = listOf(DarkMode.AUTO, DarkMode.OFF, DarkMode.ON, null)
    val labels = listOf(
        stringResource(R.string.customise_theme_system),
        stringResource(R.string.customise_theme_light),
        stringResource(R.string.customise_theme_dark),
        stringResource(R.string.customise_theme_dezzy),
    )
    val selectedIndex = if (isDezzy) 3 else modes.indexOf(selected).coerceIn(0, 2)
    val palette = com.mochyy.mochymusic.ui.theme.AppThemeState.palette

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .height(26.dp)
            .clip(RoundedCornerShape(13.dp))
            .background(palette.pillTrack)
            .padding(2.dp),
    ) {
        val segment = maxWidth / modes.size
        val offset by animateDpAsState(
            segment * selectedIndex,
            spring(dampingRatio = 0.82f, stiffness = 520f),
            label = "themeSegment",
        )
        Box(
            Modifier
                .offset(x = offset)
                .width(segment)
                .fillMaxHeight()
                .clip(RoundedCornerShape(11.dp))
                .background(palette.pillActiveBg),
        )
        Row(Modifier.fillMaxWidth().fillMaxHeight()) {
            modes.forEachIndexed { index, mode ->
                val textColor by animateColorAsState(
                    if (index == selectedIndex) palette.pillActiveText else palette.secondary,
                    tween(160),
                    label = "themeSegmentText",
                )
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clickable(remember { MutableInteractionSource() }, null) {
                            if (mode == null) onSelectDezzy() else onSelect(mode)
                        },
                ) {
                    Text(
                        text = labels[index],
                        style = ThemePillTextStyle,
                        color = textColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun ThemePillSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(ThemePillShape)
            .background(LabColors.Row)
            .clickable { onCheckedChange(!checked) }
            .padding(start = 10.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = ThemePillTextStyle,
                color = LabColors.Primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                style = CaptionStyle,
                color = LabColors.Secondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(6.dp))
        Box(Modifier.size(width = 36.dp, height = 22.dp), contentAlignment = Alignment.Center) {
            AppSwitch(
                checked = checked,
                onCheckedChange = onCheckedChange,
                modifier = Modifier.requiredSize(52.dp, 32.dp).scale(0.68f),
            )
        }
    }
}
