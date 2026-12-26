// ListenTogetherEntryScreen.kt: the way in (code, create, public rooms) and the sleeping page for when the server is paused

package com.mochyy.mochymusic.ui.screens.listentogether

import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.NavController
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.ui.theme.InterFontFamily
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.hypot

/** the routes of the Listen together pages, so the links to them live in one place */
object LtRoutes {
    const val Entry = "listen_together"
    const val Create = "listen_together/create"
    const val Room = "listen_together/room"
    const val Chat = "listen_together/chat"
    const val People = "listen_together/people"
    const val Proposals = "listen_together/proposals"
}

private const val CodeLength = 6

@Composable
fun ListenTogetherEntryScreen(navController: NavController, viewModel: ListenTogetherViewModel = hiltViewModel()) {
    val roomState by viewModel.roomState.collectAsStateWithLifecycle()
    val publicRooms by viewModel.publicRooms.collectAsStateWithLifecycle()
    val asleep by viewModel.asleep.collectAsStateWithLifecycle()
    val busy by viewModel.busy.collectAsStateWithLifecycle()
    val error by viewModel.error.collectAsStateWithLifecycle()
    val inRoom = roomState != null
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val scope = rememberCoroutineScope()

    // in a room already (or just joined one): this page has nothing left to do
    LaunchedEffect(inRoom) {
        if (inRoom) {
            navController.navigate(LtRoutes.Room) {
                popUpTo(LtRoutes.Entry) { inclusive = true }
                launchSingleTop = true
            }
        }
    }

    // the public list is asked for only while this page is on screen, every 10 seconds
    LaunchedEffect(inRoom) {
        if (inRoom) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                viewModel.refreshPublicRooms()
                delay(10_000)
            }
        }
    }

    val back = { navController.navigateUp(); Unit }
    if (asleep) {
        ListenTogetherAsleep(onBack = back, onRetry = { scope.launch { viewModel.retry() } })
    } else {
        EntryContent(
            publicRooms = publicRooms,
            busy = busy,
            error = error,
            onBack = back,
            onCodeChanged = viewModel::clearError,
            onJoin = viewModel::joinRoom,
            onCreate = { navController.navigate(LtRoutes.Create) },
        )
    }
}

/* ---------------- the character ---------------- */

/** the character from the original files; asleep she gets the closed eyes laid on the same spot (228,372 of 875x1520) */
@Composable
internal fun DezzyGirl(modifier: Modifier = Modifier, sleeping: Boolean = false) {
    val desaturate = remember { ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0.5f) }) }
    BoxWithConstraints(modifier) {
        val w = maxWidth
        val h = maxWidth * 1520f / 875f
        // the fade is applied once to the whole girl, so the eyes layer stays opaque and hides the open eyes under it
        Box(Modifier.width(w).height(h).alpha(if (sleeping) 0.8f else 1f)) {
            Image(
                painter = painterResource(R.drawable.dezzy_girl_base),
                contentDescription = stringResource(if (sleeping) R.string.lt_sleeping_cd else R.string.lt_girl_cd),
                contentScale = ContentScale.FillBounds,
                colorFilter = if (sleeping) desaturate else null,
                modifier = Modifier.fillMaxSize(),
            )
            if (sleeping) {
                Image(
                    painter = painterResource(R.drawable.dezzy_girl_eyes_closed),
                    contentDescription = null,
                    contentScale = ContentScale.FillBounds,
                    colorFilter = desaturate,
                    modifier = Modifier
                        .offset(x = w * 228f / 875f, y = h * 372f / 1520f)
                        .size(width = w * 290f / 875f, height = h * 86f / 1520f),
                )
            }
        }
    }
}

/** the pink-to-black glow behind her */
private fun Modifier.girlGlow(muted: Boolean): Modifier = drawBehind {
    val cx = size.width * 0.6f
    val cy = size.height * 0.18f
    val radius = hypot(maxOf(cx, size.width - cx), maxOf(cy, size.height - cy))
    val c0 = if (muted) Color(0xFF5A3A48) else Color(0xFF8C2F52)
    val c1 = if (muted) Color(0xFF2A1A22) else Color(0xFF3A1226)
    drawRect(
        Brush.radialGradient(
            0f to c0, 0.38f to c1, 0.66f to Color.Black,
            center = Offset(cx, cy),
            radius = radius,
        ),
    )
}

@Composable
private fun GirlBackdrop(muted: Boolean, fadeFrom: Dp, fadeHeight: Dp) {
    BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black).girlGlow(muted)) {
        val w = maxWidth
        if (!muted) {
            Image(
                painter = painterResource(R.drawable.dezzy_graffiti),
                contentDescription = null,
                contentScale = ContentScale.FillWidth,
                alpha = 0.2f,
                modifier = Modifier.requiredWidth(w * 430f / 390f).offset(x = -(w * 20f / 390f), y = 52.dp),
            )
        }
        DezzyGirl(
            modifier = Modifier.requiredWidth(w * 450f / 390f).offset(x = -(w * 30f / 390f), y = 34.dp),
            sleeping = muted,
        )
        // she melts into black, and everything under that is plain black so the text reads
        Box(
            Modifier
                .offset(y = fadeFrom)
                .fillMaxWidth()
                .height(fadeHeight)
                .background(Brush.verticalGradient(0f to Color.Transparent, 0.78f to Color.Black, 1f to Color.Black)),
        )
        Box(Modifier.offset(y = fadeFrom + fadeHeight).fillMaxSize().background(Color.Black))
    }
}

/* ---------------- entry ---------------- */

@Composable
private fun EntryContent(
    publicRooms: PublicRooms,
    busy: Boolean,
    error: String?,
    onBack: () -> Unit,
    onCodeChanged: () -> Unit,
    onJoin: (String) -> Unit,
    onCreate: () -> Unit,
) {
    var code by rememberSaveable { mutableStateOf(com.mochyy.mochymusic.ui.player.share.item.ItemShareInbox.takeRoomCode().orEmpty().take(CodeLength)) }
    Box(Modifier.fillMaxSize()) {
        GirlBackdrop(muted = false, fadeFrom = 170.dp, fadeHeight = 250.dp)
        Column(
            Modifier
                .fillMaxSize()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
        ) {
            // the title sits 22 dp higher than the sketch's first pass so the code field has room
            Spacer(Modifier.height(224.dp))
            LtText(
                stringResource(R.string.lt_title),
                size = 52.sp,
                weight = FontWeight.ExtraBold,
                letterSpacing = (-2.6).sp,
                lineHeight = 50.sp,
                modifier = Modifier.fillMaxWidth(0.8f),
            )
            Spacer(Modifier.height(22.dp))
            CodeField(
                code = code,
                onChange = { code = it; onCodeChanged() },
                onDone = { if (code.length == CodeLength) onJoin(code) },
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val ready = code.length == CodeLength && !busy
                LtPill(
                    text = stringResource(if (busy) R.string.lt_connecting else R.string.lt_join_with_code),
                    onClick = { onJoin(code) },
                    enabled = ready,
                    modifier = Modifier.weight(1f).alpha(if (ready || busy) 1f else 0.6f),
                )
                LtPill(
                    text = stringResource(R.string.listen_together_create_room),
                    onClick = onCreate,
                    filled = true,
                    icon = R.drawable.add,
                    modifier = Modifier.weight(1f),
                )
            }
            if (error != null) {
                LtText(
                    error,
                    size = 13.sp,
                    color = Color(0xFFFFB0B0),
                    modifier = Modifier.padding(top = 10.dp).semantics { liveRegion = LiveRegionMode.Polite },
                )
            }
            Spacer(Modifier.height(24.dp))
            LtText(stringResource(R.string.lt_playing_now), size = 15.sp, weight = FontWeight.SemiBold, color = LtSoft)
            Spacer(Modifier.height(10.dp))
            PublicRoomsRow(publicRooms, onJoin = onJoin, enabled = !busy)
            Spacer(Modifier.height(ltBottomInset() + 24.dp))
        }
        LtIconButton(
            icon = R.drawable.arrow_back,
            description = stringResource(R.string.lab_back),
            onClick = onBack,
            modifier = Modifier.padding(start = 16.dp, top = ltTopInset() + 8.dp),
        )
    }
}

/** one field for the six boxes: the keyboard, a paste and a screen reader all see a single text field */
@Composable
private fun CodeField(code: String, onChange: (String) -> Unit, onDone: () -> Unit) {
    val context = LocalContext.current
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    var focused by remember { mutableStateOf(false) }
    val description = stringResource(R.string.lt_code_cd)
    fun clean(text: String) = text.filter { it.isLetterOrDigit() }.uppercase().take(CodeLength)

    BasicTextField(
        value = code,
        onValueChange = { onChange(clean(it)) },
        singleLine = true,
        textStyle = TextStyle(color = Color.Transparent),
        cursorBrush = SolidColor(Color.Transparent),
        keyboardOptions = KeyboardOptions(
            capitalization = KeyboardCapitalization.Characters,
            keyboardType = KeyboardType.Ascii,
            imeAction = ImeAction.Go,
        ),
        keyboardActions = KeyboardActions(onGo = { onDone() }),
        modifier = Modifier
            .fillMaxWidth()
            .focusRequester(focus)
            .onFocusChanged { focused = it.isFocused }
            .semantics { contentDescription = description }
            // a tap opens the keyboard; a long press pastes what is on the clipboard (a code someone sent)
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { focus.requestFocus(); keyboard?.show() },
                    onLongPress = { onChange(clean(readClipboard(context))) },
                )
            },
        decorationBox = {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                repeat(CodeLength) { index ->
                    val current = focused && index == code.length.coerceAtMost(CodeLength - 1)
                    Box(
                        Modifier
                            .weight(1f)
                            .height(60.dp)
                            .clip(RoundedCornerShape(18.dp))
                            .background(LtField)
                            .then(if (current) Modifier.border(2.dp, Color.White, RoundedCornerShape(18.dp)) else Modifier),
                        contentAlignment = Alignment.Center,
                    ) {
                        LtText(
                            code.getOrNull(index)?.toString().orEmpty(),
                            size = 24.sp,
                            weight = FontWeight.ExtraBold,
                        )
                    }
                }
            }
        },
    )
}

private fun readClipboard(context: Context): String =
    (context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager)
        ?.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.text?.toString().orEmpty()

@Composable
private fun PublicRoomsRow(state: PublicRooms, onJoin: (String) -> Unit, enabled: Boolean) {
    val loadingText = stringResource(R.string.lt_public_loading)
    when (state) {
        PublicRooms.Loading -> Row(
            modifier = Modifier.semantics(mergeDescendants = true) { contentDescription = loadingText },
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            repeat(2) { Box(Modifier.size(width = 172.dp, height = 236.dp).clip(RoundedCornerShape(28.dp)).background(Color.White.copy(alpha = 0.07f))) }
        }
        is PublicRooms.Ready -> if (state.rooms.isEmpty()) {
            LtText(stringResource(R.string.lt_public_empty), size = 15.sp, color = LtSoft)
        } else {
            // the cards run to the screen's edges, so the row takes back the page's side margins
            LazyRow(
                modifier = Modifier.layoutFull(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp),
            ) {
                items(state.rooms, key = { it.code }) { room ->
                    PublicRoomCard(room, enabled) { onJoin(room.code) }
                }
            }
        }
    }
}

/** lets the row stretch 16 dp past each side of the padded column */
private fun Modifier.layoutFull(): Modifier = this.then(
    Modifier.layout { measurable, constraints ->
        val extra = 32.dp.roundToPx()
        val placeable = measurable.measure(constraints.copy(maxWidth = constraints.maxWidth + extra, minWidth = constraints.maxWidth + extra))
        layout(constraints.maxWidth, placeable.height) { placeable.place(-extra / 2, 0) }
    },
)

@Composable
private fun PublicRoomCard(room: PublicRoom, enabled: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(28.dp)
    val subtitle = listOf(room.title, room.artist).filter { it.isNotBlank() }.joinToString(", ")
    val description = room.hostName + ", " + stringResource(R.string.lt_live_count_cd, room.listeners) +
        if (subtitle.isNotBlank()) ", $subtitle" else ""
    Box(
        Modifier
            .size(width = 172.dp, height = 236.dp)
            .clip(shape)
            .semantics(mergeDescendants = true) { contentDescription = description }
            .clickable(enabled = enabled, onClick = onClick),
    ) {
        CoverFill(room.cover, Modifier.fillMaxSize())
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.25f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.82f))))
        Row(
            Modifier
                .padding(12.dp)
                .height(30.dp)
                .clip(RoundedCornerShape(15.dp))
                .background(Color.Black.copy(alpha = 0.45f))
                .padding(horizontal = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            EqBars(Color.White)
            LtText(room.listeners.toString(), size = 13.sp, weight = FontWeight.SemiBold)
        }
        Column(Modifier.align(Alignment.BottomStart).padding(start = 16.dp, end = 12.dp, bottom = 14.dp)) {
            LtText(room.hostName, size = 20.sp, weight = FontWeight.ExtraBold, letterSpacing = (-0.6).sp, maxLines = 1)
            if (subtitle.isNotBlank()) LtText(subtitle, size = 13.sp, color = LtSoft, maxLines = 1)
        }
    }
}

/* ---------------- the server is paused ---------------- */

@Composable
private fun ListenTogetherAsleep(onBack: () -> Unit, onRetry: () -> Unit) {
    Box(Modifier.fillMaxSize()) {
        GirlBackdrop(muted = true, fadeFrom = 250.dp, fadeHeight = 300.dp)
        // the sleeping z's, growing as they rise
        Box(Modifier.fillMaxSize().padding(top = ltTopInset())) {
            LtText("z", size = 22.sp, weight = FontWeight.ExtraBold, color = Color.White.copy(alpha = 0.75f), modifier = Modifier.offset(270.dp, 118.dp))
            LtText("z", size = 32.sp, weight = FontWeight.ExtraBold, color = Color.White.copy(alpha = 0.75f), modifier = Modifier.offset(290.dp, 86.dp))
            LtText("z", size = 46.sp, weight = FontWeight.ExtraBold, color = Color.White.copy(alpha = 0.75f), modifier = Modifier.offset(316.dp, 44.dp))
        }
        Column(
            Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, bottom = ltBottomInset() + 24.dp),
        ) {
            LtText(
                stringResource(R.string.lt_asleep_title),
                size = 40.sp,
                weight = FontWeight.ExtraBold,
                letterSpacing = (-2).sp,
                lineHeight = 40.sp,
                modifier = Modifier.fillMaxWidth(0.8f),
            )
            LtText(
                stringResource(R.string.lt_asleep_body),
                size = 16.sp,
                color = LtSoft,
                modifier = Modifier.padding(top = 12.dp, bottom = 24.dp).fillMaxWidth(0.85f),
            )
            LtPill(
                text = stringResource(R.string.retry_button),
                onClick = onRetry,
                filled = true,
                height = 58.dp,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        LtIconButton(
            icon = R.drawable.arrow_back,
            description = stringResource(R.string.lab_back),
            onClick = onBack,
            modifier = Modifier.padding(start = 16.dp, top = ltTopInset() + 8.dp),
        )
    }
}
