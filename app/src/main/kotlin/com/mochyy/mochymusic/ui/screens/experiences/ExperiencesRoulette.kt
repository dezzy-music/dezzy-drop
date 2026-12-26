/*
 * Dezzy Project Original (2026)
 * Dezzy (github.com/dezzy-music)
 * Licensed Under GPL-3.0 | see git history for contributors
 */

package com.mochyy.mochymusic.ui.screens.experiences

import android.content.Context
import android.text.format.DateFormat
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.core.content.edit
import androidx.navigation.NavController
import coil3.compose.AsyncImage
import com.mochyy.mochymusic.LocalDatabase
import com.mochyy.mochymusic.LocalPlayerConnection
import com.mochyy.mochymusic.LocalSyncUtils
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.ui.player.share.item.ItemShare
import com.mochyy.mochymusic.ui.player.share.item.ShareItem
import com.mochyy.mochymusic.ui.player.share.item.ShareKind
import com.mochyy.mochymusic.db.entities.Song
import com.mochyy.mochymusic.extensions.toMediaItem
import com.mochyy.mochymusic.playback.queues.ListQueue
import com.mochyy.mochymusic.songdna.DnaPlay
import com.mochyy.mochymusic.songdna.dailyCounts
import com.mochyy.mochymusic.ui.component.viaje.Viaje3d
import com.mochyy.mochymusic.ui.component.viaje.ViajeBone
import com.mochyy.mochymusic.ui.component.viaje.ViajePhase
import com.mochyy.mochymusic.ui.component.viaje.ViajePill
import com.mochyy.mochymusic.ui.component.viaje.ViajeRail
import com.mochyy.mochymusic.ui.component.viaje.ViajeRound
import com.mochyy.mochymusic.ui.component.viaje.ViajeShade
import com.mochyy.mochymusic.ui.component.viaje.ViajeText
import com.mochyy.mochymusic.ui.component.viaje.ViajeTitle
import com.mochyy.mochymusic.ui.component.viaje.rememberViaje3d
import com.mochyy.mochymusic.ui.component.viaje.viajeGlass
import com.mochyy.mochymusic.ui.component.viaje.viajeLook
import com.mochyy.mochymusic.ui.component.viaje.viajeShade
import com.mochyy.mochymusic.ui.component.viaje.viajeStyle
import com.mochyy.mochymusic.ui.player.rememberLikeTarget
import com.mochyy.mochymusic.ui.screens.songdna.dnaBottomPadding
import com.mochyy.mochymusic.ui.screens.songdna.dnaTopPadding
import com.mochyy.mochymusic.ui.theme.LocalAppPalette
import com.mochyy.mochymusic.video.data.engagement.SharedLikeBridge
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.random.Random

internal fun buildRouletteSongPool(vararg sources: List<Song>?): List<Song> {
    val seen = HashSet<String>()
    return buildList {
        sources.forEach { list ->
            list.orEmpty().forEach { song ->
                if (song.id.isNotBlank() && seen.add(song.id)) add(song)
            }
        }
    }
}

internal fun pickNextRouletteTargetIndex(
    pool: List<Song>,
    currentPlayingId: String?,
    lastPickedId: String?,
    random: Random = Random.Default,
): Int {
    if (pool.isEmpty()) return -1
    if (pool.size == 1) return 0

    val freshCandidates = pool.indices.filter { idx ->
        val id = pool[idx].id
        id != currentPlayingId && id != lastPickedId
    }
    if (freshCandidates.isNotEmpty()) return freshCandidates[random.nextInt(freshCandidates.size)]

    val nonRepeatCandidates = pool.indices.filter { pool[it].id != lastPickedId }
    if (nonRepeatCandidates.isNotEmpty()) return nonRepeatCandidates[random.nextInt(nonRepeatCandidates.size)]

    return random.nextInt(pool.size)
}

internal fun buildRouletteStrip(
    pool: List<Song>,
    targetIndex: Int,
    stripSlots: Int = 28,
    landingSlot: Int = 22,
    random: Random = Random.Default,
): List<Song> {
    if (pool.isEmpty() || stripSlots <= 0) return emptyList()
    val safeTargetIndex = targetIndex.coerceIn(0, pool.lastIndex)
    val safeLanding = landingSlot.coerceIn(0, stripSlots - 1)
    val targetSong = pool[safeTargetIndex]
    if (pool.size == 1) return List(stripSlots) { targetSong }

    val result = ArrayList<Song>(stripSlots)
    var prevId: String? = null
    for (slot in 0 until stripSlots) {
        if (slot == safeLanding) {
            result.add(targetSong)
            prevId = targetSong.id
            continue
        }
        val forbiddenNextId = if (slot == safeLanding - 1) targetSong.id else null
        val candidates = pool.filter { song -> song.id != prevId && song.id != forbiddenNextId }
        val pick = if (candidates.isNotEmpty()) {
            candidates[random.nextInt(candidates.size)]
        } else {
            pool.first { it.id != prevId }
        }
        result.add(pick)
        prevId = pick.id
    }
    return result
}

private const val HistoryPrefs = "roulette_history"
private const val HistoryMax = 14
private const val SpinMillis = 4200

/** The moments of one spin, in order; each one is a scene of the 3D (its [key]). */
private enum class RoulettePhase(val key: String) { Pick("plato"), Spinning("gira"), Chosen("elige"), Needle("aguja"), Groove("canon"), Result("gana") }

/** Where a spin that starts at [from] and lasts [SpinMillis] is after [x] of its time (0..1): the same braking curve the 3D uses. */
internal fun rouletteSpinAt(from: Float, to: Float, x: Float): Float {
    val left = 1f - x.coerceIn(0f, 1f)
    return from + (to - from) * (1f - left * left * left)
}

private class RouletteStats(val days: IntArray, val total: Int, val last: LocalDateTime?)

private fun rouletteHistory(context: Context): List<String> =
    context.getSharedPreferences(HistoryPrefs, Context.MODE_PRIVATE).getString("ids", null).orEmpty().split('\n').filter { it.isNotBlank() }

private fun rememberResult(context: Context, id: String) {
    val list = (listOf(id) + rouletteHistory(context).filter { it != id }).take(HistoryMax)
    context.getSharedPreferences(HistoryPrefs, Context.MODE_PRIVATE).edit { putString("ids", list.joinToString("\n")) }
}

private val Song.artistLine: String get() = artists.joinToString { it.name }

@Composable
fun ExperiencesRouletteScreen(
    navController: NavController,
) {
    val context = LocalContext.current
    val database = LocalDatabase.current
    val playerConnection = LocalPlayerConnection.current
    val haptic = LocalHapticFeedback.current
    val reduceMotion = rememberReduceMotion()
    val scope = rememberCoroutineScope()
    val viaje = rememberViaje3d()
    // everything lives above the mini player, so the texts never end up on top of the picture

    var filter by rememberSaveable { mutableIntStateOf(0) }
    // the list is read once per filter: a song that ends meanwhile must not shuffle the covers under the finger
    val pool by produceState<List<Song>?>(null, database, filter) {
        value = null
        value = withContext(Dispatchers.IO) {
            val list = when (filter) {
                0 -> database.mostPlayedSongs(fromTimeStamp = System.currentTimeMillis() - 30L * 24 * 60 * 60 * 1000, limit = 300).first()
                1 -> database.likedSongsByRowIdAsc().first()
                else -> database.allSongs().first()
            }
            buildRouletteSongPool(list).shuffled()
        }
    }
    val currentPlayingId by remember(playerConnection) {
        playerConnection?.mediaMetadata?.map { it?.id } ?: flowOf(null)
    }.collectAsState(initial = null)

    var order by remember { mutableStateOf<List<Song>>(emptyList()) }
    var phase by remember { mutableStateOf(RoulettePhase.Pick) }
    var pos by remember { mutableFloatStateOf(0f) }
    var index by remember { mutableIntStateOf(0) }
    var chosen by remember { mutableStateOf<Song?>(null) }
    var before by remember { mutableStateOf<List<Song>>(emptyList()) }
    var stats by remember { mutableStateOf<RouletteStats?>(null) }
    var job by remember { mutableStateOf<Job?>(null) }

    fun at(i: Int): Song? = if (order.isEmpty()) null else order[i.mod(order.size)]
    fun cover(song: Song) { song.song.thumbnailUrl?.let { viaje.covers[song.id] = it } }
    fun sendOrder() = viaje.call(if (order.isEmpty()) "carga()" else "orden(${JSONArray(order.map { it.id })},$pos)")
    fun show(next: RoulettePhase) {
        phase = next
        viaje.call("fase('${next.key}')")
    }

    LaunchedEffect(pool) {
        job?.cancel()
        order = pool.orEmpty().onEach(::cover)
        pos = 0f
        index = 0
        show(RoulettePhase.Pick)
        sendOrder()
    }
    LaunchedEffect(viaje.phase) {
        if (viaje.phase == ViajePhase.Ready) {
            sendOrder()
            show(phase)
        }
    }

    suspend fun prepareResult(song: Song) = withContext(Dispatchers.IO) {
        val plays = database.eventsOfSong(song.id).map { DnaPlay(it.timestamp, it.playTime) }
        val days = dailyCounts(plays, LocalDate.now())
        val ids = rouletteHistory(context).filter { it != song.id }
        val byId = database.getSongsByIds(ids).associateBy { it.id }
        RouletteStats(days, plays.size, plays.lastOrNull()?.at) to ids.mapNotNull { byId[it] }
    }

    fun spin(direction: Int = 1) {
        val songs = order
        if (songs.isEmpty() || phase == RoulettePhase.Spinning || viaje.phase == ViajePhase.Loading) return
        job?.cancel()
        val pick = pickNextRouletteTargetIndex(songs, currentPlayingId, chosen?.id)
        if (pick < 0) return
        val song = songs[pick]
        val start = pos.roundToInt()
        var steps = 48 + Random.nextInt(24)
        if (songs.size > 24) {
            // the picked song is moved to where the disc will stop, instead of turning past hundreds of covers
            val landing = (start + direction * steps).mod(songs.size)
            order = songs.toMutableList().also { it[pick] = it[landing]; it[landing] = song }
        } else {
            while ((start + direction * steps).mod(songs.size) != pick) steps++
        }
        val from = pos
        val to = (start + direction * steps).toFloat()
        chosen = song
        stats = null
        before = emptyList()
        sendOrder()
        show(RoulettePhase.Spinning)
        job = scope.launch {
            val ready = launch {
                val (s, b) = prepareResult(song)
                b.forEach(::cover)
                stats = s
                before = b
            }
            if (!reduceMotion) {
                viaje.call("gira($from,$to,$SpinMillis)")
                val began = withFrameNanos { it }
                var shownAt = 0L
                var last = from.roundToInt()
                while (true) {
                    val now = (withFrameNanos { it } - began) / 1_000_000L
                    pos = rouletteSpinAt(from, to, now / SpinMillis.toFloat())
                    val i = pos.roundToInt()
                    if (i != last) {
                        last = i
                        // one tick per cover, only once they can be told apart
                        if (abs(to - pos) < 9f) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    }
                    if (i != index && (now - shownAt > 70 || now >= SpinMillis)) {
                        index = i
                        shownAt = now
                    }
                    if (now >= SpinMillis) break
                }
            }
            pos = to
            index = to.roundToInt()
            viaje.call("r($to,0,null)")
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            show(RoulettePhase.Chosen)
            rememberResult(context, song.id)
            ready.join()
            viaje.call("datos(${JSONArray(stats?.days?.toList().orEmpty())},${JSONArray(before.map { it.id })})")
            if (!reduceMotion && viaje.phase == ViajePhase.Ready) {
                delay(1700)
                show(RoulettePhase.Needle)
                delay(1900)
                show(RoulettePhase.Groove)
                delay(2200)
            }
            show(RoulettePhase.Result)
        }
    }

    fun skip() {
        if (phase == RoulettePhase.Chosen || phase == RoulettePhase.Needle || phase == RoulettePhase.Groove) {
            if (stats == null) return
            job?.cancel()
            viaje.call("datos(${JSONArray(stats?.days?.toList().orEmpty())},${JSONArray(before.map { it.id })})")
            show(RoulettePhase.Result)
        }
    }

    fun backToPick() {
        job?.cancel()
        pos = pos.roundToInt().toFloat()
        index = pos.roundToInt()
        viaje.call("r($pos,0,null)")
        show(RoulettePhase.Pick)
    }

    fun play(song: Song) {
        playerConnection?.playQueue(ListQueue(title = song.title, items = listOf(song.toMediaItem())))
    }

    BackHandler(phase != RoulettePhase.Pick) { backToPick() }

    // one cover of the disc is about half a screen wide at the front
    val step = with(LocalDensity.current) { (LocalWindowInfo.current.containerSize.height * 0.25f).coerceAtLeast(120.dp.toPx()) }
    val drag = rememberDraggableState { delta ->
        pos -= delta / step
        val i = pos.roundToInt()
        if (i != index) {
            index = i
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
        viaje.call("r($pos,0,null)")
    }

    val glass = viajeGlass(viaje)
    Box(Modifier.fillMaxSize().background(if (phase == RoulettePhase.Groove) Color.Black else experiencePageColor())) {
        // the picture goes on behind the mini player and the tabs; the texts and buttons stay above them
        Viaje3d("ruleta", viaje, viajeLook(), reduceMotion, Modifier.fillMaxSize(), foot = dnaBottomPadding(), glass = true)
        Box(Modifier.fillMaxSize().padding(bottom = dnaBottomPadding())) {
        if (viaje.phase == ViajePhase.Failed) FlatCover(chosen.takeIf { phase != RoulettePhase.Pick && phase != RoulettePhase.Spinning } ?: at(index))

        when (phase) {
            RoulettePhase.Pick -> {
                Box(
                    Modifier.fillMaxSize().draggable(
                        state = drag,
                        orientation = Orientation.Horizontal,
                        enabled = order.isNotEmpty(),
                        onDragStarted = { job?.cancel() },
                        onDragStopped = { velocity ->
                            val speed = -velocity / step
                            if (abs(speed) > 3.5f) {
                                spin(if (speed > 0) 1 else -1)
                            } else {
                                job = scope.launch {
                                    animate(pos, (pos + speed * 0.12f).roundToInt().toFloat()) { value, _ ->
                                        pos = value
                                        index = value.roundToInt()
                                        viaje.call("r($value,0,null)")
                                    }
                                }
                            }
                        },
                    ),
                )
                ViajeShade(240.dp + dnaTopPadding(), up = true)
                ViajeShade(250.dp, Modifier.align(Alignment.BottomCenter), below = dnaBottomPadding(), soft = glass)
                PickText(filter, pool, at(index), onFilter = { filter = it }, onSpin = { spin() })
            }
            RoulettePhase.Spinning -> {
                ViajeShade(330.dp, Modifier.align(Alignment.BottomCenter), below = dnaBottomPadding(), soft = glass)
                Column(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 52.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    PassingName(at(index - 1), 34, false)
                    PassingName(at(index), 52, true)
                    PassingName(at(index + 1), 34, false)
                }
            }
            RoulettePhase.Chosen, RoulettePhase.Needle, RoulettePhase.Groove -> {
                val groove = phase == RoulettePhase.Groove
                ViajeShade(320.dp, Modifier.align(Alignment.BottomCenter), color = if (groove) Color.Black else viajeShade(), below = dnaBottomPadding(), soft = glass)
                Box(Modifier.fillMaxSize().clickable(remember { MutableInteractionSource() }, indication = null, onClickLabel = stringResource(R.string.roulette_skip)) { skip() })
                chosen?.let { StoryText(phase, it, Modifier.align(Alignment.BottomStart).padding(start = 20.dp, end = 20.dp, bottom = 56.dp)) }
            }
            RoulettePhase.Result -> chosen?.let { song ->
                ResultPages(
                    song = song,
                    stats = stats,
                    before = before,
                    onScroll = { viaje.call("p($it)") },
                    onCrate = { viaje.call("caja($it)") },
                    onPlay = ::play,
                    onSpin = { spin() },
                    glass = glass,
                )
            }
        }

        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = dnaTopPadding() + 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            ViajeRound(
                R.drawable.arrow_back,
                stringResource(R.string.songdna_back),
                onClick = { if (phase == RoulettePhase.Pick) navController.popBackStack() else backToPick() },
                size = 48.dp,
            )
            val song = chosen
            if (phase == RoulettePhase.Result && song != null && !song.song.isLocal) {
                ViajeRound(
                    R.drawable.share,
                    stringResource(R.string.songdna_share),
                    onClick = {
                        val songLink = "https://music.youtube.com/watch?v=${song.id}"
                        ItemShare.open(
                            ShareItem(
                                kind = ShareKind.ROULETTE,
                                title = song.title,
                                subtitle = song.artistLine,
                                imageUrl = song.song.thumbnailUrl,
                                publicLink = songLink,
                                text = "${song.title} · ${song.artistLine}\n$songLink",
                            ),
                        )
                    },
                    size = 48.dp,
                )
            }
        }
        }
    }
}

/** Shown instead of the 3D on a phone that can't draw it. */
@Composable
private fun BoxScope.FlatCover(song: Song?) {
    AsyncImage(
        model = song?.song?.thumbnailUrl,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = Modifier.align(Alignment.Center).padding(bottom = 90.dp).size(250.dp).clip(RoundedCornerShape(28.dp)).background(LocalAppPalette.current.tile),
    )
}

@Composable
private fun BoxScope.PickText(filter: Int, pool: List<Song>?, song: Song?, onFilter: (Int) -> Unit, onSpin: () -> Unit) {
    Column(Modifier.align(Alignment.TopStart).padding(start = 20.dp, end = 20.dp, top = dnaTopPadding() + 72.dp)) {
        ViajeTitle(stringResource(R.string.exp_title_roulette), size = 44)
        when {
            pool == null -> ViajeBone(Modifier.padding(top = 12.dp).width(170.dp).height(15.dp))
            pool.isNotEmpty() -> ViajeText(
                pluralStringResource(
                    when (filter) {
                        0 -> R.plurals.roulette_count_recent
                        1 -> R.plurals.roulette_count_liked
                        else -> R.plurals.roulette_count_all
                    },
                    pool.size,
                    pool.size,
                ),
                Modifier.padding(top = 6.dp),
            )
        }
    }
    Column(Modifier.align(Alignment.BottomCenter).padding(start = 20.dp, end = 20.dp, bottom = 26.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        when {
            pool == null -> {
                ViajeBone(Modifier.width(150.dp).height(22.dp))
                ViajeBone(Modifier.padding(top = 10.dp).width(90.dp).height(14.dp))
            }
            pool.isEmpty() -> ViajeText(stringResource(if (filter == 1) R.string.roulette_empty_liked else R.string.roulette_empty), align = TextAlign.Center)
            song != null -> {
                Text(
                    song.title,
                    style = viajeStyle(24, FontWeight.ExtraBold, LocalAppPalette.current.primary).copy(letterSpacing = (-0.04).em),
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                ViajeText(song.artistLine, Modifier.padding(top = 2.dp), align = TextAlign.Center, maxLines = 1)
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(
                Modifier.weight(1f).height(60.dp).clip(CircleShape).background(LocalAppPalette.current.pillTrack).padding(5.dp).selectableGroup(),
            ) {
                FilterTab(R.string.roulette_recent, filter == 0) { onFilter(0) }
                FilterTab(R.string.roulette_liked, filter == 1) { onFilter(1) }
                FilterTab(R.string.roulette_all, filter == 2) { onFilter(2) }
            }
            ViajeRound(R.drawable.shuffle, stringResource(R.string.roulette_spin), onSpin, size = 60.dp, main = true, enabled = !pool.isNullOrEmpty())
        }
    }
}

@Composable
private fun RowScope.FilterTab(text: Int, selected: Boolean, onClick: () -> Unit) {
    val palette = LocalAppPalette.current
    Box(
        Modifier
            .weight(1f)
            .fillMaxHeight()
            .clip(CircleShape)
            .background(if (selected) palette.pillActiveBg else Color.Transparent)
            .selectable(selected = selected, role = Role.Tab, onClick = onClick)
            .padding(horizontal = 4.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            stringResource(text),
            style = viajeStyle(14, FontWeight.Bold, if (selected) palette.pillActiveText else palette.secondary).copy(letterSpacing = (-0.03).em),
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** The names that go by while the disc spins. */
@Composable
private fun PassingName(song: Song?, size: Int, main: Boolean) {
    Text(
        song?.title.orEmpty(),
        style = viajeStyle(if (main && song != null && song.title.length > 14) 36 else size, FontWeight.ExtraBold, LocalAppPalette.current.primary).copy(letterSpacing = (-0.06).em),
        textAlign = TextAlign.Center,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = if (main) Modifier else Modifier.graphicsLayer { alpha = 0.28f }.blur(3.dp),
    )
}

/** The texts of the way down: the chosen song, the needle and the groove. */
@Composable
private fun StoryText(phase: RoulettePhase, song: Song, modifier: Modifier) {
    when (phase) {
        RoulettePhase.Chosen -> Column(modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            ViajeTitle(song.title, size = 54, align = TextAlign.Center)
            ViajeText(song.artistLine, Modifier.padding(top = 4.dp), size = 18, align = TextAlign.Center, maxLines = 2)
        }
        RoulettePhase.Needle -> Column(modifier) {
            ViajeTitle(stringResource(R.string.roulette_needle_title), size = 50)
            ViajeText(stringResource(R.string.roulette_needle_body), Modifier.padding(top = 8.dp))
        }
        else -> {
            val run = remember { Animatable(0f) }
            LaunchedEffect(Unit) { run.animateTo(1f, tween(2200, easing = LinearEasing)) }
            val seed = remember(song.id) { Random(song.id.hashCode()).let { r -> FloatArray(34) { 0.15f + 0.85f * r.nextFloat() } } }
            Column(modifier) {
                Row(Modifier.fillMaxWidth().height(54.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    seed.forEachIndexed { i, v ->
                        Box(
                            Modifier.width(5.dp).height((8 + 44 * v).dp)
                                .graphicsLayer { alpha = if (i < run.value * 34) 1f else 0.4f }
                                .clip(CircleShape).background(Color.White),
                        )
                    }
                }
                ViajeTitle(song.title, Modifier.padding(top = 18.dp), size = 54, color = Color.White)
                ViajeText(stringResource(R.string.roulette_groove), Modifier.padding(top = 4.dp), size = 18, color = Color.White.copy(alpha = 0.82f))
            }
        }
    }
}

/** The song you got; further down, how often you heard it and the crate with the ones that came out before. */
@Composable
private fun ResultPages(
    song: Song,
    stats: RouletteStats?,
    before: List<Song>,
    onScroll: (Float) -> Unit,
    onCrate: (Int) -> Unit,
    onPlay: (Song) -> Unit,
    onSpin: () -> Unit,
    glass: Boolean,
) {
    val pages = if (before.isEmpty()) 2 else 3
    val pager = rememberPagerState { pages }
    LaunchedEffect(pager) { snapshotFlow { pager.currentPage + pager.currentPageOffsetFraction }.collect(onScroll) }
    Box(Modifier.fillMaxSize()) {
        ViajeShade(360.dp, Modifier.align(Alignment.BottomCenter), below = dnaBottomPadding(), soft = glass)
        VerticalPager(pager, Modifier.fillMaxSize(), beyondViewportPageCount = 1) { page ->
            Box(Modifier.fillMaxSize()) {
                val low = Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(start = 20.dp, end = 28.dp)
                when (page) {
                    0 -> Column(low.padding(bottom = 28.dp)) {
                        Row(verticalAlignment = Alignment.Bottom) {
                            Column(Modifier.weight(1f)) {
                                ViajeText(stringResource(R.string.roulette_you_got))
                                ViajeTitle(song.title, size = 52)
                                ViajeText(song.artistLine, Modifier.padding(top = 4.dp), size = 18, maxLines = 2)
                            }
                            LikeButton(song)
                        }
                        Actions({ onPlay(song) }, onSpin)
                    }
                    1 -> Column(low.padding(bottom = 60.dp)) {
                        val month = stats?.days?.sum() ?: 0
                        val last = stats?.last
                        ViajeTitle(if (last == null) stringResource(R.string.roulette_never_title) else pluralStringResource(R.plurals.roulette_times, month, month), size = 52)
                        val body = if (last == null) {
                            stringResource(R.string.roulette_never_body)
                        } else {
                            val day = remember(last) {
                                val locale = Locale.getDefault()
                                last.format(DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, if (last.year == LocalDate.now().year) "dMMMM" else "dMMMMy"), locale))
                            }
                            stringResource(R.string.roulette_times_body, day)
                        }
                        ViajeText(body, Modifier.padding(top = 8.dp))
                    }
                    else -> Crate(before, low, onCrate, onPlay, onSpin)
                }
            }
        }
        ViajeRail(pages, pager.currentPage, Modifier.align(Alignment.CenterEnd))
    }
}

@Composable
private fun BoxScope.Crate(before: List<Song>, modifier: Modifier, onCrate: (Int) -> Unit, onPlay: (Song) -> Unit, onSpin: () -> Unit) {
    val haptic = LocalHapticFeedback.current
    var at by remember(before) { mutableIntStateOf(0) }
    var travelled by remember { mutableFloatStateOf(0f) }
    val notch = with(LocalDensity.current) { 64.dp.toPx() }
    val drag = rememberDraggableState { delta ->
        travelled -= delta
        val move = (travelled / notch).toInt()
        if (move != 0) {
            travelled -= move * notch
            val next = (at + move).coerceIn(0, before.lastIndex)
            if (next != at) {
                at = next
                onCrate(next)
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            }
        }
    }
    Box(Modifier.matchParentSize().draggable(drag, Orientation.Horizontal, onDragStarted = { travelled = 0f }))
    val song = before[at.coerceIn(0, before.lastIndex)]
    Column(modifier.padding(bottom = 28.dp)) {
        ViajeTitle(stringResource(R.string.roulette_before_title), size = 46)
        ViajeText(stringResource(R.string.roulette_before_body, song.title, song.artistLine), Modifier.padding(top = 7.dp))
        Actions({ onPlay(song) }, onSpin)
    }
}

@Composable
private fun Actions(onPlay: () -> Unit, onSpin: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(top = 26.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        ViajePill(stringResource(R.string.roulette_play), onPlay, Modifier.weight(1f), icon = R.drawable.play, main = true)
        ViajePill(stringResource(R.string.roulette_spin_again), onSpin, Modifier.weight(1f))
    }
}

@Composable
private fun LikeButton(song: Song) {
    val context = LocalContext.current
    val database = LocalDatabase.current
    val syncUtils = LocalSyncUtils.current
    val live by remember(song.id) { database.song(song.id) }.collectAsState(initial = song)
    val now = live ?: song
    val like = rememberLikeTarget()
    ViajeRound(
        if (now.song.liked) R.drawable.favorite else R.drawable.favorite_border,
        stringResource(R.string.roulette_like),
        onClick = {
            like.like(now.song.liked) {
                val s = now.song.toggleLike()
                database.query { update(s) }
                syncUtils.likeSong(s)
                SharedLikeBridge.syncFromMusic(context, s, now.artistLine)
            }
        },
        modifier = like.modifier,
        size = 60.dp,
        tint = if (now.song.liked) androidx.compose.material3.MaterialTheme.colorScheme.error else Color.Unspecified,
    )
}
