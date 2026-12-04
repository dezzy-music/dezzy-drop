// TimeMachineHomeCard.kt: the "A year ago" card on Home: the month of a year back, its most played song and a way into the Time machine.
// It only appears when there is history from then, and the person can turn it off (TimeMachineHomeCardKey).

package com.mochyy.mochymusic.ui.screens.timemachine

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import coil3.compose.AsyncImage
import com.mochyy.mochymusic.LocalDatabase
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.constants.TimeMachineHomeCardKey
import com.mochyy.mochymusic.songdna.blendRgb
import com.mochyy.mochymusic.songdna.darkenForWhiteText
import com.mochyy.mochymusic.timemachine.TimeMachineRules
import com.mochyy.mochymusic.ui.component.HomeContentInset
import com.mochyy.mochymusic.ui.screens.recap.RecapRepository
import com.mochyy.mochymusic.ui.screens.recap.RecapSong
import com.mochyy.mochymusic.ui.screens.recap.StatsRange
import com.mochyy.mochymusic.ui.screens.social.SocialColors
import com.mochyy.mochymusic.ui.screens.social.socialTextStyle
import com.mochyy.mochymusic.ui.screens.songdna.dnaColor
import com.mochyy.mochymusic.ui.screens.songdna.dnaRise
import com.mochyy.mochymusic.ui.screens.songdna.dnaTap
import com.mochyy.mochymusic.ui.screens.songdna.rememberDnaTone
import com.mochyy.mochymusic.utils.rememberPreference
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.YearMonth

private class YearAgo(val month: YearMonth, val song: RecapSong?)

// worked out once a day, so scrolling the card out of sight and back does not read the history again
private var cachedDay: LocalDate? = null
private var cachedCard: YearAgo? = null

@Composable
fun TimeMachineHomeCard(navController: NavController, modifier: Modifier = Modifier) {
    val (enabled) = rememberPreference(TimeMachineHomeCardKey, defaultValue = true)
    if (!enabled) return
    val database = LocalDatabase.current
    val today = remember { LocalDate.now() }
    val card by produceState<YearAgo?>(initialValue = if (cachedDay == today) cachedCard else null, today, database) {
        if (cachedDay == today) return@produceState
        value = withContext(Dispatchers.IO) {
            val month = TimeMachineRules.yearAgoMonth(today, database.firstEventTimestamp())
            val stats = month?.let { RecapRepository.load(database, StatsRange(StatsRange.Kind.Month, it.year, it.monthValue)) }
            if (month == null || stats == null || stats.isEmpty) null else YearAgo(month, stats.topSongs.firstOrNull())
        }
        cachedDay = today
        cachedCard = value
    }
    // the colour of the cover of that month, dark enough for white text (4.5:1) and fading a little darker downwards
    val tone by rememberDnaTone(card?.song?.thumbnailUrl)
    val shown = card ?: return
    val range = StatsRange(StatsRange.Kind.Month, shown.month.year, shown.month.monthValue)
    val dark = darkenForWhiteText(tone ?: 0x3A3A44)
    Column(
        modifier = modifier
            .dnaRise(0)
            // 28 dp of air between this card and the rows around it
            .padding(horizontal = HomeContentInset, vertical = 14.dp)
            .dnaTap({ navController.navigate("time_machine?year=${shown.month.year}&month=${shown.month.monthValue}") })
            .fillMaxWidth()
            .clip(RoundedCornerShape(26.dp))
            .background(Brush.verticalGradient(listOf(dnaColor(dark), dnaColor(blendRgb(dark, 0x000000, 0.35f)))))
            .padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AsyncImage(
                model = shown.song?.thumbnailUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(76.dp).clip(RoundedCornerShape(22.dp)).background(SocialColors.Field),
            )
            Spacer(Modifier.width(14.dp))
            Column {
                Text(stringResource(R.string.timemachine_ago_label), style = socialTextStyle(12, FontWeight.SemiBold))
                Text(periodTitle(range), style = socialTextStyle(19, FontWeight.ExtraBold))
                if (shown.song != null) {
                    Text(
                        stringResource(R.string.timemachine_ago_song, shown.song.title, shown.song.artistName),
                        style = socialTextStyle(14),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        Row(
            Modifier
                .padding(top = 14.dp)
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clip(RoundedCornerShape(percent = 50))
                .background(Color.White)
                .padding(horizontal = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(painterResource(R.drawable.history), null, tint = Color.Black, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.timemachine_ago_go), style = socialTextStyle(15, FontWeight.SemiBold, Color.Black))
        }
    }
}
