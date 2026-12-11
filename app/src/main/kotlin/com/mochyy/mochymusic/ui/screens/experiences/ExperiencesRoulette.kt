/*
 * Dezzy Project Original (2026)
 * Dezzy (github.com/dezzy-music)
 * Licensed Under GPL-3.0 | see git history for contributors
 */

package com.mochyy.mochymusic.ui.screens.experiences

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import coil3.compose.AsyncImage
import com.mochyy.mochymusic.LocalDatabase
import com.mochyy.mochymusic.LocalPlayerConnection
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.db.entities.Song
import com.mochyy.mochymusic.extensions.toMediaItem
import com.mochyy.mochymusic.playback.queues.ListQueue
import com.mochyy.mochymusic.ui.component.pressBounce
import com.mochyy.mochymusic.ui.theme.InterFontFamily
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

private val RouletteRollEasing = CubicBezierEasing(0.15f, 0.45f, 0.2f, 1f)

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

internal fun rouletteTargetScrollOffsetPx(
    landingSlot: Int,
    slotStepPx: Float,
    viewportWidthPx: Float,
    itemWidthPx: Float,
): Float = (landingSlot * slotStepPx + itemWidthPx / 2f - viewportWidthPx / 2f).coerceAtLeast(0f)

@Composable
fun ExperiencesRouletteScreen(
    navController: NavController,
) {
    val database = LocalDatabase.current
    val playerConnection = LocalPlayerConnection.current
    val haptic = LocalHapticFeedback.current
    val reduceMotion = rememberReduceMotion()
    val scope = rememberCoroutineScope()

    val allSongs by remember(database) { database.allSongs() }.collectAsState(initial = emptyList())
    val likedSongs by remember(database) { database.likedSongsByRowIdAsc() }.collectAsState(initial = emptyList())
    val recentSongs by remember(database) {
        val thirtyDaysAgo = System.currentTimeMillis() - 30L * 24 * 60 * 60 * 1000
        database.mostPlayedSongs(fromTimeStamp = thirtyDaysAgo, limit = 100)
    }.collectAsState(initial = emptyList())

    val pool = remember(allSongs, likedSongs, recentSongs) {
        buildRouletteSongPool(recentSongs, likedSongs, allSongs)
    }

    val currentPlayingId by remember(playerConnection) {
        playerConnection?.mediaMetadata?.map { it?.id } ?: kotlinx.coroutines.flow.flowOf(null)
    }.collectAsState(initial = null)

    var strip by remember { mutableStateOf<List<Song>>(emptyList()) }
    var resultSong by remember { mutableStateOf<Song?>(null) }
    var lastPickedId by remember { mutableStateOf<String?>(null) }
    var isRolling by remember { mutableStateOf(false) }
    var spinTrigger by remember { mutableIntStateOf(0) }

    val landingSlot = 22
    val stripSlots = 28
    val scrollAnim = remember { Animatable(0f) }
    val diceJump = remember { Animatable(0f) }

    fun triggerSpin() {
        if (pool.isEmpty() || isRolling) return
        val idx = pickNextRouletteTargetIndex(pool, currentPlayingId, lastPickedId)
        if (idx < 0) return
        val chosen = pool[idx]
        lastPickedId = chosen.id
        strip = buildRouletteStrip(pool, idx, stripSlots = stripSlots, landingSlot = landingSlot)
        resultSong = chosen
        spinTrigger++
    }

    LaunchedEffect(pool.isNotEmpty()) {
        if (pool.isNotEmpty() && strip.isEmpty()) {
            triggerSpin()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .statusBarsPadding(),
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
        ) {
            // Barra superior
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = { navController.popBackStack() }) {
                    Icon(
                        painter = painterResource(R.drawable.arrow_back),
                        contentDescription = null,
                        tint = Color.White,
                    )
                }
                Text(
                    text = stringResource(R.string.exp_title_roulette),
                    fontFamily = InterFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 20.sp,
                    letterSpacing = (-0.5).sp,
                    color = Color.White,
                )
            }

            Spacer(modifier = Modifier.weight(0.5f))

            if (pool.isEmpty()) {
                Text(
                    text = stringResource(R.string.roulette_empty),
                    fontFamily = InterFontFamily,
                    fontSize = 15.sp,
                    color = Color.White.copy(alpha = 0.65f),
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 32.dp),
                )
            } else {
                // Tarjeta Ruleta (boceto B·2)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp)
                        .clip(RoundedCornerShape(26.dp))
                        .background(
                            Brush.linearGradient(
                                listOf(
                                    Color(0xFFD95926).copy(alpha = 0.34f),
                                    Color(0xFF0F0F0F),
                                ),
                            ),
                        ),
                ) {
                    GrainOverlay(alpha = 0.07f)

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 20.dp),
                    ) {
                        // Cabecera de la tarjeta + dado que salta
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 18.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.roulette_you_got).uppercase(),
                                    fontFamily = InterFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 11.sp,
                                    letterSpacing = 0.8.sp,
                                    color = Color(0xFFFFB38F),
                                )
                                Spacer(modifier = Modifier.height(3.dp))
                                Text(
                                    text = if (isRolling) "…" else (resultSong?.song?.title.orEmpty()),
                                    fontFamily = InterFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 22.sp,
                                    letterSpacing = (-0.8).sp,
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = buildString {
                                        val artist = resultSong?.artists?.joinToString { it.name }.orEmpty()
                                        if (artist.isNotBlank() && !isRolling) {
                                            append(artist)
                                            append(" · ")
                                        }
                                        append(stringResource(R.string.roulette_from_pool, pool.size))
                                    },
                                    fontFamily = InterFontFamily,
                                    fontSize = 12.5.sp,
                                    color = Color.White.copy(alpha = 0.62f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }

                            DiceVisual(
                                modifier = Modifier
                                    .size(48.dp)
                                    .graphicsLayer {
                                        translationY = diceJump.value
                                    },
                                rotationDeg = -14f + (diceJump.value * 1.4f),
                            )
                        }

                        Spacer(modifier = Modifier.height(16.dp))

                        // Tira de portadas con indicador central
                        BoxWithConstraints(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(136.dp),
                        ) {
                            val density = LocalDensity.current
                            val viewportWidthPx = with(density) { maxWidth.toPx() }
                            val itemSizeDp = 104.dp
                            val itemGapDp = 12.dp
                            val itemSizePx = with(density) { itemSizeDp.toPx() }
                            val slotStepPx = with(density) { (itemSizeDp + itemGapDp).toPx() }

                            LaunchedEffect(spinTrigger) {
                                if (spinTrigger == 0 || strip.isEmpty()) return@LaunchedEffect
                                val targetPx = rouletteTargetScrollOffsetPx(
                                    landingSlot = landingSlot,
                                    slotStepPx = slotStepPx,
                                    viewportWidthPx = viewportWidthPx,
                                    itemWidthPx = itemSizePx,
                                )
                                if (reduceMotion) {
                                    scrollAnim.snapTo(targetPx)
                                    isRolling = false
                                    return@LaunchedEffect
                                }

                                isRolling = true
                                scrollAnim.snapTo(0f)
                                val jumpJob = scope.launch {
                                    while (true) {
                                        diceJump.animateTo(-10f, tween(160))
                                        diceJump.animateTo(0f, spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMedium))
                                    }
                                }
                                var lastSlot = -1
                                scrollAnim.animateTo(
                                    targetValue = targetPx,
                                    animationSpec = tween(durationMillis = 3600, easing = RouletteRollEasing),
                                ) {
                                    val centerPx = value + viewportWidthPx / 2f
                                    val slot = ((centerPx - itemSizePx / 2f) / slotStepPx).roundToInt()
                                    if (slot != lastSlot) {
                                        lastSlot = slot
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    }
                                }
                                // Pequeño asentamiento con resorte
                                scrollAnim.animateTo(
                                    targetValue = targetPx,
                                    animationSpec = spring(dampingRatio = 0.82f, stiffness = 250f),
                                )
                                jumpJob.cancel()
                                diceJump.animateTo(0f, spring(dampingRatio = 0.82f, stiffness = 250f))
                                isRolling = false
                            }

                            val offsetPx = scrollAnim.value
                            val centerScreenX = viewportWidthPx / 2f

                            strip.forEachIndexed { idx, song ->
                                val itemLeftPx = idx * slotStepPx - offsetPx
                                if (itemLeftPx + itemSizePx < -40f || itemLeftPx > viewportWidthPx + 40f) {
                                    return@forEachIndexed
                                }
                                val itemCenterPx = itemLeftPx + itemSizePx / 2f
                                val distNorm = (abs(itemCenterPx - centerScreenX) / slotStepPx).coerceIn(0f, 2.5f)
                                val scale = 1.08f - (distNorm * 0.14f).coerceAtMost(0.28f)
                                val itemAlpha = (1f - distNorm * 0.34f).coerceIn(0.32f, 1f)

                                Box(
                                    modifier = Modifier
                                        .offset { IntOffset(itemLeftPx.roundToInt(), 0) }
                                        .align(Alignment.CenterStart)
                                        .size(itemSizeDp)
                                        .graphicsLayer {
                                            scaleX = scale
                                            scaleY = scale
                                            alpha = itemAlpha
                                        }
                                        .clip(RoundedCornerShape(20.dp))
                                        .background(Color(0xFF1A1A1D)),
                                ) {
                                    AsyncImage(
                                        model = song.song.thumbnailUrl,
                                        contentDescription = song.song.title,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                }
                            }

                            // Indicador central arriba
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopCenter)
                                    .width(3.dp)
                                    .height(10.dp)
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(Color.White),
                            )
                        }

                        Spacer(modifier = Modifier.height(18.dp))

                        // Botones Reproducir / Girar otra vez
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 18.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            val playInteraction = remember { MutableInteractionSource() }
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .pressBounce(playInteraction)
                                    .clip(CircleShape)
                                    .background(Color.White)
                                    .clickable(
                                        interactionSource = playInteraction,
                                        indication = null,
                                        enabled = resultSong != null && !isRolling,
                                    ) {
                                        val chosen = resultSong ?: return@clickable
                                        playerConnection?.playQueue(
                                            ListQueue(
                                                title = chosen.song.title,
                                                items = listOf(chosen.toMediaItem()),
                                            ),
                                        )
                                    },
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.play),
                                    contentDescription = null,
                                    tint = Color.Black,
                                    modifier = Modifier.size(20.dp),
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = stringResource(R.string.roulette_play),
                                    fontFamily = InterFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp,
                                    color = Color.Black,
                                )
                            }

                            val spinInteraction = remember { MutableInteractionSource() }
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .pressBounce(spinInteraction)
                                    .clip(CircleShape)
                                    .background(Color.White.copy(alpha = 0.12f))
                                    .clickable(
                                        interactionSource = spinInteraction,
                                        indication = null,
                                        enabled = !isRolling,
                                    ) {
                                        triggerSpin()
                                    },
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.shuffle),
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = stringResource(R.string.roulette_spin_again),
                                    fontFamily = InterFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp,
                                    color = Color.White,
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.weight(1f))
        }
    }
}
