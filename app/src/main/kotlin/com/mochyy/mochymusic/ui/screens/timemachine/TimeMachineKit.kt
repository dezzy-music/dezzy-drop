// TimeMachineKit.kt: what the Time machine screens share: hiding the nav bar and mini player, the top bar, the big tight numbers and the
// text helpers (month names, "21 months ago", "26 h 12 min"). The cover colour, the entrance rise and the bounce come from Song DNA's kit.

package com.mochyy.mochymusic.ui.screens.timemachine

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.mochyy.mochymusic.LocalHideAppChrome
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.timemachine.TimeMachineRules
import com.mochyy.mochymusic.timemachine.TimeMachineRules.Era
import com.mochyy.mochymusic.ui.screens.recap.OdometerText
import com.mochyy.mochymusic.ui.screens.recap.StatsRange
import com.mochyy.mochymusic.ui.screens.social.SocialIconButton
import com.mochyy.mochymusic.ui.screens.social.socialTextStyle
import com.mochyy.mochymusic.ui.screens.songdna.Emphasized
import com.mochyy.mochymusic.ui.screens.songdna.dnaReduced
import com.mochyy.mochymusic.ui.utils.stableStatusBars
import java.time.LocalDate
import java.time.Month
import java.time.format.TextStyle as DateTextStyle
import java.util.Locale

/** The nav bar and the mini player stay out of sight while this screen is open (picking, travelling and the story). */
@Composable
internal fun HideAppChrome() {
    val hide = LocalHideAppChrome.current
    DisposableEffect(hide) {
        hide.value = true
        onDispose { hide.value = false }
    }
}

@Composable
internal fun TimeMachineTopBar(title: String, onBack: () -> Unit, trailing: @Composable RowScope.() -> Unit = {}) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = tmTopInset() + 8.dp, bottom = 8.dp),
    ) {
        SocialIconButton(R.drawable.arrow_back, stringResource(R.string.timemachine_back), onBack)
        Spacer(Modifier.width(12.dp))
        Text(title, style = socialTextStyle(20, FontWeight.Bold), modifier = Modifier.weight(1f).semantics { heading() })
        trailing()
    }
}

@Composable
internal fun tmTopInset(): Dp = WindowInsets.stableStatusBars.asPaddingValues().calculateTopPadding()

/** The bottom edge of the screen: with the nav bar hidden, only the system's own bar is left; if not, over the mini player and the tabs. */
@Composable
internal fun tmBottomInset(): Dp = com.mochyy.mochymusic.ui.component.barsBottomPadding()

/** Inter 800 with the tight tracking of the posters (-0.07 em). */
internal fun tmGiantStyle(size: Int, color: Color = Color.White): TextStyle =
    socialTextStyle(size, FontWeight.ExtraBold, color).copy(letterSpacing = (-0.07).em)

/** [tmGiantStyle] with a line as tall as the digits, for text that wraps. */
internal fun tmGiantLines(size: Int, color: Color = Color.White): TextStyle = tmGiantStyle(size, color).copy(lineHeight = (size * 0.98f).sp)

/** A number whose digits roll in (the odometer) every time it changes; still when motion is reduced. */
@Composable
internal fun RollingNumber(text: String, style: TextStyle, modifier: Modifier = Modifier, durationMs: Int = 600) {
    val reduced = dnaReduced()
    val roll = remember(text) { Animatable(if (reduced) 1f else 0f) }
    LaunchedEffect(text) {
        if (!reduced) roll.animateTo(1f, tween(durationMs, easing = Emphasized))
    }
    OdometerText(text = text, style = style, progress = { roll.value }, modifier = modifier)
}

internal fun String.cap(): String = replaceFirstChar { it.titlecase(Locale.getDefault()) }

internal fun monthName(month: Int): String = Month.of(month).getDisplayName(DateTextStyle.FULL, Locale.getDefault())

/** "March 2025" / "Marzo de 2025", or just the year. */
@Composable
internal fun periodTitle(range: StatsRange): String =
    if (range.kind == StatsRange.Kind.Year) {
        range.year.toString()
    } else {
        stringResource(R.string.timemachine_month_of_year, monthName(range.month), range.year).cap()
    }

/** "9 h 12 min", "26 h" or "5 min". */
@Composable
internal fun durationText(ms: Long): String {
    val minutes = (ms / 60_000L).toInt()
    val h = minutes / 60
    val m = minutes % 60
    return when {
        h > 0 && m > 0 -> stringResource(R.string.timemachine_dur_hm, h, m)
        h > 0 -> stringResource(R.string.timemachine_dur_h, h)
        else -> stringResource(R.string.timemachine_dur_m, m)
    }
}

@Composable
internal fun eraName(era: Era): String = stringResource(
    when (era) {
        Era.VINYL -> R.string.timemachine_era_vinyl
        Era.CASSETTE -> R.string.timemachine_era_cassette
        Era.CD -> R.string.timemachine_era_cd
        Era.MP3 -> R.string.timemachine_era_mp3
        Era.PHONE -> R.string.timemachine_era_phone
        Era.SPEAKER -> R.string.timemachine_era_speaker
    },
)

/** "Years 2020 · Speaker": the decade and the device of [year]. */
@Composable
internal fun eraLine(year: Int, extra: String? = null): String {
    val decade = stringResource(R.string.timemachine_decade_years, TimeMachineRules.decadeText(year))
    val base = stringResource(R.string.timemachine_decade, decade, eraName(TimeMachineRules.eraFor(year)))
    return if (extra == null) base else stringResource(R.string.timemachine_era_line, base, extra)
}

/** How long ago the chosen month (or the whole [year]) was: "this month", "5 months ago", "1 year and 9 months ago". */
@Composable
internal fun agoText(year: Int, month: Int, yearMode: Boolean, today: LocalDate): String {
    if (yearMode && year >= today.year) return stringResource(R.string.timemachine_ago_year_now)
    val months = if (yearMode) TimeMachineRules.monthsAgo(year, 12, today) else TimeMachineRules.monthsAgo(year, month, today)
    if (months <= 0) return stringResource(R.string.timemachine_ago_now)
    val (years, rest) = TimeMachineRules.agoParts(months)
    return when {
        years == 0 -> pluralStringResource(R.plurals.timemachine_months_ago, rest, rest)
        rest == 0 -> pluralStringResource(R.plurals.timemachine_years_ago, years, years)
        else -> stringResource(
            R.string.timemachine_ago_ym,
            pluralStringResource(R.plurals.timemachine_unit_years, years, years),
            pluralStringResource(R.plurals.timemachine_unit_months, rest, rest),
        )
    }
}
