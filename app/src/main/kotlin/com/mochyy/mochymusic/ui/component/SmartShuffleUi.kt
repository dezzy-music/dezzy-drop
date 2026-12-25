// smart shuffle's own pieces: the sparkle, the sheet a long press on shuffle opens, and the minus and plus of a suggested song

package com.mochyy.mochymusic.ui.component

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mochyy.mochymusic.LocalPlayerConnection
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.playback.PlayerConnection
import com.mochyy.mochymusic.playback.smart.SmartAmount
import com.mochyy.mochymusic.playback.smart.SmartShuffleStore
import com.mochyy.mochymusic.ui.player.menu.MenuRowSurface
import com.mochyy.mochymusic.ui.theme.AppThemeState
import com.mochyy.mochymusic.ui.theme.RoundedCornerShape

/** the app's accent, lightened for the player and the list pages, which stay dark on a light theme */
@Composable
internal fun smartAccent(onDark: Boolean = true): Color {
    val palette = AppThemeState.palette
    return if (onDark && palette.accent.luminance() < 0.3f) lerp(palette.accent, Color.White, 0.5f) else palette.accent
}

@Composable
internal fun SmartSparkle(size: Dp, modifier: Modifier = Modifier, tint: Color = smartAccent()) {
    Icon(painterResource(R.drawable.smart_sparkle), contentDescription = null, tint = tint, modifier = modifier.size(size))
}

/** the icon for players that draw shuffle in their own single colour */
@DrawableRes
internal fun shuffleIcon(smart: Boolean): Int = if (smart) R.drawable.shuffle_smart else R.drawable.shuffle

/** "–" or "+" beside a suggested song */
@Composable
internal fun SmartRoundButton(add: Boolean, onClick: () -> Unit) {
    val accent = smartAccent()
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(36.dp)
            .clip(CircleShape)
            .background(if (add) accent else Color.White.copy(alpha = 0.1f))
            .clickable(role = Role.Button, onClick = onClick),
    ) {
        Icon(
            painter = painterResource(if (add) R.drawable.add else R.drawable.remove),
            contentDescription = stringResource(if (add) R.string.smart_shuffle_add else R.string.smart_shuffle_remove),
            tint = if (!add) Color.White else if (accent.luminance() > 0.4f) Color(0xFF1B1210) else Color.White,
            modifier = Modifier.size(18.dp),
        )
    }
}

@Composable
internal fun SmartRowButtons(onRemove: () -> Unit, onAdd: () -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        SmartRoundButton(add = false, onClick = onRemove)
        SmartRoundButton(add = true, onClick = onAdd)
    }
}

internal fun MenuState.showShuffleSheet(connection: PlayerConnection) = show { ShuffleSheet(connection) }

/** what a long press on shuffle does, for buttons that sit where the player is known */
@Composable
internal fun rememberShuffleSheet(): () -> Unit {
    val menu = LocalMenuState.current
    val connection = LocalPlayerConnection.current
    return { connection?.let(menu::showShuffleSheet) }
}

@Composable
private fun ShuffleSheet(connection: PlayerConnection) {
    val shuffle by connection.shuffleModeEnabled.collectAsState()
    val smart by connection.smartShuffle.collectAsState()
    val online by connection.service.online.collectAsState()
    val amount by SmartShuffleStore.amount.collectAsState()
    val available = online && connection.service.smartAvailable
    Column(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 8.dp),
    ) {
        SheetLabel(stringResource(R.string.smart_shuffle_sheet_title), Modifier.padding(bottom = 4.dp))
        ShuffleChoice(R.string.smart_shuffle_off, stringResource(R.string.smart_shuffle_off_text), !shuffle) { connection.setShuffle(on = false, smart = false) }
        ShuffleChoice(R.string.smart_shuffle_normal, stringResource(R.string.smart_shuffle_normal_text), shuffle && !smart) { connection.setShuffle(on = true, smart = false) }
        ShuffleChoice(
            title = R.string.smart_shuffle_smart,
            text = stringResource(if (available) R.string.smart_shuffle_smart_text else R.string.smart_shuffle_offline),
            selected = smart,
            enabled = available,
            sparkle = true,
        ) { connection.setShuffle(on = true, smart = true) }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer { alpha = if (available) 1f else 0.4f }
                .padding(top = 6.dp, start = 4.dp, end = 4.dp),
        ) {
            val palette = AppThemeState.palette
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.smart_shuffle_amount), color = palette.primary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                Text(stringResource(R.string.smart_shuffle_amount_text, amount.every), color = palette.secondary, fontSize = 12.sp)
            }
            Spacer(Modifier.width(8.dp))
            Row(Modifier.clip(CircleShape).background(MenuRowSurface).padding(3.dp)) {
                SmartAmount.entries.forEach { choice ->
                    val on = choice == amount
                    Text(
                        text = stringResource(
                            when (choice) {
                                SmartAmount.Few -> R.string.smart_shuffle_few
                                SmartAmount.Normal -> R.string.smart_shuffle_some
                                SmartAmount.More -> R.string.smart_shuffle_more
                            },
                        ),
                        color = if (on) palette.pillActiveText else palette.secondary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(if (on) palette.pillActiveBg else Color.Transparent)
                            .selectable(selected = on, enabled = available, role = Role.RadioButton) { connection.setSmartAmount(choice) }
                            .padding(horizontal = 11.dp, vertical = 9.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun ShuffleChoice(
    title: Int,
    text: String,
    selected: Boolean,
    enabled: Boolean = true,
    sparkle: Boolean = false,
    onClick: () -> Unit,
) {
    val palette = AppThemeState.palette
    val accent = smartAccent(onDark = palette.isDark)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 74.dp)
            .graphicsLayer { alpha = if (enabled) 1f else 0.4f }
            .clip(RoundedCornerShape(22.dp))
            .background(if (selected) accent.copy(alpha = 0.15f) else MenuRowSurface)
            .selectable(selected = selected, enabled = enabled, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(title), color = palette.primary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                if (sparkle) { Spacer(Modifier.width(6.dp)); SmartSparkle(13.dp, tint = accent) }
            }
            Text(text, color = palette.secondary, fontSize = 12.5.sp, lineHeight = 16.sp)
        }
        Spacer(Modifier.width(12.dp))
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.size(22.dp).border(2.dp, if (selected) accent else palette.secondary.copy(alpha = 0.6f), CircleShape),
        ) {
            if (selected) Box(Modifier.size(11.dp).background(accent, CircleShape))
        }
    }
}
