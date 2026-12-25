// Ported from Seal (github.com/JunkFood02/Seal), GPL-3.0, adapted for Dezzy.
// Small building blocks for the downloader screens, drawn with Dezzy's own palette so every page looks right
// on the light, dark and image/transparent backgrounds. Seal's Material3 components are not used.
package com.mochyy.mochymusic.downloader.seal

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.ui.component.AppSwitch
import com.mochyy.mochymusic.ui.theme.AppThemeState
import com.mochyy.mochymusic.ui.theme.CircleShape
import com.mochyy.mochymusic.ui.theme.LookTheme
import com.mochyy.mochymusic.ui.theme.RoundedCornerShape
import com.mochyy.mochymusic.ui.theme.lookFill

internal val sealPalette get() = AppThemeState.palette

@Composable
internal fun SealCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    color: Color = sealPalette.card,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(20.dp)
    Column(
        modifier.fillMaxWidth().clip(shape).lookFill(LookTheme.cardFill(color), shape)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(14.dp),
        content = content,
    )
}

@Composable
internal fun SealSectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text, color = sealPalette.secondary, style = MaterialTheme.typography.labelLarge,
        modifier = modifier.padding(top = 14.dp, bottom = 6.dp, start = 4.dp),
    )
}

@Composable
internal fun SealChip(label: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val p = sealPalette
    val shape = CircleShape
    Box(
        modifier.heightIn(min = 38.dp).clip(shape)
            .lookFill(if (selected) p.pillActiveBg else p.chip, shape)
            .clickable(onClick = onClick).padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label, color = if (selected) p.pillActiveText else p.primary,
            style = MaterialTheme.typography.labelLarge, maxLines = 1,
        )
    }
}

@Composable
internal fun SealChipRow(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Row(
        modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) { content() }
}

@Composable
internal fun SealButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    primary: Boolean = true,
    enabled: Boolean = true,
) {
    val p = sealPalette
    val shape = CircleShape
    Box(
        modifier.heightIn(min = 48.dp).clip(shape)
            .lookFill(if (primary) p.pillActiveBg else p.chip, shape)
            .then(if (enabled) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 22.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label, maxLines = 1, overflow = TextOverflow.Ellipsis,
            color = (if (primary) p.pillActiveText else p.primary).copy(alpha = if (enabled) 1f else 0.4f),
            style = MaterialTheme.typography.titleSmall,
        )
    }
}

@Composable
internal fun SealIconButton(icon: Int, contentDescription: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier.size(48.dp).clip(CircleShape).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(painterResource(icon), contentDescription, tint = sealPalette.primary, modifier = Modifier.size(22.dp))
    }
}

@Composable
internal fun SealField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    singleLine: Boolean = true,
    mono: Boolean = false,
    minLines: Int = 1,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
) {
    val p = sealPalette
    val shape = RoundedCornerShape(16.dp)
    Box(
        modifier.clip(shape).lookFill(p.field, shape).padding(horizontal = 16.dp, vertical = 14.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        if (value.isEmpty()) Text(placeholder, color = p.placeholder, style = MaterialTheme.typography.bodyLarge)
        BasicTextField(
            value, onValueChange, Modifier.fillMaxWidth(), singleLine = singleLine, minLines = minLines,
            textStyle = TextStyle(
                color = p.primary, fontSize = if (mono) 13.sp else 16.sp,
                fontFamily = if (mono) FontFamily.Monospace else FontFamily.Default,
            ),
            cursorBrush = SolidColor(p.accent),
            keyboardOptions = keyboardOptions, keyboardActions = keyboardActions,
        )
    }
}

@Composable
internal fun SealNavRow(title: String, subtitle: String?, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val p = sealPalette
    SealCard(modifier, onClick) {
        Row(Modifier.heightIn(min = 34.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, color = p.primary, style = MaterialTheme.typography.titleMedium)
                if (!subtitle.isNullOrBlank()) {
                    Text(subtitle, color = p.secondary, style = MaterialTheme.typography.bodyMedium)
                }
            }
            Icon(painterResource(R.drawable.chevron_right_px), null, tint = p.faint, modifier = Modifier.size(20.dp))
        }
    }
}

@Composable
internal fun SealSwitchRow(
    title: String,
    subtitle: String?,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val p = sealPalette
    SealCard(modifier, if (enabled) ({ onChange(!checked) }) else null) {
        Row(Modifier.heightIn(min = 34.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(end = 12.dp)) {
                Text(title, color = p.primary.copy(alpha = if (enabled) 1f else 0.5f), style = MaterialTheme.typography.titleMedium)
                if (!subtitle.isNullOrBlank()) {
                    Text(subtitle, color = p.secondary, style = MaterialTheme.typography.bodyMedium)
                }
            }
            AppSwitch(checked, null, enabled = enabled)
        }
    }
}

/** A switch that reads and writes one stored setting. */
@Composable
internal fun SealPrefSwitch(key: String, title: String, subtitle: String?, modifier: Modifier = Modifier, enabled: Boolean = true) {
    SealSwitchRow(title, subtitle, SealPrefs.getBoolean(key), { SealPrefs.putBoolean(key, it) }, modifier, enabled)
}

@Composable
internal fun SealProgressBar(progress: Float, modifier: Modifier = Modifier) {
    val p = sealPalette
    Box(modifier.fillMaxWidth().height(6.dp).clip(CircleShape).background(p.pillTrack)) {
        if (progress < 0f) {
            androidx.compose.material3.LinearProgressIndicator(
                Modifier.fillMaxWidth(), color = p.accent, trackColor = Color.Transparent,
            )
        } else {
            Box(Modifier.fillMaxHeight().fillMaxWidth(progress.coerceIn(0f, 1f)).clip(CircleShape).background(p.accent))
        }
    }
}

@Composable
internal fun SealEmptyHint(text: String) {
    Text(
        text, color = sealPalette.secondary, style = MaterialTheme.typography.bodyMedium,
        modifier = Modifier.fillMaxWidth().padding(vertical = 18.dp, horizontal = 8.dp),
    )
}

internal fun formatSealSize(bytes: Double?): String? {
    val b = bytes?.takeIf { it > 0 } ?: return null
    val mb = b / 1_000_000.0
    return if (mb >= 1000) "%.1f GB".format(mb / 1000) else if (mb >= 10) "%.0f MB".format(mb) else "%.1f MB".format(mb)
}

internal fun formatSealDuration(seconds: Int): String {
    val h = seconds / 3600
    val m = seconds % 3600 / 60
    val s = seconds % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}

