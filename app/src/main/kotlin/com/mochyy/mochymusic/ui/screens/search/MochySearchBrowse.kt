// MochySearchBrowse.kt
// Encargo 76, Parte C: Buscar en la cara Mochy con el boceto aprobado (design/e76-buscar-boceto.png).
// Reutiliza los datos y ViewModels de SearchAllInOne / MoodAndGenresViewModel y pinta con SearchColors / AppThemeState.

package com.mochyy.mochymusic.ui.screens.search

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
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
import com.mochyy.mochymusic.ui.theme.AppThemeState
import com.mochyy.mochymusic.ui.theme.CircleShape
import com.mochyy.mochymusic.ui.theme.RoundedCornerShape
import kotlinx.coroutines.CancellationException

private val MochyLiveDotRed = Color(0xFFFF3B5C)
private val MochyLiveBadgeBg = Color(0xB3000000)

/**
 * Radio en vivo (tarjetas 150 dp, radio 22, portada 130 con «EN VIVO») y
 * Tus mixes oficiales de YouTube Music (portada 158 dp, radio 20, botón blanco de reproducir).
 * Quita las tarjetas «Mezcla de X» de historyMixes.
 */
internal fun LazyListScope.mochyRadioAndMixItems(
    navController: NavController,
    mixes: List<BrowseResult.Item>,
    onPreviewMix: (PlaylistItem) -> Unit,
    onPlayMix: (PlaylistItem) -> Unit,
) {
    item(key = "mochy_browse_radio") {
        MochyRadioSection(navController)
    }
    val official = mixes.flatMap { it.items.filterIsInstance<PlaylistItem>() }.distinctBy { it.id }
    if (official.isNotEmpty()) {
        item(key = "mochy_browse_mixes") {
            Column(Modifier.padding(bottom = 22.dp)) {
                MochyBrowseSectionTitle(
                    title = stringResource(R.string.search_your_mixes),
                    onSeeAll = null,
                )
                LazyRow(
                    contentPadding = PaddingValues(horizontal = SearchHorizontalPadding),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(official, key = { it.id }) { mix ->
                        MochyMixCard(
                            mix = mix,
                            onClick = { onPreviewMix(mix) },
                            onPlay = { onPlayMix(mix) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun MochyBrowseSectionTitle(
    title: String,
    onSeeAll: (() -> Unit)? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = SearchHorizontalPadding)
            .padding(top = 8.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            color = SearchColors.Primary,
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (onSeeAll != null) {
            Text(
                text = "${stringResource(R.string.usearch_see_all)} \u203A",
                color = SearchColors.Secondary,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier
                    .clip(CircleShape)
                    .clickable(onClick = onSeeAll)
                    .padding(horizontal = 6.dp, vertical = 4.dp),
            )
        }
    }
}

@Composable
private fun MochyRadioSection(navController: NavController) {
    val pref = rememberRadioCountryPref()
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
    val context = LocalContext.current
    val player = LocalPlayerConnection.current
    val scope = rememberCoroutineScope()
    val current by RadioStore.station.collectAsState()
    val track by RadioStore.track.collectAsState()

    Column(Modifier.padding(bottom = 22.dp)) {
        MochyBrowseSectionTitle(
            title = stringResource(R.string.search_radio),
            onSeeAll = { navController.navigate("radio") { launchSingleTop = true } },
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = SearchHorizontalPadding),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(stations, key = { it.id }) { station ->
                val now = if (current?.id == station.id) track else null
                MochyRadioCard(
                    station = station,
                    subtitle = now?.let {
                        listOf(it.artist, it.title).filter(String::isNotBlank).joinToString(" \u00b7 ")
                    } ?: listOf(station.genres.firstOrNull().orEmpty(), station.location)
                        .filter { it.isNotBlank() }
                        .joinToString(" \u00b7 "),
                    onClick = { tuneRadioStation(context, scope, player, station, navController) },
                )
            }
        }
    }
}

@Composable
private fun MochyRadioCard(
    station: RadioStation,
    subtitle: String,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(22.dp)
    val artShape = RoundedCornerShape(16.dp)
    val beat = rememberInfiniteTransition(label = "mochyLiveBeat").animateFloat(
        initialValue = 0.45f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(800, easing = LinearEasing), RepeatMode.Reverse),
        label = "mochyLiveBeatAlpha",
    )
    val cardBorder = SearchColors.Divider.copy(alpha = if (AppThemeState.palette.isDark) 0.45f else 0.7f)
    Column(
        modifier = Modifier
            .width(150.dp)
            .clip(shape)
            .background(SearchColors.Tile)
            .border(0.75.dp, cardBorder, shape)
            .clickable(onClick = onClick)
            .padding(10.dp),
    ) {
        Box(
            modifier = Modifier
                .size(130.dp)
                .clip(artShape)
                .background(SearchColors.TileHigh),
            contentAlignment = Alignment.Center,
        ) {
            val logo = station.logo
            if (logo != null) {
                AsyncImage(
                    model = logo,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Icon(
                    painter = painterResource(R.drawable.radio),
                    contentDescription = null,
                    tint = SearchColors.Secondary,
                    modifier = Modifier.size(38.dp),
                )
            }
            Row(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(7.dp)
                    .clip(CircleShape)
                    .background(MochyLiveBadgeBg)
                    .padding(horizontal = 7.dp, vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier
                        .size(6.dp)
                        .graphicsLayer { alpha = beat.value }
                        .clip(CircleShape)
                        .background(MochyLiveDotRed),
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    text = stringResource(R.string.usearch_live),
                    color = Color.White,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.4.sp,
                )
            }
        }
        Spacer(Modifier.height(9.dp))
        Text(
            text = station.name,
            color = SearchColors.Primary,
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (subtitle.isNotBlank()) {
            Spacer(Modifier.height(2.dp))
            Text(
                text = subtitle,
                color = SearchColors.Secondary,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun MochyMixCard(
    mix: PlaylistItem,
    onClick: () -> Unit,
    onPlay: () -> Unit,
) {
    val coverShape = RoundedCornerShape(20.dp)
    val playBg = if (AppThemeState.palette.isDark) Color.White else SearchColors.Primary
    val playInk = if (AppThemeState.palette.isDark) Color(0xFF111113) else AppThemeState.palette.page
    Column(
        modifier = Modifier
            .width(158.dp)
            .clip(coverShape)
            .clickable(onClick = onClick),
    ) {
        Box(
            modifier = Modifier
                .size(158.dp)
                .clip(coverShape)
                .background(SearchColors.TileHigh),
        ) {
            AsyncImage(
                model = mix.thumbnail,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(10.dp)
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(playBg)
                    .clickable(onClick = onPlay),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(R.drawable.play),
                    contentDescription = stringResource(R.string.usearch_mix_play),
                    tint = playInk,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = mix.title,
            color = SearchColors.Primary,
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        val sub = mix.author?.name ?: mix.songCountText
        if (!sub.isNullOrBlank()) {
            Spacer(Modifier.height(2.dp))
            Text(
                text = sub,
                color = SearchColors.Secondary,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
