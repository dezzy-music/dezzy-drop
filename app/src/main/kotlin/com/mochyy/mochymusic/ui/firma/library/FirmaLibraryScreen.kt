/*
 * Dezzy Project Original (2026)
 * Dezzy (github.com/dezzy-music)
 * Licensed Under GPL-3.0 | see git history for contributors
 *
 * Ported from OpenTune: ui/screens/library/LibraryDezzyHeader.kt.
 * Connected to Dezzy's real LibraryHomeViewModel and PlayerConnection (no OpenTune logic copied).
 */

package com.mochyy.mochymusic.ui.firma.library

import com.mochyy.mochymusic.ui.component.playlistDrop
import com.mochyy.mochymusic.ui.component.selectableSong
import com.mochyy.mochymusic.ui.component.CoverSpot
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavController
import coil3.compose.AsyncImage
import com.mochyy.mochymusic.LocalPlayerAwareWindowInsets
import com.mochyy.mochymusic.LocalPlayerConnection
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.constants.ProfilePicUriKey
import com.mochyy.mochymusic.constants.ShowCachedPlaylistKey
import com.mochyy.mochymusic.constants.ShowDownloadedPlaylistKey
import com.mochyy.mochymusic.constants.ShowLikedPlaylistKey
import com.mochyy.mochymusic.constants.ShowTopPlaylistKey
import com.mochyy.mochymusic.constants.TopSize
import com.mochyy.mochymusic.models.toMediaMetadata
import com.mochyy.mochymusic.playback.queues.YouTubeQueue
import com.mochyy.mochymusic.ui.component.LocalMenuState
import com.mochyy.mochymusic.ui.screens.library.showLibraryImportSheet
import com.mochyy.mochymusic.ui.screens.profiles.rememberProfilePopupAnchor
import com.mochyy.mochymusic.utils.rememberPreference
import com.mochyy.mochymusic.viewmodels.LibraryHomeViewModel

private enum class FirmaLibraryFilter(@StringRes val labelRes: Int) {
    Songs(R.string.firma_lib_songs),
    Albums(R.string.firma_lib_albums),
    Artists(R.string.firma_lib_artists),
    Playlists(R.string.firma_lib_playlists),
}

private data class FirmaLibraryPill(
    val key: String,
    val title: String,
    @DrawableRes val icon: Int,
    val container: Color,
    val content: Color,
    val onClick: () -> Unit,
)

@Composable
fun FirmaLibraryScreen(
    navController: NavController,
    viewModel: LibraryHomeViewModel = hiltViewModel(),
) {
    val playerConnection = LocalPlayerConnection.current
    val menuState = LocalMenuState.current
    // the playing song or a clip moves behind the whole app: the page lets it through
    val appWallpaper by com.mochyy.mochymusic.ui.theme.CustomBackgroundStore.config.collectAsState()
    val cs = MaterialTheme.colorScheme

    val songs by viewModel.songs.collectAsState()
    val albums by viewModel.albums.collectAsState()
    val artists by viewModel.artists.collectAsState()
    val playlists by viewModel.playlists.collectAsState()

    val (showLiked) = rememberPreference(ShowLikedPlaylistKey, true)
    val (showDownloaded) = rememberPreference(ShowDownloadedPlaylistKey, true)
    val (showTop) = rememberPreference(ShowTopPlaylistKey, true)
    val (showCached) = rememberPreference(ShowCachedPlaylistKey, true)
    val (topSize) = rememberPreference(TopSize, "50")
    val profilePicUri by rememberPreference(ProfilePicUriKey, "")

    var selectedFilter by rememberSaveable { mutableStateOf(FirmaLibraryFilter.Playlists) }
    var sortAlphabetical by rememberSaveable { mutableStateOf(false) }
    var queryText by rememberSaveable { mutableStateOf("") }

    val q = queryText.trim().lowercase()

    val visibleSongs = remember(songs, q, sortAlphabetical) {
        val base = if (q.isEmpty()) songs else songs.filter { s ->
            s.song.title.lowercase().contains(q) || s.artists.any { it.name.lowercase().contains(q) }
        }
        if (sortAlphabetical) base.sortedBy { it.song.title.lowercase() } else base
    }
    val visibleAlbums = remember(albums, q, sortAlphabetical) {
        val base = if (q.isEmpty()) albums else albums.filter { a ->
            a.album.title.lowercase().contains(q) || a.artists.any { it.name.lowercase().contains(q) }
        }
        if (sortAlphabetical) base.sortedBy { it.album.title.lowercase() } else base
    }
    val visibleArtists = remember(artists, q, sortAlphabetical) {
        val base = if (q.isEmpty()) artists else artists.filter { it.artist.name.lowercase().contains(q) }
        if (sortAlphabetical) base.sortedBy { it.artist.name.lowercase() } else base
    }
    val visiblePlaylists = remember(playlists, q, sortAlphabetical) {
        val base = if (q.isEmpty()) playlists else playlists.filter { it.title.lowercase().contains(q) }
        if (sortAlphabetical) base.sortedBy { it.title.lowercase() } else base
    }

    val countText = when (selectedFilter) {
        FirmaLibraryFilter.Songs -> pluralStringResource(R.plurals.n_song, visibleSongs.size, visibleSongs.size)
        FirmaLibraryFilter.Albums -> pluralStringResource(R.plurals.n_album, visibleAlbums.size, visibleAlbums.size)
        FirmaLibraryFilter.Artists -> pluralStringResource(R.plurals.n_artist, visibleArtists.size, visibleArtists.size)
        FirmaLibraryFilter.Playlists -> pluralStringResource(R.plurals.n_playlist, visiblePlaylists.size, visiblePlaylists.size)
    }

    val likedTitle = stringResource(R.string.firma_lib_liked)
    val downloadedTitle = stringResource(R.string.firma_lib_downloaded)
    val topTitle = "${stringResource(R.string.firma_lib_top)} $topSize"
    val cachedTitle = stringResource(R.string.firma_lib_cached)
    val importTitle = stringResource(R.string.firma_lib_import)

    val pills = buildList {
        if (showLiked) {
            add(FirmaLibraryPill("liked", likedTitle, R.drawable.favorite, cs.primaryContainer, cs.onPrimaryContainer) {
                navController.navigate("auto_playlist/liked")
            })
        }
        if (showDownloaded) {
            add(FirmaLibraryPill("downloaded", downloadedTitle, R.drawable.offline, cs.secondaryContainer, cs.onSecondaryContainer) {
                navController.navigate("auto_playlist/downloaded")
            })
        }
        if (showTop) {
            add(FirmaLibraryPill("top", topTitle, R.drawable.trending_up, cs.tertiaryContainer, cs.onTertiaryContainer) {
                navController.navigate("top_playlist/$topSize")
            })
        }
        if (showCached) {
            add(FirmaLibraryPill("cached", cachedTitle, R.drawable.cached, cs.surfaceContainerHighest, cs.onSurfaceVariant) {
                navController.navigate("cache_playlist/cached")
            })
        }
        add(FirmaLibraryPill("import", importTitle, R.drawable.add, cs.primary.copy(alpha = 0.16f), cs.primary) {
            menuState.showLibraryImportSheet()
        })
    }

    val (anchorMod, openPopup) = rememberProfilePopupAnchor(
        anchorId = "firma_library",
        navController = navController,
        popupSheets = menuState,
        showEditHome = false,
    )

    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val bottomInset = LocalPlayerAwareWindowInsets.current.asPaddingValues().calculateBottomPadding()

    LazyColumn(
        contentPadding = PaddingValues(
            top = statusTop + 10.dp,
            bottom = bottomInset + 24.dp,
        ),
        modifier = Modifier
            .fillMaxSize()
            .background(if (appWallpaper.showsLive) Color.Transparent else cs.background),
    ) {
        // Header: title + profile avatar
        item(key = "lib_header") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.firma_lib_title),
                    style = MaterialTheme.typography.headlineMedium,
                    fontSize = 28.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = cs.onSurface,
                    modifier = Modifier
                        .weight(1f)
                        .semantics { heading() },
                )
                Box(
                    modifier = anchorMod
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(cs.primaryContainer)
                        .clickable(onClick = openPopup),
                    contentAlignment = Alignment.Center,
                ) {
                    if (profilePicUri.isNotBlank()) {
                        AsyncImage(
                            model = profilePicUri,
                            contentDescription = stringResource(R.string.firma_account),
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        Icon(
                            painter = painterResource(R.drawable.person),
                            contentDescription = stringResource(R.string.firma_account),
                            tint = cs.onPrimaryContainer,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
        }

        // Rounded search bar inside library
        item(key = "lib_search") {
            Surface(
                shape = CircleShape,
                color = cs.surfaceContainerHigh,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .height(48.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = null,
                        tint = cs.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(Modifier.width(10.dp))
                    Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                        if (queryText.isEmpty()) {
                            Text(
                                text = stringResource(R.string.firma_lib_search_hint),
                                style = MaterialTheme.typography.bodyMedium,
                                color = cs.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        BasicTextField(
                            value = queryText,
                            onValueChange = { queryText = it },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodyMedium.copy(color = cs.onSurface),
                            cursorBrush = SolidColor(cs.primary),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    if (queryText.isNotEmpty()) {
                        IconButton(onClick = { queryText = "" }, modifier = Modifier.size(32.dp)) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = stringResource(R.string.firma_close),
                                tint = cs.onSurfaceVariant,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            }
        }

        // Quick-access pills from OpenTune LibraryDezzyHeader
        item(key = "lib_pills") {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 4.dp),
            ) {
                pills.forEach { pill ->
                    Surface(
                        onClick = pill.onClick,
                        shape = CircleShape,
                        color = cs.surfaceContainerHigh,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .heightIn(min = 40.dp)
                                .padding(start = 6.dp, end = 14.dp),
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = pill.container,
                                modifier = Modifier.size(28.dp),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        painter = painterResource(pill.icon),
                                        contentDescription = null,
                                        tint = pill.content,
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                            }
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = pill.title,
                                style = MaterialTheme.typography.labelLarge,
                                color = cs.onSurface,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }

        // Filter chips: Songs, Albums, Artists, Playlists
        item(key = "lib_chips") {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 6.dp),
            ) {
                FirmaLibraryFilter.entries.forEach { filter ->
                    val selected = filter == selectedFilter
                    FilterChip(
                        selected = selected,
                        onClick = { selectedFilter = filter },
                        label = { Text(stringResource(filter.labelRes)) },
                        leadingIcon = if (selected) {
                            {
                                Icon(
                                    painter = painterResource(R.drawable.check),
                                    contentDescription = null,
                                    modifier = Modifier.size(FilterChipDefaults.IconSize),
                                )
                            }
                        } else {
                            null
                        },
                        shape = RoundedCornerShape(10.dp),
                    )
                }
            }
        }

        // Count & sort row
        item(key = "lib_sort_row") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = countText,
                    style = MaterialTheme.typography.labelLarge,
                    color = cs.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { sortAlphabetical = !sortAlphabetical }
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.SwapVert,
                        contentDescription = null,
                        tint = cs.primary,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = stringResource(
                            if (sortAlphabetical) R.string.firma_lib_sort_az else R.string.firma_lib_sort_recent,
                        ),
                        style = MaterialTheme.typography.labelMedium,
                        color = cs.primary,
                    )
                }
            }
        }

        // Content rows with small rounded covers
        when (selectedFilter) {
            FirmaLibraryFilter.Songs -> {
                if (visibleSongs.isEmpty()) {
                    item(key = "empty_songs") { FirmaLibraryEmptyState() }
                } else {
                    items(visibleSongs, key = { "s_${it.id}" }) { song ->
                        FirmaLibraryRow(
                            title = song.song.title,
                            subtitle = song.artists.joinToString { it.name },
                            artworkUrl = song.song.thumbnailUrl,
                            circular = false,
                            onClick = { playerConnection?.playQueue(YouTubeQueue.radio(song.toMediaMetadata())) },
                            modifier = Modifier.selectableSong(song.id, CoverSpot(48.dp, 16.dp)) { song.toMediaMetadata() },
                        )
                    }
                }
            }

            FirmaLibraryFilter.Albums -> {
                if (visibleAlbums.isEmpty()) {
                    item(key = "empty_albums") { FirmaLibraryEmptyState() }
                } else {
                    items(visibleAlbums, key = { "a_${it.id}" }) { album ->
                        FirmaLibraryRow(
                            title = album.album.title,
                            subtitle = album.artists.joinToString { it.name },
                            artworkUrl = album.album.thumbnailUrl,
                            circular = false,
                            onClick = { navController.navigate("album/${album.id}") },
                        )
                    }
                }
            }

            FirmaLibraryFilter.Artists -> {
                if (visibleArtists.isEmpty()) {
                    item(key = "empty_artists") { FirmaLibraryEmptyState() }
                } else {
                    items(visibleArtists, key = { "ar_${it.id}" }) { artist ->
                        FirmaLibraryRow(
                            title = artist.artist.name,
                            subtitle = stringResource(R.string.firma_search_entity_artist),
                            artworkUrl = artist.artist.thumbnailUrl,
                            circular = true,
                            onClick = { navController.navigate("artist/${artist.id}") },
                        )
                    }
                }
            }

            FirmaLibraryFilter.Playlists -> {
                if (visiblePlaylists.isEmpty()) {
                    item(key = "empty_playlists") { FirmaLibraryEmptyState() }
                } else {
                    items(visiblePlaylists, key = { "p_${it.id}" }) { playlist ->
                        FirmaLibraryRow(
                            title = playlist.title,
                            subtitle = pluralStringResource(R.plurals.n_song, playlist.songCount, playlist.songCount),
                            artworkUrl = playlist.thumbnailUrl,
                            circular = false,
                            onClick = { navController.navigate("local_playlist/${playlist.id}") },
                            modifier = Modifier.playlistDrop(playlist),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FirmaLibraryRow(
    title: String,
    subtitle: String,
    artworkUrl: String?,
    circular: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val cs = MaterialTheme.colorScheme
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AsyncImage(
            model = artworkUrl,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(48.dp)
                .clip(if (circular) CircleShape else RoundedCornerShape(10.dp))
                .background(cs.surfaceContainerHigh),
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                color = cs.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle.isNotBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun FirmaLibraryEmptyState() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 48.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = stringResource(R.string.firma_lib_empty),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
