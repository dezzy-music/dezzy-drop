// customisation's dynamic theme card: System / Light / Dark + contextual Light/Dark options and a live mini preview

package com.mochyy.mochymusic.ui.screens.gesture

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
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
import com.mochyy.mochymusic.ui.theme.BgLive
import com.mochyy.mochymusic.ui.theme.CustomBackgroundConfig
import com.mochyy.mochymusic.ui.theme.CustomBackgroundStore
import com.mochyy.mochymusic.ui.theme.SongBackdrop
import com.mochyy.mochymusic.ui.theme.globalTextStyle
import com.mochyy.mochymusic.utils.rememberEnumPreference
import com.mochyy.mochymusic.utils.rememberPreference
import java.io.File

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
internal fun ThemeSection(
    modifier: Modifier = Modifier,
    onOpenFirmaPalettes: () -> Unit = {},
) {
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

        Spacer(Modifier.height(14.dp))

        fun pickMode(mode: DarkMode) {
            CustomBackgroundStore.update(context) { it.copy(enabled = false) }
            onDarkMode(mode)
        }
        val light = remember(warmPaper, cardBorder) {
            AppPalette.create(darkTheme = false, pureBlack = false, warmPaper = warmPaper, cardBorder = cardBorder)
        }
        val dark = remember(pureBlack) {
            AppPalette.create(darkTheme = true, pureBlack = pureBlack, warmPaper = warmPaper, cardBorder = cardBorder)
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .selectableGroup(),
        ) {
            ThemeModeTile(
                label = stringResource(R.string.customise_theme_system),
                selected = !isDezzy && darkMode == DarkMode.AUTO,
                onClick = { pickMode(DarkMode.AUTO) },
            ) {
                ThemeMiniApp(light)
                // the right half in dark: "whatever the phone uses"
                Box(Modifier.matchParentSize().clip(RightHalf)) { ThemeMiniApp(dark) }
            }
            ThemeModeTile(
                label = stringResource(R.string.customise_theme_light),
                selected = !isDezzy && darkMode == DarkMode.OFF,
                onClick = { pickMode(DarkMode.OFF) },
            ) { ThemeMiniApp(light) }
            ThemeModeTile(
                label = stringResource(R.string.customise_theme_dark),
                selected = !isDezzy && darkMode == DarkMode.ON,
                onClick = { pickMode(DarkMode.ON) },
            ) { ThemeMiniApp(dark) }
            ThemeModeTile(
                label = stringResource(R.string.cbg_mode_image),
                selected = isDezzy,
                onClick = {
                    CustomBackgroundStore.update(context) { it.copy(enabled = true) }
                    if (customBgCfg.live == BgLive.NONE) onDarkMode(DarkMode.ON)
                },
            ) { ThemeMiniApp(dark, customBgCfg) }
        }

        AnimatedVisibility(visible = !isDezzy) {
            // the switch that fits the mode: OLED pure black in dark, warm paper and card borders in light
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp, top = 14.dp),
            ) {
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

        AnimatedVisibility(visible = isDezzy) {
            CustomBackgroundSection(Modifier.padding(top = 8.dp))
        }

        Spacer(Modifier.height(4.dp))
    }
}

private val RightHalf = GenericShape { size, _ ->
    addRect(Rect(size.width / 2f, 0f, size.width, size.height))
}
private val ModeTileShape = RoundedCornerShape(18.dp)

// one way the app can look, drawn small; the name goes below so no language has to be cut
@Composable
private fun RowScope.ThemeModeTile(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    preview: @Composable BoxScope.() -> Unit,
) {
    val palette = com.mochyy.mochymusic.ui.theme.AppThemeState.palette
    val border by animateColorAsState(
        if (selected) palette.accent else LabColors.Primary.copy(alpha = 0.14f),
        tween(180),
        label = "themeTileBorder",
    )
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .weight(1f)
            .clip(ModeTileShape)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(112.dp)
                .clip(ModeTileShape)
                .border(if (selected) 2.5.dp else 1.dp, border, ModeTileShape),
            content = preview,
        )
        Text(
            text = label,
            style = ThemePillTextStyle.copy(fontSize = 12.sp, lineHeight = 14.sp),
            color = if (selected) LabColors.Primary else LabColors.Secondary,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 7.dp, bottom = 4.dp),
        )
    }
}

@Composable
private fun BoxScope.ThemeMiniApp(palette: AppPalette, image: CustomBackgroundConfig? = null) {
    val card = if (image == null) palette.card else Color(0xFF16161A).copy(alpha = (1f - image.glassStrength * 0.65f).coerceIn(0.24f, 0.92f))
    val ink = if (image == null) palette.primary else Color.White
    Box(Modifier.matchParentSize().background(palette.page))
    if (image != null) {
        val path = if (image.live == BgLive.CLIP) image.clip?.path else image.localFilePath
        val saved = remember(path) { path?.let { File(it) }?.takeIf { it.exists() } }
        val file: Any? = if (image.live == BgLive.SONG) SongBackdrop.song?.cover else saved
        if (file != null) {
            AsyncImage(
                model = file,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.matchParentSize(),
            )
            Box(Modifier.matchParentSize().background(Color.Black.copy(alpha = image.scrimStrength.coerceIn(0f, 0.85f) * 0.5f)))
        } else {
            Box(
                Modifier.matchParentSize().background(
                    Brush.linearGradient(listOf(Color(0xFF1D5D82), Color(0xFF2B6F63), Color(0xFF121824))),
                ),
            )
        }
    }
    Column(
        verticalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier.matchParentSize().padding(8.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Icon(rememberAppMarkPainter(), null, tint = ink, modifier = Modifier.size(12.dp))
            Column(
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(card)
                    .padding(7.dp),
            ) {
                Box(Modifier.fillMaxWidth(0.8f).height(4.dp).clip(CircleShape).background(ink.copy(alpha = 0.85f)))
                Box(Modifier.fillMaxWidth(0.5f).height(4.dp).clip(CircleShape).background(ink.copy(alpha = 0.4f)))
            }
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .fillMaxWidth()
                .height(15.dp)
                .clip(CircleShape)
                .background(card)
                .padding(horizontal = 6.dp),
        ) {
            repeat(3) { i ->
                Box(Modifier.size(5.dp).clip(CircleShape).background(if (i == 0) palette.accent else ink.copy(alpha = 0.5f)))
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
            .padding(start = 14.dp, end = 10.dp, top = 9.dp, bottom = 9.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = ThemePillTextStyle.copy(fontSize = 13.5.sp),
                color = LabColors.Primary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                style = CaptionStyle,
                color = LabColors.Secondary,
                maxLines = 2,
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
