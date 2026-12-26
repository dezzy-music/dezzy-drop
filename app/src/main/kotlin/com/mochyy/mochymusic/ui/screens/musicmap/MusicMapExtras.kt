// MusicMapExtras.kt: "Travel" (one song per country, stop after stop) and "Today you sound like" (the country whose
// top 50 holds most of your week). Both use the real charts the map already loads; nothing here is invented data.

package com.mochyy.mochymusic.ui.screens.musicmap

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.media3.common.MediaItem
import com.mochyy.mochymusic.LocalPlayerConnection
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.ui.player.share.item.ItemShare
import com.mochyy.mochymusic.ui.player.share.item.ShareItem
import com.mochyy.mochymusic.ui.player.share.item.ShareKind
import com.mochyy.mochymusic.ui.player.share.item.ShareRow
import com.mochyy.mochymusic.extensions.toMediaItem
import com.mochyy.mochymusic.models.MediaMetadata
import com.mochyy.mochymusic.musicmap.ChartSongMatcher
import com.mochyy.mochymusic.musicmap.Country
import com.mochyy.mochymusic.musicmap.MapChartEntry
import com.mochyy.mochymusic.musicmap.UnifiedChartMatch
import com.mochyy.mochymusic.playback.PlayerConnection
import com.mochyy.mochymusic.playback.queues.ListQueue
import com.mochyy.mochymusic.ui.component.SkeletonMark
import com.mochyy.mochymusic.ui.screens.experiences.ExperienceSurface
import com.mochyy.mochymusic.ui.theme.InterFontFamily
import com.mochyy.mochymusic.ui.theme.LocalAppPalette
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

/** The playable items of chart entries (entries whose YouTube id cannot be found are left out). */
internal suspend fun resolveChartItems(context: Context, songs: List<MapChartEntry>): List<MediaItem> = withContext(Dispatchers.IO) {
    val limit = Semaphore(5)
    songs.map { entry ->
        async {
            limit.withPermit {
                val id = entry.youtubeVideoId ?: ChartSongMatcher.resolveVideoId(context, entry.artist, entry.title) ?: return@withPermit null
                MediaMetadata(
                    id = id, title = entry.title,
                    artists = listOf(MediaMetadata.Artist(id = null, name = entry.artist)),
                    duration = -1,
                    thumbnailUrl = entry.artworkUrl.ifBlank { "https://i.ytimg.com/vi/$id/hqdefault.jpg" },
                ).toMediaItem()
            }
        }
    }.awaitAll().filterNotNull()
}

/** Plays the number 1 of a country and remembers which one, so the cards know when to show the pause. */
internal class MapSound(private val context: Context, private val scope: CoroutineScope, private val player: PlayerConnection?) {
    var busy by mutableStateOf(false)
        private set
    var failed by mutableStateOf(false)
        private set
    private var country by mutableStateOf<String?>(null)
    private var songId by mutableStateOf<String?>(null)
    var nowId by mutableStateOf<String?>(null)
    var sounding by mutableStateOf(false)
    private var job: Job? = null

    /** True while the song that sounds was started from the map. */
    val following: Boolean get() = sounding && songId != null && songId == nowId

    fun isPlaying(chart: GlobeChart) = country == chart.country.code && following

    fun toggle(chart: GlobeChart) {
        if (country == chart.country.code && songId != null && songId == nowId) player?.togglePlayPause() else play(chart)
    }

    fun play(chart: GlobeChart) {
        val connection = player ?: return
        if (isPlaying(chart)) return
        job?.cancel()
        busy = true
        failed = false
        job = scope.launch {
            val items = resolveChartItems(context, listOf(chart.entry))
            if (items.isEmpty()) failed = true
            else {
                country = chart.country.code
                songId = items.first().mediaId
                connection.playQueue(ListQueue(title = chart.country.name, items = items, disableShuffle = true))
            }
            busy = false
        }
    }
}

@Composable
internal fun rememberMapSound(): MapSound {
    val context = LocalContext.current
    val player = LocalPlayerConnection.current
    val scope = rememberCoroutineScope()
    val sound = remember(player) { MapSound(context, scope, player) }
    LaunchedEffect(player) {
        if (player == null) return@LaunchedEffect
        launch { player.isPlaying.collect { sound.sounding = it } }
        player.mediaMetadata.collect { sound.nowId = it?.id }
    }
    return sound
}

/** Travel: each stop turns the globe to a country and plays its number 1. */
@Composable
internal fun BoxScope.MapTravel(route: List<GlobeChart>, index: Int, sound: MapSound, bottomInset: Dp, onNext: () -> Unit) {
    val palette = LocalAppPalette.current
    val stop = route.getOrNull(index) ?: return
    val step = stringResource(R.string.mapx_stop_of, index + 1, route.size)
    val next = route.getOrNull(index + 1)?.let { ". " + stringResource(R.string.map3_next_country, it.country.name) }.orEmpty()
    Column(
        Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = bottomInset + 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        MapHeadline(stringResource(R.string.mapx_now_in, stop.country.name), 46)
        MapText(if (sound.failed) stringResource(R.string.mapx_stop_failed) else step + next, size = 16, color = palette.secondary)
        ExperienceSurface(Modifier.fillMaxWidth().padding(top = 14.dp), shape = CircleShape, surface = palette.chip) {
            Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                MapCover(stop.entry.artworkUrl, 52, 26)
                Column(Modifier.weight(1f)) {
                    MapText(stop.entry.title, size = 16, bold = true, maxLines = 1)
                    MapText(stop.entry.artist, size = 13, color = palette.secondary, maxLines = 1)
                }
                if (sound.busy) SkeletonMark(modifier = Modifier.padding(12.dp).size(24.dp), color = palette.primary)
                else IconButton({ sound.toggle(stop) }) {
                    val playing = sound.isPlaying(stop)
                    Icon(painterResource(if (playing) R.drawable.pause else R.drawable.play), stringResource(if (playing) R.string.pause else R.string.play), tint = palette.primary)
                }
                IconButton(onNext) {
                    Icon(painterResource(R.drawable.skip_next), stringResource(R.string.mapx_next_stop), tint = palette.primary)
                }
            }
        }
    }
}

/** "Today you sound like": the country whose top 50 has most of your week, with a play and a share button. */
@Composable
internal fun BoxScope.MapSoundsLike(country: Country?, songs: List<UnifiedChartMatch>, mine: Int, loading: Boolean, bottomInset: Dp) {
    val palette = LocalAppPalette.current
    val context = LocalContext.current
    val player = LocalPlayerConnection.current
    val scope = rememberCoroutineScope()
    var busy by remember(country) { mutableStateOf(false) }
    val title = if (country == null) stringResource(R.string.map3_your_music) else stringResource(R.string.mapx_sound_like, country.name)
    val detail = if (country == null) stringResource(if (loading) R.string.mapv2_checking_music else R.string.mapv2_no_matches)
    else stringResource(R.string.mapx_sound_detail, songs.size, country.name, mine)
    Column(
        Modifier.align(Alignment.TopStart).fillMaxWidth().statusBarsPadding().padding(top = 70.dp, start = 20.dp, end = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            title, color = palette.primary, fontFamily = InterFontFamily, fontWeight = FontWeight.ExtraBold,
            fontSize = if (title.length > 30) 34.sp else 44.sp, lineHeight = if (title.length > 30) 37.sp else 46.sp, letterSpacing = (-0.04).em,
        )
        MapText(detail, size = 16, color = palette.secondary)
    }
    if (country == null) return
    Row(
        Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = bottomInset + 16.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        MapPill(stringResource(if (busy) R.string.mapv2_preparing else R.string.mapx_play_these, songs.size), true, Modifier.weight(1.3f)) {
            if (busy || player == null) return@MapPill
            busy = true
            scope.launch {
                val items = resolveChartItems(context, songs.map { it.entry })
                if (items.isNotEmpty()) player.playQueue(ListQueue(title = country.name, items = items, disableShuffle = true))
                busy = false
            }
        }
        MapPill(stringResource(R.string.mapx_share), false, Modifier.weight(1f)) {
            ItemShare.open(
                ShareItem(
                    kind = ShareKind.MUSIC_MAP,
                    title = title,
                    subtitle = detail,
                    imageUrl = songs.firstOrNull()?.entry?.artworkUrl?.ifBlank { null },
                    rows = songs.take(5).map { ShareRow(it.entry.title, it.entry.artist) },
                    open = mapOf("c" to country.code),
                    countryCode = country.code.takeIf { it.length == 2 && it != "ZZ" },
                    text = "$title\n$detail",
                ),
            )
        }
    }
}
