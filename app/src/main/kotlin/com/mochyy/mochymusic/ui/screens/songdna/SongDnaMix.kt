// SongDnaMix.kt: "Looks like": the mix of the song's artist with a related artist on YouTube Music, over the double helix (one strand
// per artist, each in its artist's colour). "Change" opens the related artists; the mix can be played or saved as a playlist.
// Also the three quiet states: loading (grey helix), no internet, and a song from the phone (no mix).

package com.mochyy.mochymusic.ui.screens.songdna

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import coil3.compose.AsyncImage
import com.mochyy.mochymusic.LocalDatabase
import com.mochyy.mochymusic.LocalPlayerConnection
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.db.entities.PlaylistEntity
import com.mochyy.mochymusic.db.entities.PlaylistSongMap
import com.mochyy.mochymusic.extensions.toMediaItem
import com.mochyy.mochymusic.playback.queues.ListQueue
import com.mochyy.mochymusic.songdna.MixReason
import com.mochyy.mochymusic.songdna.darkenForWhiteText
import com.mochyy.mochymusic.ui.component.TopToaster
import com.mochyy.mochymusic.ui.screens.social.socialTextStyle
import com.mochyy.mochymusic.module.catalog.ArtistItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDateTime

private val SheetColor = Color(0xFF0B0B0C)
private val RowColor = Color(0xFF161619)
private val SheetGray = Color(0xFF9A9AA0)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SongDnaMixScreen(navController: NavController, songId: String) {
    val database = LocalDatabase.current
    val playerConnection = LocalPlayerConnection.current
    val scope = rememberCoroutineScope()
    val playing = playerConnection?.mediaMetadata?.value
    var partnerIndex by rememberSaveable(songId) { mutableIntStateOf(0) }
    var attempt by remember { mutableIntStateOf(0) }
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var choosing by remember { mutableStateOf(false) }

    val loaded by produceState<DnaLoaded?>(null, songId) { value = loadDnaSong(database, songId, playing) }
    val info = loaded?.info
    val mix by rememberMixState(info, partnerIndex, attempt)
    // while the next related artist loads, the last mix stays on screen and the helix recolours when the new one arrives
    var kept by remember { mutableStateOf<MixResult?>(null) }
    val fresh = (mix as? MixState.Ready)?.result
    LaunchedEffect(fresh) { if (fresh != null) kept = fresh }
    val result = fresh ?: kept
    var slow by remember(partnerIndex, attempt) { mutableStateOf(false) }
    LaunchedEffect(partnerIndex, attempt) {
        slow = false
        delay(8_000)
        slow = true
    }
    val (colorA, colorB) = rememberStrandColors(result)
    val savedText = result?.let { stringResource(R.string.songdna_saved, mixTitle(it)) }

    fun play(start: Int) {
        val r = result ?: return
        if (r.songs.isEmpty()) return
        playerConnection?.playQueue(ListQueue(title = mixTitle(r), items = r.songs.map { it.media.toMediaItem() }, startIndex = start))
    }

    fun save() {
        val r = result ?: return
        if (r.songs.isEmpty()) return
        val title = mixTitle(r)
        scope.launch {
            withContext(Dispatchers.IO) {
                database.transaction {
                    val playlist = PlaylistEntity(name = title, thumbnailUrl = r.seed?.thumbnail, bookmarkedAt = LocalDateTime.now(), isEditable = true)
                    insert(playlist)
                    r.songs.forEach { insert(it.media) }
                    r.songs.forEachIndexed { index, s -> insert(PlaylistSongMap(songId = s.media.id, playlistId = playlist.id, position = index)) }
                }
            }
            TopToaster.show(savedText ?: title)
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black)) {
        val screenHeight = maxHeight
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            when {
                result != null -> {
                    Hero(
                        result = result,
                        colorA = colorA,
                        colorB = colorB,
                        height = screenHeight,
                        canChange = result.related.size > 1,
                        onBack = navController::navigateUp,
                        onChange = { choosing = true },
                        onPlay = { play(0) },
                        onSave = ::save,
                    )
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                        Tabs(tab) { tab = it }
                        if (tab == 0) {
                            if (result.songs.isEmpty()) {
                                Text(stringResource(R.string.songdna_no_mix), style = socialTextStyle(14, color = DnaGray), modifier = Modifier.padding(vertical = 12.dp))
                            }
                            result.songs.forEachIndexed { index, song ->
                                MixRow(song, colorA, colorB, Modifier.dnaRise(index), onClick = { play(index) })
                            }
                        } else {
                            result.related.forEachIndexed { index, artist ->
                                ArtistOption(artist, index, selected = artist.id == result.partner?.id, ring = colorB, modifier = Modifier.dnaRise(index)) { partnerIndex = index }
                            }
                        }
                    }
                }
                info == null || (mix is MixState.Loading && !slow) -> StatePage(navController) { LoadingCard() }
                mix is MixState.None && info != null -> StatePage(navController) { LocalCard(info) }
                else -> StatePage(navController) { OfflineCard { forgetMix(songId); attempt++ } }
            }
            Spacer(Modifier.height(dnaBottomPadding() + 24.dp))
        }
    }

    if (choosing && result != null) {
        ModalBottomSheet(onDismissRequest = { choosing = false }, containerColor = SheetColor, contentColor = Color.White) {
            Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.songdna_change_title), style = socialTextStyle(17, FontWeight.Bold).copy(letterSpacing = (-0.4).sp), modifier = Modifier.padding(bottom = 4.dp))
                result.related.forEachIndexed { index, artist ->
                    ArtistOption(artist, index, selected = artist.id == result.partner?.id, ring = colorB) {
                        partnerIndex = index
                        choosing = false
                    }
                }
                Text(
                    stringResource(R.string.songdna_change_note, result.seed?.title.orEmpty()),
                    style = socialTextStyle(12, color = SheetGray),
                    modifier = Modifier.padding(top = 4.dp, bottom = 12.dp),
                )
            }
        }
    }
}

private fun mixTitle(r: MixResult): String = listOfNotNull(r.seed?.title, r.partner?.title).joinToString(" + ")

/** Washes of the two artist colours, dark enough for white text; the helix in the middle between the two artists. */
@Composable
private fun Hero(
    result: MixResult,
    colorA: Color,
    colorB: Color,
    height: Dp,
    canChange: Boolean,
    onBack: () -> Unit,
    onChange: () -> Unit,
    onPlay: () -> Unit,
    onSave: () -> Unit,
) {
    val washA = dnaColor(darkenForWhiteText(colorA.toArgb() and 0xFFFFFF))
    val washB = dnaColor(darkenForWhiteText(colorB.toArgb() and 0xFFFFFF))
    Column(
        Modifier
            .fillMaxWidth()
            .height(height)
            .drawBehind {
                drawRect(Brush.radialGradient(listOf(washA.copy(alpha = 0.75f), Color.Transparent), center = Offset(size.width * 0.08f, size.height * 0.12f), radius = size.width * 1.1f))
                drawRect(Brush.radialGradient(listOf(washB.copy(alpha = 0.75f), Color.Transparent), center = Offset(size.width * 0.92f, size.height * 0.78f), radius = size.width * 1.1f))
            }
            .padding(horizontal = 16.dp),
    ) {
        DnaTopBar(stringResource(R.string.songdna_mix_title), onBack)
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Avatar(result.seed?.thumbnail, colorA, 84.dp)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.songdna_your_artist), style = socialTextStyle(13, FontWeight.Bold, colorA))
                Text(result.seed?.title.orEmpty(), style = socialTextStyle(22, FontWeight.ExtraBold).copy(letterSpacing = (-0.8).sp), maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
        DnaHelix(colorA, colorB, Modifier.weight(1f).fillMaxWidth().padding(vertical = 6.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            if (canChange) {
                val changeDescription = stringResource(R.string.songdna_change_cd)
                Row(
                    Modifier
                        .dnaTap(onChange)
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(50))
                        .background(Color.White.copy(alpha = 0.14f))
                        .padding(horizontal = 18.dp)
                        .semantics { contentDescription = changeDescription },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(painterResource(R.drawable.refresh), contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.songdna_change), style = socialTextStyle(14, FontWeight.SemiBold))
                }
            }
            Spacer(Modifier.weight(1f))
            Column(horizontalAlignment = Alignment.End) {
                Text(stringResource(R.string.songdna_related_artist), style = socialTextStyle(13, FontWeight.Bold, colorB))
                Text(
                    result.partner?.title.orEmpty(),
                    style = socialTextStyle(22, FontWeight.ExtraBold).copy(letterSpacing = (-0.8).sp, textAlign = TextAlign.End),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(14.dp))
            Avatar(result.partner?.thumbnail, colorB, 84.dp)
        }
        Text(
            mixTitle(result),
            style = socialTextStyle(34, FontWeight.ExtraBold).copy(letterSpacing = (-0.07).em, lineHeight = 34.sp),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 14.dp).dnaRise(0),
        )
        Text(
            stringResource(R.string.songdna_mix_numbers, result.related.size, result.songs.size),
            style = socialTextStyle(13, FontWeight.SemiBold, Color.White.copy(alpha = 0.8f)),
            modifier = Modifier.padding(top = 8.dp),
        )
        Row(Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            DnaPill(stringResource(R.string.songdna_play_mix), onPlay, Modifier.weight(1f), icon = R.drawable.play, enabled = result.songs.isNotEmpty())
            DnaPill(stringResource(R.string.songdna_save), onSave, Modifier.width(122.dp), icon = R.drawable.playlist_add, solid = false, enabled = result.songs.isNotEmpty())
        }
    }
}

/** An artist's picture in a ring of its colour; it pops in with a spring. */
@Composable
private fun Avatar(url: String?, ring: Color, size: Dp) {
    val reduced = dnaReduced()
    val pop = remember { Animatable(if (reduced) 1f else 0.6f) }
    LaunchedEffect(Unit) { if (!reduced) pop.animateTo(1f, spring(dampingRatio = 0.5f, stiffness = Spring.StiffnessMediumLow)) }
    Box(
        Modifier
            .graphicsLayer {
                scaleX = pop.value
                scaleY = pop.value
                alpha = pop.value.coerceIn(0f, 1f)
            }
            .size(size)
            .border(3.dp, ring, CircleShape)
            .padding(5.dp)
            .clip(CircleShape)
            .background(Color(0xFF1C1C1E)),
        contentAlignment = Alignment.Center,
    ) {
        if (url != null) {
            AsyncImage(model = url, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        } else {
            Icon(painterResource(R.drawable.artist), contentDescription = null, tint = DnaGray, modifier = Modifier.size(32.dp))
        }
    }
}

/** Songs | Artists: a white pill slides over a dark track. */
@Composable
private fun Tabs(selected: Int, onSelect: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp).clip(RoundedCornerShape(50)).background(Color(0xFF1C1C1E)).padding(4.dp)) {
        listOf(R.string.songdna_tab_songs, R.string.songdna_tab_artists).forEachIndexed { index, label ->
            val on = index == selected
            Box(
                Modifier
                    .weight(1f)
                    .dnaTap({ onSelect(index) })
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(50))
                    .background(if (on) Color.White else Color.Transparent)
                    .semantics { this.selected = on },
                contentAlignment = Alignment.Center,
            ) {
                Text(stringResource(label), style = socialTextStyle(15, FontWeight.SemiBold, if (on) Color.Black else Color(0xFFB8B8B8)))
            }
        }
    }
}

/** A related artist: picture in a ring, name, how related it is, and a radio mark; the chosen one has a white border. */
@Composable
private fun ArtistOption(artist: ArtistItem, index: Int, selected: Boolean, ring: Color, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    Row(
        modifier
            .dnaTap(onClick)
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clip(shape)
            .background(RowColor)
            .then(if (selected) Modifier.border(1.5.dp, Color.White, shape) else Modifier)
            .semantics { this.selected = selected }
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(36.dp).border(2.dp, if (selected) ring else Color(0xFF3A3A3A), CircleShape).padding(3.dp).clip(CircleShape).background(Color(0xFF1C1C1E)),
        ) {
            AsyncImage(model = artist.thumbnail, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(artist.title, style = socialTextStyle(14, FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                stringResource(
                    when (index) {
                        0 -> R.string.songdna_affinity_1
                        1 -> R.string.songdna_affinity_2
                        2 -> R.string.songdna_affinity_3
                        else -> R.string.songdna_affinity_n
                    },
                ),
                style = socialTextStyle(12, color = SheetGray),
                maxLines = 1,
            )
        }
        Icon(
            painterResource(if (selected) R.drawable.radio_button_checked else R.drawable.radio_button_unchecked),
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier.size(24.dp),
        )
    }
}

@Composable
private fun MixRow(song: MixSong, colorA: Color, colorB: Color, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Row(
        modifier.dnaTap(onClick).fillMaxWidth().heightIn(min = 64.dp).clip(RoundedCornerShape(14.dp)).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AsyncImage(
            model = song.media.thumbnailUrl,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(48.dp).clip(RoundedCornerShape(10.dp)).background(Color(0xFF1C1C1E)),
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(song.media.title, style = socialTextStyle(15, FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(song.media.artists.joinToString { it.name }, style = socialTextStyle(13, color = DnaMuted), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        song.reason?.let { reason ->
            Spacer(Modifier.width(10.dp))
            val color = when (reason) {
                MixReason.SameArtist -> colorA
                MixReason.RelatedArtist -> colorB
                MixReason.SameGenre -> Color(0xFF96969F)
            }
            DnaChip(dnaReasonText(reason), tint = color.copy(alpha = 0.3f))
        }
    }
}

// ---- the quiet states ----

@Composable
private fun StatePage(navController: NavController, content: @Composable () -> Unit) {
    DnaTopBar(stringResource(R.string.songdna_mix_title), onBack = navController::navigateUp)
    Column(Modifier.padding(horizontal = 16.dp).dnaRise(0)) { content() }
}

/** The grey helix breathes while the real one is searched. */
@Composable
private fun LoadingCard() {
    val loadingDescription = stringResource(R.string.songdna_loading_cd)
    DnaCard(Modifier.semantics { contentDescription = loadingDescription }) {
        Text(stringResource(R.string.songdna_loading), style = socialTextStyle(12, FontWeight.SemiBold, DnaMuted))
        DnaHelix(DnaGhostA, DnaGhostB, Modifier.fillMaxWidth().height(180.dp).padding(vertical = 12.dp).dnaBreathe(), turns = 1.6f, rungs = 10, widthFraction = 0.22f)
        Text(
            stringResource(R.string.songdna_searching),
            style = socialTextStyle(14, FontWeight.SemiBold, DnaGray),
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun OfflineCard(onRetry: () -> Unit) {
    DnaCard {
        Text(stringResource(R.string.songdna_no_internet), style = socialTextStyle(12, FontWeight.SemiBold, DnaMuted))
        Spacer(Modifier.height(12.dp))
        Box(Modifier.size(56.dp).clip(CircleShape).background(DnaChipColor), contentAlignment = Alignment.Center) {
            Icon(painterResource(R.drawable.offline), contentDescription = null, tint = Color.White, modifier = Modifier.size(28.dp))
        }
        Text(stringResource(R.string.songdna_offline_title), style = socialTextStyle(19, FontWeight.ExtraBold).copy(letterSpacing = (-0.5).sp), modifier = Modifier.padding(top = 10.dp))
        Text(stringResource(R.string.songdna_offline_body), style = socialTextStyle(13, color = SheetGray), modifier = Modifier.padding(top = 4.dp, bottom = 14.dp))
        DnaPill(stringResource(R.string.songdna_retry), onRetry, Modifier.fillMaxWidth(), icon = R.drawable.refresh, minHeight = 48.dp)
    }
}

/** A song from the phone: no YouTube Music page, so no mix; your story with it is still kept. */
@Composable
private fun LocalCard(info: DnaSongInfo) {
    DnaCard {
        Text(stringResource(R.string.songdna_local_label), style = socialTextStyle(12, FontWeight.SemiBold, DnaMuted))
        Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            AsyncImage(
                model = info.thumbnail,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(64.dp).clip(RoundedCornerShape(16.dp)).background(Color(0xFF1C1C1E)),
            )
            Spacer(Modifier.width(14.dp))
            Column {
                Text(info.title, style = socialTextStyle(19, FontWeight.Bold).copy(letterSpacing = (-0.5).sp), maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(stringResource(R.string.songdna_local_file), style = socialTextStyle(13, color = SheetGray))
            }
        }
        Text(stringResource(R.string.songdna_local_body), style = socialTextStyle(13, color = DnaGray), modifier = Modifier.padding(top = 14.dp))
    }
}
