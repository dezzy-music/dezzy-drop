// DjHomeHero.kt: the DJ on Home, her aura. The big card of the hero carousel and the small card of the compact styles, both drawn from the colour of the hour and never from the song that plays

package com.mochyy.mochymusic.ui.screens.dj

import android.content.Context
import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.edit
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavController
import com.mochyy.mochymusic.LocalPlayerConnection
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.constants.DjIntroNotNowKey
import com.mochyy.mochymusic.constants.DjNoKeyOkKey
import com.mochyy.mochymusic.db.MusicDatabase
import com.mochyy.mochymusic.dj.DjPhase
import com.mochyy.mochymusic.dj.DjSession
import com.mochyy.mochymusic.dj.DjState
import com.mochyy.mochymusic.dj.TasteProfile
import com.mochyy.mochymusic.ui.component.HomeContentInset
import com.mochyy.mochymusic.ui.component.LocalHeroPeek
import com.mochyy.mochymusic.ui.component.PageWipe
import com.mochyy.mochymusic.ui.component.pageMediaDrift
import com.mochyy.mochymusic.ui.component.pageTextDrift
import com.mochyy.mochymusic.ui.component.pressBounce
import com.mochyy.mochymusic.ui.screens.recap.OdometerText
import com.mochyy.mochymusic.ui.theme.InterFontFamily
import com.mochyy.mochymusic.utils.dataStore
import com.mochyy.mochymusic.utils.isInternetAvailable
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalTime
import javax.inject.Inject
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin

/* ---------------- what the card reads ---------------- */

data class DjHomePrefs(val noKeyOk: Boolean = false, val notNowAt: Long = 0L)

/** Everything the DJ card needs that the DJ session itself doesn't hold. Lives as long as Home does. */
@HiltViewModel
class DjHomeViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    val session: DjSession,
    private val database: MusicDatabase,
) : ViewModel() {

    val prefs: StateFlow<DjHomePrefs> = context.dataStore.data
        .map { DjHomePrefs(noKeyOk = it[DjNoKeyOkKey] ?: false, notNowAt = it[DjIntroNotNowKey] ?: 0L) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DjHomePrefs())

    /** only looked at while the card is on screen: five seconds apart, and not at all once nothing collects it */
    val online: StateFlow<Boolean> = flow {
        while (true) {
            emit(isInternetAvailable(context))
            delay(5_000)
        }
    }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), true)

    val hasDownloads: StateFlow<Boolean> = database.downloadedSongsByCreateDateAsc()
        .map { it.isNotEmpty() }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    private val _artists = MutableStateFlow<List<String>>(emptyList())
    val artists: StateFlow<List<String>> = _artists.asStateFlow()
    private var artistsHour = -1

    /** the artists heard most at this hour, from the same taste profile the DJ builds her sessions with; read once per hour */
    fun loadArtists(hour: Int) {
        if (hour == artistsHour) return
        artistsHour = hour
        viewModelScope.launch {
            val profile = runCatching { TasteProfile.build(database, context) }.getOrNull() ?: return@launch
            _artists.value = DjHomeRules.topArtistsAtHour(profile.hourScore, artistOf = { id: String -> profile.songs[id]?.artists?.firstOrNull()?.name })
        }
    }

    fun dismissIntro() {
        viewModelScope.launch { context.dataStore.edit { it[DjIntroNotNowKey] = System.currentTimeMillis() } }
    }
}

@Immutable
internal class DjHomeUi(
    val screen: DjHomeScreen,
    val part: DjDayPart,
    val mood: DjHomeMood,
    val state: DjState,
    val artists: List<String>,
    val hasDownloads: Boolean,
) {
    val generating: Boolean get() = state.phase == DjPhase.GENERATING
    val palette: DjHomePalette
        get() = when (screen) {
            DjHomeScreen.FIRST_USE -> DjHomeRules.FirstUse
            DjHomeScreen.OFFLINE -> DjHomeRules.Offline
            else -> DjHomeRules.palette(part)
        }
}

@Composable
private fun rememberDjHomeUi(vm: DjHomeViewModel): DjHomeUi {
    val state by vm.session.state.collectAsStateWithLifecycle()
    val prefs by vm.prefs.collectAsStateWithLifecycle()
    val online by vm.online.collectAsStateWithLifecycle()
    val hasDownloads by vm.hasDownloads.collectAsStateWithLifecycle()
    val artists by vm.artists.collectAsStateWithLifecycle()
    val hour by produceState(LocalTime.now().hour) {
        while (true) {
            delay(60_000)
            value = LocalTime.now().hour
        }
    }
    // reads the key and the DJ's name, so "first use" and the name are right without opening the cabin
    LaunchedEffect(Unit) { vm.session.refreshKeys() }
    LaunchedEffect(hour) { vm.loadArtists(hour) }
    val part = DjHomeRules.dayPart(hour)
    val screen = DjHomeRules.screenFor(
        phase = state.phase,
        hasBrain = state.hasBrain,
        noKeyOk = prefs.noKeyOk,
        introHidden = DjHomeRules.introHidden(System.currentTimeMillis(), prefs.notNowAt),
        offline = !online,
    )
    return DjHomeUi(screen, part, DjHomeRules.defaultMood(part), state, artists, hasDownloads)
}

private fun DjHomeMood.toMood(): DjMood = when (this) {
    DjHomeMood.ENERGY -> DjMood.ENERGY
    DjHomeMood.PICK -> DjMood.PICK
    DjHomeMood.CALM -> DjMood.CALM
}

private class DjHomeActions(
    val open: () -> Unit,
    val start: (DjHomeMood) -> Unit,
    val startSaved: () -> Unit,
    val skipVoice: () -> Unit,
    val end: () -> Unit,
    val notNow: () -> Unit,
)

@Composable
private fun rememberDjHomeActions(vm: DjHomeViewModel, navController: NavController): DjHomeActions {
    val context = LocalContext.current
    val connection = rememberUpdatedState(LocalPlayerConnection.current)
    return remember(vm, navController) {
        DjHomeActions(
            open = { navController.navigate("dj") },
            start = { mood ->
                connection.value?.let { pc ->
                    val request = mood.toMood().request
                    if (request == null) vm.session.start(pc) else vm.session.request(context.getString(request), pc)
                }
            },
            startSaved = { connection.value?.let { vm.session.start(it) } },
            skipVoice = vm.session::skipVoice,
            end = vm.session::stop,
            notNow = vm::dismissIntro,
        )
    }
}

/* ---------------- the big card, a page of the hero carousel ---------------- */

/** the page the hero carousel shows for the DJ: [pageOffset] and [wipeCurve] are the carousel's own */
@Composable
internal fun DjHeroPage(
    pageOffset: () -> Float,
    wipeCurve: () -> Float,
    transitionBlur: Boolean,
    navController: NavController,
) {
    val vm: DjHomeViewModel = hiltViewModel()
    val actions = rememberDjHomeActions(vm, navController)
    val peek = LocalHeroPeek.current
    PageWipe(pageOffset = pageOffset, curve = wipeCurve, blur = transitionBlur, peek = peek) {
        ProvideDjArt {
            val ui = rememberDjHomeUi(vm)
            DjHeroBody(ui, vm, actions, pageOffset, peek)
        }
    }
}

private const val DesignW = 390f
private const val DesignH = 500f
private const val AuraCenterY = 160f

@Composable
private fun DjHeroBody(ui: DjHomeUi, vm: DjHomeViewModel, actions: DjHomeActions, pageOffset: () -> Float, peek: Boolean) {
    val art = LocalDjArt.current
    val palette = ui.palette
    val glow = animateColorAsState(Color(palette.glow), tween(600), label = "djHomeGlow")
    val deep = animateColorAsState(Color(palette.deep), tween(600), label = "djHomeDeep")
    val bar = animateColorAsState(Color(palette.bar), tween(600), label = "djHomeBar")
    val speaking = ui.screen == DjHomeScreen.SPEAKING
    val offline = ui.screen == DjHomeScreen.OFFLINE
    val special = ui.screen == DjHomeScreen.FIRST_USE || offline
    val lit = animateFloatAsState(
        if (ui.state.total > 0) ui.state.position.toFloat() / ui.state.total else 0f,
        spring(dampingRatio = 0.82f, stiffness = 250f),
        label = "djHomeLit",
    )
    val micShare = if (ui.screen == DjHomeScreen.SESSION) {
        DjHomeRules.nextTalkShare(ui.state.position, ui.state.total, DjHomeRules.songsUntilNextTalk(ui.state.upcoming.map { it.talksBefore }))
    } else null
    val openCd = stringResource(R.string.dj_card_open_cd)

    BoxWithConstraints(Modifier.fillMaxSize().clipToBounds()) {
        // one design pixel in dp; on a wide window the card is sized by whichever side runs out first
        val unit = minOf(maxWidth.value / DesignW, maxHeight.value / DesignH).dp
        // the whole card opens the cabin; the buttons above it take their own taps
        Box(
            Modifier
                .fillMaxSize()
                .clickable(interactionSource = null, indication = null, role = Role.Button, onClick = actions.open)
                .semantics { contentDescription = openCd }
                .pageMediaDrift(pageOffset, peek)
                .drawBehind { drawBackdrop(ui.part, special, glow.value, deep.value, unit.toPx()) },
        ) {
            DjAura(
                mode = ui.screen.auraMode(),
                compact = false,
                unit = unit,
                bar = { bar.value },
                glow = { glow.value },
                clock = { art?.clock?.floatValue ?: 0f },
                level = vm.session::voiceLevel,
                lit = { lit.value },
                micShare = micShare,
                modifier = Modifier.fillMaxSize(),
            )
            Box(Modifier.align(Alignment.TopCenter).padding(top = unit * 59f).width(unit * 340f).greyed(offline)) {
                DjGirl(
                    pose = if (speaking) DjPose.TALK else DjPose.IDLE,
                    mouthLevel = { if (speaking) vm.session.voiceLevel() else 0f },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Spacer(
                Modifier.fillMaxSize().drawBehind {
                    val top = size.height * 0.5f
                    drawRect(
                        Brush.verticalGradient(0f to Color.Transparent, 0.62f to Color.Black.copy(alpha = 0.82f), 1f to Color.Black, startY = top, endY = size.height),
                        topLeft = Offset(0f, top),
                        size = androidx.compose.ui.geometry.Size(size.width, size.height - top),
                    )
                },
            )
        }
        Box(Modifier.fillMaxSize().pageTextDrift(pageOffset, peek)) {
            // 600 ms between resting and talking: the new words come in while the old ones leave
            AnimatedContent(
                targetState = ui.screen,
                transitionSpec = { fadeIn(tween(600)) togetherWith fadeOut(tween(300)) },
                modifier = Modifier.align(Alignment.BottomStart),
                label = "djHomeText",
            ) { screen ->
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(start = HomeContentInset, end = HomeContentInset, bottom = 44.dp),
                ) {
                    DjHeroTexts(screen, ui, vm.session, actions)
                }
            }
        }
    }
}

@Composable
private fun DjHeroTexts(screen: DjHomeScreen, ui: DjHomeUi, session: DjSession, actions: DjHomeActions) {
    val state = ui.state
    when (screen) {
        DjHomeScreen.REST -> {
            HeroLabel(stringResource(R.string.dj_card_tagline, state.djName))
            HeroTitle(stringResource(ui.part.greeting()))
            HeroSub(todayText(ui.artists))
            HeroButtons {
                DjHomePill(
                    text = stringResource(if (ui.generating) R.string.dj_card_preparing else R.string.dj_hero_start),
                    icon = R.drawable.play,
                    enabled = !ui.generating,
                    onClick = { actions.start(ui.mood) },
                )
                DjHomeChip(
                    text = stringResource(ui.mood.toMood().label),
                    icon = R.drawable.tune,
                    description = stringResource(R.string.dj_card_mood_cd, stringResource(ui.mood.toMood().label)),
                    onClick = actions.open,
                )
            }
        }
        DjHomeScreen.SPEAKING -> {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                LivePill(stringResource(R.string.dj_card_on_air, state.djName))
                HeroLabel(stringResource(R.string.dj_music_level))
            }
            Spacer(Modifier.height(10.dp))
            DjScript(
                script = state.script.orEmpty(),
                durationMs = state.voiceDurationMs,
                session = session,
                modifier = Modifier.heightIn(min = 112.dp),
                fontSize = 25.sp,
                lineHeight = 28.sp,
                pageWords = 12,
            )
            HeroButtons {
                DjHomePill(stringResource(R.string.dj_card_open), R.drawable.radio, onClick = actions.open)
                DjHomeChip(text = null, icon = R.drawable.skip_next, description = stringResource(R.string.dj_skip_voice), onClick = actions.skipVoice)
            }
        }
        DjHomeScreen.SESSION -> {
            var confirmEnd by remember { mutableStateOf(false) }
            Row(verticalAlignment = Alignment.CenterVertically) {
                HeroLabel(stringResource(R.string.dj_hero_label) + " · ")
                SessionCount(stringResource(R.string.dj_card_of, state.position, state.total))
            }
            HeroTitle(stringResource(ui.part.sessionName()))
            val follows = state.upcoming.firstOrNull()?.title?.takeIf { it.isNotBlank() }?.let { stringResource(R.string.dj_card_follows, it) }
            val talkIn = DjHomeRules.songsUntilNextTalk(state.upcoming.map { it.talksBefore })
                ?.let { pluralStringResource(R.plurals.dj_card_talk_in, it, it) }
            HeroSub(AnnotatedString(listOfNotNull(follows, talkIn).joinToString(" ")))
            HeroButtons {
                DjHomePill(stringResource(R.string.dj_card_open), R.drawable.radio, onClick = actions.open)
                DjHomeChip(text = null, icon = R.drawable.close, description = stringResource(R.string.dj_end), onClick = { confirmEnd = true })
            }
            if (confirmEnd) {
                AlertDialog(
                    onDismissRequest = { confirmEnd = false },
                    title = { Text(stringResource(R.string.dj_card_end_title)) },
                    text = { Text(stringResource(R.string.dj_card_end_body)) },
                    confirmButton = {
                        TextButton(onClick = { confirmEnd = false; actions.end() }) { Text(stringResource(R.string.dj_end)) }
                    },
                    dismissButton = {
                        TextButton(onClick = { confirmEnd = false }) { Text(stringResource(R.string.dj_card_keep)) }
                    },
                )
            }
        }
        DjHomeScreen.FIRST_USE -> {
            HeroLabel(stringResource(R.string.dj_card_first_label))
            HeroTitle(stringResource(R.string.dj_card_first_title), size = 44.sp)
            HeroSub(AnnotatedString(stringResource(R.string.dj_card_first_body)))
            HeroButtons {
                DjHomePill(stringResource(R.string.dj_card_meet), R.drawable.play, onClick = actions.open)
                DjHomeChip(text = stringResource(R.string.dj_taste_not_now), icon = null, description = null, onClick = actions.notNow)
            }
        }
        DjHomeScreen.OFFLINE -> {
            HeroLabel(stringResource(R.string.dj_card_offline_tag, state.djName))
            HeroTitle(stringResource(R.string.dj_card_offline_title))
            HeroSub(AnnotatedString(stringResource(if (ui.hasDownloads) R.string.dj_card_offline_body else R.string.dj_card_offline_none)))
            HeroButtons {
                DjHomePill(
                    text = stringResource(R.string.dj_card_offline_start),
                    icon = R.drawable.play,
                    enabled = ui.hasDownloads,
                    onClick = actions.startSaved,
                )
            }
        }
    }
}

private fun DjDayPart.greeting(): Int = when (this) {
    DjDayPart.MORNING -> R.string.dj_greet_morning
    DjDayPart.AFTERNOON -> R.string.dj_greet_afternoon
    DjDayPart.NIGHT -> R.string.dj_greet_night
}

private fun DjDayPart.sessionName(): Int = when (this) {
    DjDayPart.MORNING -> R.string.dj_hero_morning
    DjDayPart.AFTERNOON -> R.string.dj_hero_afternoon
    DjDayPart.NIGHT -> R.string.dj_hero_night
}

/** "Today I put on A, B and C", the first one in bold */
@Composable
private fun todayText(artists: List<String>): AnnotatedString {
    if (artists.isEmpty()) return AnnotatedString(stringResource(R.string.dj_card_today_none))
    val list = when (artists.size) {
        1 -> artists[0]
        2 -> stringResource(R.string.dj_card_join2, artists[0], artists[1])
        else -> stringResource(R.string.dj_card_join3, artists[0], artists[1], artists[2])
    }
    val full = stringResource(R.string.dj_card_today, list)
    return remember(full, artists) {
        buildAnnotatedString {
            append(full)
            val at = full.indexOf(artists[0])
            if (at >= 0) addStyle(SpanStyle(fontWeight = FontWeight.Bold, color = Color.White), at, at + artists[0].length)
        }
    }
}

@Composable
private fun HeroLabel(text: String) {
    Text(text, fontFamily = InterFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 12.5.sp, color = Color.White.copy(alpha = 0.78f), maxLines = 1, overflow = TextOverflow.Ellipsis)
}

@Composable
private fun HeroTitle(text: String, size: TextUnit = 46.sp) {
    Text(
        text,
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.ExtraBold,
        fontSize = size,
        lineHeight = (size.value * 0.98f).sp,
        letterSpacing = (-0.07).em,
        color = Color.White,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
private fun HeroSub(text: AnnotatedString) {
    if (text.isEmpty()) return
    Text(
        text,
        fontFamily = InterFontFamily,
        fontSize = 14.5.sp,
        lineHeight = 20.sp,
        color = Color.White.copy(alpha = 0.82f),
        maxLines = 3,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(top = 6.dp).widthIn(max = 340.dp),
    )
}

@Composable
private fun HeroButtons(content: @Composable () -> Unit) {
    Row(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        content()
    }
}

/** the "4 of 12" of the session; the digits roll over when the song changes */
@Composable
private fun SessionCount(text: String) {
    val progress = remember(text) { Animatable(0f) }
    LaunchedEffect(progress) { progress.animateTo(1f, tween(400)) }
    OdometerText(
        text = text,
        style = TextStyle(fontFamily = InterFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 12.5.sp, color = Color.White.copy(alpha = 0.78f)),
        progress = { progress.value },
    )
}

@Composable
private fun LivePill(text: String) {
    val animate = rememberDjAnimate()
    val beat = if (animate) {
        rememberInfiniteTransition(label = "djHomeBeat").animateFloat(
            initialValue = 0.45f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(700), RepeatMode.Reverse),
            label = "djHomeBeatValue",
        )
    } else null
    Row(
        Modifier.height(30.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.4f)).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(8.dp)
                .graphicsLayer {
                    val v = beat?.value ?: 1f
                    alpha = v
                    scaleX = 0.8f + 0.2f * v
                    scaleY = 0.8f + 0.2f * v
                }
                .background(Color(0xFFFF6B7A), CircleShape),
        )
        Spacer(Modifier.width(7.dp))
        Text(text, fontFamily = InterFontFamily, fontWeight = FontWeight.Bold, fontSize = 12.sp, color = Color.White, maxLines = 1)
    }
}

/** the white button: 52 dp tall, squeezes under the finger */
@Composable
private fun DjHomePill(text: String, @DrawableRes icon: Int, onClick: () -> Unit, enabled: Boolean = true) {
    val interaction = remember { MutableInteractionSource() }
    Row(
        Modifier
            .pressBounce(interaction)
            .height(52.dp)
            .alpha(if (enabled) 1f else 0.38f)
            .clip(CircleShape)
            .background(Color.White)
            .clickable(interactionSource = interaction, indication = null, enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 24.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(icon), null, tint = Color.Black, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(8.dp))
        Text(text, fontFamily = InterFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, color = Color.Black, maxLines = 1)
    }
}

/** the glass button: a mood chip, a round icon, or words alone; at least 52 by 52 dp */
@Composable
private fun DjHomeChip(text: String?, @DrawableRes icon: Int?, description: String?, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    Row(
        Modifier
            .pressBounce(interaction)
            .heightIn(min = 52.dp)
            .widthIn(min = 52.dp)
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.16f))
            .clickable(interactionSource = interaction, indication = null, role = Role.Button, onClick = onClick)
            .semantics { if (description != null) contentDescription = description }
            .padding(horizontal = if (text == null) 0.dp else 16.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) Icon(painterResource(icon), null, tint = Color.White, modifier = Modifier.size(if (text == null) 24.dp else 20.dp))
        if (icon != null && text != null) Spacer(Modifier.width(7.dp))
        if (text != null) Text(text, fontFamily = InterFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = Color.White, maxLines = 1)
    }
}

/* ---------------- the small card, for the compact home styles ---------------- */

/** The DJ card the compact home styles carry: her face inside the ring, a line about her, and a button. The whole card opens the cabin. */
@Composable
fun DjHomeCard(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val vm: DjHomeViewModel = hiltViewModel()
    val ui = rememberDjHomeUi(vm)
    val state = ui.state
    val palette = ui.palette
    val animate = rememberDjAnimate()
    val clock = remember { mutableFloatStateOf(0f) }
    DjFrames(enabled = animate && ui.screen != DjHomeScreen.FIRST_USE && ui.screen != DjHomeScreen.OFFLINE) { clock.floatValue += it }
    val glow = animateColorAsState(Color(palette.glow), tween(600), label = "djCardGlow")
    val deep = animateColorAsState(Color(palette.deep), tween(600), label = "djCardDeep")
    val bar = animateColorAsState(Color(palette.bar), tween(600), label = "djCardBar")
    val lit = animateFloatAsState(
        if (state.total > 0) state.position.toFloat() / state.total else 0f,
        spring(dampingRatio = 0.82f, stiffness = 250f),
        label = "djCardLit",
    )
    val openCd = stringResource(R.string.dj_card_open_cd)
    val title = when (ui.screen) {
        DjHomeScreen.REST -> stringResource(ui.part.greeting())
        DjHomeScreen.SPEAKING -> DjHomeRules.firstWords(state.script).ifEmpty { stringResource(R.string.dj_speaking) }
        DjHomeScreen.SESSION -> stringResource(ui.part.sessionName())
        DjHomeScreen.FIRST_USE -> stringResource(R.string.dj_card_first_title).replace('\n', ' ')
        DjHomeScreen.OFFLINE -> stringResource(R.string.dj_card_offline_title)
    }
    val detail = when (ui.screen) {
        DjHomeScreen.REST -> when (ui.artists.size) {
            0 -> stringResource(R.string.dj_card_today_none)
            1 -> stringResource(R.string.dj_card_today_short_one, ui.artists[0])
            else -> stringResource(R.string.dj_card_today_short, ui.artists[0], ui.artists.size - 1)
        }
        DjHomeScreen.SPEAKING -> stringResource(R.string.dj_music_level)
        DjHomeScreen.SESSION -> stringResource(R.string.dj_card_of, state.position, state.total)
        DjHomeScreen.FIRST_USE -> stringResource(R.string.dj_card_first_short)
        DjHomeScreen.OFFLINE -> stringResource(if (ui.hasDownloads) R.string.dj_card_offline_short else R.string.dj_card_offline_none)
    }
    val button = when (ui.screen) {
        DjHomeScreen.REST -> stringResource(R.string.dj_hero_start) to R.drawable.play
        DjHomeScreen.FIRST_USE -> stringResource(R.string.dj_card_meet) to R.drawable.play
        else -> stringResource(R.string.dj_card_open_short) to R.drawable.radio
    }
    Box(
        modifier = modifier
            .padding(horizontal = HomeContentInset, vertical = 10.dp)
            .fillMaxWidth()
            .heightIn(min = 190.dp)
            .clip(RoundedCornerShape(26.dp))
            .drawBehind {
                drawRect(
                    Brush.radialGradient(
                        0f to glow.value,
                        0.58f to deep.value,
                        1f to Color.Black,
                        center = Offset(size.width * 0.24f, size.height * 0.5f),
                        radius = hypot(size.width * 0.76f, size.height * 0.5f),
                    ),
                )
            }
            .semantics(mergeDescendants = true) { contentDescription = openCd }
            .clickable(role = Role.Button, onClick = onClick),
    ) {
        Box(Modifier.align(Alignment.CenterStart).padding(start = 8.dp).size(140.dp)) {
            DjAura(
                mode = ui.screen.auraMode(),
                compact = true,
                unit = 1.dp,
                bar = { bar.value },
                glow = { glow.value },
                clock = { clock.floatValue },
                level = vm.session::voiceLevel,
                lit = { lit.value },
                micShare = null,
                modifier = Modifier.fillMaxSize(),
            )
            DjStillFace(
                Modifier
                    .align(Alignment.Center)
                    .size(88.dp)
                    .clip(CircleShape)
                    .border(3.dp, glow.value, CircleShape)
                    .greyed(ui.screen == DjHomeScreen.OFFLINE),
            )
        }
        Column(Modifier.align(Alignment.CenterStart).padding(start = 156.dp, end = 16.dp, top = 16.dp, bottom = 16.dp)) {
            if (ui.screen == DjHomeScreen.SPEAKING) LivePill(stringResource(R.string.dj_status_on_air))
            else HeroLabel(stringResource(R.string.dj_hero_label))
            Text(
                title,
                fontFamily = InterFontFamily,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 24.sp,
                lineHeight = 25.sp,
                letterSpacing = (-0.05).em,
                color = Color.White,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 2.dp),
            )
            Text(
                detail,
                fontFamily = InterFontFamily,
                fontSize = 13.sp,
                color = Color.White.copy(alpha = 0.78f),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 3.dp),
            )
            // only looks like a button: the whole card is the button
            Row(
                Modifier
                    .padding(top = 10.dp)
                    .height(48.dp)
                    .clip(CircleShape)
                    .background(Color.White)
                    .padding(horizontal = 20.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(painterResource(button.second), null, tint = Color.Black, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(6.dp))
                Text(button.first, fontFamily = InterFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = Color.Black, maxLines = 1)
            }
        }
    }
}

/** her face from the still picture, at half size: the small card doesn't need her whole set of poses */
@Composable
private fun DjStillFace(modifier: Modifier = Modifier) {
    val resources = LocalContext.current.resources
    val image by produceState<ImageBitmap?>(null) {
        value = withContext(Dispatchers.IO) {
            runCatching { decode(resources, R.drawable.dj_talk_base, sample = 2).asImageBitmap() }.getOrNull()
        }
    }
    Spacer(
        modifier.drawBehind {
            // her face inside dj_talk_base is (300, 60) to (600, 360); the half-size copy has it at (150, 30), 150 wide
            image?.let {
                drawImage(
                    it,
                    srcOffset = IntOffset(150, 30),
                    srcSize = IntSize(150, 150),
                    dstSize = IntSize(size.width.toInt(), size.height.toInt()),
                )
            }
        },
    )
}

/* ---------------- the aura ---------------- */

internal enum class DjAuraMode { DOTS, BREATH, VOICE, SESSION, FLAT }

private fun DjHomeScreen.auraMode(): DjAuraMode = when (this) {
    DjHomeScreen.FIRST_USE -> DjAuraMode.DOTS
    DjHomeScreen.REST -> DjAuraMode.BREATH
    DjHomeScreen.SPEAKING -> DjAuraMode.VOICE
    DjHomeScreen.SESSION -> DjAuraMode.SESSION
    DjHomeScreen.OFFLINE -> DjAuraMode.FLAT
}

private const val Breath = 4.2f
private const val TurnSeconds = 60f

/**
 * The bars and the ring of marks, all on one canvas. Everything moving is read while drawing
 * ([clock], [level], [lit]), so a frame redraws and never recomposes. With reduced motion the clock
 * doesn't tick and the ring stands still.
 */
@Composable
private fun DjAura(
    mode: DjAuraMode,
    compact: Boolean,
    unit: Dp,
    bar: () -> Color,
    glow: () -> Color,
    clock: () -> Float,
    level: () -> Float,
    lit: () -> Float,
    micShare: Float?,
    modifier: Modifier,
) {
    val mic = painterResource(R.drawable.mic)
    val smooth = remember { FloatArray(1) }
    Spacer(
        modifier.drawBehind {
            drawAura(compact, mode, unit.toPx(), bar(), glow(), clock(), level, lit(), micShare, mic, smooth)
        },
    )
}

private fun DrawScope.drawAura(
    compact: Boolean,
    mode: DjAuraMode,
    u: Float,
    bar: Color,
    glow: Color,
    t: Float,
    level: () -> Float,
    lit: Float,
    micShare: Float?,
    mic: Painter,
    smooth: FloatArray,
) {
    val c = if (compact) center else Offset(size.width / 2f, AuraCenterY * u)
    val count = if (compact) 40 else 72
    val r0 = (if (compact) 44f else 98f) * u
    val len = (if (compact) 22f else 44f) * u
    val strokeW = (if (compact) 2.6f else 3.2f) * u

    // the voice rises fast and falls slowly, so the bars don't flicker
    if (mode == DjAuraMode.VOICE) {
        val target = level().coerceIn(0f, 1f)
        smooth[0] += (target - smooth[0]) * (if (target > smooth[0]) 0.6f else 0.25f)
    } else {
        smooth[0] *= 0.8f
    }
    val inhale = 0.5f * (1f - cos(2f * PI.toFloat() * t / Breath))
    val breathScale = 1f + 0.06f * (if (mode == DjAuraMode.VOICE) smooth[0] else if (mode == DjAuraMode.BREATH || mode == DjAuraMode.SESSION) inhale else 0f)
    val amp = when (mode) {
        DjAuraMode.DOTS -> 0f
        DjAuraMode.FLAT -> 0.05f
        DjAuraMode.BREATH -> 0.12f + 0.08f * inhale
        DjAuraMode.VOICE -> 0.12f + 0.88f * smooth[0]
        DjAuraMode.SESSION -> 0.3f
    }
    val phase = if (mode == DjAuraMode.VOICE) t * 2.2f else t * 0.5f

    withTransform({ scale(breathScale, breathScale, pivot = c) }) {
        if (!compact) {
            val radius = 120f * u
            drawCircle(
                Brush.radialGradient(0f to glow, 0.68f to glow.copy(alpha = 0f), 1f to glow.copy(alpha = 0f), center = c, radius = radius),
                radius = radius,
                center = c,
                alpha = 0.75f,
            )
        }
        for (k in 0 until count) {
            val a = 2f * PI.toFloat() * k / count - PI.toFloat() / 2f
            val ca = cos(a)
            val sa = sin(a)
            if (mode == DjAuraMode.DOTS) {
                val strong = k % 6 == 0
                drawCircle(
                    bar.copy(alpha = if (strong) 0.9f else 0.42f),
                    radius = (if (strong) 2.6f else 1.8f) * u,
                    center = Offset(c.x + (r0 + 8f * u) * ca, c.y + (r0 + 8f * u) * sa),
                )
                continue
            }
            val kk = min(k, count - k)
            val ak = 0.3f + 0.7f * abs(sin(kk * 0.62f + phase) * cos(kk * 0.23f + phase * 0.5f))
            val h = 4f * u + amp * ak * len
            val alpha = when (mode) {
                DjAuraMode.FLAT -> 0.4f
                DjAuraMode.SESSION -> if (k.toFloat() / count < lit) 0.95f else 0.22f
                else -> 0.95f
            }
            drawLine(
                bar.copy(alpha = alpha),
                Offset(c.x + r0 * ca, c.y + r0 * sa),
                Offset(c.x + (r0 + h) * ca, c.y + (r0 + h) * sa),
                strokeWidth = strokeW,
                cap = StrokeCap.Round,
            )
        }
        if (!compact) {
            // the ring of marks, one turn a minute
            val turn = 2f * PI.toFloat() * t / TurnSeconds
            for (k in 0 until 120) {
                val a = 2f * PI.toFloat() * k / 120 + turn
                val big = k % 10 == 0
                val r1 = 164f * u
                val r2 = r1 + (if (big) 10f else 5f) * u
                drawLine(
                    Color.White.copy(alpha = if (big) 0.4f else 0.16f),
                    Offset(c.x + r1 * cos(a), c.y + r1 * sin(a)),
                    Offset(c.x + r2 * cos(a), c.y + r2 * sin(a)),
                    strokeWidth = (if (big) 1.8f else 1.2f) * u,
                    cap = StrokeCap.Round,
                )
            }
        }
    }

    // where she talks next: a small microphone sitting on the ring of the session
    if (micShare != null && mode == DjAuraMode.SESSION && !compact) {
        val a = 2f * PI.toFloat() * micShare - PI.toFloat() / 2f
        val m = Offset(c.x + 150f * u * cos(a), c.y + 150f * u * sin(a))
        val r = 15.dp.toPx()
        drawCircle(Color.Black, radius = r, center = m)
        drawCircle(bar, radius = r, center = m, style = Stroke(2.dp.toPx()))
        val icon = 16.dp.toPx()
        translate(m.x - icon / 2f, m.y - icon / 2f) {
            with(mic) { draw(androidx.compose.ui.geometry.Size(icon, icon), colorFilter = ColorFilter.tint(bar)) }
        }
    }
}

/** the colour of the hour behind her, plus a little sky for the morning, the afternoon and the night */
private fun DrawScope.drawBackdrop(part: DjDayPart, special: Boolean, glow: Color, deep: Color, u: Float) {
    val w = size.width
    drawRect(
        Brush.radialGradient(
            0f to glow,
            0.46f to deep,
            0.8f to Color.Black,
            1f to Color.Black,
            center = Offset(w / 2f, AuraCenterY * u),
            radius = hypot(w / 2f, size.height - AuraCenterY * u),
        ),
    )
    if (special) return
    when (part) {
        DjDayPart.MORNING -> drawRect(
            Brush.radialGradient(
                0f to Color(0xFFFFC878).copy(alpha = 0.55f),
                0.7f to Color.Transparent,
                center = Offset(w * 0.25f, size.height),
                radius = w * 0.75f,
            ),
        )
        DjDayPart.AFTERNOON -> drawRect(
            Brush.radialGradient(
                0f to Color(0xFFFFC2A8).copy(alpha = 0.35f),
                0.72f to Color.Transparent,
                center = Offset(w / 2f, 0f),
                radius = w * 0.65f,
            ),
        )
        DjDayPart.NIGHT -> {
            val left = (w - DesignW * u) / 2f
            for (s in Stars) drawCircle(Color.White.copy(alpha = s[3]), radius = s[2] * u / 2f, center = Offset(left + s[0] * u, s[1] * u))
        }
    }
}

// x, y, size and brightness of the night's stars, in design pixels
private val Stars = arrayOf(
    floatArrayOf(40f, 96f, 2f, 0.7f),
    floatArrayOf(322f, 70f, 3f, 0.55f),
    floatArrayOf(352f, 210f, 2f, 0.5f),
    floatArrayOf(24f, 236f, 3f, 0.4f),
    floatArrayOf(300f, 300f, 2f, 0.5f),
    floatArrayOf(78f, 48f, 2f, 0.4f),
    floatArrayOf(250f, 30f, 2f, 0.6f),
)

/** with no network she loses almost all her colour, the same grey the DJ pages use */
private fun Modifier.greyed(on: Boolean): Modifier = if (!on) this else drawWithCache {
    val paint = Paint().apply {
        colorFilter = ColorFilter.colorMatrix(
            ColorMatrix().apply {
                setToSaturation(DjTints.OfflineSaturation)
                timesAssign(ColorMatrix(floatArrayOf(0.8f, 0f, 0f, 0f, 0f, 0f, 0.8f, 0f, 0f, 0f, 0f, 0f, 0.8f, 0f, 0f, 0f, 0f, 0f, 1f, 0f)))
            },
        )
    }
    val bounds = Rect(0f, 0f, size.width, size.height)
    onDrawWithContent {
        drawIntoCanvas { canvas ->
            canvas.saveLayer(bounds, paint)
            drawContent()
            canvas.restore()
        }
    }
}
