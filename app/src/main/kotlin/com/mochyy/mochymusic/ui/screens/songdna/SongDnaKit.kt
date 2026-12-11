// SongDnaKit.kt: what the Song DNA screens share: the song's facts, the mix lookup on YouTube Music, the colour read from the cover,
// the entrance animations, the double helix (one Canvas), the loading skeleton and the small text helpers.

package com.mochyy.mochymusic.ui.screens.songdna

import android.content.Context
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Icon
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.em
import androidx.compose.runtime.withFrameNanos
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.palette.graphics.Palette
import coil3.imageLoader
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.toBitmap
import android.util.LruCache
import com.mochyy.mochymusic.ui.component.pressBounce
import com.mochyy.mochymusic.songdna.rankAmongArtist
import com.mochyy.mochymusic.songdna.helixDepth
import com.mochyy.mochymusic.songdna.helixSide
import com.mochyy.mochymusic.songdna.strandAlpha
import com.mochyy.mochymusic.songdna.strandWidthDp
import com.mochyy.mochymusic.songdna.rungClose
import com.mochyy.mochymusic.songdna.darkenForWhiteText
import kotlin.math.max
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mochyy.mochymusic.LocalPlayerAwareWindowInsets
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.db.MusicDatabase
import com.mochyy.mochymusic.db.entities.Song
import com.mochyy.mochymusic.models.MediaMetadata
import com.mochyy.mochymusic.models.toMediaMetadata
import com.mochyy.mochymusic.songdna.DnaPlay
import com.mochyy.mochymusic.songdna.MixCandidate
import com.mochyy.mochymusic.songdna.MixReason
import com.mochyy.mochymusic.songdna.buildMix
import com.mochyy.mochymusic.songdna.canMix
import com.mochyy.mochymusic.songdna.pickPartner
import com.mochyy.mochymusic.ui.screens.calls.reducedMotion
import com.mochyy.mochymusic.ui.screens.social.SocialIconButton
import com.mochyy.mochymusic.ui.screens.social.socialTextStyle
import com.mochyy.mochymusic.backend.CatalogBackend
import com.mochyy.mochymusic.module.catalog.ArtistItem
import com.mochyy.mochymusic.module.catalog.SongItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.Month
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.PI

internal val DnaCardColor = Color(0xFF0F0F0F)
internal val DnaChipColor = Color(0xFF2A2A2A)
internal val DnaBarRest = Color(0xFF3A3A3A)
internal val DnaGray = Color(0xFFB8B8B8)
internal val DnaMuted = Color(0xFF7A7A7A)
internal val DnaAccent = Color(0xFF88FF76)
internal val Emphasized = CubicBezierEasing(0.2f, 0f, 0f, 1f)

// ---- the song and its plays ----

/** What the screens show about the song; every field is only filled when it is really known. */
internal data class DnaSongInfo(
    val id: String,
    val title: String,
    val artistNames: String,
    val artistId: String?,
    val artistName: String?,
    val albumName: String?,
    val thumbnail: String?,
    val genre: String?,
    val year: Int?,
    val explicit: Boolean,
    val isLocal: Boolean,
    val media: MediaMetadata?,
)

/** [rank] = the song's place among the artist's songs by your plays (null when it is the only one played or unknown). */
internal data class DnaLoaded(val info: DnaSongInfo?, val plays: List<DnaPlay>, val rank: Int? = null)

/** The song from the library, or (a song only being played, not saved) from what the player says; null when neither knows it. */
internal suspend fun loadDnaSong(database: MusicDatabase, id: String, playing: MediaMetadata?): DnaLoaded = withContext(Dispatchers.IO) {
    val song = database.getSongById(id)
    val info = when {
        song != null -> DnaSongInfo(
            id = id,
            title = song.song.title,
            artistNames = song.artists.joinToString { it.name },
            artistId = song.artists.firstOrNull()?.id,
            artistName = song.artists.firstOrNull()?.name,
            albumName = (song.album?.title ?: song.song.albumName)?.takeIf { it.isNotBlank() },
            thumbnail = song.song.thumbnailUrl,
            genre = song.song.genre?.takeIf { it.isNotBlank() },
            year = song.song.year,
            explicit = song.song.explicit,
            isLocal = song.song.isLocal || song.song.localUri != null || id.startsWith("LOCAL_"),
            media = song.toMediaMetadata(),
        )
        playing != null && playing.id == id -> DnaSongInfo(
            id = id,
            title = playing.title,
            artistNames = playing.artists.joinToString { it.name },
            artistId = playing.artists.firstOrNull()?.id,
            artistName = playing.artists.firstOrNull()?.name,
            albumName = playing.album?.title?.takeIf { it.isNotBlank() },
            thumbnail = playing.thumbnailUrl,
            genre = null,
            year = null,
            explicit = playing.explicit,
            isLocal = playing.localUri != null || id.startsWith("LOCAL_"),
            media = playing,
        )
        else -> null
    }
    val plays = if (info == null) emptyList() else database.eventsOfSong(id).map { DnaPlay(it.timestamp, it.playTime) }
    val rank = info?.artistId?.let { artist -> rankAmongArtist(id, database.playCountsOfArtist(artist)) }
    DnaLoaded(info, plays, rank)
}

// ---- the mix ----

internal data class MixSong(val media: MediaMetadata, val reason: MixReason?)

internal data class MixResult(
    val seed: ArtistItem?,
    val partner: ArtistItem?,
    val related: List<ArtistItem>,
    val songs: List<MixSong>,
)

private val mixCache = ConcurrentHashMap<String, MixResult>()

internal fun forgetMix(songId: String) {
    mixCache.keys.removeAll { it.startsWith("$songId#") }
}

/** The song's artist and its [partnerIndex]-th related artist on YouTube Music; null when YouTube could not be reached. */
internal suspend fun fetchMix(database: MusicDatabase, info: DnaSongInfo, partnerIndex: Int): MixResult? {
    val artistId = info.artistId
    if (artistId == null || !canMix(info.id, info.isLocal, artistId)) return null
    val key = "${info.id}#$partnerIndex"
    mixCache[key]?.let { return it }
    val result = withContext(Dispatchers.IO) {
        runCatching {
            val seedPage = CatalogBackend.artist(artistId).getOrNull() ?: return@runCatching null
            val seedItems = seedPage.sections.flatMap { it.items }
            val related = seedItems.filterIsInstance<ArtistItem>().filter { it.id != artistId }.distinctBy { it.id }.take(6)
            val partner = pickPartner(related, partnerIndex)
            val partnerItems = partner?.let { CatalogBackend.artist(it.id).getOrNull() }?.sections?.flatMap { it.items }.orEmpty()
            val seedSongs = seedItems.filterIsInstance<SongItem>()
            val partnerSongs = partnerItems.filterIsInstance<SongItem>()
            val genreSongs: List<Song> = info.genre?.let { database.songsOfGenre(it, info.id, 6) }.orEmpty()

            // a song from an artist's own page counts as that artist's even when YouTube lists no id for it
            fun SongItem.candidate(owner: String?) =
                MixCandidate(id, artists.mapNotNull { it.id }.toSet() + setOfNotNull(owner), null)
            val byId = LinkedHashMap<String, MediaMetadata>()
            (seedSongs + partnerSongs).forEach { byId.putIfAbsent(it.id, it.toMediaMetadata()) }
            genreSongs.forEach { byId.putIfAbsent(it.id, it.toMediaMetadata()) }
            val entries = buildMix(
                seedSongId = info.id,
                seedArtistId = artistId,
                partnerArtistId = partner?.id,
                seedGenre = info.genre,
                seedSongs = seedSongs.map { it.candidate(artistId) },
                partnerSongs = partnerSongs.map { it.candidate(partner?.id) },
                genreSongs = genreSongs.map { s -> MixCandidate(s.id, s.artists.map { it.id }.toSet(), s.song.genre) },
            )
            MixResult(
                seed = seedPage.artist,
                partner = partner,
                related = related,
                songs = entries.mapNotNull { e -> byId[e.id]?.let { MixSong(it, e.reason) } },
            )
        }.getOrNull()
    }
    if (result != null) mixCache[key] = result
    return result
}

// ---- colour of the cover ----

private val toneCache = LruCache<String, Int>(64)

/** The tone of a cover (opaque 0xRRGGBB, medium saturation and bright), read once from a small copy of it; null until read or when it can't be. */
@Composable
internal fun rememberDnaTone(url: String?): androidx.compose.runtime.State<Int?> {
    val context = LocalContext.current
    return produceState<Int?>(url?.let { toneCache[it] }, url) {
        if (url == null || value != null) return@produceState
        value = withContext(Dispatchers.IO) {
            runCatching {
                val request = ImageRequest.Builder(context).data(url).size(100, 100).allowHardware(false).build()
                val bitmap = context.imageLoader.execute(request).image?.toBitmap() ?: return@runCatching null
                val palette = Palette.from(bitmap).maximumColorCount(16).resizeBitmapArea(100 * 100).generate()
                val swatch = palette.vibrantSwatch ?: palette.lightVibrantSwatch ?: palette.dominantSwatch ?: return@runCatching null
                val hsv = FloatArray(3)
                android.graphics.Color.colorToHSV(swatch.rgb, hsv)
                hsv[1] = hsv[1].coerceIn(0.2f, 0.65f)
                hsv[2] = 0.95f
                android.graphics.Color.HSVToColor(hsv) and 0xFFFFFF
            }.getOrNull()
        }?.also { toneCache.put(url, it) }
    }
}

internal fun dnaColor(rgb: Int): Color = Color(0xFF000000.toInt() or rgb)

/** The cover's colour as a veil at the top of the screen (dark enough for white text, 4.5:1) fading into black. */
@Composable
internal fun DnaBackdrop(tone: Int?, height: Dp = 640.dp, strength: Float = 0.95f) {
    val veil = animateColorAsState(dnaColor(darkenForWhiteText(tone ?: 0x3A3A44)), tween(700), label = "dnaVeil")
    Box(
        Modifier
            .fillMaxWidth()
            .height(height)
            .drawBehind {
                val c = veil.value
                drawRect(
                    Brush.radialGradient(
                        0f to c.copy(alpha = strength),
                        0.55f to c.copy(alpha = strength * 0.28f),
                        0.78f to Color.Transparent,
                        center = Offset(size.width / 2f, 0f),
                        radius = size.height * 0.95f,
                    ),
                )
                drawRect(Brush.verticalGradient(0.4f to Color.Transparent, 0.94f to Color.Black))
            },
    )
}

// ---- looks ----

@Composable
internal fun dnaReduced(): Boolean = reducedMotion(LocalContext.current)

/** A piece of the screen that rises 24 dp while fading in, 40 ms after the one before ([order]); only the first time, and still when motion is reduced. */
@Composable
internal fun Modifier.dnaRise(order: Int): Modifier {
    val reduced = dnaReduced()
    var played by rememberSaveable { mutableStateOf(false) }
    val progress = remember { Animatable(if (reduced || played) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (!reduced && !played) {
            delay(order * 40L)
            progress.animateTo(1f, tween(420, easing = Emphasized))
            played = true
        }
    }
    return graphicsLayer {
        alpha = progress.value
        translationY = (1f - progress.value) * 24.dp.toPx()
    }
}

/** A tap that squishes under the finger (pressBounce) and springs back; put it first in the chain so the background squishes too. */
@Composable
internal fun Modifier.dnaTap(onClick: () -> Unit, enabled: Boolean = true): Modifier {
    val source = remember { MutableInteractionSource() }
    val bounce = if (dnaReduced()) this else this.pressBounce(source)
    return bounce.clickable(interactionSource = source, indication = null, enabled = enabled, role = Role.Button, onClick = onClick)
}

@Composable
internal fun dnaTopPadding(): Dp = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()

@Composable
internal fun dnaBottomPadding(): Dp = LocalPlayerAwareWindowInsets.current.asPaddingValues().calculateBottomPadding()

/** Back button, the label in the middle and an optional icon button at the end (the same 48 dp glass buttons everywhere). */
@Composable
internal fun DnaTopBar(label: String, onBack: () -> Unit, endIcon: Int? = null, endDescription: String = "", onEnd: () -> Unit = {}) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = dnaTopPadding() + 8.dp, bottom = 8.dp),
    ) {
        SocialIconButton(R.drawable.arrow_back, stringResource(R.string.songdna_back), onBack)
        Text(
            label,
            style = socialTextStyle(13, FontWeight.SemiBold, Color.White.copy(alpha = 0.85f)),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            modifier = Modifier.weight(1f).padding(horizontal = 8.dp).semantics { heading() },
        )
        if (endIcon != null) SocialIconButton(endIcon, endDescription, onEnd) else Spacer(Modifier.width(48.dp))
    }
}

/** The dark card of the Stats screen. */
@Composable
internal fun DnaCard(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier
            .then(if (onClick != null) Modifier.dnaTap(onClick) else Modifier)
            .fillMaxWidth()
            .clip(RoundedCornerShape(26.dp))
            .background(DnaCardColor)
            .padding(horizontal = 20.dp, vertical = 16.dp),
        content = content,
    )
}

/** A pill chip. [glass] = white 14 % (on the tinted screens, where white text keeps 4.5:1 because the veil is dark enough). */
@Composable
internal fun DnaChip(text: String, modifier: Modifier = Modifier, icon: Int? = null, glass: Boolean = false, tint: Color? = null) {
    Row(
        modifier
            .heightIn(min = if (glass) 40.dp else 32.dp)
            .clip(RoundedCornerShape(50))
            .background(tint ?: if (glass) Color.White.copy(alpha = 0.14f) else DnaChipColor)
            .padding(horizontal = if (glass || tint != null) 14.dp else 12.dp, vertical = if (tint != null) 6.dp else 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(6.dp),
    ) {
        if (icon != null) Icon(painterResource(icon), contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
        Text(text, style = socialTextStyle(13, FontWeight.SemiBold), maxLines = 1)
    }
}

/** The big pill button: white with black text, or glass with white text; 54 dp, bounces under the finger. */
@Composable
internal fun DnaPill(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: Int? = null,
    solid: Boolean = true,
    ink: Color = Color.Black,
    enabled: Boolean = true,
    minHeight: Dp = 54.dp,
) {
    val content = if (solid) ink else Color.White
    Row(
        modifier
            .dnaTap(onClick, enabled)
            .heightIn(min = minHeight)
            .clip(RoundedCornerShape(50))
            .background(if (solid) Color.White else Color.White.copy(alpha = 0.14f))
            .padding(horizontal = 20.dp),
        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(painterResource(icon), contentDescription = null, tint = content, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(text, style = socialTextStyle(15, FontWeight.SemiBold, content.copy(alpha = if (enabled) 1f else 0.5f)), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** A tile for the share sheet: icon on top, label below, 18 dp corners, at least 112 dp tall. */
@Composable
internal fun DnaTile(icon: Int, text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    Column(
        modifier
            .dnaTap(onClick, enabled)
            .heightIn(min = 112.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(Color(0xFF161619))
            .padding(14.dp),
        verticalArrangement = androidx.compose.foundation.layout.Arrangement.SpaceBetween,
    ) {
        Icon(painterResource(icon), contentDescription = null, tint = Color.White.copy(alpha = if (enabled) 1f else 0.4f), modifier = Modifier.size(24.dp))
        Text(text, style = socialTextStyle(15, FontWeight.SemiBold, Color.White.copy(alpha = if (enabled) 1f else 0.4f)))
    }
}

/**
 * The double helix, all in one Canvas: two 3D strands (the one behind is thinner and dimmer, the one in front thicker and brighter,
 * and they really cross), each of its artist's colour, rungs that blend one colour into the other and close as the helix draws in
 * from the top (1.1 s), a soft glow, and then a slow turn (9 s a turn). Nothing recomposes per frame: the turn, the drawing-in and
 * the recolouring are read only while drawing. The turn stops with the screen out of sight, and everything is still when motion is
 * reduced or [animate] is off.
 */
@Composable
internal fun DnaHelix(
    colorA: Color,
    colorB: Color,
    modifier: Modifier = Modifier,
    animate: Boolean = true,
    turns: Float = 2.4f,
    rungs: Int = 12,
    widthFraction: Float = 0.26f,
    description: String = stringResource(R.string.songdna_helix_cd),
) {
    val active = animate && !dnaReduced()
    val reveal = remember { Animatable(if (active) 0f else 1f) }
    val phase = remember { mutableFloatStateOf(0.6f) }
    val a = animateColorAsState(colorA, tween(300), label = "dnaStrandA")
    val b = animateColorAsState(colorB, tween(300), label = "dnaStrandB")
    LaunchedEffect(active) { if (active) reveal.animateTo(1f, tween(1100, easing = Emphasized)) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(active) {
        if (!active) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            var last = 0L
            while (true) {
                withFrameNanos { now ->
                    if (last != 0L) phase.floatValue = (phase.floatValue + (now - last) / 9_000_000_000f * (2f * PI.toFloat())) % (2f * PI.toFloat())
                    last = now
                }
            }
        }
    }
    Canvas(modifier.clearAndSetSemantics { contentDescription = description }) {
        val w = size.width
        val h = size.height
        val cx = w / 2f
        val amp = w * widthFraction
        val k = (w / 200.dp.toPx()).coerceIn(0.35f, 1f)
        val ph = phase.floatValue
        val rv = reveal.value
        val ca = a.value
        val cb = b.value
        val pi = PI.toFloat()
        val segments = 36
        val mid = Color(
            red = (ca.red + cb.red) / 2f, green = (ca.green + cb.green) / 2f, blue = (ca.blue + cb.blue) / 2f,
        )
        // the glow: one soft radial gradient behind everything
        drawRect(
            Brush.radialGradient(listOf(mid.copy(alpha = 0.26f * rv), Color.Transparent), center = Offset(cx, h / 2f), radius = max(w, h) * 0.6f),
        )

        fun strand(front: Boolean) {
            for (i in 0 until segments) {
                val frac = (segments * rv - i).coerceIn(0f, 1f)
                if (frac <= 0f) break
                val t0 = i / segments.toFloat()
                val t1 = t0 + frac / segments
                val tm = (t0 + t1) / 2f
                for (s in 0..1) {
                    val off = s * pi
                    val z = helixDepth(tm, turns, ph, off)
                    if ((z >= 0f) != front) continue
                    val color = (if (s == 0) ca else cb).copy(alpha = strandAlpha(z))
                    val p0 = Offset(cx + amp * helixSide(t0, turns, ph, off), t0 * h)
                    val p1 = Offset(cx + amp * helixSide(t1, turns, ph, off), t1 * h)
                    drawLine(color, p0, p1, strokeWidth = strandWidthDp(z).dp.toPx() * k, cap = StrokeCap.Round)
                    if (front && z > 0.45f) {
                        drawLine(Color.White.copy(alpha = 0.35f * z), p0.copy(x = p0.x - 1.2f), p1.copy(x = p1.x - 1.2f), strokeWidth = 1.3.dp.toPx(), cap = StrokeCap.Round)
                    }
                }
            }
        }

        strand(front = false)
        for (n in 0 until rungs) {
            val t = (n + 0.5f) / rungs
            val close = rungClose(rv, t)
            if (close <= 0f) continue
            val eased = 1f - (1f - close) * (1f - close)
            val xa = cx + amp * helixSide(t, turns, ph, 0f)
            val xb = cx + amp * helixSide(t, turns, ph, pi)
            val y = t * h
            val half = (xb - xa) / 2f * eased
            val centre = (xa + xb) / 2f
            val from = Offset(centre - half, y)
            val to = Offset(centre + half, y)
            drawLine(Brush.linearGradient(listOf(ca, cb), start = Offset(xa, y), end = Offset(xb, y)), from, to, strokeWidth = 2.2.dp.toPx() * k, alpha = 0.7f, cap = StrokeCap.Round)
            val zA = helixDepth(t, turns, ph, 0f)
            drawCircle(ca, radius = 3.6.dp.toPx() * k * (1f + 0.35f * zA) * eased, center = from)
            drawCircle(cb, radius = 3.6.dp.toPx() * k * (1f - 0.35f * zA) * eased, center = to)
        }
        strand(front = true)
    }
}

/** Breathes (brightness 55 % to 100 %, 1.4 s) while something loads; still when motion is reduced. */
@Composable
internal fun Modifier.dnaBreathe(): Modifier {
    if (dnaReduced()) return this
    val transition = rememberInfiniteTransition(label = "dnaBreathe")
    val level = transition.animateFloat(0.55f, 1f, infiniteRepeatable(tween(1400, easing = LinearEasing), RepeatMode.Reverse), label = "dnaBreatheLevel")
    return graphicsLayer { alpha = level.value }
}

/** A grey piece with a shine crossing it every 1.2 s while the real data loads; the shine stays put when motion is reduced. */
@Composable
internal fun DnaSkeleton(modifier: Modifier = Modifier, shape: androidx.compose.ui.graphics.Shape = RoundedCornerShape(10.dp)) {
    val reduced = dnaReduced()
    val shine = if (reduced) {
        0.5f
    } else {
        val transition = rememberInfiniteTransition(label = "dnaSkeleton")
        val animated by transition.animateFloat(0f, 1f, infiniteRepeatable(tween(1200, easing = LinearEasing), RepeatMode.Restart), label = "dnaShine")
        animated
    }
    Box(
        modifier
            .clip(shape)
            .background(
                Brush.horizontalGradient(
                    0f to Color(0xFF232327),
                    (shine * 0.8f).coerceIn(0.01f, 0.99f) to Color(0xFF34343A),
                    1f to Color(0xFF232327),
                ),
            ),
    )
}

internal val DnaGhostA = Color(0xFF46464C)
internal val DnaGhostB = Color(0xFF6E6E76)
internal val DnaDefaultA = 0xFFFF9A7A
internal val DnaDefaultB = 0xFF5BB8FF

/** What the "looks like" parts know: still asking, no internet, an answer, or nothing to ask (a song from the phone). */
internal sealed interface MixState {
    object Loading : MixState
    object Offline : MixState
    object None : MixState
    data class Ready(val result: MixResult) : MixState
}

/** The mix of a song with its [partnerIndex]-th related artist, as a state that goes Loading, then Ready or Offline ([attempt] retries). */
@Composable
internal fun rememberMixState(info: DnaSongInfo?, partnerIndex: Int, attempt: Int): androidx.compose.runtime.State<MixState> {
    val database = com.mochyy.mochymusic.LocalDatabase.current
    return produceState<MixState>(MixState.Loading, info, partnerIndex, attempt) {
        value = when {
            info == null -> MixState.Loading
            info.artistId == null || info.isLocal -> MixState.None
            else -> {
                value = MixState.Loading
                fetchMix(database, info, partnerIndex)?.let { MixState.Ready(it) } ?: MixState.Offline
            }
        }
    }
}

/** The two strand colours of a mix: the song's artist and the related one, read from their pictures. */
@Composable
internal fun rememberStrandColors(result: MixResult?): Pair<Color, Color> {
    val toneA by rememberDnaTone(result?.seed?.thumbnail)
    val toneB by rememberDnaTone(result?.partner?.thumbnail)
    return (toneA?.let(::dnaColor) ?: Color(DnaDefaultA)) to (toneB?.let(::dnaColor) ?: Color(DnaDefaultB))
}

// ---- text ----

@Composable
internal fun dnaDuration(ms: Long): String {
    val minutes = (ms / 60_000L).toInt()
    val h = minutes / 60
    val m = minutes % 60
    return when {
        h > 0 && m > 0 -> stringResource(R.string.songdna_dur_hm, h, m)
        h > 0 -> stringResource(R.string.songdna_dur_h, h)
        else -> stringResource(R.string.songdna_dur_m, m)
    }
}

/** "9" and "h 24 min": the big part and the small unit of a listening time. */
@Composable
internal fun dnaDurationParts(ms: Long): Pair<String, String> {
    val minutes = (ms / 60_000L).toInt()
    val h = minutes / 60
    val m = minutes % 60
    return when {
        h > 0 && m > 0 -> h.toString() to stringResource(R.string.songdna_unit_hm, m)
        h > 0 -> h.toString() to stringResource(R.string.songdna_unit_h)
        else -> m.toString() to stringResource(R.string.songdna_unit_m)
    }
}

internal fun dnaMonthName(month: Int): String = Month.of(month).getDisplayName(TextStyle.FULL, Locale.getDefault())

internal fun dnaMonthShort(month: Int): String = Month.of(month).getDisplayName(TextStyle.SHORT, Locale.getDefault()).trimEnd('.')

internal fun dnaLongDate(at: LocalDateTime): String =
    DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG).withLocale(Locale.getDefault()).format(at)

/** "Yesterday": today and yesterday by name, any other day by its date. */
internal fun dnaDayName(context: Context, at: LocalDateTime): String {
    val today = LocalDate.now()
    return when (at.toLocalDate()) {
        today -> context.getString(R.string.songdna_today)
        today.minusDays(1) -> context.getString(R.string.songdna_yesterday)
        else -> DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(Locale.getDefault()).format(at)
    }
}

@Composable
internal fun dnaReasonText(reason: MixReason): String = stringResource(
    when (reason) {
        MixReason.SameArtist -> R.string.songdna_reason_artist
        MixReason.RelatedArtist -> R.string.songdna_reason_related
        MixReason.SameGenre -> R.string.songdna_reason_genre
    },
)
