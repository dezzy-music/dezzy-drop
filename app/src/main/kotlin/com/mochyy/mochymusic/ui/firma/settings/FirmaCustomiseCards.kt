// FirmaCustomiseCards.kt
// Encargo 76, Parte D2: Tarjetas de Personalizar para Dezzy Firma (EffectCard, SliderCard, StyleCard,
// StylePagerSection y encabezado), con colores de MaterialTheme.colorScheme, radio 28 dp,
// reset cuando no está de fábrica y descripciones para TalkBack.

package com.mochyy.mochymusic.ui.firma.settings

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mochyy.mochymusic.R
import kotlinx.coroutines.launch

@Composable
internal fun FirmaSectionHeading(
    title: String,
    subtitle: String? = null,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    Column(modifier = modifier.fillMaxWidth().padding(bottom = 10.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge.copy(
                fontSize = 21.sp,
                fontWeight = FontWeight.Medium,
            ),
            color = scheme.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (!subtitle.isNullOrBlank()) {
            Spacer(Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
internal fun FirmaCardTitle(
    title: String,
    canReset: Boolean,
    onReset: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    val resetDesc = stringResource(R.string.ap_reset_cd)
    Row(
        modifier = modifier.padding(start = FirmaCardTextInset, top = 18.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium.copy(
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
            ),
            color = scheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        if (onReset != null && canReset) {
            Icon(
                painter = painterResource(R.drawable.refresh),
                contentDescription = resetDesc,
                tint = scheme.primary,
                modifier = Modifier
                    .padding(start = 4.dp)
                    .size(28.dp)
                    .clip(CircleShape)
                    .clickable(role = Role.Button) {
                        haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                        onReset()
                    }
                    .padding(5.dp),
            )
        }
    }
}

/** Tarjeta de interruptor con vista animada en miniatura abajo a la derecha, igual al esquema de Mochy. */
@Composable
internal fun FirmaEffectCard(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    value: String? = null,
    enabled: Boolean = true,
    disabledHint: String? = null,
    previewWidth: Dp = FirmaPreviewWidth,
    canReset: Boolean = false,
    onReset: (() -> Unit)? = null,
    preview: @Composable BoxScope.(onScreen: Boolean) -> Unit,
    content: @Composable ColumnScope.() -> Unit = {},
) {
    val scheme = MaterialTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(FirmaStyleCardHeight)
            .clip(FirmaCardShape)
            .background(scheme.surfaceContainer)
            .graphicsLayer { alpha = if (enabled) 1f else 0.52f }
            .semantics { contentDescription = title },
    ) {
        FirmaPreviewFrame(
            modifier = Modifier.align(Alignment.BottomEnd),
            width = previewWidth,
            top = 56.dp,
            content = preview,
        )
        FirmaCardTitle(
            title = title,
            canReset = canReset,
            onReset = if (enabled) onReset else null,
            modifier = Modifier.padding(end = 74.dp),
        )
        Switch(
            checked = checked,
            enabled = enabled,
            onCheckedChange = {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onCheckedChange(it)
            },
            colors = SwitchDefaults.colors(
                checkedTrackColor = scheme.primary,
                checkedThumbColor = scheme.onPrimary,
            ),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = 12.dp, end = 16.dp)
                .semantics { contentDescription = title },
        )
        Column(
            modifier = Modifier.padding(
                start = FirmaCardTextInset,
                top = 52.dp,
                end = previewWidth + 28.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            content = content,
        )
        val bottomLabel = disabledHint?.takeIf { !enabled } ?: value
        if (bottomLabel != null) {
            Text(
                text = bottomLabel,
                style = MaterialTheme.typography.headlineSmall.copy(
                    fontSize = if (!enabled) 12.sp else 24.sp,
                    fontWeight = if (!enabled) FontWeight.Normal else FontWeight.Medium,
                ),
                color = if (!enabled) scheme.onSurfaceVariant else scheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = FirmaCardTextInset, bottom = 20.dp, end = previewWidth + 28.dp),
            )
        }
    }
}

/** Tarjeta con deslizador que actualiza la miniatura en vivo mientras se arrastra. */
@Composable
internal fun FirmaSliderCard(
    title: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    valueText: String,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    defaultValue: Float? = null,
    enabled: Boolean = true,
    steps: Int = 0,
    preview: @Composable BoxScope.(onScreen: Boolean) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val canReset = defaultValue != null && kotlin.math.abs(value - defaultValue) >= 0.01f
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(FirmaStyleCardHeight)
            .clip(FirmaCardShape)
            .background(scheme.surfaceContainer)
            .graphicsLayer { alpha = if (enabled) 1f else 0.52f },
    ) {
        FirmaPreviewFrame(
            modifier = Modifier.align(Alignment.BottomEnd),
            width = FirmaPreviewWidth,
            top = 50.dp,
            content = preview,
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(end = FirmaPreviewWidth + 24.dp),
        ) {
            FirmaCardTitle(
                title = title,
                canReset = canReset,
                onReset = if (defaultValue != null) ({ onValueChange(defaultValue) }) else null,
            )
            Spacer(Modifier.height(10.dp))
            Slider(
                value = value.coerceIn(valueRange.start, valueRange.endInclusive),
                onValueChange = onValueChange,
                valueRange = valueRange,
                steps = steps,
                enabled = enabled,
                colors = SliderDefaults.colors(
                    thumbColor = scheme.primary,
                    activeTrackColor = scheme.primary,
                    inactiveTrackColor = scheme.surfaceContainerHighest,
                ),
                modifier = Modifier
                    .padding(horizontal = 16.dp)
                    .semantics { contentDescription = "$title, $valueText" },
            )
        }
        Text(
            text = valueText,
            style = MaterialTheme.typography.headlineSmall.copy(
                fontSize = 24.sp,
                fontWeight = FontWeight.Medium,
            ),
            color = scheme.onSurface,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(start = FirmaCardTextInset, bottom = 20.dp),
        )
    }
}

/** Tarjeta individual dentro de un carrusel de estilos. */
@Composable
internal fun FirmaStyleCard(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    preview: @Composable BoxScope.(onScreen: Boolean) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val borderColor by animateColorAsState(
        targetValue = if (selected) scheme.primary else scheme.outlineVariant.copy(alpha = 0.4f),
        animationSpec = spring(stiffness = 420f),
        label = "firmaStyleBorder",
    )
    val bgColor by animateColorAsState(
        targetValue = if (selected) scheme.secondaryContainer else scheme.surfaceContainer,
        animationSpec = spring(stiffness = 420f),
        label = "firmaStyleBg",
    )
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(FirmaStyleCardHeight)
            .clip(FirmaCardShape)
            .background(bgColor)
            .border(if (selected) 2.dp else 1.dp, borderColor, FirmaCardShape)
            .clickable(role = Role.RadioButton, onClick = onClick)
            .semantics { contentDescription = label },
    ) {
        FirmaPreviewFrame(
            modifier = Modifier.align(Alignment.BottomEnd),
            width = 122.dp,
            top = 42.dp,
            content = preview,
        )
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(start = FirmaCardTextInset, bottom = 22.dp, end = 148.dp),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.titleMedium.copy(
                    fontSize = 18.sp,
                    fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
                ),
                color = if (selected) scheme.onSecondaryContainer else scheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (selected) {
                Spacer(Modifier.height(6.dp))
                Box(
                    modifier = Modifier
                        .size(width = 24.dp, height = 4.dp)
                        .clip(CircleShape)
                        .background(scheme.primary),
                )
            }
        }
    }
}

/** Carrusel horizontal de tarjetas con vista en miniatura, igual a StylePagerSection de Mochy. */
@Composable
internal fun <T> FirmaStylePagerSection(
    title: String,
    items: List<T>,
    selected: T,
    labelOf: @Composable (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    defaultValue: T? = null,
    enabled: Boolean = true,
    disabledHint: String? = null,
    preview: @Composable BoxScope.(item: T, onScreen: Boolean) -> Unit,
) {
    val initial = items.indexOf(selected).coerceAtLeast(0)
    val pagerState = rememberPagerState(initialPage = initial) { items.size }
    val scope = rememberCoroutineScope()
    val scheme = MaterialTheme.colorScheme
    Column(modifier = modifier.fillMaxWidth().graphicsLayer { alpha = if (enabled) 1f else 0.52f }) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge.copy(
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Medium,
                    ),
                    color = scheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val hint = disabledHint?.takeIf { !enabled } ?: subtitle
                if (!hint.isNullOrBlank()) {
                    Text(
                        text = hint,
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (defaultValue != null && selected != defaultValue && enabled) {
                Icon(
                    painter = painterResource(R.drawable.refresh),
                    contentDescription = stringResource(R.string.ap_reset_cd),
                    tint = scheme.primary,
                    modifier = Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .clickable {
                            onSelect(defaultValue)
                            scope.launch { pagerState.animateScrollToPage(items.indexOf(defaultValue).coerceAtLeast(0)) }
                        }
                        .padding(5.dp),
                )
            }
        }
        HorizontalPager(
            state = pagerState,
            contentPadding = PaddingValues(end = 36.dp),
            pageSpacing = 12.dp,
            userScrollEnabled = enabled,
            modifier = Modifier.fillMaxWidth(),
        ) { page ->
            val item = items[page]
            FirmaStyleCard(
                label = labelOf(item),
                selected = item == selected,
                onClick = {
                    if (enabled) {
                        onSelect(item)
                        scope.launch { pagerState.animateScrollToPage(page) }
                    }
                },
                preview = { onScreen -> preview(item, onScreen) },
            )
        }
    }
}

/** Pastilla compacta de opción dentro de una tarjeta (por ejemplo para Claro/Oscuro/Sistema o acciones). */
@Composable
internal fun FirmaMiniActionPill(
    label: String,
    selected: Boolean = false,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val bg by animateColorAsState(
        targetValue = if (selected) scheme.primary else scheme.surfaceContainerHighest,
        label = "firmaMiniPillBg",
    )
    val ink by animateColorAsState(
        targetValue = if (selected) scheme.onPrimary else scheme.onSurface,
        label = "firmaMiniPillInk",
    )
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .clip(CircleShape)
            .background(bg)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .semantics { contentDescription = label },
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
            color = ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
