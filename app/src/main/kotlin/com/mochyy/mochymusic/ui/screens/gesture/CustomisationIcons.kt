// customisation's launcher icons: the one in use, every family's ready-made ones, custom colours, and SVG import

package com.mochyy.mochymusic.ui.screens.gesture

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.ui.component.RemoteFocus
import com.mochyy.mochymusic.ui.component.pressBounce
import com.mochyy.mochymusic.ui.component.rememberResourcePainter
import com.mochyy.mochymusic.ui.player.findActivity
import com.mochyy.mochymusic.ui.screens.audiolab.LabColors
import com.mochyy.mochymusic.ui.theme.CircleShape
import com.mochyy.mochymusic.ui.theme.RoundedCornerShape
import com.mochyy.mochymusic.ui.theme.squarable
import com.mochyy.mochymusic.utils.AppIcon
import com.mochyy.mochymusic.utils.AppIconColor
import com.mochyy.mochymusic.utils.AppIconFamily
import com.mochyy.mochymusic.utils.AppIcons
import com.mochyy.mochymusic.utils.CustomSvgIconInfo
import com.mochyy.mochymusic.utils.CustomSvgRenderer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val TileSize = 66.dp
// close to a launcher's squircle, so the tile reads as the icon it will be
private val TileShape = RoundedCornerShape(TileSize * 0.27f)
private val TileRing: Color get() = LabColors.Primary.copy(alpha = 0.14f)
private val TileRingPicked: Color get() = LabColors.Primary.copy(alpha = 0.9f)

// the custom colours sit in two rows of six, which fit across any phone
private val SwatchSize = 30.dp
private const val SwatchesPerRow = 6

@Composable
internal fun IconsSection() {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    var picked by remember { mutableStateOf(AppIcons.current(context)) }
    val markChangeTick by AppIcons.markChangeFlow(context).collectAsState(initial = 0L)
    val svgInfo = remember(markChangeTick) { AppIcons.customSvgInfo(context) }
    val svgBitmap = remember(markChangeTick, svgInfo.exists, svgInfo.color) {
        if (svgInfo.exists) AppIcons.customSvgColorBitmap(context, sizePx = 192, color = svgInfo.color) else null
    }
    var expanded by rememberSaveable { mutableStateOf(false) }
    // the family whose colours are open under its customize button
    var customizing by remember { mutableStateOf<AppIconFamily?>(null) }
    var customizingSvg by remember { mutableStateOf(false) }
    // each family's custom tile keeps the colour last picked for it, starting from the one in use
    val customColors = remember { mutableStateMapOf<AppIconFamily, AppIconColor>().apply { picked.color?.let { put(picked.family, it) } } }
    val art = rememberIconArt()

    val svgPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val appContext = context.applicationContext
            // no picked file may crash the app: any failure reads as an invalid svg
            val imported = withContext(Dispatchers.IO) {
                runCatching {
                    val raw = context.contentResolver.openInputStream(uri)?.let { CustomSvgRenderer.readSvg(it) }
                        ?: throw IllegalArgumentException("Empty stream")
                    AppIcons.importSvg(appContext, raw).getOrThrow()
                }.onSuccess {
                    // a pinned shortcut is redrawn in place, otherwise the system asks to add one
                    if (AppIcons.isCustomSvgPinned(appContext)) AppIcons.refreshPinnedSvg(appContext)
                    else AppIcons.pinCustomSvgShortcut(appContext)
                }
            }
            if (imported.isSuccess) {
                haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
                context.findActivity()?.let { AppIcons.syncSplash(it, picked) }
                customizing = null
                customizingSvg = false
            } else {
                Toast.makeText(context, R.string.app_icon_svg_invalid, Toast.LENGTH_SHORT).show()
            }
        }
    }

    fun pick(icon: AppIcon) {
        icon.color?.let { customColors[icon.family] = it }
        if (icon == picked && !svgInfo.active) return
        haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
        picked = icon
        // the next launch's splash goes with it: the icon itself for anime, D or Star mark for the rest
        context.findActivity()?.let { AppIcons.syncSplash(it, icon) }
        // the package manager is a call to the system, kept off the main thread
        scope.launch(Dispatchers.IO) { AppIcons.apply(context.applicationContext, icon) }
    }

    fun pickSvg(color: AppIconColor? = svgInfo.color) {
        if (!svgInfo.exists) {
            svgPicker.launch(arrayOf("image/svg+xml", "text/xml", "*/*"))
            return
        }
        haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
        AppIcons.selectCustomSvg(context.applicationContext, color)
        scope.launch(Dispatchers.IO) { AppIcons.refreshPinnedSvg(context.applicationContext) }
        context.findActivity()?.let { AppIcons.syncSplash(it, picked) }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(CardShape)
            .background(LabColors.Card)
            .then(
                if (LabColors.CardBorder.alpha > 0f) Modifier.border(1.dp, LabColors.CardBorder, CardShape)
                else Modifier
            )
            .padding(top = CardTextInset, bottom = 20.dp),
    ) {
        PickedIcon(
            icon = picked,
            svgInfo = svgInfo,
            svgBitmap = svgBitmap,
            art = art,
            expanded = expanded,
            onToggle = { expanded = !expanded },
        )
        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically(expandFrom = Alignment.Top) + fadeIn(),
            exit = shrinkVertically(shrinkTowards = Alignment.Top) + fadeOut(),
        ) {
            Column {
                AppIconFamily.entries.forEach { family ->
                    FamilyIcons(
                        family = family,
                        picked = if (svgInfo.active) null else picked,
                        customColor = customColors[family] ?: AppIconColor.entries.first(),
                        art = art,
                        customizing = customizing == family,
                        onPick = ::pick,
                        onCustomize = {
                            customizingSvg = false
                            customizing = if (customizing == family) null else family
                        },
                    )
                }
                CustomSvgSection(
                    svgInfo = svgInfo,
                    svgBitmap = svgBitmap,
                    svgNotifBitmap = remember(markChangeTick, svgInfo.exists) {
                        if (svgInfo.exists) AppIcons.customSvgMonoBitmap(context, sizePx = 72) else null
                    },
                    customizing = customizingSvg,
                    onPickSvg = { pickSvg(svgInfo.color) },
                    onImportSvg = { svgPicker.launch(arrayOf("image/svg+xml", "text/xml", "*/*")) },
                    onToggleCustomize = {
                        customizing = null
                        customizingSvg = !customizingSvg
                    },
                    onPickColor = { color -> pickSvg(color) },
                    onPinShortcut = {
                        if (!AppIcons.pinCustomSvgShortcut(context)) {
                            Toast.makeText(context, R.string.app_icon_svg_pin_unsupported, Toast.LENGTH_SHORT).show()
                        }
                    },
                )
                Text(
                    text = stringResource(if (svgInfo.active) R.string.app_icon_svg_caption else R.string.customise_icons_caption),
                    style = CaptionStyle,
                    color = LabColors.Secondary,
                    modifier = Modifier.padding(start = CardTextInset, end = CardTextInset, top = 16.dp),
                )
            }
        }
    }
}

// each piece of art loaded once and shared by every tile, through coil so the anime bitmap decodes off the main thread (it cost 20 ms on the page's first frame)
@Composable
private fun rememberIconArt(): Map<Int, Painter> {
    val ids = remember {
        (AppIcon.entries.map { it.foreground } + AppIcon.entries.mapNotNull { it.backgroundDrawable }).distinct()
    }
    return ids.associateWith { rememberResourcePainter(it) }
}

// the icon in use with its name and family, and the chevron that opens every other choice
@Composable
private fun PickedIcon(
    icon: AppIcon,
    svgInfo: CustomSvgIconInfo,
    svgBitmap: android.graphics.Bitmap?,
    art: Map<Int, Painter>,
    expanded: Boolean,
    onToggle: () -> Unit,
) {
    val turn by animateFloatAsState(if (expanded) 180f else 0f, tween(260), label = "iconsChevron")
    val interaction = remember { MutableInteractionSource() }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(interactionSource = interaction, indication = RemoteFocus, onClick = onToggle)
            .padding(horizontal = CardTextInset),
    ) {
        Text(
            text = stringResource(R.string.customise_icons),
            style = CardLabelStyle,
            color = LabColors.Primary.copy(alpha = 0.9f),
        )
        Spacer(Modifier.height(16.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (svgInfo.active && svgBitmap != null) {
                SvgIconArt(bitmap = svgBitmap, color = svgInfo.color, picked = true)
            } else {
                IconArt(icon = icon, art = art, picked = true)
            }
            Spacer(Modifier.width(16.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(if (svgInfo.active) R.string.app_icon_svg_title else icon.label),
                    style = CardLabelStyle,
                    color = LabColors.Primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = stringResource(if (svgInfo.active) R.string.app_icon_family_svg else icon.family.title),
                    style = CaptionStyle,
                    color = LabColors.Secondary,
                )
            }
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(34.dp)
                    .pressBounce(interaction, pressedScale = 0.9f)
                    .clip(CircleShape)
                    .background(LabColors.Row),
            ) {
                Icon(
                    painter = painterResource(R.drawable.expand_more),
                    contentDescription = stringResource(if (expanded) R.string.customise_icons_show_less else R.string.customise_icons_show_all),
                    tint = LabColors.Primary.copy(alpha = 0.8f),
                    modifier = Modifier
                        .size(22.dp)
                        .graphicsLayer { rotationZ = turn },
                )
            }
        }
    }
}

// one family: its ready-made icons swiped sideways with its custom one last, and its colours under customize
@Composable
private fun FamilyIcons(
    family: AppIconFamily,
    picked: AppIcon?,
    customColor: AppIconColor,
    art: Map<Int, Painter>,
    customizing: Boolean,
    onPick: (AppIcon) -> Unit,
    onCustomize: () -> Unit,
) {
    Spacer(Modifier.height(18.dp))
    Text(
        text = stringResource(family.title),
        style = CaptionStyle,
        color = LabColors.Secondary,
        modifier = Modifier.padding(horizontal = CardTextInset),
    )
    Spacer(Modifier.height(10.dp))
    // swiped sideways: a family's tiles and its custom one don't fit across a phone with their names
    Row(
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(PaddingValues(horizontal = CardTextInset)),
    ) {
        AppIcon.presets.filter { it.family == family }.forEach { icon ->
            IconTile(icon = icon, art = art, picked = icon == picked, onClick = { onPick(icon) }) {
                TileLabel(text = stringResource(icon.label), picked = icon == picked)
            }
        }
        val custom = AppIcon.custom(family, customColor)
        IconTile(icon = custom, art = art, picked = custom == picked, onClick = { onPick(custom) }) {
            ActionPillButton(text = stringResource(R.string.app_icon_customize), active = customizing, onClick = onCustomize)
        }
    }
    AnimatedVisibility(
        visible = customizing,
        enter = expandVertically(expandFrom = Alignment.Top) + fadeIn(),
        exit = shrinkVertically(shrinkTowards = Alignment.Top) + fadeOut(),
    ) {
        ColorSwatches(selected = customColor, onPick = { color -> onPick(AppIcon.custom(family, color)) })
    }
}

@Composable
private fun CustomSvgSection(
    svgInfo: CustomSvgIconInfo,
    svgBitmap: android.graphics.Bitmap?,
    svgNotifBitmap: android.graphics.Bitmap?,
    customizing: Boolean,
    onPickSvg: () -> Unit,
    onImportSvg: () -> Unit,
    onToggleCustomize: () -> Unit,
    onPickColor: (AppIconColor?) -> Unit,
    onPinShortcut: () -> Unit,
) {
    Spacer(Modifier.height(18.dp))
    Text(
        text = stringResource(R.string.app_icon_family_svg),
        style = CaptionStyle,
        color = LabColors.Secondary,
        modifier = Modifier.padding(horizontal = CardTextInset),
    )
    Spacer(Modifier.height(10.dp))
    if (svgInfo.exists && svgNotifBitmap != null) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .padding(horizontal = CardTextInset, vertical = 6.dp),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color(0xFF3A3A40)),
            ) {
                androidx.compose.foundation.Image(
                    bitmap = svgNotifBitmap.asImageBitmap(),
                    contentDescription = stringResource(R.string.app_icon_svg_notif_preview),
                    modifier = Modifier.size(24.dp),
                )
            }
            Text(
                text = stringResource(R.string.app_icon_svg_notif_preview),
                style = CaptionStyle,
                color = LabColors.Secondary,
            )
        }
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = CardTextInset),
    ) {
        val interaction = remember { MutableInteractionSource() }
        if (svgInfo.exists && svgBitmap != null) {
            SvgIconArt(
                bitmap = svgBitmap,
                color = svgInfo.color,
                picked = svgInfo.active,
                modifier = Modifier
                    .pressBounce(interaction, pressedScale = 0.94f)
                    .clickable(interactionSource = interaction, indication = RemoteFocus, onClick = onPickSvg),
            )
        } else {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(TileSize)
                    .pressBounce(interaction, pressedScale = 0.94f)
                    .clip(TileShape)
                    .background(LabColors.Row)
                    .border(1.dp, TileRing, TileShape)
                    .clickable(interactionSource = interaction, indication = RemoteFocus, onClick = onImportSvg),
            ) {
                Icon(
                    painter = painterResource(R.drawable.add),
                    contentDescription = stringResource(R.string.app_icon_svg_import),
                    tint = LabColors.Primary.copy(alpha = 0.8f),
                    modifier = Modifier.size(26.dp),
                )
            }
        }
        @OptIn(ExperimentalLayoutApi::class)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.weight(1f),
        ) {
            ActionPillButton(
                text = stringResource(if (svgInfo.exists) R.string.app_icon_svg_replace else R.string.app_icon_svg_import),
                active = false,
                onClick = onImportSvg,
            )
            if (svgInfo.exists) {
                ActionPillButton(
                    text = stringResource(R.string.app_icon_customize),
                    active = customizing,
                    onClick = onToggleCustomize,
                )
                ActionPillButton(
                    text = stringResource(R.string.app_icon_svg_pin),
                    active = false,
                    onClick = onPinShortcut,
                )
            }
        }
    }
    AnimatedVisibility(
        visible = customizing && svgInfo.exists,
        enter = expandVertically(expandFrom = Alignment.Top) + fadeIn(),
        exit = shrinkVertically(shrinkTowards = Alignment.Top) + fadeOut(),
    ) {
        Column {
            ColorSwatches(selected = svgInfo.color, onPick = { onPickColor(it) })
            Spacer(Modifier.height(10.dp))
            Box(modifier = Modifier.padding(horizontal = CardTextInset)) {
                ActionPillButton(
                    text = stringResource(R.string.app_icon_svg_transparent),
                    active = svgInfo.color == null,
                    onClick = { onPickColor(null) },
                )
            }
        }
    }
}

// a tile you tap to wear that icon, with its name or its customize button under it
@Composable
private fun IconTile(icon: AppIcon, art: Map<Int, Painter>, picked: Boolean, onClick: () -> Unit, label: @Composable () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.width(TileSize + 10.dp),
    ) {
        IconArt(
            icon = icon,
            art = art,
            picked = picked,
            modifier = Modifier
                .pressBounce(interaction, pressedScale = 0.94f)
                .clickable(interactionSource = interaction, indication = RemoteFocus, onClick = onClick),
        )
        Spacer(Modifier.height(8.dp))
        label()
    }
}

/** the icon as the launcher will draw it: its background, and its art at the adaptive icon's 108 to 72 crop */
@Composable
private fun IconArt(icon: AppIcon, art: Map<Int, Painter>, picked: Boolean, modifier: Modifier = Modifier) {
    val ring by animateColorAsState(if (picked) TileRingPicked else TileRing, tween(220), label = "iconRing")
    // a custom tile fades between colours as they're picked; a see-through one has nothing behind its art
    val fill by animateColorAsState(icon.background?.let { colorResource(it) } ?: Color.Transparent, tween(220), label = "iconFill")
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(TileSize)
            .clip(TileShape)
            .drawBehind { drawRect(fill) }
            .border(if (picked) 2.dp else 1.dp, ring, TileShape),
    ) {
        icon.backgroundDrawable?.let { bgId ->
            Image(
                painter = art.getValue(bgId),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.requiredSize(TileSize * 1.5f),
            )
        }
        Image(
            painter = art.getValue(icon.foreground),
            contentDescription = null,
            contentScale = ContentScale.Fit,
            modifier = Modifier.requiredSize(TileSize * 1.5f),
        )
    }
}

@Composable
private fun SvgIconArt(
    bitmap: android.graphics.Bitmap,
    color: AppIconColor?,
    picked: Boolean,
    modifier: Modifier = Modifier,
) {
    val ring by animateColorAsState(if (picked) TileRingPicked else TileRing, tween(220), label = "svgRing")
    val fill by animateColorAsState(color?.let { colorResource(it.background) } ?: colorResource(R.color.app_icon_bg_1), tween(220), label = "svgFill")
    val painter = remember(bitmap) { BitmapPainter(bitmap.asImageBitmap()) }
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(TileSize)
            .clip(TileShape)
            .drawBehind { drawRect(fill) }
            .border(if (picked) 2.dp else 1.dp, ring, TileShape),
    ) {
        Image(
            painter = painter,
            contentDescription = null,
            contentScale = ContentScale.Fit,
            modifier = Modifier.size(TileSize * 0.78f),
        )
    }
}

@Composable
private fun TileLabel(text: String, picked: Boolean) {
    Text(
        text = text,
        style = CaptionStyle,
        color = if (picked) LabColors.Primary else LabColors.Secondary,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
private fun ActionPillButton(text: String, active: Boolean, onClick: () -> Unit) {
    val palette = com.mochyy.mochymusic.ui.theme.AppThemeState.palette
    val fill by animateColorAsState(if (active) palette.pillActiveBg else palette.row, tween(220), label = "customizeFill")
    val interaction = remember { MutableInteractionSource() }
    Text(
        text = text,
        style = CaptionStyle,
        color = if (active) palette.pillActiveText else palette.primary,
        maxLines = 1,
        modifier = Modifier
            .pressBounce(interaction, pressedScale = 0.92f)
            .clip(CircleShape)
            .drawBehind { drawRect(fill) }
            .clickable(interactionSource = interaction, indication = RemoteFocus, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 5.dp),
    )
}

// the twelve custom colours; tapping one puts the family's art on it straight away
@Composable
private fun ColorSwatches(selected: AppIconColor?, onPick: (AppIconColor) -> Unit) {
    Column(
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = CardTextInset, end = CardTextInset, top = 16.dp),
    ) {
        AppIconColor.entries.chunked(SwatchesPerRow).forEach { row ->
            Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                row.forEach { color -> Swatch(color = color, selected = color == selected, onClick = { onPick(color) }) }
            }
        }
    }
}

@Composable
private fun Swatch(color: AppIconColor, selected: Boolean, onClick: () -> Unit) {
    val ring by animateColorAsState(if (selected) TileRingPicked else TileRing, tween(220), label = "swatchRing")
    val name = stringResource(color.label)
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier = Modifier
            .size(SwatchSize)
            .pressBounce(interaction, pressedScale = 0.9f)
            .clip(CircleShape)
            .background(colorResource(color.background))
            .border(if (selected) 2.dp else 1.dp, ring, CircleShape)
            .clickable(interactionSource = interaction, indication = RemoteFocus, onClick = onClick)
            .semantics {
                contentDescription = name
                this.selected = selected
            },
    )
}
