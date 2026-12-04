// CallJuntosUi.kt: the pieces of "Listen together in the call" (sketch 5 and the song chip of sketch 6): the switch row, the mini
// card with the song, the invitation, the headphones tip and the sheet of the video call. No animations, so nothing to reduce.

package com.mochyy.mochymusic.ui.screens.calls

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.calls.JuntosChannel
import com.mochyy.mochymusic.calls.JuntosPhase
import com.mochyy.mochymusic.calls.JuntosUi
import com.mochyy.mochymusic.ui.screens.social.SocialButton
import com.mochyy.mochymusic.ui.screens.social.SocialColors
import com.mochyy.mochymusic.ui.screens.social.socialTextStyle
import kotlinx.coroutines.delay

@Composable
private fun Cover(url: String?, size: Dp) {
    val shape = RoundedCornerShape(14.dp)
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.size(size).clip(shape).background(Color.White.copy(alpha = 0.12f)),
    ) {
        if (url != null) {
            AsyncImage(model = url, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.size(size))
        } else {
            Icon(painterResource(R.drawable.music_note), contentDescription = null, tint = Color.White, modifier = Modifier.size(size / 2))
        }
    }
}

/** The row with the switch. Off, waiting for the answer, on as host, on as guest, or not available (the other app is not Dezzy). */
@Composable
internal fun JuntosRow(juntos: JuntosUi, name: String, onToggle: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    val checked = juntos.phase == JuntosPhase.WAITING || juntos.active
    val enabled = juntos.channel == JuntosChannel.READY
    val sub = when {
        juntos.channel == JuntosChannel.UNAVAILABLE -> stringResource(R.string.call_juntos_sub_unavailable)
        juntos.channel == JuntosChannel.CHECKING -> stringResource(R.string.call_juntos_sub_checking)
        juntos.phase == JuntosPhase.WAITING -> stringResource(R.string.call_juntos_sub_waiting, name)
        juntos.phase == JuntosPhase.HOST -> stringResource(R.string.call_juntos_sub_host)
        juntos.phase == JuntosPhase.GUEST -> stringResource(R.string.call_juntos_sub_guest, name)
        else -> stringResource(R.string.call_juntos_sub_off)
    }
    val title = stringResource(R.string.call_juntos_title)
    val stateText = stringResource(if (checked) R.string.call_juntos_state_on else R.string.call_juntos_state_off)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = modifier
            .fillMaxWidth()
            .alpha(if (enabled) 1f else 0.6f)
            .clip(RoundedCornerShape(28.dp))
            .background(Brush.horizontalGradient(listOf(SocialColors.Peach.copy(alpha = 0.22f), Color(0xFF8C2F52).copy(alpha = 0.25f))))
            .toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onToggle)
            .padding(start = 10.dp, end = 14.dp, top = 10.dp, bottom = 10.dp)
            .semantics(mergeDescendants = true) {
                contentDescription = "$title, $sub"
                stateDescription = stateText
            },
    ) {
        Cover(juntos.track?.cover, 56.dp)
        Column(Modifier.weight(1f)) {
            Text(title, style = socialTextStyle(15, FontWeight.Bold), maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(sub, style = socialTextStyle(13, color = SocialColors.Soft), maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        }
        // the whole row is the switch (one 48 dp target); this one only draws the state
        Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
            Switch(
                checked = checked,
                onCheckedChange = null,
                enabled = enabled,
                colors = SwitchDefaults.colors(checkedTrackColor = SocialColors.Peach, checkedThumbColor = Color.Black, checkedBorderColor = SocialColors.Peach),
            )
        }
    }
}

/** The song that is shared, with play or pause and next. A guest's buttons only ask the host. */
@Composable
internal fun JuntosMiniCard(juntos: JuntosUi, onControl: (String) -> Unit, modifier: Modifier = Modifier) {
    val track = juntos.track
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(SocialColors.Glass)
            .padding(10.dp),
    ) {
        Cover(track?.cover, 56.dp)
        Column(Modifier.weight(1f)) {
            if (track != null) {
                Text(track.title, style = socialTextStyle(15, FontWeight.Bold), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(track.artist, style = socialTextStyle(13, color = SocialColors.Soft), maxLines = 1, overflow = TextOverflow.Ellipsis)
            } else {
                Text(
                    stringResource(if (juntos.phase == JuntosPhase.HOST) R.string.call_juntos_no_song else R.string.call_juntos_loading),
                    style = socialTextStyle(14, color = SocialColors.Soft),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (track != null) {
            val playLabel = stringResource(if (juntos.playing) R.string.call_juntos_pause else R.string.call_juntos_play)
            MiniButton(if (juntos.playing) R.drawable.pause else R.drawable.play, playLabel) { onControl(if (juntos.playing) "pause" else "play") }
            val nextLabel = stringResource(R.string.call_juntos_next)
            MiniButton(R.drawable.skip_next, nextLabel) { onControl("next") }
        }
    }
}

@Composable
private fun MiniButton(icon: Int, label: String, onClick: () -> Unit) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(48.dp)
            .clip(CircleShape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label },
    ) {
        Icon(painterResource(icon), contentDescription = null, tint = Color.White, modifier = Modifier.size(26.dp))
    }
}

/** "{name} wants to listen together · Accept / Not now". */
@Composable
internal fun JuntosInvite(name: String, onAccept: () -> Unit, onNotNow: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(SocialColors.Glass)
            .padding(14.dp)
            .semantics { liveRegion = LiveRegionMode.Polite },
    ) {
        Text(stringResource(R.string.call_juntos_invite, name), style = socialTextStyle(15, FontWeight.Bold), maxLines = 2, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.size(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SocialButton(stringResource(R.string.call_juntos_accept), onAccept, modifier = Modifier.weight(1f))
            SocialButton(stringResource(R.string.call_juntos_not_now), onNotNow, primary = false, modifier = Modifier.weight(1f))
        }
    }
}

/** The headphones tip: shown once, for a few seconds, without blocking anything. */
@Composable
internal fun JuntosHint(juntos: JuntosUi, onShown: () -> Unit, modifier: Modifier = Modifier) {
    if (!juntos.headsetHint) return
    LaunchedEffect(Unit) {
        delay(6_000)
        onShown()
    }
    Text(
        stringResource(R.string.call_juntos_headset_tip),
        style = socialTextStyle(13, FontWeight.Medium, SocialColors.Peach),
        textAlign = TextAlign.Center,
        modifier = modifier.heightIn(min = 24.dp).semantics { liveRegion = LiveRegionMode.Polite },
    )
}

/** The video call's sheet: the invitation, the song and the switch. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun JuntosSheet(
    juntos: JuntosUi,
    name: String,
    onToggle: (Boolean) -> Unit,
    onControl: (String) -> Unit,
    onAccept: () -> Unit,
    onNotNow: () -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = SocialColors.Field,
    ) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(start = 16.dp, end = 16.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (juntos.phase == JuntosPhase.INVITED) JuntosInvite(name, onAccept, onNotNow)
            JuntosRow(juntos, name, onToggle)
            if (juntos.active) JuntosMiniCard(juntos, onControl)
            SocialButton(stringResource(R.string.call_juntos_sheet_close), onDismiss, primary = false, modifier = Modifier.fillMaxWidth())
        }
    }
}
