/*
 * Dezzy Project Original (2026)
 * Dezzy (github.com/dezzy-music)
 * Licensed Under GPL-3.0 | see git history for contributors
 *
 * Ported from OpenTune: ui/screens/search/SearchDezzyComponents.kt.
 * Visual components only; all search logic remains Dezzy's.
 */

package com.mochyy.mochymusic.ui.firma.search

import com.mochyy.mochymusic.models.toMediaMetadata
import com.mochyy.mochymusic.ui.component.selectableSong
import com.mochyy.mochymusic.ui.component.CoverSpot
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.module.catalog.AlbumItem
import com.mochyy.mochymusic.module.catalog.ArtistItem
import com.mochyy.mochymusic.module.catalog.CatalogItem
import com.mochyy.mochymusic.module.catalog.PlaylistItem
import com.mochyy.mochymusic.module.catalog.SongItem

/** Section header in search results with Firma styling. */
@Composable
fun FirmaSearchResultSectionHeader(
    title: String,
    modifier: Modifier = Modifier,
) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 6.dp)
            .semantics { heading() },
    )
}

/**
 * Top result card ported from OpenTune's SearchTopResultCard, wired to Dezzy's [CatalogItem].
 */
@Composable
fun FirmaSearchTopResultCard(
    item: CatalogItem,
    onOpen: () -> Unit,
    onPlay: (() -> Unit)?,
    onShuffle: (() -> Unit)?,
    onMenu: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isArtist = item is ArtistItem
    val artistLabel = stringResource(R.string.firma_search_entity_artist)
    val songLabel = stringResource(R.string.firma_search_entity_song)
    val albumLabel = stringResource(R.string.firma_search_entity_album)
    val playlistLabel = stringResource(R.string.firma_search_entity_playlist)

    val subtitle = when (item) {
        is ArtistItem -> artistLabel
        is SongItem -> listOfNotNull(
            songLabel,
            item.artists.joinToString { it.name }.ifBlank { null },
        ).joinToString(", ")
        is AlbumItem -> listOfNotNull(
            albumLabel,
            item.artists?.joinToString { it.name }?.ifBlank { null },
            item.year?.toString(),
        ).joinToString(", ")
        is PlaylistItem -> listOfNotNull(
            playlistLabel,
            item.author?.name,
            item.songCountText,
        ).joinToString(", ")
    }

    val cs = MaterialTheme.colorScheme
    Surface(
        onClick = onOpen,
        shape = RoundedCornerShape(20.dp),
        color = if (isArtist) cs.primaryContainer.copy(alpha = 0.45f) else cs.surfaceContainerHigh,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .selectableSong((item as? SongItem)?.id, CoverSpot(88.dp, 16.dp)) { (item as SongItem).toMediaMetadata() },
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 16.dp, end = 4.dp),
        ) {
            AsyncImage(
                model = item.thumbnail,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(88.dp)
                    .clip(if (isArtist) CircleShape else RoundedCornerShape(14.dp))
                    .background(cs.surfaceContainerHighest),
            )
            Spacer(Modifier.size(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(
                        if (isArtist) R.string.firma_search_featured_artist else R.string.firma_search_top_result,
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = cs.primary,
                    maxLines = 1,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.titleLarge,
                    color = cs.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (subtitle.isNotBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = cs.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (onPlay != null || onShuffle != null) {
                    Spacer(Modifier.height(10.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (onPlay != null) {
                            Button(
                                onClick = onPlay,
                                contentPadding = ButtonDefaults.ButtonWithIconContentPadding,
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.play),
                                    contentDescription = null,
                                    modifier = Modifier.size(ButtonDefaults.IconSize),
                                )
                                Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                                Text(text = stringResource(R.string.firma_matrix_play), maxLines = 1)
                            }
                        }
                        if (onShuffle != null) {
                            FilledTonalIconButton(onClick = onShuffle) {
                                Icon(
                                    painter = painterResource(R.drawable.shuffle),
                                    contentDescription = stringResource(R.string.firma_matrix_shuffle),
                                )
                            }
                        }
                    }
                }
            }
            IconButton(onClick = onMenu, modifier = Modifier.align(Alignment.Top)) {
                Icon(
                    painter = painterResource(R.drawable.more_vert),
                    contentDescription = stringResource(R.string.firma_matrix_more),
                )
            }
        }
    }
}
