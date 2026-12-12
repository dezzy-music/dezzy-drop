package com.mochyy.mochymusic.radio

import com.mochyy.mochymusic.modules.graph.Slot
import com.mochyy.mochymusic.modules.web.SectionSourcesButton
import com.mochyy.mochymusic.modules.web.readSectionRadio
import com.mochyy.mochymusic.modules.web.rememberSectionSources
import com.mochyy.mochymusic.modules.web.sectionResults

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import com.mochyy.mochymusic.LocalAppBarHeight
import com.mochyy.mochymusic.LocalPlayerConnection
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.ui.component.LocalPlayerBottomSheetState
import com.mochyy.mochymusic.utils.OfflineMode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.NumberFormat
import java.util.Locale

@Composable
internal fun RadioScreen(navController: NavController) {
    val context = LocalContext.current
    val locale = LocalConfiguration.current.locales[0]
    val player = LocalPlayerConnection.current
    val playerSheet = LocalPlayerBottomSheetState.current
    val bottom = LocalAppBarHeight.current
    val scope = rememberCoroutineScope()
    val library by RadioStore.library.collectAsState()
    val station by RadioStore.station.collectAsState()
    val track by RadioStore.track.collectAsState()
    val playing = player?.isPlaying?.collectAsState()?.value == true
    val country = library.country ?: locale.country.ifBlank { "US" }
    val countryName = Locale("", country).getDisplayCountry(locale)
    var pickingCountry by rememberSaveable { mutableStateOf(false) }
    var isSearch by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var selectedTag by rememberSaveable { mutableStateOf<String?>(null) }
    var results by remember { mutableStateOf<List<RadioStation>>(emptyList()) }
    var homeGenres by remember(country) { mutableStateOf<List<String>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var catalogError by remember { mutableIntStateOf(0) }
    var stationError by remember { mutableIntStateOf(0) }
    var retry by remember { mutableIntStateOf(0) }
    var connecting by remember { mutableStateOf<String?>(null) }
    var tuneJob by remember { mutableStateOf<Job?>(null) }
    var tuneRequest by remember { mutableIntStateOf(0) }
    val queueError = player?.error?.collectAsState()?.value
    val hasEnded = player?.playbackState?.collectAsState()?.value == androidx.media3.common.Player.STATE_ENDED

    val sources = rememberSectionSources(Slot.Radio)
    LaunchedEffect(context) { RadioStore.load(context) }
    LaunchedEffect(country, query, isSearch, selectedTag, retry, sources) {
        loading = true
        catalogError = 0
        if (isSearch && query.isNotBlank()) delay(320)
        try {
            val tag = selectedTag.takeUnless { isSearch && query.isNotBlank() }
            results = sectionResults(sources, { RadioBrowser.stations(country, query.trim(), tag) }) { provider ->
                val args = mapOf("q" to query.trim(), "country" to country, "genre" to tag.orEmpty())
                readSectionRadio(provider.section("radio", "search", args) ?: return@sectionResults emptyList())
                    .map { row ->
                        RadioStation("module:${provider.info.id}:${row.id}", row.name, row.logo.orEmpty(),
                            row.genre, row.city, row.country, country, 1, row.url, if (row.hls) 1 else 0,
                            sourceName = provider.info.name)
                    }
            }.distinctBy { it.id }
            if (!isSearch && tag == null) homeGenres = stationGenres(results)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            results = emptyList()
            catalogError = if (radioOffline(context)) R.string.radio_offline else R.string.radio_catalog_error
        }
        loading = false
    }

    fun tune(picked: RadioStation) {
        val connection = player ?: return
        val request = ++tuneRequest
        tuneJob?.cancel()
        stationError = 0
        if (station?.id == picked.id && queueError == null && !hasEnded) {
            connecting = null
            connection.togglePlayPauseHere()
            return
        }
        tuneJob = scope.launch {
            connecting = picked.id
            try {
                playRadioStation(connection, picked, RadioBrowser.stream(picked))
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                stationError = if (radioOffline(context)) R.string.radio_offline else R.string.radio_station_down
            } finally {
                if (request == tuneRequest) connecting = null
            }
        }
    }

    fun goBack() {
        if (isSearch) {
            isSearch = false
            query = ""
        } else {
            navController.popBackStack()
        }
    }

    androidx.activity.compose.BackHandler(enabled = isSearch) { goBack() }
    RadioBackdrop(station, Modifier.fillMaxSize()) {
        val colors = LocalRadioColors.current
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            Row(
                Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioIconButton(R.drawable.arrow_back_ios, R.string.radio_back) { goBack() }
                Text(
                    stringResource(if (isSearch) R.string.radio_search else R.string.radio_title),
                    modifier = Modifier.weight(1f), fontWeight = FontWeight.ExtraBold, fontSize = 22.sp,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                RadioPill(stringResource(R.string.radio_country_label, country, "$countryName ▾"), onClick = { pickingCountry = true })
                SectionSourcesButton(Slot.Radio)
                RadioIconButton(R.drawable.search_outline, R.string.radio_search) {
                    if (isSearch) goBack() else {
                        selectedTag = null
                        isSearch = true
                    }
                }
            }
            key(isSearch) {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 16.dp, bottom = bottom + 16.dp),
                ) {
                    if (isSearch) {
                        item {
                            RadioSearchBox(query) { query = it }
                            Spacer(Modifier.height(14.dp))
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items((listOf(country) + listOf("MX", "CO", "AR", "ES", "US")).distinct()) { code ->
                                    RadioPill(stringResource(R.string.radio_country_label, code, Locale("", code).getDisplayCountry(locale)),
                                        selected = code == country) { RadioStore.setCountry(context, code) }
                                }
                            }
                        }
                    } else {
                        station?.let { active ->
                            item {
                                NowPlayingCard(
                                    active, track, playing, library.favorites.any { it.id == active.id },
                                    onPlay = { tune(active) },
                                    onFavorite = { RadioStore.toggleFavorite(context, active) },
                                    onOpen = { playerSheet?.expandSoft() },
                                )
                            }
                        }
                        item {
                            Spacer(Modifier.height(16.dp))
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                item {
                                    RadioPill(stringResource(R.string.radio_for_you), selectedTag == null) { selectedTag = null }
                                }
                                items(homeGenres) { genre ->
                                    val label = when (genre) {
                                        "pop" -> stringResource(R.string.radio_genre_pop)
                                        "rock" -> stringResource(R.string.radio_genre_rock)
                                        "news", "noticias" -> stringResource(R.string.radio_genre_news)
                                        "lo-fi", "lofi" -> stringResource(R.string.radio_genre_lofi)
                                        "jazz" -> stringResource(R.string.radio_genre_jazz)
                                        else -> genre.replaceFirstChar { it.titlecase(locale) }
                                    }
                                    RadioPill(label, selectedTag == genre) {
                                        selectedTag = genre
                                    }
                                }
                            }
                            RadioSectionTitle(stringResource(R.string.radio_favorites))
                            if (library.favorites.isEmpty()) {
                                Text(stringResource(R.string.radio_favorites_empty), color = colors.secondary, fontSize = 13.sp)
                            } else {
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                                    items(library.favorites, key = { it.id }) { favorite ->
                                        Column(
                                            Modifier.width(70.dp).clip(RoundedCornerShape(12.dp)).clickable { tune(favorite) },
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                        ) {
                                            StationLogo(favorite, Modifier.size(62.dp), lettering = 26)
                                            Spacer(Modifier.height(6.dp))
                                            Text(favorite.name, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                    }
                                }
                            }
                        }
                    }
                    val playbackMessage = when {
                        stationError != 0 -> stationError
                        station != null && (queueError != null || hasEnded) ->
                            if (radioOffline(context)) R.string.radio_offline else R.string.radio_station_down
                        else -> 0
                    }
                    if (playbackMessage != 0) item {
                        Text(stringResource(playbackMessage), color = colors.text, fontSize = 13.sp,
                            modifier = Modifier.padding(top = 14.dp))
                    }
                    item {
                        val header = when {
                            isSearch && query.isNotBlank() -> stringResource(R.string.radio_stations_for, query.trim())
                            isSearch -> stringResource(R.string.radio_stations)
                            else -> stringResource(R.string.radio_popular, countryName)
                        }
                        RadioSectionTitle(header, if (isSearch || results.isEmpty() || loading) null else {
                            { isSearch = true }
                        })
                    }
                    when {
                        loading -> item { RadioSkeleton() }
                        catalogError != 0 -> item {
                            Text(stringResource(catalogError), color = colors.secondary)
                            TextButton(onClick = { retry++ }) { Text(stringResource(R.string.radio_retry), color = colors.text) }
                        }
                        results.isEmpty() -> item {
                            Text(stringResource(R.string.radio_empty), color = colors.secondary, fontSize = 14.sp)
                        }
                        else -> {
                            if (isSearch) {
                                items(results.take(4).chunked(2)) { pair ->
                                    Row(Modifier.padding(bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        pair.forEach { result ->
                                            RadioResultTile(result, Modifier.weight(1f), connecting == result.id) { tune(result) }
                                        }
                                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                                    }
                                }
                            }
                            val rows = if (isSearch) results.drop(4) else results.take(8)
                            if (rows.isNotEmpty()) item {
                                RadioCard(Modifier.fillMaxWidth(), RoundedCornerShape(22.dp)) {
                                    Column(Modifier.padding(horizontal = 14.dp, vertical = 2.dp)) {
                                        rows.forEach { row ->
                                            RadioStationRow(row, library.favorites.any { it.id == row.id },
                                                playing && row.id == station?.id, connecting == row.id,
                                                { RadioStore.toggleFavorite(context, row) }, { tune(row) })
                                        }
                                    }
                                }
                            }
                        }
                    }
                    if (isSearch) item {
                        Text(stringResource(R.string.radio_catalog_credit), fontSize = 12.sp, color = colors.secondary,
                            textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(top = 12.dp))
                    } else if (library.recent.isNotEmpty()) item {
                        RadioSectionTitle(stringResource(R.string.radio_recent))
                        RadioCard(Modifier.fillMaxWidth(), RoundedCornerShape(22.dp)) {
                            Column(Modifier.padding(horizontal = 14.dp)) {
                                library.recent.take(5).forEach { row ->
                                    RadioStationRow(row, library.favorites.any { it.id == row.id },
                                        playing && row.id == station?.id, connecting == row.id,
                                        { RadioStore.toggleFavorite(context, row) }, { tune(row) })
                                }
                            }
                        }
                    }
                }
            }
        }

        if (pickingCountry) CountryPicker(country, locale, { pickingCountry = false }) {
            RadioStore.setCountry(context, it)
            pickingCountry = false
        }
    }
}

@Composable
private fun CountryPicker(country: String, locale: Locale, onDismiss: () -> Unit, onPick: (String) -> Unit) {
    var countries by remember {
        mutableStateOf((listOf(country) + listOf("MX", "CO", "AR", "ES", "US")).distinct())
    }
    LaunchedEffect(Unit) {
        try {
            countries = (listOf(country) + RadioBrowser.countries().map { it.code }).distinct()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Keep the nearby presets available when the directory cannot be reached.
        }
    }
    val labels = remember(countries, locale) {
        countries.map { it to Locale("", it).getDisplayCountry(locale) }.sortedBy { it.second }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.radio_country)) },
        text = {
            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 360.dp)) {
                items(labels) { (code, label) ->
                    Row(Modifier.fillMaxWidth().clickable { onPick(code) }.padding(vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = code == country, onClick = null, modifier = Modifier.padding(end = 12.dp))
                        Text(stringResource(R.string.radio_country_label, code, label))
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.radio_close)) } },
    )
}

@Composable
private fun RadioSearchBox(query: String, setQuery: (String) -> Unit) {
    val colors = LocalRadioColors.current
    val hint = stringResource(R.string.radio_search_hint)
    BasicTextField(
        value = query,
        onValueChange = setQuery,
        textStyle = TextStyle(color = colors.text, fontSize = 15.sp),
        cursorBrush = SolidColor(colors.text),
        singleLine = true,
        modifier = Modifier.fillMaxWidth().semantics { contentDescription = hint },
        decorationBox = { field ->
            RadioCard(Modifier.fillMaxWidth().height(50.dp), CircleShape) {
                Row(Modifier.fillMaxSize().padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(painterResource(R.drawable.search_outline), null, Modifier.size(22.dp), tint = colors.secondary)
                    Box(Modifier.weight(1f).padding(start = 10.dp)) {
                        if (query.isEmpty()) Text(hint, color = colors.secondary, fontSize = 15.sp)
                        field()
                    }
                    if (query.isNotEmpty()) RadioIconButton(R.drawable.close, R.string.radio_close) { setQuery("") }
                }
            }
        },
    )
}

@Composable
private fun NowPlayingCard(
    station: RadioStation,
    track: RadioTrack?,
    playing: Boolean,
    favorite: Boolean,
    onPlay: () -> Unit,
    onFavorite: () -> Unit,
    onOpen: () -> Unit,
) {
    val colors = LocalRadioColors.current
    RadioCard(Modifier.fillMaxWidth().clickable(onClickLabel = stringResource(R.string.radio_now), onClick = onOpen),
        RoundedCornerShape(26.dp), station) {
        Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
            StationDisc(station, 118.dp, playing)
            Column(Modifier.weight(1f)) {
                RadioLiveLabel()
                Spacer(Modifier.height(6.dp))
                Text(station.name, fontSize = 19.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (station.sourceName.isNotBlank()) {
                    Text(station.sourceName, fontSize = 12.sp, color = colors.secondary,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Text(track?.let { listOf(it.title, it.artist).filter(String::isNotBlank).joinToString(" · ") }
                    ?: stringResource(R.string.radio_now), fontSize = 13.sp, color = colors.secondary,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    RadioPill(stringResource(if (playing) R.string.radio_pause else R.string.radio_play),
                        selected = true, icon = if (playing) R.drawable.pause else R.drawable.play, onClick = onPlay)
                    RadioFavorite(favorite, onFavorite)
                }
            }
        }
    }
}

@Composable
private fun RadioStationRow(
    station: RadioStation, favorite: Boolean, playing: Boolean, connecting: Boolean,
    onFavorite: () -> Unit, onPlay: () -> Unit,
) {
    val colors = LocalRadioColors.current
    Row(Modifier.fillMaxWidth().heightIn(min = 62.dp).clickable(onClick = onPlay),
        verticalAlignment = Alignment.CenterVertically) {
        StationLogo(station, Modifier.size(48.dp), RoundedCornerShape(14.dp))
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text(station.name, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val bitrate = if (station.bitrate > 0) stringResource(R.string.radio_bitrate, station.bitrate) else ""
            val summary = listOf(station.sourceName, station.genres.firstOrNull().orEmpty(), station.location, bitrate)
                .filter(String::isNotBlank).joinToString(" · ")
            if (summary.isNotBlank()) Text(summary, color = colors.secondary, fontSize = 12.sp, maxLines = 1,
                overflow = TextOverflow.Ellipsis)
        }
        RadioFavorite(favorite, onFavorite)
        if (connecting) CircularProgressIndicator(Modifier.padding(horizontal = 12.dp).size(18.dp), strokeWidth = 2.dp)
        else RadioIconButton(if (playing) R.drawable.equalizer else R.drawable.play,
            if (playing) R.string.radio_pause else R.string.radio_play, tint = if (playing) colors.accent else colors.text, onClick = onPlay)
    }
}

@Composable
private fun RadioResultTile(station: RadioStation, modifier: Modifier, connecting: Boolean, onClick: () -> Unit) {
    val colors = LocalRadioColors.current
    val locale = LocalConfiguration.current.locales[0]
    val numbers = remember(locale) { NumberFormat.getIntegerInstance(locale) }
    RadioCard(modifier.clickable(onClick = onClick), RoundedCornerShape(20.dp), station) {
        Column(Modifier.padding(14.dp)) {
            StationLogo(station, Modifier.size(52.dp), RoundedCornerShape(16.dp))
            Spacer(Modifier.height(10.dp))
            Text(station.name, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val counts = stringResource(R.string.radio_vote_counts, numbers.format(station.votes), numbers.format(station.clicks))
            val place = station.sourceName.ifBlank { station.location.ifBlank { stringResource(R.string.radio_online) } }
            Text(if (connecting) stringResource(R.string.radio_connecting) else "$place · $counts",
                fontSize = 12.sp, color = colors.secondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
internal fun RadioPill(label: String, selected: Boolean = false, @DrawableRes icon: Int? = null, onClick: () -> Unit) {
    val colors = LocalRadioColors.current
    val text = if (selected) {
        if (colors.text == Color.White) Color.Black else Color.White
    } else colors.text
    Row(
        Modifier.clip(CircleShape).background(if (selected) colors.text else colors.pill)
            .clickable(onClick = onClick).heightIn(min = 36.dp).padding(horizontal = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        icon?.let { Icon(painterResource(it), null, Modifier.size(13.dp), tint = text) }
        Text(label, color = text, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1,
            overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 205.dp))
    }
}

@Composable
internal fun RadioLiveLabel() {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(8.dp).background(Color(0xFFFF3B30), CircleShape))
        Text(stringResource(R.string.radio_live), fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 0.8.sp)
    }
}

@Composable
internal fun RadioIconButton(
    @DrawableRes icon: Int, description: Int, modifier: Modifier = Modifier,
    tint: Color = LocalContentColor.current, onClick: () -> Unit,
) {
    IconButton(onClick = onClick, modifier = modifier.size(40.dp)) {
        Icon(painterResource(icon), stringResource(description), Modifier.size(22.dp), tint = tint)
    }
}

@Composable
private fun RadioFavorite(favorite: Boolean, onClick: () -> Unit) {
    RadioIconButton(if (favorite) R.drawable.favorite else R.drawable.favorite_border, R.string.radio_favorite,
        tint = if (favorite) Color(0xFFFF4F7B) else LocalRadioColors.current.secondary, onClick = onClick)
}

@Composable
private fun RadioSectionTitle(title: String, seeAll: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().padding(top = 18.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f), fontSize = 17.sp, fontWeight = FontWeight.Bold)
        if (seeAll != null) Text(stringResource(R.string.radio_see_all), fontSize = 13.sp,
            color = LocalRadioColors.current.secondary, modifier = Modifier.clickable(onClick = seeAll).padding(4.dp))
    }
}

@Composable
private fun RadioSkeleton() {
    val fill = LocalRadioColors.current.pill
    val loading = stringResource(R.string.radio_loading)
    Column(Modifier.fillMaxWidth().semantics { contentDescription = loading }) {
        repeat(4) {
            Row(Modifier.height(62.dp).padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(48.dp).background(fill, RoundedCornerShape(14.dp)))
                Column(Modifier.padding(start = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(Modifier.size(120.dp, 12.dp).background(fill, CircleShape))
                    Box(Modifier.size(84.dp, 9.dp).background(fill, CircleShape))
                }
            }
        }
    }
}

private fun stationGenres(stations: List<RadioStation>): List<String> {
    val tags = stations.flatMap { it.genres }.map { it.lowercase(Locale.ROOT) }
    val count = tags.groupingBy { it }.eachCount()
    val preferred = listOf("pop", "rock", "news", "lo-fi", "jazz").map { tag ->
        when (tag) {
            "news" -> if ("noticias" in count) "noticias" else "news"
            "lo-fi" -> if ("lofi" in count && "lo-fi" !in count) "lofi" else "lo-fi"
            else -> tag
        }
    }
    return (preferred + count.entries.sortedByDescending { it.value }.map { it.key })
        .distinctBy { if (it == "noticias") "news" else if (it == "lofi") "lo-fi" else it }.take(12)
}

internal fun radioOffline(context: Context): Boolean {
    if (OfflineMode.isOn) return true
    val manager = context.getSystemService(ConnectivityManager::class.java) ?: return true
    return manager.getNetworkCapabilities(manager.activeNetwork)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) != true
}
