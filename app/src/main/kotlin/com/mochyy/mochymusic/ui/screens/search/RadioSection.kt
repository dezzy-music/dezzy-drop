// RadioSection.kt

package com.mochyy.mochymusic.ui.screens.search

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.db.entities.Artist
import com.mochyy.mochymusic.db.entities.Song
import com.mochyy.mochymusic.module.catalog.PlaylistItem
import com.mochyy.mochymusic.module.catalog.BrowseResult

// the radio squares' colours, from the approved mockup
private val RadioColors = listOf(
    Color(0xFF9A9A9A) to Color(0xFF4C4C4C),
    Color(0xFF2B2FD6) to Color(0xFF8A3A5A),
    Color(0xFF7A2A2A) to Color(0xFF3A1A1A),
    Color(0xFF6A4A7A) to Color(0xFFA05050),
    Color(0xFF1A4A3A) to Color(0xFF4A3A3A),
    Color(0xFFA050D0) to Color(0xFFD070A0),
)

// Dezzy's Midnight star (the shape of res/drawable/ic_app_fg_star_1.xml), in white
private val MidnightStar: Path by lazy {
    PathParser().parsePathString("M233,840L298,559L80,370L368,345L480,80L592,345L880,370L662,559L727,840L480,691L233,840Z").toPath()
}

/** "Radio" (3 x 2 squares) from YouTube's "Mixed for you", "Tus mixes" (big cards) from the play history, and the other YouTube rows */
internal fun LazyListScope.radioItems(
    sections: List<BrowseResult.Item>,
    historyMixes: List<Pair<Artist, Song>>,
    onPlayHistory: (Song) -> Unit,
    onPlay: (PlaylistItem) -> Unit,
) {
    val lists = sections.map { s -> s.title to s.items.filterIsInstance<PlaylistItem>() }.filter { it.second.isNotEmpty() }
    val radio = lists.firstOrNull()?.second?.take(6)
    if (radio != null) {
        item(key = "radio_header") { SearchSectionHeader(title = stringResource(R.string.search_radio), ruleAbove = false) }
        item(key = "radio_grid") {
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = SearchHorizontalPadding),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                radio.chunked(3).forEachIndexed { rowIndex, row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        row.forEachIndexed { i, mix ->
                            RadioSquare(mix, RadioColors[(rowIndex * 3 + i) % RadioColors.size], { onPlay(mix) }, Modifier.weight(1f))
                        }
                        repeat(3 - row.size) { Box(Modifier.weight(1f)) }
                    }
                }
            }
        }
    }
    if (historyMixes.isNotEmpty()) {
        item(key = "history_mixes") {
            Column {
                SearchSectionHeader(title = stringResource(R.string.search_your_mixes), ruleAbove = false)
                LazyRow(
                    contentPadding = PaddingValues(horizontal = SearchHorizontalPadding),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(historyMixes, key = { it.first.id }) { (artist, song) ->
                        MixCard(
                            title = stringResource(R.string.search_mix_of, artist.title),
                            subtitle = null,
                            image = artist.thumbnailUrl ?: song.thumbnailUrl,
                        ) { onPlayHistory(song) }
                    }
                }
            }
        }
    }
    if (radio == null && historyMixes.isEmpty()) return
    lists.drop(1).forEachIndexed { index, (title, mixes) ->
        item(key = "mixrow_$index") {
            Column {
                SearchSectionHeader(title = title.orEmpty(), ruleAbove = false)
                LazyRow(
                    contentPadding = PaddingValues(horizontal = SearchHorizontalPadding),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(mixes, key = { it.id }) { mix -> MixCard(mix.title, mix.author?.name ?: mix.songCountText, mix.thumbnail) { onPlay(mix) } }
                }
            }
        }
    }
    item(key = "radio_gap") { androidx.compose.foundation.layout.Spacer(Modifier.height(22.dp)) }
}

@Composable
private fun RadioSquare(mix: PlaylistItem, colors: Pair<Color, Color>, onClick: () -> Unit, modifier: Modifier) {
    Box(
        modifier = modifier
            .aspectRatio(1f)
            .clip(RoundedCornerShape(18.dp))
            .background(
                Brush.radialGradient(
                    listOf(colors.first, colors.second),
                    center = Offset(110f, 60f),
                    radius = 420f,
                ),
            )
            .clickable(onClick = onClick),
    ) {
        Canvas(Modifier.align(Alignment.Center).size(width = 40.dp, height = 40.dp)) {
            val m = Matrix()
            m.scale(size.width / 800f, size.height / 760f)
            m.translate(-80f, -80f)
            drawPath(Path().apply { addPath(MidnightStar); transform(m) }, Color.White)
        }
        Text(
            text = mix.title,
            color = Color.White,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.align(Alignment.BottomStart).padding(10.dp),
        )
    }
}

@Composable
private fun MixCard(title: String, subtitle: String?, image: String?, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .width(250.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(SearchColors.Tile)
            .clickable(onClick = onClick),
    ) {
        AsyncImage(
            model = image,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxWidth().height(170.dp).background(SearchColors.TileHigh),
        )
        Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp), color = SearchColors.Primary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            subtitle?.let {
                Text(it, style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp), color = SearchColors.Secondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}
