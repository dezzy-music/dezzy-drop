// DjHomeHero.kt: the DJ on Home, as she looks in her cabin. The big card of the hero carousel and the small card of the compact styles, both lit by the song that plays or by the colour of the hour

package com.mochyy.mochymusic.ui.screens.dj

import android.content.Context
import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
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
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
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
import com.mochyy.mochymusic.dj.DjVoice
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
import com.mochyy.mochymusic.ui.theme.rememberCoverThemeColor
import com.mochyy.mochymusic.utils.dataStore
import com.mochyy.mochymusic.utils.isInternetAvailable
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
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
import java.time.LocalTime
import javax.inject.Inject
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min

/* ---------------- what the card reads ---------------- */

data class DjHomePrefs(val notNowAt: Long = 0L)

/** Everything the DJ card needs that the DJ session itself doesn't hold. Lives as long as Home does. */
@HiltViewModel
class DjHomeViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    val session: DjSession,
    private val database: MusicDatabase,
) : ViewModel() {

    val prefs: StateFlow<DjHomePrefs> = context.dataStore.data
        .map { DjHomePrefs(notNowAt = it[DjIntroNotNowKey] ?: 0L) }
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

    /** the card can start a session by itself, so it asks for the keys just like the DJ's own page */
    fun ifKeysReady(ready: () -> Unit, missing: () -> Unit) {
        viewModelScope.launch { if (DjVoice.hasAllKeys(context)) ready() else missing() }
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
                vm.ifKeysReady(
                    ready = {
                        connection.value?.let { pc ->
                            val request = mood.toMood().request
                            if (request == null) vm.session.start(pc) else vm.session.request(context.getString(request), pc)
                        }
                    },
                    missing = { navController.navigate("dj") },
                )
            },
            startSaved = {
                vm.ifKeysReady(
                    ready = { connection.value?.let { vm.session.start(it) } },
                    missing = { navController.navigate("dj") },
                )
            },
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
        DjHeroBody(rememberDjHomeUi(vm), vm, actions, pageOffset, peek)
    }
}

/** the light of her room: the cover of the song that plays, as in her cabin, or the colour of the hour */
@Composable
private fun rememberRoomLight(ui: DjHomeUi): State<Color> {
    val song = LocalPlayerConnection.current?.mediaMetadata?.collectAsStateWithLifecycle()?.value
    val cover by rememberCoverThemeColor(song?.thumbnailUrl)
    val base = cover?.takeIf { ui.screen != DjHomeScreen.FIRST_USE && ui.screen != DjHomeScreen.OFFLINE }
    return animateColorAsState(roomLight(base ?: Color(ui.palette.glow)), tween(600), label = "djHomeLight")
}

/** colour of the words over the fade: white on dark, dark on light */
private val LocalHeroInk = compositionLocalOf { Color.White }

@Composable
private fun DjHeroBody(ui: DjHomeUi, vm: DjHomeViewModel, actions: DjHomeActions, pageOffset: () -> Float, peek: Boolean) {
    val light = rememberRoomLight(ui)
    val speaking = ui.screen == DjHomeScreen.SPEAKING
    val offline = ui.screen == DjHomeScreen.OFFLINE
    val openCd = stringResource(R.string.dj_card_open_cd)
    // the fade goes to the real page colour (light, dark or the see-through one) and the words follow it
    val fade = MaterialTheme.colorScheme.background
    val ink = MaterialTheme.colorScheme.onBackground

    Box(Modifier.fillMaxSize().clipToBounds()) {
        // the whole card opens the cabin; the buttons above it take their own taps
        Box(
            Modifier
                .fillMaxSize()
                .clickable(interactionSource = null, indication = null, role = Role.Button, onClick = actions.open)
                .semantics { contentDescription = openCd }
                .pageMediaDrift(pageOffset, peek),
        ) {
            DjPortrait(
                pose = DjPortraitPose.DECKS,
                light = { light.value },
                level = { if (speaking) vm.session.voiceLevel() else 0f },
                modifier = Modifier.fillMaxSize().greyed(offline),
                moving = !offline,
            )
            Spacer(
                Modifier.fillMaxSize().drawBehind {
                    val top = size.height * 0.5f
                    drawRect(
                        Brush.verticalGradient(0f to Color.Transparent, 0.62f to fade.copy(alpha = fade.alpha * 0.82f), 1f to fade, startY = top, endY = size.height),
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
                    CompositionLocalProvider(LocalHeroInk provides ink) {
                        DjHeroTexts(screen, ui, vm.session, actions)
                    }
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
            // no name of what comes next: the person is here for the DJ, not for the list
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
    val ink = LocalHeroInk.current
    return remember(full, artists, ink) {
        buildAnnotatedString {
            append(full)
            val at = full.indexOf(artists[0])
            if (at >= 0) addStyle(SpanStyle(fontWeight = FontWeight.Bold, color = ink), at, at + artists[0].length)
        }
    }
}

@Composable
private fun HeroLabel(text: String) {
    Text(text, fontFamily = InterFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 12.5.sp, color = LocalHeroInk.current.copy(alpha = 0.78f), maxLines = 1, overflow = TextOverflow.Ellipsis)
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
        color = LocalHeroInk.current,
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
        color = LocalHeroInk.current.copy(alpha = 0.82f),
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
        style = TextStyle(fontFamily = InterFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 12.5.sp, color = LocalHeroInk.current.copy(alpha = 0.78f)),
        progress = { progress.value },
    )
}

@Composable
internal fun LivePill(text: String) {
    val animate = rememberDjAnimate()
    // an 8 dp dot: 20 steps a second are plenty, and it stops under the player or with the app away (it ran at full speed forever)
    val clock = remember { mutableFloatStateOf(0f) }
    DjFrames(enabled = animate, minStepNanos = 50_000_000L) { dt -> clock.floatValue = (clock.floatValue + dt) % 1.4f }
    Row(
        Modifier.height(30.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.4f)).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(8.dp)
                .graphicsLayer {
                    val v = if (animate) 0.725f - 0.275f * cos(clock.floatValue / 0.7f * PI.toFloat()) else 1f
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
    val ink = LocalHeroInk.current
    Row(
        Modifier
            .pressBounce(interaction)
            .heightIn(min = 52.dp)
            .widthIn(min = 52.dp)
            .clip(CircleShape)
            .background(ink.copy(alpha = 0.16f))
            .clickable(interactionSource = interaction, indication = null, role = Role.Button, onClick = onClick)
            .semantics { if (description != null) contentDescription = description }
            .padding(horizontal = if (text == null) 0.dp else 16.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) Icon(painterResource(icon), null, tint = ink, modifier = Modifier.size(if (text == null) 24.dp else 20.dp))
        if (icon != null && text != null) Spacer(Modifier.width(7.dp))
        if (text != null) Text(text, fontFamily = InterFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = ink, maxLines = 1)
    }
}

/* ---------------- the small card, for the compact home styles ---------------- */

/** The DJ card the compact home styles carry: her at the decks, a line about her, and a button. The whole card opens the cabin. */
@Composable
fun DjHomeCard(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val vm: DjHomeViewModel = hiltViewModel()
    val ui = rememberDjHomeUi(vm)
    val state = ui.state
    val light = rememberRoomLight(ui)
    val speaking = ui.screen == DjHomeScreen.SPEAKING
    val offline = ui.screen == DjHomeScreen.OFFLINE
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
                drawRect(Color(0xFF101012))
                drawRect(light.value, alpha = 0.22f)
            }
            .semantics(mergeDescendants = true) { contentDescription = openCd }
            .clickable(role = Role.Button, onClick = onClick),
    ) {
        Box(Modifier.matchParentSize()) {
            DjPortrait(
                pose = DjPortraitPose.DECKS,
                light = { light.value },
                level = { if (speaking) vm.session.voiceLevel() else 0f },
                modifier = Modifier
                    .fillMaxHeight()
                    .width(148.dp)
                    .clip(RoundedCornerShape(topEnd = 26.dp, bottomEnd = 26.dp))
                    .greyed(offline),
                moving = !offline,
            )
        }
        Column(Modifier.align(Alignment.CenterStart).padding(start = 162.dp, end = 14.dp, top = 16.dp, bottom = 16.dp)) {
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
