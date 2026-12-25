// ForYouMoods.kt
// "For you" and "Moods" of the Search page, in both faces (design/e84, option A): a carousel of coloured cards in
// different sizes with their covers fanned, then the mood for this time of day, every mood as a pill, and the playlists
// and songs of the chosen one without leaving the page.

package com.mochyy.mochymusic.ui.screens.search

import android.content.Context
import android.util.LruCache
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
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
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.ColorUtils
import androidx.navigation.NavController
import androidx.palette.graphics.Palette
import coil3.compose.AsyncImage
import coil3.imageLoader
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.toBitmap
import com.mochyy.mochymusic.LocalDatabase
import com.mochyy.mochymusic.LocalSyncUtils
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.db.entities.SongEntity
import com.mochyy.mochymusic.models.toMediaMetadata
import com.mochyy.mochymusic.module.catalog.MoodAndGenres
import com.mochyy.mochymusic.module.catalog.PlaylistItem
import com.mochyy.mochymusic.module.catalog.SongItem
import com.mochyy.mochymusic.ui.player.rememberLikeTarget
import com.mochyy.mochymusic.ui.theme.CircleShape
import com.mochyy.mochymusic.ui.theme.RoundedCornerShape
import com.mochyy.mochymusic.ui.utils.resize
import com.mochyy.mochymusic.video.data.engagement.SharedLikeBridge
import com.mochyy.mochymusic.viewmodels.SERVICE_CATEGORY_PREFIX
import com.mochyy.mochymusic.viewmodels.coverKey
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.LocalTime
import kotlin.math.abs

private val CarouselHeight = 250.dp
private val CarouselGap = 10.dp

private val MoodAndGenres.Item.key get() = coverKey(endpoint.browseId, endpoint.params)
private val MoodAndGenres.Item.color get() = genreColor(endpoint.params, title)

private fun NavController.openMood(mood: MoodAndGenres.Item) =
    navigate("genre/${mood.endpoint.browseId}?params=${mood.endpoint.params}")

/** the covers and playlists of each mood, kept as State so a picture that arrives redraws only the card that reads it */
internal class MoodContent(
    val covers: State<Map<String, List<String>>>,
    val playlists: State<Map<String, List<PlaylistItem>>>,
    val request: (String, String?) -> Unit,
    val onPreviewPlaylist: (PlaylistItem) -> Unit,
    val onPlayPlaylist: (PlaylistItem) -> Unit,
)

/** "For you", what this phone's history adds to it, and "Moods" */
internal fun LazyListScope.forYouMoodItems(
    moods: List<MoodAndGenres.Item>,
    genres: List<MoodAndGenres.Item>,
    content: MoodContent,
    extras: SearchExtras,
) {
    item(key = "for_you_cards") {
        ExtraSection(stringResource(R.string.usearch_for_you), extras.firma) { ForYouCarousel(moods, genres, content, extras) }
    }
    searchForYouExtras(extras)
    item(key = "moods") {
        ExtraSection(stringResource(R.string.usearch_moods), extras.firma) { MoodsPanel(moods, content, extras) }
    }
}

// ---------- For you ----------

private class ForYouCard(
    val key: String,
    val title: String,
    val subtitle: String,
    val tint: Color,
    val covers: () -> List<String>,
    /** asks for the covers, once the card is on screen */
    val load: () -> Unit = {},
    val onPlay: () -> Unit,
    val onOpen: () -> Unit = onPlay,
)

/** one column of the carousel: a big card, or two small ones sharing the height by [split] */
private class CardColumn(val width: Dp, val split: Float, val cards: List<ForYouCard>)

private class ColumnShape(val width: Dp, val big: Boolean, val split: Float = 1f)

private val ColumnShapes = listOf(
    ColumnShape(182.dp, big = true),
    ColumnShape(150.dp, big = false),
    ColumnShape(150.dp, big = false, split = 1.55f),
    ColumnShape(214.dp, big = true),
    ColumnShape(168.dp, big = false),
    ColumnShape(150.dp, big = false, split = 1f / 1.55f),
)

private fun columnsOf(cards: List<ForYouCard>): List<CardColumn> = buildList {
    var next = 0
    while (next < cards.size) {
        val shape = ColumnShapes[size % ColumnShapes.size]
        val count = if (shape.big) 1 else 2
        val here = cards.subList(next, minOf(next + count, cards.size))
        // a small one left alone at the end fills its column
        add(CardColumn(if (here.size < count) 182.dp else shape.width, shape.split, here))
        next += here.size
    }
}

@Composable
private fun ForYouCarousel(moods: List<MoodAndGenres.Item>, genres: List<MoodAndGenres.Item>, content: MoodContent, extras: SearchExtras) {
    val moodCards = moods.take(6).map { moodCard(it, content, extras) }
    // four genres, other ones each day
    val today = remember { LocalDate.now().toEpochDay().toInt() }
    val genreCards = remember(genres, today) {
        if (genres.size <= 4) genres else List(4) { genres[Math.floorMod(today * 4 + it, genres.size)] }
    }.map { moodCard(it, content, extras) }

    val topArtist = stringResource(R.string.usearch_card_top_artist)
    val often = stringResource(R.string.usearch_card_often)
    val radios = extras.tops.filterNot { it.second.id.startsWith("LOCAL_") }.take(3).mapIndexed { index, (artist, song) ->
        ForYouCard(
            key = "radio_${artist.id}",
            title = stringResource(R.string.usearch_card_radio_of, artist.artist.name),
            subtitle = if (index == 0) topArtist else often,
            tint = genreColor(null, artist.artist.name),
            covers = { listOfNotNull(artist.artist.thumbnailUrl, song.song.thumbnailUrl) },
            onPlay = { extras.playRadio(song) },
        )
    }
    val forgotten = extras.forgotten.takeIf { it.size >= 3 }?.let { songs ->
        ForYouCard(
            key = "forgotten",
            title = stringResource(R.string.usearch_card_forgotten),
            subtitle = stringResource(R.string.usearch_card_forgotten_sub),
            tint = Color(0xFFB8860B),
            covers = { songs.mapNotNull { it.song.thumbnailUrl }.distinct().take(3) },
            onPlay = extras.playForgotten,
        )
    }
    val discover = extras.discover.takeIf { it.size >= 3 }?.let { songs ->
        ForYouCard(
            key = "discover",
            title = stringResource(R.string.usearch_card_discover),
            subtitle = stringResource(R.string.usearch_card_discover_sub),
            tint = Color(0xFF7A4DE0),
            covers = { songs.map { it.thumbnail }.distinct().take(3) },
            onPlay = extras.playDiscover,
        )
    }

    val cards = buildList {
        addAll(moodCards.take(3))
        radios.getOrNull(1)?.let { add(it) }
        moodCards.getOrNull(3)?.let { add(it) }
        forgotten?.let { add(it) }
        radios.getOrNull(0)?.let { add(it) }
        discover?.let { add(it) }
        addAll(moodCards.drop(4))
        genreCards.firstOrNull()?.let { add(it) }
        radios.getOrNull(2)?.let { add(it) }
        addAll(genreCards.drop(1))
    }.distinctBy { it.key }

    LazyRow(
        modifier = Modifier.height(CarouselHeight),
        contentPadding = PaddingValues(horizontal = extraMargin(extras.firma)),
        horizontalArrangement = Arrangement.spacedBy(CarouselGap),
    ) {
        items(columnsOf(cards), key = { it.cards.first().key }) { column ->
            Column(Modifier.width(column.width).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(CarouselGap)) {
                column.cards.forEachIndexed { index, card ->
                    val weight = if (column.cards.size == 2 && index == 0) column.split else 1f
                    CoverFanCard(card, big = column.cards.size == 1, firma = extras.firma, modifier = Modifier.weight(weight).fillMaxWidth())
                }
            }
        }
    }
}

@Composable
private fun moodCard(mood: MoodAndGenres.Item, content: MoodContent, extras: SearchExtras): ForYouCard {
    val phrase = moodPhrase(mood)?.let { stringResource(it) }.orEmpty()
    return ForYouCard(
        key = mood.key,
        title = mood.title,
        subtitle = phrase,
        tint = mood.color,
        covers = { content.covers.value[mood.key].orEmpty() },
        load = { content.request(mood.endpoint.browseId, mood.endpoint.params) },
        onPlay = {
            val playlist = content.playlists.value[mood.key]?.firstOrNull()
            if (playlist != null) content.onPlayPlaylist(playlist) else extras.navController.openMood(mood)
        },
        onOpen = { extras.navController.openMood(mood) },
    )
}

private fun moodPhrase(mood: MoodAndGenres.Item): Int? = when (genreArtOrNull(mood.endpoint.params)?.image) {
    R.drawable.genre_energize -> R.string.usearch_mood_energize
    R.drawable.genre_focus -> R.string.usearch_mood_focus
    R.drawable.genre_sleep -> R.string.usearch_mood_sleep
    R.drawable.genre_workout -> R.string.usearch_mood_workout
    R.drawable.genre_party -> R.string.usearch_mood_party
    R.drawable.genre_gaming -> R.string.usearch_mood_gaming
    R.drawable.genre_commute -> R.string.usearch_mood_commute
    R.drawable.genre_feelgood -> R.string.usearch_mood_feelgood
    R.drawable.genre_chill -> R.string.usearch_mood_chill
    R.drawable.genre_romance -> R.string.usearch_mood_romance
    R.drawable.genre_sad -> R.string.usearch_mood_sad
    else -> null
}

@Composable
private fun CoverFanCard(card: ForYouCard, big: Boolean, firma: Boolean, modifier: Modifier) {
    LaunchedEffect(card.key) { card.load() }
    val covers = card.covers().take(if (big) 3 else 2)
    val shape = RoundedCornerShape(if (firma) 28.dp else 24.dp)
    Box(
        modifier = modifier
            .clip(shape)
            .vividBackground(covers.firstOrNull(), card.tint)
            .border(1.dp, Color.White.copy(alpha = 0.12f), shape)
            .clickable(onClick = card.onOpen),
    ) {
        // the first cover, the one that gives the card its colour, goes on top
        CoverFan(covers.reversed(), big, Modifier.align(Alignment.TopEnd))
        Column(
            Modifier
                .align(Alignment.BottomStart)
                .padding(start = if (big) 16.dp else 14.dp, end = if (big) 60.dp else 12.dp, bottom = if (big) 15.dp else 12.dp),
        ) {
            Text(
                text = card.title,
                color = Color.White,
                fontSize = if (big) 21.sp else 15.sp,
                lineHeight = if (big) 24.sp else 18.sp,
                fontWeight = if (firma) FontWeight.Medium else FontWeight.Bold,
                maxLines = if (big) 3 else 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (card.subtitle.isNotEmpty()) {
                Text(
                    text = card.subtitle,
                    color = Color.White.copy(alpha = 0.82f),
                    fontSize = if (big) 12.5.sp else 11.5.sp,
                    lineHeight = if (big) 16.sp else 14.sp,
                    maxLines = if (big) 2 else 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
        if (big) PlayDot(40.dp, Modifier.align(Alignment.BottomEnd).padding(13.dp), card.onPlay)
    }
}

@Composable
private fun CoverFan(covers: List<String>, big: Boolean, modifier: Modifier) {
    val size = if (big) 88.dp else 50.dp
    val step = if (big) 27 else 21
    val shape = RoundedCornerShape(if (big) 18.dp else 12.dp)
    val turns = when (covers.size) {
        3 -> floatArrayOf(-14f, -3f, 11f)
        2 -> floatArrayOf(-11f, 7f)
        else -> floatArrayOf(8f)
    }
    Box(modifier.padding(top = if (big) 18.dp else 9.dp, end = if (big) 14.dp else 11.dp)) {
        covers.forEachIndexed { index, url ->
            AsyncImage(
                model = url.resize(300, 300),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .offset(x = (-(covers.size - 1 - index) * step).dp, y = (index * 5).dp)
                    .size(size)
                    .graphicsLayer {
                        rotationZ = turns[index]
                        shadowElevation = 8.dp.toPx()
                        this.shape = shape
                        clip = true
                    }
                    .background(Color.White.copy(alpha = 0.12f))
                    .border(1.dp, Color.White.copy(alpha = 0.22f), shape),
            )
        }
    }
}

@Composable
private fun PlayDot(size: Dp, modifier: Modifier, onClick: () -> Unit) {
    Box(modifier.size(size).clip(CircleShape).background(Color.White).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(
            painter = painterResource(R.drawable.play),
            contentDescription = stringResource(R.string.usearch_mix_play),
            tint = Color(0xFF141416),
            modifier = Modifier.size(size * 0.55f),
        )
    }
}

// ---------- card colour ----------

private val vividColors = LruCache<String, Int>(96)

/** the cover's own colour, strong at the top left and deep where the name goes; [fallback] until it is read, or if it is grey */
@Composable
private fun Modifier.vividBackground(cover: String?, fallback: Color): Modifier {
    val context = LocalContext.current
    val read by produceState(cover?.let { vividColors.get(it) }?.let { Color(it) }, cover) {
        value = cover?.let { url -> vividColors.get(url)?.let { Color(it) } ?: readVivid(context, url) }
    }
    val base = read ?: Color(vivid(fallback.toArgb()) ?: fallback.toArgb())
    val top = animateColorAsState(base, tween(600), label = "cardVivid")
    val bottom = animateColorAsState(remember(base) { deep(base) }, tween(600), label = "cardDeep")
    // read in draw only: the colour fading in repaints the card without recomposing it
    return drawBehind {
        drawRect(Brush.linearGradient(listOf(top.value, bottom.value), start = Offset(size.width * 0.1f, 0f), end = Offset(size.width * 0.6f, size.height)))
    }
}

private suspend fun readVivid(context: Context, url: String): Color? = try {
    withContext(Dispatchers.IO) {
        val request = ImageRequest.Builder(context).data(url.resize(120, 120)).size(100, 100).allowHardware(false).build()
        val bitmap = context.imageLoader.execute(request).image?.toBitmap() ?: return@withContext null
        val argb = Palette.from(bitmap).maximumColorCount(12).generate().swatches
            .maxByOrNull { swatch ->
                val (_, saturation, lightness) = swatch.hsl
                swatch.population * (0.15f + saturation) * (1.15f - abs(lightness - 0.45f) * 1.6f).coerceAtLeast(0.1f)
            }?.rgb?.let { vivid(it) } ?: return@withContext null
        vividColors.put(url, argb)
        Color(argb)
    }
} catch (e: CancellationException) {
    throw e
} catch (_: Exception) {
    null
}

/** keeps the hue, lifts the saturation and holds the light where white text still reads; null for a grey */
private fun vivid(argb: Int): Int? {
    val hsl = FloatArray(3)
    ColorUtils.colorToHSL(argb, hsl)
    if (hsl[1] < 0.1f) return null
    hsl[1] = hsl[1].coerceIn(0.5f, 0.78f)
    // yellows and greens look lighter than they measure
    hsl[2] = hsl[2].coerceIn(0.34f, if (hsl[0] in 40f..190f) 0.38f else 0.46f)
    return ColorUtils.HSLToColor(hsl)
}

private fun deep(color: Color): Color {
    val hsl = FloatArray(3)
    ColorUtils.colorToHSL(color.toArgb(), hsl)
    hsl[2] = 0.15f
    return Color(ColorUtils.HSLToColor(hsl))
}

// ---------- Moods ----------

/** the mood that suits the hour, when YouTube offers it */
private fun moodForHour(moods: List<MoodAndGenres.Item>, hour: Int): MoodAndGenres.Item? {
    val wanted = when (hour) {
        in 5..11 -> listOf(R.drawable.genre_energize, R.drawable.genre_feelgood, R.drawable.genre_focus)
        in 12..18 -> listOf(R.drawable.genre_chill, R.drawable.genre_feelgood, R.drawable.genre_focus)
        in 19..22 -> listOf(R.drawable.genre_romance, R.drawable.genre_chill, R.drawable.genre_party)
        else -> listOf(R.drawable.genre_sleep, R.drawable.genre_chill)
    }
    return wanted.firstNotNullOfOrNull { image -> moods.firstOrNull { genreArtOrNull(it.endpoint.params)?.image == image } }
}

@Composable
private fun MoodsPanel(moods: List<MoodAndGenres.Item>, content: MoodContent, extras: SearchExtras) {
    val hour = remember { LocalTime.now().hour }
    val now = remember(moods, hour) { moodForHour(moods, hour) }
    var chosenKey by rememberSaveable { mutableStateOf<String?>(null) }
    // a music service's own categories have no lists to show here: those open their page
    val chosen = (moods.firstOrNull { it.key == chosenKey } ?: now ?: moods.first())
        .takeUnless { it.endpoint.browseId.startsWith(SERVICE_CATEGORY_PREFIX) }
    val margin = extraMargin(extras.firma)

    Column {
        if (now != null) {
            NowBanner(now, hour, content, extras, Modifier.padding(horizontal = margin).padding(bottom = 14.dp)) { chosenKey = now.key }
        }
        // the two rows sit in one scroller so they slide together
        Column(
            modifier = Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = margin),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            repeat(2) { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    moods.filterIndexed { index, _ -> index % 2 == row }.forEach { mood ->
                        MoodPill(mood, chosen?.key == mood.key, content, extras.firma) {
                            if (mood.endpoint.browseId.startsWith(SERVICE_CATEGORY_PREFIX)) extras.navController.openMood(mood) else chosenKey = mood.key
                        }
                    }
                }
            }
        }
        if (chosen != null) ChosenMood(chosen, content, extras)
    }
}

@Composable
private fun NowBanner(mood: MoodAndGenres.Item, hour: Int, content: MoodContent, extras: SearchExtras, modifier: Modifier, onClick: () -> Unit) {
    val card = moodCard(mood, content, extras)
    LaunchedEffect(card.key) { card.load() }
    val covers = card.covers().take(2)
    val shape = RoundedCornerShape(if (extras.firma) 28.dp else 24.dp)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(124.dp)
            .clip(shape)
            .vividBackground(covers.firstOrNull(), card.tint)
            .border(1.dp, Color.White.copy(alpha = 0.12f), shape)
            .clickable(onClick = onClick),
    ) {
        CoverFan(covers.reversed(), big = false, modifier = Modifier.align(Alignment.TopEnd))
        Column(Modifier.padding(start = 18.dp, top = 16.dp, end = 100.dp)) {
            Text(
                text = stringResource(
                    when (hour) {
                        in 5..11 -> R.string.usearch_now_morning
                        in 12..18 -> R.string.usearch_now_afternoon
                        else -> R.string.usearch_now_night
                    },
                ),
                color = Color.White.copy(alpha = 0.82f),
                fontSize = 12.5.sp,
                maxLines = 1,
            )
            Text(
                text = mood.title,
                color = Color.White,
                fontSize = 22.sp,
                lineHeight = 26.sp,
                fontWeight = if (extras.firma) FontWeight.Medium else FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(vertical = 2.dp),
            )
            Text(card.subtitle, color = Color.White.copy(alpha = 0.82f), fontSize = 12.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        PlayDot(40.dp, Modifier.align(Alignment.BottomEnd).padding(13.dp), card.onPlay)
    }
}

@Composable
private fun MoodPill(mood: MoodAndGenres.Item, selected: Boolean, content: MoodContent, firma: Boolean, onClick: () -> Unit) {
    LaunchedEffect(mood.key) { content.request(mood.endpoint.browseId, mood.endpoint.params) }
    val scheme = MaterialTheme.colorScheme
    val color = mood.color
    val back = when {
        selected && firma -> scheme.primary
        selected -> color
        firma -> lerp(scheme.surfaceVariant, color, 0.2f)
        else -> lerp(SearchColors.Tile, color, 0.26f)
    }
    val ink = when {
        selected && firma -> scheme.onPrimary
        selected -> Color.White
        firma -> scheme.onSurface
        else -> SearchColors.Primary
    }
    Row(
        modifier = Modifier.height(46.dp).clip(CircleShape).background(back).clickable(onClick = onClick).padding(start = 6.dp, end = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(38.dp).clip(CircleShape).background(if (selected) Color.White else color).padding(2.dp)) {
            AsyncImage(
                model = content.covers.value[mood.key]?.firstOrNull()?.resize(120, 120),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().clip(CircleShape).background(color),
            )
        }
        Spacer(Modifier.width(8.dp))
        Text(mood.title, color = ink, fontSize = 14.sp, fontWeight = if (firma) FontWeight.Medium else FontWeight.SemiBold, maxLines = 1)
    }
}

/** the chosen mood's playlists, then songs from the first of them */
@Composable
private fun ChosenMood(mood: MoodAndGenres.Item, content: MoodContent, extras: SearchExtras) {
    val playlists = content.playlists.value[mood.key].orEmpty()
    if (playlists.isEmpty()) return
    val firma = extras.firma
    val margin = extraMargin(firma)
    val first = playlists.first()
    LaunchedEffect(first.id) { extras.loadMoodSongs(first.id) }

    Row(Modifier.fillMaxWidth().padding(start = margin, end = margin, top = 14.dp, bottom = 9.dp), verticalAlignment = Alignment.CenterVertically) {
        MoodHeading(stringResource(R.string.usearch_mood_lists, mood.title), firma, Modifier.weight(1f))
        Text(
            text = stringResource(R.string.usearch_see_all),
            color = if (firma) MaterialTheme.colorScheme.primary else SearchColors.Secondary,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.clip(CircleShape).clickable { extras.navController.openMood(mood) }.padding(horizontal = 6.dp, vertical = 4.dp),
        )
    }
    ExtraRow(firma) {
        items(playlists.take(12), key = { it.id }) { playlist ->
            Column(Modifier.width(122.dp).clickable { content.onPreviewPlaylist(playlist) }) {
                Box {
                    ExtraPicture(playlist.thumbnail?.resize(360, 360), 122.dp, 122.dp, RoundedCornerShape(18.dp), firma)
                    PlayDot(32.dp, Modifier.align(Alignment.BottomEnd).padding(8.dp)) { content.onPlayPlaylist(playlist) }
                }
                Spacer(Modifier.height(7.dp))
                ExtraText(playlist.title, 13, firma)
                (playlist.songCountText ?: playlist.author?.name)?.let { ExtraText(it, 11.5f, firma, quiet = true) }
            }
        }
    }

    val songs = extras.moodSongs[first.id].orEmpty()
    if (songs.isEmpty()) return
    MoodHeading(
        stringResource(R.string.usearch_mood_songs, mood.title),
        firma,
        Modifier.padding(start = margin, end = margin, top = 18.dp, bottom = 5.dp),
    )
    songs.take(5).forEachIndexed { index, song -> MoodSongRow(song, firma) { extras.playSongs(mood.title, songs, index) } }
}

@Composable
private fun MoodHeading(text: String, firma: Boolean, modifier: Modifier) {
    Text(
        text = text,
        color = if (firma) MaterialTheme.colorScheme.onBackground else SearchColors.Primary,
        fontSize = 14.5.sp,
        fontWeight = if (firma) FontWeight.Medium else FontWeight.SemiBold,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier,
    )
}

@Composable
private fun MoodSongRow(song: SongItem, firma: Boolean, onClick: () -> Unit) {
    val context = LocalContext.current
    val database = LocalDatabase.current
    val syncUtils = LocalSyncUtils.current
    val saved by database.song(song.id).collectAsState(initial = null)
    val liked = saved?.song?.liked == true
    val likeTarget = rememberLikeTarget()
    val artists = song.artists.joinToString { it.name }
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(start = extraMargin(firma), end = extraMargin(firma) - 12.dp).height(62.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ExtraPicture(song.thumbnail.resize(160, 160), 48.dp, 48.dp, RoundedCornerShape(12.dp), firma)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            ExtraText(song.title, 15, firma)
            ExtraText(artists, 12, firma, quiet = true)
        }
        Box(
            modifier = Modifier
                .size(48.dp)
                .then(likeTarget.modifier)
                .clip(CircleShape)
                .clickable {
                    // the heart flies as everywhere else, then the song is saved like the song menu does
                    likeTarget.like(liked) {
                        database.transaction {
                            val known = saved
                            val changed: SongEntity
                            if (known == null) {
                                insert(song.toMediaMetadata(), SongEntity::toggleLike)
                                changed = song.toMediaMetadata().toSongEntity().let(SongEntity::toggleLike)
                            } else {
                                changed = known.song.toggleLike()
                                update(changed)
                            }
                            syncUtils.likeSong(changed)
                            SharedLikeBridge.syncFromMusic(context, changed, artists)
                        }
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(if (liked) R.drawable.favorite else R.drawable.favorite_border),
                contentDescription = stringResource(R.string.action_like),
                tint = when {
                    liked -> MaterialTheme.colorScheme.error
                    firma -> MaterialTheme.colorScheme.onSurfaceVariant
                    else -> SearchColors.Secondary
                },
                modifier = Modifier.size(22.dp),
            )
        }
    }
}
