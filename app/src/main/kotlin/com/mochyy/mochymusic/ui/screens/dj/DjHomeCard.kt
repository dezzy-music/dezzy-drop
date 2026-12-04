// DjHomeCard.kt: the "Your DJ" card the compact home styles carry under their top: her, a still record, the session for the hour and a start button

package com.mochyy.mochymusic.ui.screens.dj

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.ui.component.HomeContentInset
import com.mochyy.mochymusic.ui.theme.InterFontFamily
import java.time.LocalTime

@Composable
fun DjHomeCard(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val mood = DjMood.PICK
    val session = remember {
        when (LocalTime.now().hour) {
            in 6..11 -> R.string.dj_hero_morning
            in 12..19 -> R.string.dj_hero_afternoon
            else -> R.string.dj_hero_night
        }
    }
    Box(
        modifier = modifier
            .padding(horizontal = HomeContentInset, vertical = 10.dp)
            .fillMaxWidth()
            .heightIn(min = 190.dp)
            .clip(RoundedCornerShape(26.dp))
            .djGlow({ mood.glow }, { mood.deep }, toBlack = false)
            .semantics(mergeDescendants = true) {}
            .clickable(role = Role.Button, onClick = onClick),
    ) {
        DjRecord(
            coverUrl = null,
            spinning = false,
            labelColor = mood.button,
            modifier = Modifier.align(Alignment.CenterEnd).offset(x = 56.dp).size(160.dp),
        )
        DjStillGirl(Modifier.align(Alignment.BottomStart).padding(start = 4.dp).width(120.dp))
        Column(Modifier.align(Alignment.CenterStart).padding(start = 124.dp, end = 16.dp, top = 16.dp, bottom = 16.dp)) {
            Text(stringResource(R.string.dj_hero_label), fontFamily = InterFontFamily, fontSize = 12.sp, color = DjTints.Soft)
            Text(
                stringResource(session),
                fontFamily = InterFontFamily,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 24.sp,
                lineHeight = 26.sp,
                letterSpacing = (-0.03).em,
                color = Color.White,
            )
            Spacer(Modifier.size(12.dp))
            Row(
                Modifier
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(percent = 50))
                    .background(Color.White)
                    .padding(horizontal = 18.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(painterResource(R.drawable.play), null, tint = Color.Black, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.dj_hero_start), fontFamily = InterFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = Color.Black)
            }
        }
    }
}
