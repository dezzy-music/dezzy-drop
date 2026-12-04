// ListenTogetherHomeCard.kt: the fixed "Listen together" card on Home; it never asks the server anything

package com.mochyy.mochymusic.ui.screens.listentogether

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.ui.component.HomeContentInset
import com.mochyy.mochymusic.ui.screens.audiolab.LabColors

@Composable
fun ListenTogetherHomeCard(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(26.dp)
    Row(
        modifier = modifier
            .padding(horizontal = HomeContentInset, vertical = 10.dp)
            .fillMaxWidth()
            .heightIn(min = 72.dp)
            .clip(shape)
            .background(LabColors.Card)
            .then(if (LabColors.CardBorder.alpha > 0f) Modifier.border(1.dp, LabColors.CardBorder, shape) else Modifier)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(R.drawable.group), null, tint = LabColors.Primary, modifier = Modifier.size(28.dp))
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            LtText(stringResource(R.string.lt_home_label), size = 13.sp, color = LabColors.Secondary, lineHeight = 18.sp)
            LtText(stringResource(R.string.lt_title), size = 17.sp, weight = FontWeight.SemiBold, color = LabColors.Primary)
        }
        Spacer(Modifier.width(10.dp))
        Row(
            Modifier
                .heightIn(min = 48.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(LabColors.Chip)
                .padding(horizontal = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            LtText(stringResource(R.string.lt_open), size = 15.sp, weight = FontWeight.SemiBold, color = LabColors.Primary)
        }
    }
}
