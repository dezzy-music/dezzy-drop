// TimeMachineHits.kt: the screen for a moment with no music of yours: the year in grey, why there is nothing, a way to the first month
// that has music, and the hits of that year (a search on YouTube Music for "hits <year>") with play and save as playlist.

package com.mochyy.mochymusic.ui.screens.timemachine

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.mochyy.mochymusic.LocalDatabase
import com.mochyy.mochymusic.LocalPlayerConnection
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.extensions.toMediaItem
import com.mochyy.mochymusic.models.toMediaMetadata
import com.mochyy.mochymusic.playback.queues.ListQueue
import com.mochyy.mochymusic.timemachine.TimeMachineRules
import com.mochyy.mochymusic.ui.component.TopToaster
import com.mochyy.mochymusic.ui.component.viaje.ViajeBone
import com.mochyy.mochymusic.ui.component.viaje.ViajePill
import com.mochyy.mochymusic.ui.theme.LocalAppPalette
import com.mochyy.mochymusic.ui.screens.social.SocialColors
import com.mochyy.mochymusic.ui.screens.social.SocialIconButton
import com.mochyy.mochymusic.ui.screens.social.socialTextStyle
import com.mochyy.mochymusic.ui.screens.songdna.DnaBackdrop
import com.mochyy.mochymusic.ui.screens.songdna.DnaPill
import com.mochyy.mochymusic.ui.screens.songdna.dnaBottomPadding
import com.mochyy.mochymusic.ui.screens.songdna.dnaRise
import com.mochyy.mochymusic.ui.screens.songdna.dnaTap
import com.mochyy.mochymusic.backend.CatalogBackend
import com.mochyy.mochymusic.module.catalog.SearchFilter
import com.mochyy.mochymusic.module.catalog.SongItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * @param message why there is nothing here (before the first play, a quiet month or nothing saved at all)
 * @param goToLabel "Go to February 2025" or null when nothing was ever played
 * @param query what is searched (the hits of [year] when null); [listTitle] names the list, [headline] and [subtitle] replace the year at the
 *   top (the era picker uses them for dates like "1400 BC") and then the "no music of yours" card is left out
 */
@Composable
internal fun TimeMachineEmptyView(
    year: Int,
    message: String,
    goToLabel: String?,
    onGoTo: () -> Unit,
    onBack: () -> Unit,
    query: String? = null,
    listTitle: String? = null,
    headline: String? = null,
    subtitle: String? = null,
) {
    val database = LocalDatabase.current
    val playerConnection = LocalPlayerConnection.current
    val scope = rememberCoroutineScope()
    var attempt by remember { mutableIntStateOf(0) }
    var songs by remember { mutableStateOf<List<SongItem>?>(null) }
    var failed by remember { mutableStateOf(false) }
    val title = listTitle ?: stringResource(R.string.timemachine_playlist_hits, year)
    val savedText = stringResource(R.string.timemachine_saved, title)
    val saveFailed = stringResource(R.string.timemachine_save_failed)
    val playLabel = stringResource(R.string.timemachine_play_list)
    val grey = Color(0xFF6A6A70)
    // the list follows the theme (light, dark, over a wallpaper)
    val palette = LocalAppPalette.current
    val ink = palette.primary
    val soft = palette.secondary

    LaunchedEffect(year, query, attempt) {
        songs = null
        failed = false
        val found = withContext(Dispatchers.IO) {
            CatalogBackend.search(query ?: TimeMachineRules.hitsQuery(year), SearchFilter.FILTER_SONG)
                .getOrNull()?.items?.filterIsInstance<SongItem>()?.distinctBy { it.id }
        }
        if (found.isNullOrEmpty()) failed = true else songs = found
    }

    fun play(list: List<SongItem>, start: Int = 0) {
        playerConnection?.playQueue(ListQueue(title = title, items = list.map { it.toMediaItem() }, startIndex = start))
    }

    Box(Modifier.fillMaxSize()) {
        if (palette.isDark) DnaBackdrop(null)
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = dnaBottomPadding() + 24.dp)) {
            item(key = "bar") {
                Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = tmTopInset() + 8.dp, bottom = 8.dp)) {
                    SocialIconButton(R.drawable.arrow_back, stringResource(R.string.timemachine_back), onBack)
                }
            }
            item(key = "head") {
                Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 4.dp).dnaRise(0), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(subtitle ?: eraLine(year), style = socialTextStyle(13, FontWeight.Bold, TmGrey), modifier = Modifier.semantics { heading() })
                        Text(headline ?: year.toString(), style = tmGiantLines(if (headline != null) 52 else 84, grey), maxLines = 1)
                    }
                    if (headline == null) TimeMachineDevice(TimeMachineRules.eraFor(year), TmGrey, Modifier.size(96.dp), glow = 0.25f)
                }
            }
            if (headline == null) item(key = "info") {
                Column(
                    Modifier
                        .padding(horizontal = 24.dp, vertical = 16.dp)
                        .fillMaxWidth()
                        .dnaRise(1)
                        .clip(RoundedCornerShape(22.dp))
                        .background(ink.copy(alpha = 0.08f))
                        .padding(16.dp),
                ) {
                    Row(verticalAlignment = Alignment.Top) {
                        Icon(painterResource(R.drawable.info), contentDescription = null, tint = ink, modifier = Modifier.size(22.dp))
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text(stringResource(R.string.timemachine_empty_title), style = socialTextStyle(16, FontWeight.Bold, ink))
                            Text(message, style = socialTextStyle(13, color = ink.copy(alpha = 0.8f)), modifier = Modifier.padding(top = 4.dp))
                        }
                    }
                    if (goToLabel != null) {
                        DnaPill(
                            text = goToLabel,
                            onClick = onGoTo,
                            icon = R.drawable.history,
                            solid = false,
                            modifier = Modifier.padding(top = 14.dp).fillMaxWidth(),
                        )
                    }
                }
            }
            item(key = "hits_head") {
                Column(Modifier.padding(horizontal = 24.dp).dnaRise(2)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(title, style = tmGiantLines(30, ink), modifier = Modifier.weight(1f).semantics { heading() })
                        val list = songs
                        if (list != null) {
                            Box(
                                Modifier
                                    .size(48.dp)
                                    .dnaTap({ play(list) })
                                    .clip(CircleShape)
                                    .background(palette.pillActiveBg)
                                    .semantics { contentDescription = playLabel },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(painterResource(R.drawable.play), contentDescription = null, tint = palette.pillActiveText, modifier = Modifier.size(24.dp))
                            }
                            Spacer(Modifier.width(8.dp))
                            SocialIconButton(
                                R.drawable.playlist_add,
                                stringResource(R.string.timemachine_save_list),
                                {
                                    scope.launch {
                                        val ok = saveAsPlaylist(database, title, list.map { it.id }, list.map { it.toMediaMetadata() })
                                        if (ok) TopToaster.show(savedText) else TopToaster.error(saveFailed)
                                    }
                                },
                            )
                        }
                    }
                    Box(
                        Modifier.padding(top = 8.dp, bottom = 8.dp).heightIn(min = 40.dp).clip(RoundedCornerShape(50)).background(ink.copy(alpha = 0.12f)).padding(horizontal = 14.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(stringResource(R.string.timemachine_hits_source), style = socialTextStyle(13, FontWeight.SemiBold, ink), maxLines = 1)
                    }
                }
            }
            val list = songs
            when {
                failed ->
                    item(key = "failed") {
                        Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(stringResource(R.string.timemachine_hits_error), style = socialTextStyle(16, color = soft), textAlign = TextAlign.Center)
                            Spacer(Modifier.height(16.dp))
                            ViajePill(stringResource(R.string.timemachine_retry), { attempt++ }, main = true)
                        }
                    }
                list == null ->
                    items(5, key = { "skeleton_$it" }) {
                        Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = 24.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            ViajeBone(Modifier.size(52.dp))
                            Spacer(Modifier.width(12.dp))
                            Column {
                                ViajeBone(Modifier.size(width = 160.dp, height = 16.dp))
                                Spacer(Modifier.height(6.dp))
                                ViajeBone(Modifier.size(width = 100.dp, height = 14.dp))
                            }
                        }
                    }
                else ->
                    itemsIndexed(list, key = { _, song -> song.id }) { index, song ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 64.dp)
                                .clickable(role = Role.Button) { play(list, index) }
                                .padding(horizontal = 24.dp, vertical = 6.dp),
                        ) {
                            Text((index + 1).toString(), style = socialTextStyle(16, FontWeight.ExtraBold, soft), modifier = Modifier.width(32.dp))
                            AsyncImage(
                                model = song.thumbnail,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.size(52.dp).clip(RoundedCornerShape(14.dp)).background(SocialColors.Field),
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(song.title, style = socialTextStyle(16, FontWeight.Bold, ink), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    song.artists.joinToString { it.name },
                                    style = socialTextStyle(14, color = soft),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
            }
        }
    }
}
