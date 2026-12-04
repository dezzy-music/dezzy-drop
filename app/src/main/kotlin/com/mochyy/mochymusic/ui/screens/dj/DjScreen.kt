// DjScreen.kt: one page that follows the DJ session through its phases (cabin, preparing, talking, playing)

package com.mochyy.mochymusic.ui.screens.dj

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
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
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.mochyy.mochymusic.LocalPlayerAwareWindowInsets
import com.mochyy.mochymusic.LocalPlayerConnection
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.dj.DjPhase
import com.mochyy.mochymusic.dj.DjSession
import com.mochyy.mochymusic.dj.DjState
import com.mochyy.mochymusic.dj.DjStatus
import com.mochyy.mochymusic.dj.DjUpcoming
import com.mochyy.mochymusic.playback.PlayerConnection
import com.mochyy.mochymusic.ui.component.LocalZoomOutOverlayState
import com.mochyy.mochymusic.ui.theme.InterFontFamily
import com.mochyy.mochymusic.ui.utils.stableStatusBars
import java.time.LocalTime

private val Moods = DjMood.values()

@Composable
fun DjScreen(navController: NavController, viewModel: DjViewModel = hiltViewModel()) {
    ProvideDjArt { DjContent(navController, viewModel) }
}

@Composable
private fun DjContent(navController: NavController, viewModel: DjViewModel) {
    val pc = LocalPlayerConnection.current ?: return
    val session = viewModel.session
    val state by session.state.collectAsStateWithLifecycle()
    val prefs by viewModel.prefs.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val sheets = LocalZoomOutOverlayState.current
    val art = LocalDjArt.current
    var moodIndex by rememberSaveable { mutableStateOf(0) }

    // coming back from the settings page lands here again, so the keys are read fresh each time
    LaunchedEffect(Unit) { session.refreshKeys() }

    val back = { navController.navigateUp(); Unit }
    val settings = { navController.navigate("dj_settings"); Unit }
    val openRequest = { sheets.showDjRequestSheet(art) { text -> session.request(text, pc) } }

    Box(Modifier.fillMaxSize().background(DjTints.Page)) {
        when {
            state.hasBrain == false && !prefs.noKeyOk && state.phase == DjPhase.IDLE && !state.askingTaste ->
                DjNoKey(onBack = back, onConnect = settings, onSkip = viewModel::useWithoutKey)
            state.askingTaste && state.phase != DjPhase.GENERATING -> DjTaste(
                state = state,
                session = session,
                onBack = back,
                onSettings = settings,
                onAnswer = { session.answerTaste(it, pc) },
                onNotNow = session::cancelTaste,
            )
            state.phase == DjPhase.IDLE -> DjCabin(
                state = state,
                moodIndex = moodIndex,
                onMood = { moodIndex = it },
                onBack = back,
                onSettings = settings,
                onStart = { mood ->
                    val request = mood.request
                    if (request == null) session.start(pc) else session.request(context.getString(request), pc)
                },
                onOpenRequest = openRequest,
                onVoice = { session.request(it, pc) },
            )
            state.phase == DjPhase.GENERATING -> DjGenerating(state.status, onCancel = session::cancel)
            state.phase == DjPhase.SPEAKING -> DjSpeaking(state, pc, session)
            else -> DjPlaying(state, pc, session, onBack = back, onSettings = settings, onOpenRequest = openRequest)
        }
    }
}

@Composable
private fun statusBarTop() = WindowInsets.stableStatusBars.asPaddingValues().calculateTopPadding()

@Composable
private fun playerBottom() = LocalPlayerAwareWindowInsets.current.asPaddingValues().calculateBottomPadding()

/* ---------------- cabin ---------------- */

@Composable
private fun DjCabin(
    state: DjState,
    moodIndex: Int,
    onMood: (Int) -> Unit,
    onBack: () -> Unit,
    onSettings: () -> Unit,
    onStart: (DjMood) -> Unit,
    onOpenRequest: () -> Unit,
    onVoice: (String) -> Unit,
) {
    val mood = Moods[moodIndex]
    // read while drawing only, so turning the dial never recomposes the page per frame
    val glow = animateColorAsState(mood.glow, tween(450), label = "djGlow")
    val deep = animateColorAsState(mood.deep, tween(450), label = "djDeep")
    val button = animateColorAsState(mood.button, tween(450), label = "djButton")
    val greeting = remember {
        when (LocalTime.now().hour) {
            in 5..11 -> R.string.dj_greet_morning
            in 12..19 -> R.string.dj_greet_afternoon
            else -> R.string.dj_greet_night
        }
    }
    val top = statusBarTop()
    val bottom = playerBottom()
    BoxWithConstraints(Modifier.fillMaxSize().djGlow({ glow.value }, { deep.value })) {
        val disc = minOf(maxWidth * 1.38f, 560.dp)
        val discX = (maxWidth - disc) / 2
        val dialBlock = disc * 0.75f + bottom
        val girlHeight = (maxHeight - dialBlock - 64.dp).coerceAtLeast(230.dp)
        Column(Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState())) {
            DjGirlStage(
                pose = DjPose.IDLE,
                mouthLevel = { 0f },
                modifier = Modifier.height(girlHeight),
                topPad = top + 8.dp,
                behind = { width ->
                    DjGraffiti(
                        tint = { lerp(glow.value, Color.White, 0.4f) },
                        alpha = 0.26f,
                        modifier = Modifier.fillMaxWidth().height(width * 0.62f).offset(y = width * 0.05f),
                    )
                },
            )
            DjTitle(stringResource(greeting), Modifier.padding(horizontal = SideMargin), size = 48)
            state.error?.let { DjErrorLine(it, Modifier.padding(horizontal = SideMargin)) }
            Box(Modifier.fillMaxWidth().height(dialBlock).padding(top = 6.dp)) {
                DjDial(
                    selected = moodIndex,
                    onSelect = onMood,
                    buttonColor = button,
                    startDescription = stringResource(R.string.dj_dial_start, stringResource(mood.label)),
                    onStart = { onStart(mood) },
                    modifier = Modifier
                        .wrapContentSize(Alignment.TopStart, unbounded = true)
                        .offset(x = discX)
                        .size(disc),
                )
                DjAskBar(
                    onOpen = onOpenRequest,
                    onVoice = onVoice,
                    modifier = Modifier.align(Alignment.BottomCenter).padding(start = SideMargin, end = SideMargin, bottom = bottom + 16.dp),
                )
            }
        }
        DjTopBar(onBack, onSettings, Modifier.padding(start = SideMargin, end = SideMargin, top = top))
    }
}

/* ---------------- no key ---------------- */

@Composable
private fun DjNoKey(onBack: () -> Unit, onConnect: () -> Unit, onSkip: () -> Unit) {
    val top = statusBarTop()
    BoxWithConstraints(Modifier.fillMaxSize().djGlow({ DjTints.NoKey }, { DjTints.NoKeyDeep })) {
        val girlHeight = (maxHeight * 0.42f).coerceAtLeast(230.dp)
        DjColumn(horizontal = 0.dp) {
            DjGirlStage(
                pose = DjPose.IDLE,
                mouthLevel = { 0f },
                modifier = Modifier.height(girlHeight),
                topPad = 8.dp,
                behind = { width ->
                    DjGraffiti({ lerp(DjTints.NoKey, Color.White, 0.4f) }, 0.3f, Modifier.fillMaxWidth().height(width * 0.62f).offset(y = width * 0.05f))
                },
            )
            Column(Modifier.padding(horizontal = SideMargin)) {
                DjTitle(stringResource(R.string.dj_nokey_title))
                Text(
                    stringResource(R.string.dj_nokey_body),
                    fontFamily = InterFontFamily,
                    fontSize = 15.sp,
                    lineHeight = 21.sp,
                    color = DjTints.Soft,
                    modifier = Modifier.padding(top = 12.dp),
                )
                Column(Modifier.padding(top = 28.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    DjPill(stringResource(R.string.dj_nokey_connect), onConnect, Modifier.fillMaxWidth())
                    DjPill(stringResource(R.string.dj_nokey_skip), onSkip, Modifier.fillMaxWidth(), primary = false)
                }
            }
        }
        DjTopBar(onBack, null, Modifier.padding(start = SideMargin, end = SideMargin, top = top))
    }
}

/* ---------------- first question ---------------- */

@Composable
private fun DjTaste(
    state: DjState,
    session: DjSession,
    onBack: () -> Unit,
    onSettings: () -> Unit,
    onAnswer: (String) -> Unit,
    onNotNow: () -> Unit,
) {
    var taste by rememberSaveable { mutableStateOf("") }
    val speaking = state.phase == DjPhase.SPEAKING
    val top = statusBarTop()
    val mood = DjMood.PICK
    BoxWithConstraints(Modifier.fillMaxSize().djGlow({ mood.glow }, { mood.deep })) {
        val girlHeight = (maxHeight * 0.36f).coerceAtLeast(200.dp)
        DjColumn(horizontal = 0.dp) {
            DjGirlStage(
                pose = DjPose.TALK,
                mouthLevel = session::voiceLevel,
                modifier = Modifier.height(girlHeight),
                topPad = 8.dp,
            )
            Column(Modifier.padding(horizontal = SideMargin)) {
                state.script?.let { script ->
                    if (speaking) {
                        DjScript(script, state.voiceDurationMs, session)
                    } else {
                        DjTitle(script, size = 28)
                    }
                }
                Spacer(Modifier.height(20.dp))
                DjField(taste, { taste = it }, stringResource(R.string.dj_taste_hint))
                Row(
                    Modifier.fillMaxWidth().padding(top = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    DjPill(stringResource(R.string.dj_taste_not_now), onNotNow, Modifier.weight(1f), primary = false)
                    DjMicButton(white = false) { taste = (taste + " " + it).trim() }
                    DjSendButton(enabled = taste.isNotBlank()) { onAnswer(taste) }
                }
                if (speaking) {
                    DjPill(stringResource(R.string.dj_skip_voice), session::skipVoice, Modifier.fillMaxWidth().padding(top = 10.dp), primary = false)
                }
            }
        }
        DjTopBar(onBack, onSettings, Modifier.padding(start = SideMargin, end = SideMargin, top = top))
    }
}

@Composable
private fun DjField(value: String, onValueChange: (String) -> Unit, hint: String) {
    Box(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 132.dp)
            .clip(RoundedCornerShape(26.dp))
            .background(DjTints.Glass)
            .padding(horizontal = 18.dp, vertical = 16.dp),
    ) {
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            textStyle = TextStyle(fontFamily = InterFontFamily, fontSize = 20.sp, lineHeight = 26.sp, color = Color.White),
            cursorBrush = SolidColor(Color.White),
            maxLines = 6,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            modifier = Modifier.fillMaxWidth(),
            decorationBox = { inner ->
                if (value.isEmpty()) {
                    Text(hint, fontFamily = InterFontFamily, fontSize = 20.sp, lineHeight = 26.sp, color = DjTints.Faint)
                }
                inner()
            },
        )
    }
}

/* ---------------- preparing ---------------- */

private val StepOrder = listOf(DjStatus.THINKING, DjStatus.READING_TASTE, DjStatus.SEARCHING, DjStatus.WRITING, DjStatus.RECORDING)

private fun stepLabel(step: DjStatus) = when (step) {
    DjStatus.NONE, DjStatus.THINKING -> R.string.dj_status_thinking
    DjStatus.READING_TASTE -> R.string.dj_status_reading_taste
    DjStatus.SEARCHING -> R.string.dj_status_searching
    DjStatus.WRITING -> R.string.dj_status_writing
    DjStatus.RECORDING, DjStatus.ON_AIR -> R.string.dj_status_recording
}

@Composable
private fun DjGenerating(status: DjStatus, onCancel: () -> Unit) {
    val top = statusBarTop()
    BoxWithConstraints(Modifier.fillMaxSize().djGlow({ DjTints.Searching }, { DjTints.SearchingDeep })) {
        val girlHeight = (maxHeight * 0.46f).coerceAtLeast(240.dp)
        DjColumn(horizontal = 0.dp) {
            DjGirlStage(
                pose = DjPose.SEARCH,
                mouthLevel = { 0f },
                modifier = Modifier.height(girlHeight),
                topPad = 8.dp,
                behind = { width ->
                    DjGraffiti({ lerp(DjTints.Searching, Color.White, 0.4f) }, 0.2f, Modifier.fillMaxWidth().height(width * 0.62f).offset(y = width * 0.05f))
                },
            )
            DjSteps(status, Modifier.padding(horizontal = SideMargin))
        }
        DjTopBar(
            onBack = onCancel,
            onSettings = null,
            modifier = Modifier.padding(start = SideMargin, end = SideMargin, top = top),
            backIcon = R.drawable.close,
            backDescription = stringResource(R.string.cancel),
        )
    }
}

/** the real steps: done ones ticked (only those that were seen happening), the current one big, the rest dimmed */
@Composable
private fun DjSteps(status: DjStatus, modifier: Modifier = Modifier) {
    val current = when (status) {
        DjStatus.NONE -> DjStatus.THINKING
        DjStatus.ON_AIR -> DjStatus.RECORDING
        else -> status
    }
    val seen = remember { mutableStateListOf<DjStatus>() }
    LaunchedEffect(current) { if (current !in seen) seen.add(current) }
    val at = StepOrder.indexOf(current)
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        StepOrder.forEachIndexed { i, step ->
            val label = stringResource(stepLabel(step))
            when {
                i < at && step in seen -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Icon(
                        painterResource(R.drawable.check),
                        contentDescription = stringResource(R.string.dj_status_done_cd, label),
                        tint = Color.White,
                        modifier = Modifier.size(22.dp),
                    )
                    Text(label, fontFamily = InterFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 19.sp, color = DjTints.Soft)
                }
                i == at -> DjTitle(label, Modifier.padding(vertical = 4.dp).semantics { liveRegion = LiveRegionMode.Polite }, size = 38)
                i > at -> Text(label, fontFamily = InterFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 19.sp, color = DjTints.Faint)
                else -> Unit
            }
        }
    }
}

/* ---------------- talking ---------------- */

@Composable
private fun DjSpeaking(state: DjState, pc: PlayerConnection, session: DjSession) {
    val meta by pc.mediaMetadata.collectAsStateWithLifecycle()
    val isPlaying by pc.isPlaying.collectAsStateWithLifecycle()
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val girlHeight = (maxHeight * 0.44f).coerceAtLeast(260.dp)
        DjBackdrop(meta?.thumbnailUrl)
        DjColumn(horizontal = 0.dp) {
            Row(
                Modifier
                    .align(Alignment.CenterHorizontally)
                    .padding(top = 8.dp)
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(50))
                    .background(DjTints.Glass)
                    .padding(horizontal = 18.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(painterResource(R.drawable.graphic_eq), null, tint = Color.White, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.dj_speaking), fontFamily = InterFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = Color.White)
            }
            // she has to show down to her lowered phone, so the fade only touches her feet
            DjGirlStage(
                pose = DjPose.TALK,
                mouthLevel = session::voiceLevel,
                modifier = Modifier.height(girlHeight),
                bodyShown = 0.94f,
                topPad = 44.dp,
                fade = 0.12f,
                behind = { DjVoiceRing(session::voiceLevel) },
            )
            Column(Modifier.padding(horizontal = SideMargin)) {
                state.script?.let { DjScript(it, state.voiceDurationMs, session) }
                meta?.let { m ->
                    Row(
                        Modifier
                            .padding(top = 24.dp)
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(34.dp))
                            .background(DjTints.Glass)
                            .padding(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        DjCover(m.thumbnailUrl, 52.dp, Modifier.clip(CircleShape))
                        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                            Text(m.title, fontFamily = InterFontFamily, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(m.artists.joinToString { it.name }, fontFamily = InterFontFamily, fontSize = 13.sp, color = DjTints.Soft, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Icon(painterResource(R.drawable.volume_down), null, tint = Color.White, modifier = Modifier.size(18.dp))
                        Text(
                            stringResource(R.string.dj_music_level),
                            fontFamily = InterFontFamily,
                            fontSize = 12.sp,
                            color = Color.White,
                            modifier = Modifier.padding(start = 4.dp, end = 10.dp).widthIn(max = 96.dp),
                        )
                    }
                    DjTransport(pc, isPlaying, DjTints.PlayPeach, Modifier.padding(top = 8.dp), bigPlay = false)
                }
                DjPill(stringResource(R.string.dj_skip_voice), session::skipVoice, Modifier.fillMaxWidth().padding(top = 16.dp))
            }
        }
    }
}

/* ---------------- playing ---------------- */

private sealed interface DjRow {
    val key: String

    data class Talk(override val key: String) : DjRow
    data class Song(override val key: String, val item: DjUpcoming) : DjRow
}

@Composable
private fun DjPlaying(
    state: DjState,
    pc: PlayerConnection,
    session: DjSession,
    onBack: () -> Unit,
    onSettings: () -> Unit,
    onOpenRequest: () -> Unit,
) {
    val meta by pc.mediaMetadata.collectAsStateWithLifecycle()
    val isPlaying by pc.isPlaying.collectAsStateWithLifecycle()
    val offline = state.offline
    val rows = remember(state.upcoming) {
        buildList {
            state.upcoming.forEachIndexed { i, up ->
                if (up.talksBefore) add(DjRow.Talk("talk_${i}_${up.mediaId}"))
                add(DjRow.Song("song_${i}_${up.mediaId}", up))
            }
        }
    }
    val top = statusBarTop()
    val bottom = playerBottom()
    val listState = rememberLazyListState()
    val threshold = with(LocalDensity.current) { 300.dp.toPx() }
    val scrolled by remember { derivedStateOf { listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > threshold } }
    val gray = remember(offline) {
        if (offline) ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(DjTints.OfflineSaturation) }) else null
    }
    val busy = state.status == DjStatus.WRITING || state.status == DjStatus.RECORDING
    val artist = meta?.artists?.joinToString { it.name }.orEmpty()

    Box(Modifier.fillMaxSize()) {
        DjBackdrop(meta?.thumbnailUrl, gray)
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize().imePadding(),
            contentPadding = PaddingValues(bottom = bottom + 24.dp),
        ) {
            item(key = "now") {
                Column {
                    DjDeck(
                        coverUrl = meta?.thumbnailUrl,
                        spinning = isPlaying,
                        progress = {
                            val length = pc.effectiveDurationMs
                            if (length > 0L) pc.effectivePositionMs.toFloat() / length else 0f
                        },
                        grayscale = offline,
                    )
                    Column(Modifier.padding(horizontal = SideMargin)) {
                        DjTitle(meta?.title.orEmpty(), Modifier.fillMaxWidth(), size = 44)
                        Text(artist, fontFamily = InterFontFamily, fontSize = 18.sp, color = DjTints.Soft, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    DjTransport(pc, isPlaying, if (offline) Color.White else DjTints.PlayPeach, Modifier.padding(top = 20.dp, start = SideMargin, end = SideMargin))
                }
            }
            if (offline) {
                item(key = "offline") {
                    Column(Modifier.padding(start = SideMargin, end = SideMargin, top = 20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(26.dp))
                                .background(DjTints.Glass)
                                .padding(16.dp)
                                .semantics { liveRegion = LiveRegionMode.Polite },
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Icon(painterResource(R.drawable.offline), null, tint = Color.White, modifier = Modifier.size(24.dp))
                            Text(stringResource(R.string.dj_offline_banner), fontFamily = InterFontFamily, fontSize = 14.sp, lineHeight = 19.sp, color = Color.White)
                        }
                        // starting again checks the network again: it is the only retry the DJ has
                        DjPill(stringResource(R.string.retry), { session.start(pc) }, Modifier.fillMaxWidth())
                    }
                }
            } else {
                if (busy || state.script != null) {
                    item(key = "said") {
                        Row(
                            Modifier
                                .padding(start = SideMargin, end = SideMargin, top = 20.dp)
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(26.dp))
                                .background(DjTints.Glass)
                                .padding(12.dp)
                                .semantics(mergeDescendants = true) { if (busy) liveRegion = LiveRegionMode.Polite },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            DjFace(Modifier.size(40.dp).clip(CircleShape), search = busy)
                            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                                if (busy) {
                                    Text(
                                        stringResource(if (state.status == DjStatus.RECORDING) R.string.dj_status_recording else R.string.dj_status_writing),
                                        fontFamily = InterFontFamily,
                                        fontSize = 14.sp,
                                        color = Color.White,
                                    )
                                } else {
                                    Text(stringResource(R.string.dj_last_said), fontFamily = InterFontFamily, fontSize = 12.sp, color = DjTints.Soft)
                                    Text(
                                        state.script.orEmpty(),
                                        fontFamily = InterFontFamily,
                                        fontSize = 14.sp,
                                        lineHeight = 19.sp,
                                        color = Color.White,
                                        maxLines = 3,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }
                item(key = "ask") {
                    DjAskBar(onOpen = onOpenRequest, onVoice = { session.request(it, pc) }, modifier = Modifier.padding(start = SideMargin, end = SideMargin, top = 12.dp))
                }
            }
            item(key = "up_next_title") {
                DjTitle(stringResource(R.string.dj_up_next), Modifier.padding(start = SideMargin, end = SideMargin, top = 36.dp, bottom = 10.dp))
            }
            items(rows, key = { it.key }) { row ->
                // the groove: one thin line behind every row, so the covers and her face sit on it
                Row(
                    Modifier
                        .padding(horizontal = SideMargin)
                        .fillMaxWidth()
                        .drawBehind {
                            val x = 32.dp.toPx()
                            drawLine(Color.White.copy(alpha = 0.25f), Offset(x, 0f), Offset(x, size.height), 2.dp.toPx())
                        }
                        .padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    when (row) {
                        is DjRow.Talk -> {
                            DjFace(
                                Modifier.padding(start = 10.dp).size(44.dp).clip(CircleShape).border(3.dp, DjTints.RingAccent, CircleShape),
                            )
                            Text(
                                stringResource(R.string.dj_talks_here),
                                fontFamily = InterFontFamily,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 14.sp,
                                color = DjTints.RingAccent,
                                modifier = Modifier.padding(start = 14.dp),
                            )
                        }
                        is DjRow.Song -> {
                            DjCover(row.item.artworkUri, 64.dp)
                            Column(Modifier.weight(1f).padding(start = 14.dp)) {
                                Text(row.item.title, fontFamily = InterFontFamily, fontWeight = FontWeight.ExtraBold, fontSize = 18.sp, letterSpacing = (-0.02).em, color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                Text(row.item.artist, fontFamily = InterFontFamily, fontSize = 14.sp, color = DjTints.Soft, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
            item(key = "end") {
                DjPill(stringResource(R.string.dj_end), session::stop, Modifier.padding(start = SideMargin, end = SideMargin, top = 20.dp).fillMaxWidth(), primary = false)
            }
        }
        DjPlayingBar(
            scrolled = scrolled,
            title = meta?.title.orEmpty(),
            artist = artist,
            cover = meta?.thumbnailUrl,
            isPlaying = isPlaying,
            onToggle = pc::togglePlayPause,
            onBack = onBack,
            onSettings = onSettings,
            top = top,
        )
    }
}

/** back and settings over the record; once the page is scrolled it also carries a small now-playing pill */
@Composable
private fun BoxScope.DjPlayingBar(
    scrolled: Boolean,
    title: String,
    artist: String,
    cover: String?,
    isPlaying: Boolean,
    onToggle: () -> Unit,
    onBack: () -> Unit,
    onSettings: () -> Unit,
    top: Dp,
) {
    Row(
        Modifier
            .align(Alignment.TopCenter)
            .fillMaxWidth()
            .then(
                if (scrolled) Modifier.background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.85f), Color.Transparent))) else Modifier,
            )
            .padding(start = SideMargin, end = SideMargin, top = top + 8.dp, bottom = if (scrolled) 12.dp else 0.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (scrolled) {
            DjIconButton(R.drawable.arrow_back, stringResource(R.string.lab_back), onBack, container = DjTints.Glass)
            Row(
                Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(DjTints.Glass)
                    .padding(start = 4.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                DjCover(cover, 40.dp, Modifier.clip(CircleShape))
                Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                    Text(title, fontFamily = InterFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(artist, fontFamily = InterFontFamily, fontSize = 12.sp, color = DjTints.Soft, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                DjIconButton(
                    if (isPlaying) R.drawable.pause else R.drawable.play,
                    stringResource(if (isPlaying) R.string.pause else R.string.play),
                    onToggle,
                )
            }
            DjIconButton(R.drawable.settings, stringResource(R.string.dj_settings_cd), onSettings, container = DjTints.Glass)
        } else {
            Spacer(Modifier.weight(1f))
            DjIconButton(R.drawable.arrow_back, stringResource(R.string.lab_back), onBack, container = DjTints.Glass)
            DjIconButton(R.drawable.settings, stringResource(R.string.dj_settings_cd), onSettings, container = DjTints.Glass)
        }
    }
}
