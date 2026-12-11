// SongDnaScreen.kt: the Song DNA card of one song, in the colour of its cover: a big tilted cover, the title, the real facts, your
// three numbers with it (times, time listened, strong month), a button to your story with it and a card for the song it looks like.

package com.mochyy.mochymusic.ui.screens.songdna

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import coil3.compose.AsyncImage
import com.mochyy.mochymusic.LocalDatabase
import com.mochyy.mochymusic.LocalPlayerConnection
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.extensions.toMediaItem
import com.mochyy.mochymusic.playback.queues.ListQueue
import com.mochyy.mochymusic.songdna.SongHistory
import com.mochyy.mochymusic.songdna.songHistory
import com.mochyy.mochymusic.ui.screens.recap.OdometerText
import com.mochyy.mochymusic.ui.screens.social.socialTextStyle

@Composable
fun SongDnaScreen(navController: NavController, songId: String) {
    val database = LocalDatabase.current
    val playerConnection = LocalPlayerConnection.current
    val playing = playerConnection?.mediaMetadata?.value
    val loaded by produceState<DnaLoaded?>(null, songId) { value = loadDnaSong(database, songId, playing) }
    var sharing by rememberSaveable { mutableStateOf(false) }
    var attempt by remember { mutableIntStateOf(0) }

    val data = loaded
    val info = data?.info
    val mix by rememberMixState(info, 0, attempt)
    val tone by rememberDnaTone(info?.thumbnail)
    val (colorA, colorB) = rememberStrandColors((mix as? MixState.Ready)?.result)
    BackHandler(sharing) { sharing = false }

    Box(Modifier.fillMaxSize().background(com.mochyy.mochymusic.ui.theme.AppThemeState.palette.page)) {
        DnaBackdrop(tone)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            DnaTopBar(
                label = stringResource(R.string.songdna_title),
                onBack = navController::navigateUp,
                endIcon = R.drawable.share,
                endDescription = stringResource(R.string.songdna_share),
                onEnd = { if (info != null) sharing = true },
            )
            if (data != null && info == null) {
                Text(
                    stringResource(R.string.songdna_unavailable),
                    style = socialTextStyle(15, color = DnaGray),
                    modifier = Modifier.padding(24.dp),
                )
            }
            if (info != null && data != null) {
                val history = remember(data.plays) { songHistory(data.plays) }
                val accent = tone?.let(::dnaColor) ?: Color.White
                Column(Modifier.padding(horizontal = 20.dp)) {
                    val media = info.media
                    Cover(
                        info,
                        onPlay = if (media != null) {
                            { playerConnection?.playQueue(ListQueue(title = info.title, items = listOf(media.toMediaItem()))) }
                        } else {
                            null
                        },
                    )
                    Spacer(Modifier.height(20.dp))
                    Text(
                        info.title,
                        style = socialTextStyle(44, FontWeight.ExtraBold).copy(letterSpacing = (-0.07).em, lineHeight = 46.sp),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.dnaRise(1),
                    )
                    val line = listOfNotNull(info.artistNames.takeIf { it.isNotBlank() }, info.albumName).joinToString(" · ")
                    if (line.isNotBlank()) {
                        Row(Modifier.padding(top = 10.dp).dnaRise(2), verticalAlignment = Alignment.CenterVertically) {
                            Icon(painterResource(R.drawable.artist), contentDescription = null, tint = Color.White.copy(alpha = 0.85f), modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(line, style = socialTextStyle(15, FontWeight.SemiBold, Color.White.copy(alpha = 0.85f)), maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    Facts(info, Modifier.dnaRise(3))
                    if (info.isLocal) {
                        Text(
                            stringResource(R.string.songdna_local_note),
                            style = socialTextStyle(13, color = DnaGray),
                            modifier = Modifier.padding(top = 16.dp).dnaRise(4),
                        )
                    }
                    if (history.plays > 0) {
                        Story(history, accent, Modifier.padding(top = 24.dp).dnaRise(4))
                        DnaPill(
                            text = stringResource(R.string.songdna_see_story),
                            onClick = { navController.navigate("song_dna_history/${info.id}") },
                            icon = R.drawable.sparks,
                            modifier = Modifier.fillMaxWidth().padding(top = 20.dp).dnaRise(5),
                        )
                    } else {
                        DnaCard(Modifier.padding(top = 24.dp).dnaRise(4)) {
                            Text(stringResource(R.string.songdna_never_title), style = socialTextStyle(22, FontWeight.Bold).copy(letterSpacing = (-0.5).sp))
                            Text(stringResource(R.string.songdna_never_body), style = socialTextStyle(13, color = DnaMuted), modifier = Modifier.padding(top = 4.dp))
                        }
                    }
                    if (!info.isLocal && info.artistId != null) {
                        SimilarCard(
                            info = info,
                            mix = mix,
                            colorA = colorA,
                            colorB = colorB,
                            onOpen = { navController.navigate("song_dna_mix/${info.id}") },
                            onRetry = { forgetMix(info.id); attempt++ },
                            modifier = Modifier.padding(top = 16.dp).dnaRise(6),
                        )
                    }
                }
            }
            Spacer(Modifier.height(dnaBottomPadding() + 24.dp))
        }
        if (sharing && info != null && data != null) {
            val ready = (mix as? MixState.Ready)?.result
            val history = songHistory(data.plays)
            DnaShareView(
                dnaShareData(info, history, ready?.partner?.title?.takeIf { it.isNotBlank() }, colorA, colorB, tone?.let(::dnaColor) ?: Color.White),
                onClose = { sharing = false },
            )
        }
    }
}

/** The cover, big and tilted: it rises 24 dp and turns from -6 to -2.5 degrees with a spring; the play button sits on its corner. */
@Composable
private fun Cover(info: DnaSongInfo, onPlay: (() -> Unit)?) {
    val reduced = dnaReduced()
    val lift = remember { Animatable(if (reduced) 1f else 0f) }
    LaunchedEffect(Unit) { if (!reduced) lift.animateTo(1f, spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessLow)) }
    Box(Modifier.fillMaxWidth().padding(top = 8.dp), contentAlignment = Alignment.Center) {
        Box(
            Modifier
                .fillMaxWidth(0.62f)
                .aspectRatio(1f)
                .graphicsLayer {
                    rotationZ = -6f + 3.5f * lift.value
                    translationY = (1f - lift.value) * 24.dp.toPx()
                    alpha = (lift.value * 2f).coerceIn(0f, 1f)
                },
        ) {
            AsyncImage(
                model = info.thumbnail,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .shadow(24.dp, RoundedCornerShape(30.dp))
                    .clip(RoundedCornerShape(30.dp))
                    .background(Color(0xFF1C1C1E)),
            )
            if (onPlay != null) {
                val playDescription = stringResource(R.string.songdna_play)
                Box(
                    Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = 10.dp, bottom = 10.dp)
                        .dnaTap(onPlay)
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(Color.White)
                        .semantics { contentDescription = playDescription },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(painterResource(R.drawable.play), contentDescription = null, tint = Color.Black, modifier = Modifier.size(26.dp))
                }
            }
        }
    }
}

/** Year, genre and explicit, only the ones the song really has. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Facts(info: DnaSongInfo, modifier: Modifier = Modifier) {
    if (info.year == null && info.genre == null && !info.explicit) return
    FlowRow(modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        info.year?.let { DnaChip(it.toString(), glass = true) }
        info.genre?.let { DnaChip(it, glass = true) }
        if (info.explicit) DnaChip(stringResource(R.string.songdna_explicit), glass = true, icon = R.drawable.explicit)
    }
}

/** "Your story with it": three giant numbers, the first one rolling like an odometer. */
@Composable
private fun Story(history: SongHistory, accent: Color, modifier: Modifier = Modifier) {
    val reduced = dnaReduced()
    val roll = remember(history.plays) { Animatable(if (reduced) 1f else 0f) }
    LaunchedEffect(history.plays) { if (!reduced) roll.animateTo(1f, tween(850, easing = FastOutSlowInEasing)) }
    val big = socialTextStyle(40, FontWeight.ExtraBold).copy(letterSpacing = (-1.8).sp)
    Column(modifier) {
        Text(stringResource(R.string.songdna_story_title), style = socialTextStyle(13, FontWeight.SemiBold, accent))
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Bottom) {
            Column {
                OdometerText(text = history.plays.toString(), style = big, progress = { roll.value })
                Text(stringResource(R.string.songdna_stat_times), style = socialTextStyle(13, color = Color.White.copy(alpha = 0.72f)))
            }
            Column {
                val (amount, unit) = dnaDurationParts(history.totalMs)
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(amount, style = big, maxLines = 1)
                    Text(unit, style = socialTextStyle(17, FontWeight.Bold), maxLines = 1, modifier = Modifier.padding(start = 2.dp, bottom = 5.dp))
                }
                Text(stringResource(R.string.songdna_stat_listened), style = socialTextStyle(13, color = Color.White.copy(alpha = 0.72f)))
            }
            history.strongMonth?.let { month ->
                Column {
                    Text(dnaMonthShort(month), style = big, maxLines = 1)
                    Text(stringResource(R.string.songdna_stat_month), style = socialTextStyle(13, color = Color.White.copy(alpha = 0.72f)))
                }
            }
        }
    }
}

/** The "looks like" card: a mini helix and the two artists; or its skeleton, or a retry when YouTube Music could not be reached. */
@Composable
private fun SimilarCard(
    info: DnaSongInfo,
    mix: MixState,
    colorA: Color,
    colorB: Color,
    onOpen: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    when (mix) {
        MixState.None -> Unit
        MixState.Loading -> DnaCard(modifier) {
            Text(stringResource(R.string.songdna_similar), style = socialTextStyle(16, FontWeight.Bold))
            Spacer(Modifier.height(12.dp))
            val loadingDescription = stringResource(R.string.songdna_loading_cd)
            Row(Modifier.semantics { contentDescription = loadingDescription }, verticalAlignment = Alignment.CenterVertically) {
                DnaSkeleton(Modifier.size(56.dp), RoundedCornerShape(28.dp))
                Spacer(Modifier.width(14.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    DnaSkeleton(Modifier.width(180.dp).height(14.dp))
                    DnaSkeleton(Modifier.width(110.dp).height(12.dp))
                }
            }
        }
        MixState.Offline -> DnaCard(modifier) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(48.dp).clip(CircleShape).background(DnaChipColor), contentAlignment = Alignment.Center) {
                    Icon(painterResource(R.drawable.offline), contentDescription = null, tint = Color.White, modifier = Modifier.size(24.dp))
                }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.songdna_offline_title), style = socialTextStyle(16, FontWeight.Bold))
                    Text(stringResource(R.string.songdna_offline_body), style = socialTextStyle(13, color = DnaGray))
                }
            }
            DnaPill(stringResource(R.string.songdna_retry), onRetry, Modifier.fillMaxWidth().padding(top = 14.dp), icon = R.drawable.refresh, minHeight = 48.dp)
        }
        is MixState.Ready -> {
            val names = listOfNotNull(info.artistName, mix.result.partner?.title).joinToString(" + ")
            Row(
                modifier
                    .dnaTap(onOpen)
                    .fillMaxWidth()
                    .height(84.dp)
                    .clip(RoundedCornerShape(26.dp))
                    .background(Color(0xFF0D0D0F))
                    .background(Brush.horizontalGradient(listOf(colorA.copy(alpha = 0.32f), colorB.copy(alpha = 0.32f))))
                    .border(1.dp, Color.White.copy(alpha = 0.1f), RoundedCornerShape(26.dp))
                    .padding(start = 8.dp, end = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                DnaHelix(colorA, colorB, Modifier.size(width = 70.dp, height = 84.dp), animate = false, turns = 1.2f, rungs = 7, widthFraction = 0.28f)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.songdna_similar), style = socialTextStyle(12, FontWeight.SemiBold, Color.White.copy(alpha = 0.72f)))
                    Text(names, style = socialTextStyle(17, FontWeight.Bold).copy(letterSpacing = (-0.4).sp), maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                Icon(painterResource(R.drawable.chevron_right_px), contentDescription = null, tint = Color.White, modifier = Modifier.size(24.dp))
            }
        }
    }
}
