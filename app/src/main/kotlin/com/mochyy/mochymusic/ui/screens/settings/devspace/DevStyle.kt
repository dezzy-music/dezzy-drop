// colours, type and small helpers shared by the dev spaces page

package com.mochyy.mochymusic.ui.screens.settings.devspace

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mochyy.mochymusic.ui.theme.InterFontFamily

// the mock's measures: 34dp page sides, 24dp cards
internal val DevSideInset = 34.dp
internal val DevCardCorner = 24.dp
internal val DevCardPad = 20.dp

internal val DevCard: Color get() = com.mochyy.mochymusic.ui.theme.AppThemeState.palette.card
internal val DevRow: Color get() = com.mochyy.mochymusic.ui.theme.AppThemeState.palette.row
internal val DevMuted: Color get() = com.mochyy.mochymusic.ui.theme.AppThemeState.palette.secondary
internal val DevPill: Color get() = com.mochyy.mochymusic.ui.theme.AppThemeState.palette.pillTrack
internal val DevRule: Color get() = com.mochyy.mochymusic.ui.theme.AppThemeState.palette.divider
internal val DevLinkText: Color get() = com.mochyy.mochymusic.ui.theme.AppThemeState.palette.primary.copy(alpha = 0.72f)

internal fun devText(
    size: Float,
    weight: FontWeight = FontWeight.Bold,
    color: Color = com.mochyy.mochymusic.ui.theme.AppThemeState.palette.primary,
    tracking: Float = -0.4f,
) = TextStyle(fontFamily = InterFontFamily, fontWeight = weight, fontSize = size.sp, letterSpacing = tracking.sp, color = color)

/** a big figure's size in dp, so it follows the card's width rather than the font-size setting */
@Composable
internal fun devFigureSp(dp: Float): TextUnit = with(LocalDensity.current) { dp.dp.toSp() }

internal fun Context.openDevUrl(url: String) {
    val clean = url.trim()
    val parsed = runCatching { Uri.parse(clean) }.getOrNull() ?: return
    val scheme = parsed.scheme?.lowercase()
    // never let a module or bad link fire intent://, file://, or javascript:
    if (scheme != "https" && scheme != "http") return
    if (parsed.host.isNullOrBlank()) return
    runCatching {
        startActivity(Intent(Intent.ACTION_VIEW, parsed).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}
