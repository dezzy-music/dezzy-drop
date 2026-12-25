// FirmaSearchBrowse.kt
// Encargo 72, part B: the Search page with nothing typed, in the Firma face. Radio, Your mixes (official YouTube Music
// mixes), For you (bento) and Moods (two rows of pills). Every colour comes from the active palette (MaterialTheme.colorScheme).

package com.mochyy.mochymusic.ui.screens.search

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import coil3.compose.AsyncImage
import com.mochyy.mochymusic.LocalPlayerConnection
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.module.catalog.BrowseResult
import com.mochyy.mochymusic.module.catalog.PlaylistItem
import com.mochyy.mochymusic.radio.RadioBrowser
import com.mochyy.mochymusic.radio.RadioCatalogCursor
import com.mochyy.mochymusic.radio.RadioStation
import com.mochyy.mochymusic.radio.RadioStore
import com.mochyy.mochymusic.ui.theme.CircleShape
import com.mochyy.mochymusic.ui.theme.RoundedCornerShape
import kotlinx.coroutines.CancellationException

internal val FirmaMargin = 20.dp
private val FirmaGap = 12.dp
// read each time: the shape follows the square-corners look setting
private val FirmaCardShape get() = RoundedCornerShape(28.dp)

/** "Radio" (live stations) and "Your mixes" (the official YouTube Music mixes), replacing the old Radio grid and "Mix of X" cards */
internal fun LazyListScope.firmaRadioAndMixItems(
    navController: NavController,
    mixes: List<BrowseResult.Item>,
    onPreviewMix: (PlaylistItem) -> Unit,
    onPlayMix: (PlaylistItem) -> Unit,
) {
    item(key = "firma_radio") { FirmaRadioSection(navController) }
    val official = mixes.flatMap { it.items.filterIsInstance<PlaylistItem>() }.distinctBy { it.id }
    if (official.isNotEmpty()) {
        item(key = "firma_mixes") {
            Column(Modifier.padding(bottom = 24.dp)) {
                FirmaSectionTitle(stringResource(R.string.search_your_mixes), stringResource(R.string.usearch_mixes_sub))
                LazyRow(
                    contentPadding = PaddingValues(horizontal = FirmaMargin),
                    horizontalArrangement = Arrangement.spacedBy(FirmaGap),
                ) {
                    items(official, key = { it.id }) { mix ->
                        FirmaMixTile(mix, onClick = { onPreviewMix(mix) }, onPlay = { onPlayMix(mix) })
                    }
                }
            }
        }
    }
}

@Composable
internal fun FirmaSectionTitle(title: String, subtitle: String?, onSeeAll: (() -> Unit)? = null) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = FirmaMargin).padding(top = 8.dp, bottom = 12.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge.copy(fontSize = 22.sp, fontWeight = FontWeight.Normal),
                color = scheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle != null) {
                Text(text = subtitle, fontSize = 12.sp, color = scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (onSeeAll != null) {
            Text(
                text = stringResource(R.string.usearch_see_all),
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                color = scheme.primary,
                modifier = Modifier.clip(CircleShape).clickable(onClick = onSeeAll).padding(horizontal = 8.dp, vertical = 4.dp),
            )
        }
    }
}

// ---------- Radio ----------

@Composable
private fun FirmaRadioSection(navController: NavController) {
    val pref = rememberRadioCountryPref()
    // the most listened live stations of the preferred country (RadioBrowser orders them by clickcount)
    val stations by produceState<List<RadioStation>>(emptyList(), pref.selected) {
        value = try {
            RadioBrowser.stationsPage(pref.selected, "", null, null, RadioCatalogCursor()).stations.take(12)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }
    }
    if (stations.isEmpty()) return
    val context = androidx.compose.ui.platform.LocalContext.current
    val player = LocalPlayerConnection.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val current by RadioStore.station.collectAsState()
    val track by RadioStore.track.collectAsState()
    val isPlaying = player?.isPlaying?.collectAsState()?.value == true
    Column(Modifier.padding(bottom = 24.dp)) {
        FirmaSectionTitle(
            title = stringResource(R.string.search_radio),
            subtitle = stringResource(R.string.usearch_radio_sub),
            onSeeAll = { navController.navigate("radio") { launchSingleTop = true } },
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = FirmaMargin),
            horizontalArrangement = Arrangement.spacedBy(FirmaGap),
        ) {
            items(stations, key = { it.id }) { station ->
                val now = if (current?.id == station.id) track else null
                FirmaRadioCard(
                    station = station,
                    nowPlaying = now?.let { listOf(it.artist, it.title).filter(String::isNotBlank).joinToString(" \u00b7 ") },
                    equalizerMoving = now != null && isPlaying,
                ) { tuneRadioStation(context, scope, player, station, navController) }
            }
        }
    }
}

/** 152 x 228: the station's logo, a LIVE pill with a beating dot, and the genre or country (or what is playing, with a tiny equalizer) */
@Composable
private fun FirmaRadioCard(station: RadioStation, nowPlaying: String?, equalizerMoving: Boolean, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val beat = rememberInfiniteTransition(label = "liveBeat").animateFloat(
        initialValue = 0.4f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(800, easing = LinearEasing), RepeatMode.Reverse),
        label = "liveBeatAlpha",
    )
    Column(
        modifier = Modifier
            .width(152.dp)
            .height(228.dp)
            .clip(FirmaCardShape)
            .background(scheme.secondaryContainer)
            .clickable(onClick = onClick)
            .padding(10.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(RoundedCornerShape(20.dp))
                .background(scheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            val logo = station.logo
            if (logo != null) {
                AsyncImage(model = logo, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxWidth().aspectRatio(1f))
            } else {
                Icon(painterResource(R.drawable.radio), null, tint = scheme.onSurfaceVariant, modifier = Modifier.size(40.dp))
            }
            Row(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(8.dp)
                    .clip(CircleShape)
                    .background(scheme.primary)
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(6.dp).graphicsLayer { alpha = beat.value }.clip(CircleShape).background(scheme.onPrimary))
                Spacer(Modifier.width(5.dp))
                Text(stringResource(R.string.usearch_live), fontSize = 10.sp, fontWeight = FontWeight.Medium, color = scheme.onPrimary)
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(
            text = station.name,
            fontSize = 15.sp,
            fontWeight = FontWeight.Medium,
            color = scheme.onSecondaryContainer,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(4.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (nowPlaying != null) {
                MiniEqualizer(moving = equalizerMoving, color = scheme.primary)
                Spacer(Modifier.width(6.dp))
            }
            Text(
                text = nowPlaying ?: listOf(station.genres.firstOrNull().orEmpty(), station.location).filter { it.isNotBlank() }.joinToString(" \u00b7 "),
                fontSize = 11.sp,
                color = scheme.onSecondaryContainer.copy(alpha = 0.75f),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** three small bars, moving while the station plays */
@Composable
private fun MiniEqualizer(moving: Boolean, color: Color) {
    val transition = rememberInfiniteTransition(label = "miniEq")
    Row(
        modifier = Modifier.height(12.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        listOf(380, 520, 440).forEachIndexed { i, period ->
            val level = transition.animateFloat(
                initialValue = 0.3f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(tween(period, easing = LinearEasing), RepeatMode.Reverse),
                label = "miniEqBar$i",
            )
            Box(
                Modifier
                    .width(3.dp)
                    .fillMaxHeight(if (moving) level.value else 0.4f)
                    .clip(RoundedCornerShape(1.dp))
                    .background(color),
            )
        }
    }
}

// ---------- Your mixes ----------

/** 160 x 160: the official cover as it is, a white play button at the bottom right, title and artists underneath */
@Composable
private fun FirmaMixTile(mix: PlaylistItem, onClick: () -> Unit, onPlay: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Column(Modifier.width(160.dp).clip(FirmaCardShape).clickable(onClick = onClick)) {
        Box(Modifier.size(160.dp).clip(FirmaCardShape).background(scheme.surfaceVariant)) {
            AsyncImage(
                model = mix.thumbnail,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(160.dp),
            )
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(10.dp)
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(Color.White)
                    .clickable(onClick = onPlay),
                contentAlignment = Alignment.Center,
            ) {
                Icon(painterResource(R.drawable.play), null, tint = Color(0xFF1B1B1F), modifier = Modifier.size(22.dp))
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = mix.title,
            fontSize = 15.sp,
            fontWeight = FontWeight.Medium,
            color = scheme.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
        val sub = mix.author?.name ?: mix.songCountText
        if (!sub.isNullOrBlank()) {
            Text(
                text = sub,
                fontSize = 12.sp,
                color = scheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }
    }
}
