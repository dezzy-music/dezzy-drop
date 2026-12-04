// SongDnaMenuRow.kt: the outlined "Song DNA" row of the player's menu, with a line saying what it opens.

package com.mochyy.mochymusic.ui.screens.songdna

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.ui.component.RemoteFocus
import com.mochyy.mochymusic.ui.component.SheetIcon
import com.mochyy.mochymusic.ui.component.pressBounce
import com.mochyy.mochymusic.ui.player.menu.resolvedSheetRowCorner
import com.mochyy.mochymusic.ui.player.menu.resolvedSheetRowSurface
import com.mochyy.mochymusic.ui.theme.AppThemeState

@Composable
fun SongDnaMenuRow(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val palette = AppThemeState.palette
    val shape = RoundedCornerShape(resolvedSheetRowCorner())
    val interaction = remember { MutableInteractionSource() }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .pressBounce(interaction)
            .clip(shape)
            .background(resolvedSheetRowSurface())
            .border(BorderStroke(1.5.dp, Color.White), shape)
            .clickable(interactionSource = interaction, indication = RemoteFocus, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
        SheetIcon(R.drawable.biotech)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.songdna_title), color = palette.primary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(stringResource(R.string.songdna_menu_subtitle), color = palette.secondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Icon(painterResource(R.drawable.chevron_right_px), contentDescription = null, tint = palette.primary, modifier = Modifier.padding(start = 8.dp))
    }
}
