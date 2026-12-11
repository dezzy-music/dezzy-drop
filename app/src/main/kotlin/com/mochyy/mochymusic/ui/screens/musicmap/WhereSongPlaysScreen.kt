/*
 * Dezzy Project Original (2026)
 * Dezzy (github.com/dezzy-music)
 * Licensed Under GPL-3.0 | see git history for contributors
 */

package com.mochyy.mochymusic.ui.screens.musicmap

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import android.net.Uri
import androidx.compose.runtime.produceState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.navigation.NavController
import coil3.compose.AsyncImage
import com.mochyy.mochymusic.LocalAppBarHeight
import com.mochyy.mochymusic.LocalDatabase
import com.mochyy.mochymusic.LocalPlayerConnection
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.musicmap.ChartSongMatcher
import com.mochyy.mochymusic.musicmap.FlatBounds
import com.mochyy.mochymusic.musicmap.MusicMapCountries
import com.mochyy.mochymusic.musicmap.MusicMapProjection
import com.mochyy.mochymusic.musicmap.MusicMapRepository
import com.mochyy.mochymusic.musicmap.SongCountryPresence
import com.mochyy.mochymusic.musicmap.WhereSongPlaysSummary
import com.mochyy.mochymusic.musicmap.WorldDots
import com.mochyy.mochymusic.ui.component.OdometerNumber
import com.mochyy.mochymusic.ui.screens.experiences.ExperienceSurface
import com.mochyy.mochymusic.ui.screens.experiences.experiencePageColor
import com.mochyy.mochymusic.ui.screens.experiences.LocalExperienceWallpaper
import com.mochyy.mochymusic.ui.screens.experiences.GrainOverlay
import com.mochyy.mochymusic.ui.theme.LocalAppPalette
import com.mochyy.mochymusic.ui.screens.experiences.rememberReduceMotion
import com.mochyy.mochymusic.ui.theme.InterFontFamily
import kotlinx.coroutines.flow.map
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt

private val WhereGreen = Color(0xFF88FF76)

internal fun wherePlaysRoute(id: String, title: String, artist: String, cover: String?): String =
    "where_plays/${Uri.encode(id)}?title=${Uri.encode(title)}&artist=${Uri.encode(artist)}&thumb=${Uri.encode(cover.orEmpty())}"

private data class WhereLandDot(val x: Float, val y: Float, val strength: Float)

@Composable
fun WhereSongPlaysScreen(
    navController: NavController,
    songId: String,
    titleHint: String = "",
    artistHint: String = "",
    thumbHint: String = "",
) {
    val palette = LocalAppPalette.current
    val hasWallpaper = LocalExperienceWallpaper.current != null
    val context = LocalContext.current
    val database = LocalDatabase.current
    val playerConnection = LocalPlayerConnection.current
    val reduceMotion = rememberReduceMotion()
    val bottomInset = LocalAppBarHeight.current

    val dbSong by remember(database, songId) { database.song(songId) }.collectAsState(initial = null)
    val playingMeta by remember(playerConnection) {
        playerConnection?.mediaMetadata?.map { meta -> if (meta?.id == songId) meta else null }
            ?: kotlinx.coroutines.flow.flowOf(null)
    }.collectAsState(initial = null)

    var summary by remember { mutableStateOf<WhereSongPlaysSummary?>(null) }
    var worldDots by remember { mutableStateOf(FloatArray(0)) }

    val resolvedTitleHint = titleHint.ifBlank { dbSong?.song?.title ?: playingMeta?.title.orEmpty() }
    val resolvedArtistHint = artistHint.ifBlank {
        dbSong?.artists?.joinToString { it.name }
            ?: playingMeta?.artists?.joinToString { it.name }.orEmpty()
    }

    LaunchedEffect(songId, resolvedTitleHint, resolvedArtistHint) {
        worldDots = WorldDots.load(context)
        summary = MusicMapRepository.whereSongPlays(
            context = context,
            songId = songId,
            artistHint = resolvedArtistHint,
            titleHint = resolvedTitleHint,
        )
    }

    val title = resolvedTitleHint
    val artist = resolvedArtistHint
    val thumbUrl = thumbHint.ifBlank {
        dbSong?.song?.thumbnailUrl
            ?: playingMeta?.thumbnailUrl
            ?: "https://i.ytimg.com/vi/$songId/hqdefault.jpg"
    }

    var selectedPresence by remember(summary) {
        mutableStateOf<SongCountryPresence?>(summary?.presences?.firstOrNull())
    }
    var countryMenuOpen by remember { mutableStateOf(false) }

    val lifecycleOwner = LocalLifecycleOwner.current
    var isResumed by remember { mutableStateOf(true) }
    DisposableEffect(lifecycleOwner) {
        val obs = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) isResumed = true
            else if (event == Lifecycle.Event.ON_PAUSE) isResumed = false
        }
        lifecycleOwner.lifecycle.addObserver(obs)
        onDispose { lifecycleOwner.lifecycle.removeObserver(obs) }
    }

    val ringPulseTransition = rememberInfiniteTransition(label = "where_ring")
    val ringScale by ringPulseTransition.animateFloat(
        initialValue = 0.9f,
        targetValue = 1.25f,
        animationSpec = infiniteRepeatable(tween(1500, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "ring_scale",
    )
    val activeRingScale = { if (isResumed && !reduceMotion) ringScale else 1f }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(experiencePageColor()),
    ) {
        if (!hasWallpaper) {
            // Fondo con la portada desenfocada + grano
            AsyncImage(
                model = thumbUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(440.dp)
                    .alpha(0.55f)
                    .blur(50.dp),
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(440.dp)
                    .background(
                        Brush.verticalGradient(
                            0f to palette.page.copy(alpha = 0.82f),
                            0.45f to palette.page.copy(alpha = 0.94f),
                            1f to palette.page,
                        ),
                    ),
            )
            GrainOverlay(alpha = 0.07f)
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding(),
            contentPadding = PaddingValues(bottom = bottomInset + 28.dp),
        ) {
            // Barra superior
            item(key = "top") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    MapGlassButton(R.drawable.arrow_back, stringResource(R.string.mapv2_back)) {
                        navController.popBackStack()
                    }
                }
            }

            // Portada 96dp + "Dónde suena" en durazno
            item(key = "hero") {
                ExperienceSurface(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                    shape = RoundedCornerShape(20.dp),
                    surface = if (hasWallpaper) palette.page else Color.Transparent,
                ) {
                    Column {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 24.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                        ) {
                            AsyncImage(
                                model = thumbUrl,
                                contentDescription = title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(96.dp)
                                    .shadow(14.dp, RoundedCornerShape(16.dp))
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(palette.row),
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.where_plays_label).uppercase(),
                                    fontFamily = InterFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 11.sp,
                                    letterSpacing = 0.8.sp,
                                    color = palette.accent,
                                )
                                Spacer(modifier = Modifier.height(3.dp))
                                Text(
                                    text = title.ifBlank { songId },
                                    fontFamily = InterFontFamily,
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 26.sp,
                                    letterSpacing = (-1.0).sp,
                                    lineHeight = 29.sp,
                                    color = palette.primary,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (artist.isNotBlank()) {
                                    Text(
                                        text = artist,
                                        fontFamily = InterFontFamily,
                                        fontSize = 14.sp,
                                        color = palette.secondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            val data = summary
            if (data == null) {
                item(key = "loading") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 64.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator(color = palette.accent)
                    }
                }
            } else if (data.presences.isEmpty()) {
                item(key = "empty") {
                    ExperienceSurface(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                        shape = RoundedCornerShape(20.dp),
                        surface = if (hasWallpaper) palette.page else Color.Transparent,
                    ) {
                        Column {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 28.dp, vertical = 56.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = stringResource(R.string.where_plays_empty, data.totalCountriesChecked),
                                    fontFamily = InterFontFamily,
                                    fontSize = 15.sp,
                                    color = palette.secondary,
                                    textAlign = TextAlign.Center,
                                )
                            }
                        }
                    }
                }
            } else {
                // Tres cifras separadas por líneas finas
                item(key = "stats_row") {
                    ExperienceSurface(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                        shape = RoundedCornerShape(20.dp),
                        surface = if (hasWallpaper) palette.page else Color.Transparent,
                    ) {
                        Column {
                            Spacer(modifier = Modifier.height(14.dp))
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 24.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                StatCell(
                                    value = data.presences.size.toString(),
                                    label = stringResource(R.string.where_plays_countries_in_top),
                                    modifier = Modifier.weight(1f),
                                )
                                Box(
                                    modifier = Modifier
                                        .width(1.dp)
                                        .height(40.dp)
                                        .background(palette.divider),
                                )
                                StatCell(
                                    value = "#${data.bestRank ?: 1}",
                                    label = stringResource(
                                        R.string.where_plays_in_country,
                                        data.bestCountry?.name.orEmpty(),
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .padding(start = 14.dp),
                                )
                                Box(
                                    modifier = Modifier
                                        .width(1.dp)
                                        .height(40.dp)
                                        .background(palette.divider),
                                )
                                StatCell(
                                    value = data.maxConsecutiveDays.toString(),
                                    label = stringResource(R.string.where_plays_consecutive_days),
                                    modifier = Modifier
                                        .weight(1f)
                                        .padding(start = 14.dp),
                                )
                            }
                            if (data.totalStreamsToday != null) {
                                Spacer(modifier = Modifier.height(12.dp))
                                Row(
                                    modifier = Modifier
                                        .padding(horizontal = 24.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(palette.card)
                                        .border(1.dp, palette.divider, RoundedCornerShape(14.dp))
                                        .padding(horizontal = 16.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    OdometerNumber(
                                        value = ChartSongMatcher.formatStreams(data.totalStreamsToday),
                                        fontSize = 22.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        letterSpacing = (-0.8).sp,
                                        color = palette.accent,
                                    )
                                    Text(
                                        text = stringResource(R.string.where_plays_streams_today),
                                        fontFamily = InterFontFamily,
                                        fontSize = 13.sp,
                                        color = palette.secondary,
                                    )
                                }
                            }
                        }
                    }
                }

                // Tarjeta "En el mapa"
                item(key = "map_card") {
                    Spacer(modifier = Modifier.height(20.dp))
                    val focus = selectedPresence ?: data.presences.first()
                    WhereOnMapCard(
                        dots = worldDots,
                        presences = data.presences,
                        focused = focus,
                        ringScale = activeRingScale,
                        reduceMotion = reduceMotion,
                        modifier = Modifier.padding(horizontal = 20.dp),
                    )
                }

                // Tarjeta "Esta semana"
                item(key = "week_card") {
                    Spacer(modifier = Modifier.height(12.dp))
                    val focus = selectedPresence ?: data.presences.first()
                    Box(modifier = Modifier.padding(horizontal = 20.dp)) {
                        WhereThisWeekCard(
                            presence = focus,
                            reduceMotion = reduceMotion,
                            onOpenCountryMenu = { countryMenuOpen = true },
                        )
                        DropdownMenu(
                            expanded = countryMenuOpen,
                            onDismissRequest = { countryMenuOpen = false },
                            containerColor = palette.menuSurface,
                        ) {
                            data.presences.forEach { p ->
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = "${p.country.code} · ${p.country.name} (#${p.rank})",
                                            color = palette.primary,
                                            fontFamily = InterFontFamily,
                                        )
                                    },
                                    onClick = {
                                        selectedPresence = p
                                        countryMenuOpen = false
                                    },
                                )
                            }
                        }
                    }
                }
            }

            // Nota al pie siempre visible
            item(key = "disclaimer") {
                ExperienceSurface(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                    shape = RoundedCornerShape(20.dp),
                    surface = if (hasWallpaper) palette.page else Color.Transparent,
                ) {
                    Column {
                        Spacer(modifier = Modifier.height(18.dp))
                        Text(
                            text = stringResource(R.string.where_plays_disclaimer),
                            fontFamily = InterFontFamily,
                            fontSize = 11.5.sp,
                            color = palette.secondary,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 28.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StatCell(
    value: String,
    label: String,
    modifier: Modifier = Modifier,
) {
    val palette = LocalAppPalette.current
    Column(modifier = modifier) {
        OdometerNumber(
            value = value,
            fontSize = 30.sp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = (-1.2).sp,
            color = palette.primary,
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = label,
            fontFamily = InterFontFamily,
            fontSize = 12.sp,
            color = palette.secondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun WhereOnMapCard(
    dots: FloatArray,
    presences: List<SongCountryPresence>,
    focused: SongCountryPresence,
    ringScale: () -> Float,
    reduceMotion: Boolean,
    modifier: Modifier = Modifier,
) {
    val palette = LocalAppPalette.current
    val shape = RoundedCornerShape(24.dp)
    val bounds = remember { FlatBounds(lonMin = -180f, lonMax = 180f, latMax = 72f, latMin = -56f) }
    val land by produceState(emptyList<WhereLandDot>(), dots, presences) {
        value = withContext(Dispatchers.Default) {
            buildList {
                for (i in dots.indices step 2) {
                    val lon = dots[i]
                    val lat = dots[i + 1]
                    if (lat < bounds.latMin || lat > bounds.latMax) continue
                    val (x, y) = MusicMapProjection.equirectangular(lon, lat, 1f, 1f, bounds)
                    val cosLat = cos(lat * Math.PI / 180.0).toFloat().coerceAtLeast(0.25f)
                    var strength = 0f
                    presences.forEach { p ->
                        val dx = (lon - p.country.longitude.toFloat()) * cosLat
                        val dy = lat - p.country.latitude.toFloat()
                        if (dx * dx + dy * dy < 81f) {
                            val weight = (1f - (p.rank - 1) / 50f).coerceIn(0.30f, 1f)
                            strength = maxOf(strength, weight * (1f - hypot(dx, dy) / 9f * 0.55f))
                        }
                    }
                    add(WhereLandDot(x, y, strength))
                }
            }
        }
    }
    val ringLon = remember { Animatable(focused.country.longitude.toFloat()) }
    val ringLat = remember { Animatable(focused.country.latitude.toFloat()) }

    LaunchedEffect(focused.country.code, reduceMotion) {
        val targetLon = focused.country.longitude.toFloat()
        val targetLat = focused.country.latitude.toFloat()
        if (reduceMotion) {
            ringLon.snapTo(targetLon)
            ringLat.snapTo(targetLat)
        } else {
            ringLon.animateTo(targetLon, spring(dampingRatio = 0.84f, stiffness = 250f))
            ringLat.animateTo(targetLat, spring(dampingRatio = 0.84f, stiffness = 250f))
        }
    }

    ExperienceSurface(modifier.fillMaxWidth(), shape = shape) {
        Column(Modifier.fillMaxWidth().padding(top = 16.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.where_plays_on_map),
                    fontFamily = InterFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                    color = palette.primary,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = stringResource(R.string.where_plays_greener_better),
                    fontFamily = InterFontFamily,
                    fontSize = 12.sp,
                    color = palette.secondary,
                )
            }
            Spacer(modifier = Modifier.height(10.dp))

            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(174.dp),
            ) {
                val density = LocalDensity.current
                val wPx = with(density) { maxWidth.toPx() }
                val hPx = with(density) { maxHeight.toPx() }

                Canvas(modifier = Modifier.fillMaxSize()) {
                    land.forEach { dot ->
                        drawCircle(
                            color = if (dot.strength > 0f) WhereGreen.copy(alpha = 0.25f + 0.72f * dot.strength)
                            else palette.primary.copy(alpha = 0.18f),
                            radius = if (dot.strength > 0f) 2.2f else 1.5f,
                            center = Offset(dot.x * size.width, dot.y * size.height),
                        )
                    }
                }
                Canvas(modifier = Modifier.fillMaxSize()) {
                    // Anillo que late en el país elegido
                    val (rx, ry) = MusicMapProjection.equirectangular(
                        ringLon.value,
                        ringLat.value,
                        size.width,
                        size.height,
                        bounds,
                    )
                    drawCircle(
                        color = WhereGreen.copy(alpha = 0.14f),
                        radius = 18.dp.toPx() * ringScale(),
                        center = Offset(rx, ry),
                    )
                    drawCircle(
                        color = WhereGreen,
                        radius = 12.dp.toPx(),
                        center = Offset(rx, ry),
                        style = Stroke(width = 1.6.dp.toPx()),
                    )
                }

                // Etiqueta "MX · #1" junto al anillo
                Box(
                    modifier = Modifier
                        .offset {
                            val (rx, ry) = MusicMapProjection.equirectangular(
                                ringLon.value, ringLat.value, wPx, hPx, bounds,
                            )
                            IntOffset(
                                (rx + 12.dp.toPx()).roundToInt().coerceIn(8, (wPx - 90.dp.toPx()).roundToInt().coerceAtLeast(8)),
                                (ry - 32.dp.toPx()).roundToInt().coerceIn(4, (hPx - 28.dp.toPx()).roundToInt().coerceAtLeast(4)),
                            )
                        }
                        .clip(RoundedCornerShape(8.dp))
                        .background(palette.row)
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                ) {
                    Text(
                        text = "${focused.country.code} · #${focused.rank}",
                        fontFamily = InterFontFamily,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 11.sp,
                        color = palette.primary,
                    )
                }
            }
        }
    }
}

@Composable
private fun WhereThisWeekCard(
    presence: SongCountryPresence,
    reduceMotion: Boolean,
    onOpenCountryMenu: () -> Unit,
) {
    val palette = LocalAppPalette.current
    val shape = RoundedCornerShape(24.dp)
    val drawProgress = remember { Animatable(if (reduceMotion) 1f else 0f) }

    LaunchedEffect(presence.country.code, reduceMotion) {
        if (reduceMotion) {
            drawProgress.snapTo(1f)
        } else {
            drawProgress.snapTo(0f)
            drawProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 700, easing = FastOutSlowInEasing),
            )
        }
    }

    val series = remember(presence) {
        if (presence.weekSeries.isNotEmpty()) presence.weekSeries else listOf(presence.rank)
    }

    ExperienceSurface(Modifier.fillMaxWidth(), shape = shape) {
        Column(Modifier.fillMaxWidth().padding(20.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.where_plays_this_week),
                    fontFamily = InterFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                    color = palette.primary,
                    modifier = Modifier.weight(1f),
                )
                Row(
                    modifier = Modifier
                        .height(32.dp)
                        .clip(CircleShape)
                        .background(palette.chip)
                        .clickable(onClick = onOpenCountryMenu)
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = presence.country.name,
                        fontFamily = InterFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.5.sp,
                        color = palette.primary,
                    )
                    Icon(
                        painter = painterResource(R.drawable.expand_more),
                        contentDescription = null,
                        tint = palette.primary,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(112.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Column(
                    modifier = Modifier
                        .height(92.dp),
                    verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    listOf("#1", "#10", "#20").forEach { lbl ->
                        Text(
                            text = lbl,
                            fontFamily = InterFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp,
                            color = palette.secondary,
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(92.dp),
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val dash = PathEffect.dashPathEffect(floatArrayOf(3f, 6f))
                        listOf(0f, size.height / 2f, size.height).forEach { y ->
                            drawLine(
                                color = palette.divider,
                                start = Offset(0f, y),
                                end = Offset(size.width, y),
                                strokeWidth = 1.2f,
                                pathEffect = dash,
                            )
                        }

                        val pts = series.mapIndexedNotNull { i, r ->
                            r?.let {
                                val x = if (series.size <= 1) size.width else i * size.width / (series.size - 1)
                                val y = ((it.coerceIn(1, 50) - 1) / 19f).coerceIn(0f, 1f) * size.height
                                Offset(x, y)
                            }
                        }

                        if (pts.size >= 2) {
                            clipRect(right = size.width * drawProgress.value) {
                                val linePath = Path()
                                val areaPath = Path()
                                pts.forEachIndexed { i, p ->
                                    if (i == 0) {
                                        linePath.moveTo(p.x, p.y)
                                        areaPath.moveTo(p.x, size.height)
                                        areaPath.lineTo(p.x, p.y)
                                    } else {
                                        linePath.lineTo(p.x, p.y)
                                        areaPath.lineTo(p.x, p.y)
                                    }
                                }
                                areaPath.lineTo(pts.last().x, size.height)
                                areaPath.close()

                                drawPath(
                                    path = areaPath,
                                    brush = Brush.verticalGradient(
                                        0f to WhereGreen.copy(alpha = 0.35f),
                                        1f to Color.Transparent,
                                    ),
                                )
                                drawPath(
                                    path = linePath,
                                    color = WhereGreen,
                                    style = Stroke(width = 2.6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
                                )
                            }
                        }

                        val last = pts.lastOrNull()
                        if (last != null && drawProgress.value >= 0.92f) {
                            drawCircle(color = palette.card, radius = 7.dp.toPx(), center = last)
                            drawCircle(color = WhereGreen, radius = 5.dp.toPx(), center = last)
                        }
                    }

                    // Etiqueta "#1 hoy"
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .clip(RoundedCornerShape(7.dp))
                            .background(palette.row)
                            .padding(horizontal = 8.dp, vertical = 3.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.where_plays_rank_today, presence.rank),
                            fontFamily = InterFontFamily,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 11.sp,
                            color = palette.primary,
                        )
                    }
                }
            }
        }
    }
}
