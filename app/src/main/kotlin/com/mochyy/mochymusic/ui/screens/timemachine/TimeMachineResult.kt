// TimeMachineResult.kt: the result for a month or a year: totals, play / shuffle / save as playlist, and the songs and artists of that time.

package com.mochyy.mochymusic.ui.screens.timemachine

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.media3.common.MediaItem
import coil3.compose.AsyncImage
import com.mochyy.mochymusic.LocalDatabase
import com.mochyy.mochymusic.LocalPlayerConnection
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.db.MusicDatabase
import com.mochyy.mochymusic.db.entities.PlaylistEntity
import com.mochyy.mochymusic.db.entities.PlaylistSongMap
import com.mochyy.mochymusic.extensions.toMediaItem
import com.mochyy.mochymusic.models.MediaMetadata
import com.mochyy.mochymusic.playback.queues.ListQueue
import com.mochyy.mochymusic.timemachine.TimeMachineRules
import com.mochyy.mochymusic.ui.component.TopToaster
import com.mochyy.mochymusic.ui.component.viaje.Viaje3d
import com.mochyy.mochymusic.ui.component.viaje.Viaje3dState
import com.mochyy.mochymusic.ui.component.viaje.ViajeLook
import com.mochyy.mochymusic.ui.component.viaje.ViajePhase
import com.mochyy.mochymusic.ui.screens.recap.ListeningStats
import com.mochyy.mochymusic.ui.screens.recap.RecapArtist
import com.mochyy.mochymusic.ui.screens.recap.RecapSong
import com.mochyy.mochymusic.ui.screens.recap.StatsRange
import com.mochyy.mochymusic.ui.screens.social.SocialButton
import com.mochyy.mochymusic.ui.screens.social.SocialColors
import com.mochyy.mochymusic.ui.screens.social.SocialIconButton
import com.mochyy.mochymusic.ui.screens.social.socialTextStyle
import com.mochyy.mochymusic.ui.screens.songdna.DnaBackdrop
import com.mochyy.mochymusic.ui.screens.songdna.DnaPill
import com.mochyy.mochymusic.ui.screens.songdna.dnaBottomPadding
import com.mochyy.mochymusic.ui.screens.songdna.dnaColor
import com.mochyy.mochymusic.ui.screens.songdna.dnaRise
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.temporal.WeekFields
import java.util.Locale
import org.json.JSONArray
import org.json.JSONObject

/** The songs as queue items, in the order of [ids]; ones that are no longer in the library are left out. */
internal suspend fun mediaItemsFor(database: MusicDatabase, ids: List<String>): List<MediaItem> = withContext(Dispatchers.IO) {
    val byId = database.getSongsByIds(ids).associateBy { it.id }
    ids.mapNotNull { byId[it]?.toMediaItem() }
}

/** A new local playlist [name] with [songIds] in order. [newSongs] are songs that are not in the library yet and are added first. */
internal suspend fun saveAsPlaylist(
    database: MusicDatabase,
    name: String,
    songIds: List<String>,
    newSongs: List<MediaMetadata> = emptyList(),
): Boolean = withContext(Dispatchers.IO) {
    runCatching {
        val playlist = PlaylistEntity(name = name, bookmarkedAt = LocalDateTime.now(), isEditable = true)
        database.withTransaction {
            newSongs.forEach { insert(it) }
            insert(playlist)
            songIds.forEachIndexed { index, id -> insert(PlaylistSongMap(songId = id, playlistId = playlist.id, position = index)) }
        }
    }.isSuccess
}

@Composable
internal fun TimeMachineResultView(
    stats: ListeningStats,
    tone: Int,
    onBack: () -> Unit,
    onShare: () -> Unit,
    timeline: TimeMachineRules.Timeline? = null,
    viaje: Viaje3dState? = null,
    reduced: Boolean = false,
) {
    val tint = dnaColor(tone)
    val database = LocalDatabase.current
    val playerConnection = LocalPlayerConnection.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val title = periodTitle(stats.range)
    val playlistName = if (stats.range.kind == StatsRange.Kind.Year) {
        stringResource(R.string.timemachine_playlist_year, stats.range.year)
    } else {
        stringResource(R.string.timemachine_playlist_month, monthName(stats.range.month), stats.range.year)
    }
    val nothing = stringResource(R.string.timemachine_nothing_to_play)
    val savedText = stringResource(R.string.timemachine_saved, playlistName)
    val saveFailed = stringResource(R.string.timemachine_save_failed)

    fun play(songs: List<RecapSong>, startId: String? = null, shuffle: Boolean = false) {
        scope.launch {
            val items = mediaItemsFor(database, songs.map { it.id })
            if (items.isEmpty()) {
                TopToaster.error(nothing)
                return@launch
            }
            val queue = if (shuffle) items.shuffled() else items
            val start = if (startId == null || shuffle) 0 else queue.indexOfFirst { it.mediaId == startId }.coerceAtLeast(0)
            playerConnection?.playQueue(ListQueue(title = title, items = queue, startIndex = start))
        }
    }

    fun save() {
        scope.launch {
            if (saveAsPlaylist(database, playlistName, stats.topSongs.map { it.id })) TopToaster.show(savedText) else TopToaster.error(saveFailed)
        }
    }

    val topPlays = stats.topSongs.maxOfOrNull { it.plays }?.coerceAtLeast(1) ?: 1
    Box(Modifier.fillMaxSize()) {
    DnaBackdrop(tone)
    LazyColumn(Modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = dnaBottomPadding() + 24.dp)) {
        item(key = "bar") {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = tmTopInset() + 8.dp, bottom = 8.dp),
            ) {
                SocialIconButton(R.drawable.arrow_back, stringResource(R.string.timemachine_back), onBack)
                Spacer(Modifier.weight(1f))
                SocialIconButton(R.drawable.share, stringResource(R.string.timemachine_share), onShare)
            }
        }
        item(key = "head") {
            val isYear = stats.range.kind == StatsRange.Kind.Year
            Column {
            Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp).dnaRise(0), verticalAlignment = Alignment.Bottom) {
                Column(Modifier.weight(1f).semantics(mergeDescendants = true) {}) {
                    Text(stringResource(R.string.timemachine_result_label), style = socialTextStyle(13, FontWeight.SemiBold, tint))
                    if (isYear) {
                        Text(stats.range.year.toString(), style = tmGiantLines(60), maxLines = 1, softWrap = false)
                    } else {
                        Text(monthName(stats.range.month).cap(), style = tmGiantLines(60), maxLines = 1, softWrap = false)
                        Text(stats.range.year.toString(), style = tmGiantLines(60, Color.White.copy(alpha = 0.6f)), maxLines = 1)
                    }
                }
                AsyncImage(
                    model = stats.topSongs.firstOrNull()?.thumbnailUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(104.dp).clip(RoundedCornerShape(26.dp)).background(SocialColors.Field),
                )
            }
            Text(
                stringResource(
                    R.string.timemachine_totals,
                    pluralStringResource(R.plurals.timemachine_plays, stats.plays, stats.plays),
                    stringResource(
                        R.string.timemachine_totals,
                        durationText(stats.totalMs),
                        stringResource(R.string.timemachine_artists_total, stats.artistCount),
                    ),
                ),
                style = socialTextStyle(14, FontWeight.SemiBold),
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp),
            )
            }
        }
        // a month shows its days as 3D towers (the `mes` scene); a year, or a 3D that failed, shows nothing here as before
        if (viaje != null && timeline != null && stats.range.kind == StatsRange.Kind.Month && viaje.phase != ViajePhase.Failed) {
            item(key = "calendar") {
                val range = stats.range
                val ready = viaje.phase == ViajePhase.Ready
                val cover = stats.topSongs.firstOrNull()
                androidx.compose.runtime.LaunchedEffect(ready, range, cover?.id) {
                    if (!ready) return@LaunchedEffect
                    val ms = timeline.dayMs(range.year, range.month)
                    val top = ms.maxOrNull()?.coerceAtLeast(1L) ?: 1L
                    val first = LocalDate.of(range.year, range.month, 1).dayOfWeek.value
                    val offset = (first - WeekFields.of(Locale.getDefault()).firstDayOfWeek.value + 7) % 7
                    val data = JSONObject().put("dias", JSONArray(ms.map { it.toDouble() / top })).put("o", offset)
                    if (cover?.thumbnailUrl != null) {
                        viaje.covers[cover.id] = cover.thumbnailUrl
                        viaje.call("cancion(${JSONObject.quote(cover.id)})")
                        data.put("n", cover.id)
                    }
                    viaje.call("va('mes',$data)")
                }
                Viaje3d("epocas", viaje, ViajeLook.Dark, reduced, Modifier.fillMaxWidth().height(260.dp))
            }
        }
        item(key = "buttons") {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 12.dp).dnaRise(1),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                DnaPill(
                    text = stringResource(R.string.timemachine_play_list),
                    onClick = { play(stats.topSongs) },
                    icon = R.drawable.play,
                    modifier = Modifier.weight(1f),
                )
                SocialIconButton(R.drawable.shuffle, stringResource(R.string.timemachine_shuffle), { play(stats.topSongs, shuffle = true) })
                SocialIconButton(R.drawable.playlist_add, stringResource(R.string.timemachine_save_playlist), ::save)
            }
        }
        item(key = "tabs") {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp).clip(RoundedCornerShape(28.dp)).background(SocialColors.Glass).padding(4.dp),
            ) {
                Tab(stringResource(R.string.timemachine_tab_songs), tab == 0, { tab = 0 }, Modifier.weight(1f))
                Tab(stringResource(R.string.timemachine_tab_artists), tab == 1, { tab = 1 }, Modifier.weight(1f))
            }
        }
        if (tab == 0) {
            itemsIndexed(stats.topSongs, key = { _, song -> "song_${song.id}" }) { index, song ->
                SongRow(index + 1, song, song.plays.toFloat() / topPlays, tint) { play(stats.topSongs, song.id) }
            }
        } else {
            val artists = stats.topArtists
            val top = artists.firstOrNull()
            if (top != null) {
                item(key = "top_artist") {
                    val songs = songsOf(stats, top)
                    Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(SocialColors.Glass).padding(16.dp).semantics(mergeDescendants = true) {},
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            AsyncImage(
                                model = top.thumbnailUrl,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.size(84.dp).clip(CircleShape).background(SocialColors.Field),
                            )
                            Spacer(Modifier.width(14.dp))
                            Column {
                                Text(
                                    stringResource(
                                        if (stats.range.kind == StatsRange.Kind.Year) R.string.timemachine_artist_top_year else R.string.timemachine_artist_top_month,
                                    ),
                                    style = socialTextStyle(13, FontWeight.SemiBold, SocialColors.Peach),
                                )
                                Text(top.name, style = socialTextStyle(22, FontWeight.ExtraBold), maxLines = 2, overflow = TextOverflow.Ellipsis)
                                Text(
                                    stringResource(
                                        R.string.timemachine_totals,
                                        durationText(top.playTimeMs),
                                        pluralStringResource(R.plurals.timemachine_plays, top.plays, top.plays),
                                    ),
                                    style = socialTextStyle(14, color = SocialColors.Soft),
                                )
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                        SocialButton(
                            text = stringResource(R.string.timemachine_play_artist),
                            onClick = { play(songs) },
                            icon = R.drawable.play,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
                itemsIndexed(artists.drop(1), key = { _, a -> "artist_${a.id}_${a.name}" }) { index, artist ->
                    ArtistRow(index + 2, artist, artist.playTimeMs.toFloat() / top.playTimeMs.coerceAtLeast(1L), tint) { play(songsOf(stats, artist)) }
                }
            }
        }
    }
    }
}

/** The songs of [artist] that are in the period's ranking; falls back to the artist's most played one. */
private fun songsOf(stats: ListeningStats, artist: RecapArtist): List<RecapSong> {
    val key = artist.name.trim().lowercase()
    val own = stats.topSongs.filter { song -> song.artistName.split(",").any { it.trim().lowercase() == key } }
    return own.ifEmpty { listOfNotNull(artist.topSong) }
}

@Composable
private fun Tab(label: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(if (selected) Color.White else Color.Transparent)
            .clickable(role = Role.Tab, onClick = onClick),
    ) {
        Text(label, style = socialTextStyle(15, FontWeight.SemiBold, if (selected) Color.Black else SocialColors.Soft))
    }
}

@Composable
private fun SongRow(rank: Int, song: RecapSong, fraction: Float, tint: Color, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 24.dp, vertical = 6.dp),
    ) {
        Text(rank.toString(), style = socialTextStyle(16, FontWeight.ExtraBold, tint), modifier = Modifier.width(32.dp))
        AsyncImage(
            model = song.thumbnailUrl,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(52.dp).clip(RoundedCornerShape(14.dp)).background(SocialColors.Field),
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(song.title, style = socialTextStyle(16, FontWeight.Bold), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(song.artistName, style = socialTextStyle(14, color = SocialColors.Soft), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Box(Modifier.padding(top = 6.dp).fillMaxWidth().height(4.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.14f))) {
                Box(Modifier.fillMaxWidth(fraction.coerceIn(0.03f, 1f)).height(4.dp).clip(CircleShape).background(tint))
            }
        }
        Spacer(Modifier.width(8.dp))
        Text(pluralStringResource(R.plurals.timemachine_times, song.plays, song.plays), style = socialTextStyle(13, color = SocialColors.Soft))
    }
}

@Composable
private fun ArtistRow(rank: Int, artist: RecapArtist, fraction: Float, tint: Color, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 6.dp),
    ) {
        Text(rank.toString(), style = socialTextStyle(16, FontWeight.ExtraBold, SocialColors.Soft), modifier = Modifier.width(32.dp))
        AsyncImage(
            model = artist.thumbnailUrl,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(52.dp).clip(CircleShape).background(SocialColors.Field),
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(artist.name, style = socialTextStyle(16, FontWeight.Bold), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(durationText(artist.playTimeMs), style = socialTextStyle(14, color = SocialColors.Soft))
            Box(Modifier.padding(top = 6.dp).fillMaxWidth().height(4.dp).clip(CircleShape).background(SocialColors.Glass)) {
                Box(Modifier.fillMaxWidth(fraction.coerceIn(0.02f, 1f)).height(4.dp).clip(CircleShape).background(tint))
            }
        }
    }
}
