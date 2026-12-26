/*
 * Dezzy Project Original (2026)
 * Dezzy (github.com/dezzy-music)
 * Licensed Under GPL-3.0 | see git history for contributors
 */

package com.mochyy.mochymusic.ui.player.pieces

import androidx.activity.compose.BackHandler
import androidx.compose.ui.text.input.TextFieldValue
import com.mochyy.mochymusic.ui.component.TextFieldDialog
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.mochyy.mochymusic.LocalArtworkColor
import com.mochyy.mochymusic.LocalPlayerConnection
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.constants.PlayerCoverStyle
import com.mochyy.mochymusic.constants.PlayerStyle
import com.mochyy.mochymusic.constants.SeekBarStyleKey
import com.mochyy.mochymusic.constants.playerPiecesKey
import com.mochyy.mochymusic.ui.component.GlassState
import com.mochyy.mochymusic.ui.component.PlayerTransportButtons
import com.mochyy.mochymusic.ui.component.SeekBarStyle
import com.mochyy.mochymusic.ui.component.SeekBarTrack
import com.mochyy.mochymusic.ui.component.TransportColors
import com.mochyy.mochymusic.ui.player.customize.DiscCoverStack
import com.mochyy.mochymusic.ui.player.studio.PartTileInk
import com.mochyy.mochymusic.ui.player.studio.PlayerStudioState
import com.mochyy.mochymusic.ui.player.studio.StudioStage
import com.mochyy.mochymusic.ui.player.studio.StudioTopBar
import com.mochyy.mochymusic.ui.player.studio.StudioType
import com.mochyy.mochymusic.ui.player.studio.drawTileOutline
import com.mochyy.mochymusic.ui.player.studio.studioText
import com.mochyy.mochymusic.ui.player.styles.rememberStyleTrack
import com.mochyy.mochymusic.ui.theme.ArtworkPalette
import com.mochyy.mochymusic.ui.utils.stableStatusBars
import com.mochyy.mochymusic.utils.rememberEnumPreference
import com.mochyy.mochymusic.utils.rememberPreference
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/** what the editor knows while it is up over a design: which place is open and where each place is on the screen (window pixels) */
@Stable
class PiecesEditorState(
    /** the editor is up over a design that has pieces */
    val active: () -> Boolean,
) {
    /** the place whose panel is open */
    var open by mutableStateOf<PieceSlot?>(null)

    private val spots = mutableStateMapOf<PieceSlot, Rect>()

    fun rectOf(slot: PieceSlot): Rect? = spots[slot]

    /** the places that have something on the screen; the rest wait along the bottom */
    val shown: Set<PieceSlot> get() = spots.keys.toSet()

    internal fun place(slot: PieceSlot, rect: Rect) {
        val old = spots[slot]
        val moved = old == null || abs(old.left - rect.left) > 0.5f || abs(old.top - rect.top) > 0.5f ||
            abs(old.right - rect.right) > 0.5f || abs(old.bottom - rect.bottom) > 0.5f
        if (moved) spots[slot] = rect
    }

    internal fun forget(slot: PieceSlot) {
        spots.remove(slot)
    }

    fun reset() {
        open = null
        spots.clear()
    }
}

/** the editor over the design in view, when there is one; the selector's cards and the previews have none */
val LocalPiecesEditor = staticCompositionLocalOf<PiecesEditorState?> { null }

/** marks a piece of a design: measured only while the editor is up, so a design nobody is editing pays nothing */
@Composable
internal fun Modifier.pieceSlot(slot: PieceSlot): Modifier {
    val editor = LocalPiecesEditor.current ?: return this
    val active by remember(editor) { derivedStateOf { editor.active() } }
    DisposableEffect(editor, slot) { onDispose { editor.forget(slot) } }
    if (!active) return this
    return onGloballyPositioned { editor.place(slot, it.boundsInWindow()) }
}

/** the editor over a design with pieces, the way the module editor looks: tiles round the places, a panel for the open one, the places with no room on the screen along the bottom */
@Composable
fun PiecesEditOverlay(
    studio: PlayerStudioState,
    editor: PiecesEditorState,
    style: PlayerStyle,
    glassState: GlassState,
    /** opens the page of saved designs; the player folds away on the way */
    onOpenMyPlayers: () -> Unit = {},
) {
    val shown by remember(studio) { derivedStateOf { studio.edit.value > 0.0005f || studio.editing } }
    // the editor gone: nothing held over for the next time it opens
    LaunchedEffect(shown) { if (!shown) editor.reset() }
    if (!shown) return
    val slots = remember(style) { PieceSlot.entries.filter { it in piecesFor(style) } }
    var saved by rememberPreference(playerPiecesKey(style), defaultValue = "")
    val pieces = remember(saved, style) { PlayerPieces.decode(saved).only(piecesFor(style)) }
    val open = editor.open
    val mine = rememberMyPlayers()
    // the name being asked for before the design is shared or saved
    var naming by remember { mutableStateOf<NamedFor?>(null) }
    val close = { if (editor.open != null) editor.open = null else studio.back() }
    BackHandler(enabled = studio.stage == StudioStage.EDIT && studio.sheet == null) { close() }
    val hint = stringResource(R.string.ps_module_edit_hint)
    val onScreen by remember(editor) { derivedStateOf { editor.shown } }
    var origin by remember { mutableStateOf(Offset.Zero) }

    BoxWithConstraints(Modifier.fillMaxSize().onGloballyPositioned { origin = it.positionInWindow() }) {
        val height = with(LocalDensity.current) { maxHeight.toPx() }
        // a place low on the screen gets its panel at the top, so the panel never covers what it changes
        val panelAtTop by remember(editor, open, height, origin) {
            derivedStateOf { open?.let { editor.rectOf(it) }?.let { it.center.y - origin.y > height * 0.55f } ?: false }
        }
        PieceTiles(studio, editor, slots, origin)
        PieceDescriptions(editor, slots, origin)
        LoosePieces(
            slots = slots.filter { it !in onScreen },
            visible = open == null && studio.stage == StudioStage.EDIT,
            alpha = { studio.edit.value },
            resettable = !pieces.isEmpty,
            onOpen = { editor.open = it },
            onReset = { saved = "" },
            onShare = { naming = NamedFor.SHARE },
            onSave = { naming = NamedFor.SAVE },
            onMine = onOpenMyPlayers,
            onDone = { studio.go(StudioStage.PLAYER) },
            modifier = Modifier.align(Alignment.BottomCenter),
        )
        PiecePanel(
            open = open,
            pieces = pieces,
            onPick = { slot, key ->
                val next = pieces.with(slot, key)
                saved = if (next.isEmpty) "" else next.encode()
            },
            onDone = { editor.open = null },
            atTop = panelAtTop,
            maxHeight = maxHeight * 0.46f,
        )
        StudioTopBar(
            studio, glassState,
            titleOverride = open?.let { stringResource(it.labelRes) },
            subtitleOverride = if (open == null) hint else "",
            onBack = close,
        )
    }

    naming?.let { reason ->
        TextFieldDialog(
            title = { Text(stringResource(R.string.pe_name_title)) },
            initialTextFieldValue = TextFieldValue(stringResource(R.string.pe_name_default)),
            isInputValid = { PlayerDesigns.cleanName(it).isNotEmpty() },
            onDone = { typed ->
                val design = PlayerDesign(PlayerDesigns.cleanName(typed), style, pieces)
                if (reason == NamedFor.SHARE) PlayerDesigns.share(design) else mine.save(design)
            },
            onDismiss = { naming = null },
        )
    }
}

private enum class NamedFor { SHARE, SAVE }

/** the outlines round the places, over everything on the design; while the editor is up nothing else on it takes a touch */
@Composable
private fun PieceTiles(studio: PlayerStudioState, editor: PiecesEditorState, slots: List<PieceSlot>, origin: Offset) {
    Box(Modifier.fillMaxSize()) {
        Canvas(Modifier.fillMaxSize()) {
            val e = studio.edit.value.coerceIn(0f, 1f)
            if (e <= 0.01f) return@Canvas
            val open = editor.open
            val openRect = open?.let { editor.rectOf(it) }?.translate(-origin)
            // with a place open the rest of the design steps back, so it is clear what is being changed
            if (openRect != null) {
                val hole = Path().apply { addRoundRect(RoundRect(openRect.inflate(6.dp.toPx()), CornerRadius(18.dp.toPx()))) }
                clipPath(hole, clipOp = ClipOp.Difference) { drawRect(Color.Black.copy(alpha = 0.5f * e)) }
            }
            for (slot in slots) {
                val rect = editor.rectOf(slot)?.translate(-origin) ?: continue
                val lit = slot == open
                if (open != null && !lit) continue
                drawTileOutline(rect.inflate(4.dp.toPx()), e * if (lit) 1f else 0.85f, PartTileInk)
            }
        }
        Box(
            Modifier
                .fillMaxSize()
                .pointerInput(slots, origin) {
                    awaitEachGesture {
                        val down = awaitFirstDown(pass = PointerEventPass.Initial)
                        down.consume()
                        var moved = false
                        var tapped = false
                        while (true) {
                            val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break
                            change.consume()
                            if ((change.position - down.position).getDistance() > viewConfiguration.touchSlop) moved = true
                            if (!change.pressed) {
                                tapped = !moved
                                break
                            }
                        }
                        if (tapped) {
                            // the smallest place under the finger, so a place inside another can still be reached
                            val at = down.position + origin
                            val hit = slots.mapNotNull { slot -> editor.rectOf(slot)?.takeIf { it.inflate(4.dp.toPx()).contains(at) }?.let { slot to it } }
                                .minByOrNull { (_, rect) -> rect.width * rect.height }?.first
                            editor.open = hit?.takeIf { it != editor.open }
                        }
                    }
                },
        )
    }
}

/** one invisible button per place for TalkBack, at least 48 dp each */
@Composable
private fun BoxScope.PieceDescriptions(editor: PiecesEditorState, slots: List<PieceSlot>, origin: Offset) {
    val density = LocalDensity.current
    val minSide = with(density) { 48.dp.toPx() }
    for (slot in slots) {
        val rect = editor.rectOf(slot) ?: continue
        val description = stringResource(R.string.pe_part_desc, stringResource(slot.labelRes))
        val w = max(rect.width, minSide)
        val h = max(rect.height, minSide)
        Box(
            Modifier
                .offset { IntOffset((rect.center.x - origin.x - w / 2f).roundToInt(), (rect.center.y - origin.y - h / 2f).roundToInt()) }
                .size(with(density) { w.toDp() }, with(density) { h.toDp() })
                .semantics {
                    contentDescription = description
                    role = Role.Button
                    onClick { editor.open = slot; true }
                },
        )
    }
}

/** the places with no block on the screen (the background, a place taken away), along the bottom as round buttons, with Done and Reset */
@Composable
private fun LoosePieces(
    slots: List<PieceSlot>,
    visible: Boolean,
    alpha: () -> Float,
    resettable: Boolean,
    onOpen: (PieceSlot) -> Unit,
    onReset: () -> Unit,
    onShare: () -> Unit,
    onSave: () -> Unit,
    onMine: () -> Unit,
    onDone: () -> Unit,
    modifier: Modifier,
) {
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    AnimatedVisibility(visible = visible, enter = fadeIn(tween(200)), exit = fadeOut(tween(160)), modifier = modifier) {
        Row(
            Modifier
                .padding(bottom = navBottom + 18.dp, start = 16.dp, end = 16.dp)
                .graphicsLayer { this.alpha = alpha().coerceIn(0f, 1f) }
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            slots.forEach { slot -> RoundPill(stringResource(slot.labelRes), onClick = { onOpen(slot) }) }
            if (resettable) RoundPill(stringResource(R.string.pe_reset_all), onClick = onReset)
            RoundPill(stringResource(R.string.pe_share), onClick = onShare)
            RoundPill(stringResource(R.string.pe_save_mine), onClick = onSave)
            RoundPill(stringResource(R.string.pe_my_players), onClick = onMine)
            RoundPill(stringResource(R.string.done), onClick = onDone, strong = true)
        }
    }
}

@Composable
private fun RoundPill(label: String, onClick: () -> Unit, strong: Boolean = false) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(50))
            .background(if (strong) Color.White else Color.Black.copy(alpha = 0.55f))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 11.dp),
    ) {
        Text(label, color = if (strong) Color.Black else Color.White, style = studioText(StudioType.Button), maxLines = 1)
    }
}

/** the open place's panel: what it can be changed with, side by side, every choice showing on the design behind it */
@Composable
private fun BoxScope.PiecePanel(
    open: PieceSlot?,
    pieces: PlayerPieces,
    onPick: (PieceSlot, String?) -> Unit,
    onDone: () -> Unit,
    atTop: Boolean,
    maxHeight: androidx.compose.ui.unit.Dp,
) {
    // the last place stays in the panel while it slides away
    var shownSlot by remember { mutableStateOf<PieceSlot?>(null) }
    if (open != null) shownSlot = open
    val statusTop = WindowInsets.stableStatusBars.asPaddingValues().calculateTopPadding()
    AnimatedVisibility(
        visible = open != null,
        enter = slideInVertically(tween(320)) { if (atTop) -it else it } + fadeIn(tween(220)),
        exit = slideOutVertically(tween(260)) { if (atTop) -it else it } + fadeOut(tween(180)),
        modifier = Modifier
            .align(if (atTop) Alignment.TopCenter else Alignment.BottomCenter)
            .padding(top = if (atTop) statusTop + 62.dp else 0.dp),
    ) {
        val slot = shownSlot ?: return@AnimatedVisibility
        Column(
            Modifier
                .widthIn(max = 640.dp)
                .fillMaxWidth()
                .then(if (atTop) Modifier else Modifier.navigationBarsPadding())
                .padding(horizontal = 12.dp, vertical = 12.dp)
                .clip(RoundedCornerShape(28.dp))
                .background(PanelColor)
                .heightIn(max = maxHeight)
                .verticalScroll(rememberScrollState())
                .padding(18.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.ps_studio_what_to_change),
                    color = Color.White,
                    style = studioText(StudioType.Subtitle, FontWeight.Bold),
                    modifier = Modifier.weight(1f),
                )
                RoundPill(stringResource(R.string.done), onClick = onDone, strong = true)
            }
            Spacer(Modifier.height(10.dp))
            val picked = pieces.keyOf(slot)
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                choicesFor(slot).forEach { choice ->
                    ChoiceCard(slot, choice, selected = choice.key == picked, onClick = { onPick(slot, choice.key) })
                }
            }
        }
    }
}

@Composable
private fun ChoiceCard(slot: PieceSlot, choice: PieceChoice, selected: Boolean, onClick: () -> Unit) {
    val name = stringResource(choice.labelRes)
    val tag = if (choice.key == null) null else stringResource(if (choice.source == PieceSource.DEZZY) R.string.pe_tag_dezzy else R.string.pe_tag_mochy)
    val description = if (tag == null) name else stringResource(R.string.pe_choice_desc, name, tag)
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .width(112.dp)
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(Color.White.copy(alpha = if (selected) 0.2f else 0.1f))
            .then(if (selected) Modifier.border(2.dp, Color.White, RoundedCornerShape(18.dp)) else Modifier)
            .semantics(mergeDescendants = true) {
                contentDescription = description
                this.selected = selected
            }
            .clickable(role = Role.RadioButton, onClick = onClick)
            .padding(8.dp),
    ) {
        Box(
            Modifier.fillMaxWidth().height(72.dp).clip(RoundedCornerShape(12.dp)).background(Color.White.copy(alpha = 0.06f)).clipToBounds(),
            contentAlignment = Alignment.Center,
        ) {
            ChoicePreview(slot, choice.key)
            // looking is not touching: the card takes the tap, never the little copy of a button inside it
            Box(Modifier.fillMaxSize().pointerInput(Unit) {})
        }
        Spacer(Modifier.height(6.dp))
        Text(name, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (tag != null) Text(tag, color = Color.White.copy(alpha = 0.6f), fontSize = 10.sp, maxLines = 1)
    }
}

/** a still little picture of a choice, made of the same parts the design uses */
@Composable
private fun BoxScope.ChoicePreview(slot: PieceSlot, key: String?) {
    val track = rememberStyleTrack()
    val artwork = track.artwork
    when (slot) {
        PieceSlot.COVER -> {
            val cover = key?.let { name -> PieceCover.entries.firstOrNull { it.name == name } }
            val connection = LocalPlayerConnection.current
            when (cover) {
                null, PieceCover.SQUARE -> CoverSquare(artwork)
                PieceCover.CANVAS -> {
                    CoverSquare(artwork)
                    Icon(painterResource(R.drawable.play), null, tint = Color.White, modifier = Modifier.size(22.dp).background(Color.Black.copy(alpha = 0.45f), CircleShape).padding(3.dp))
                }
                else -> DiscCoverStack(
                    style = when (cover) {
                        PieceCover.ROUND_DISC -> PlayerCoverStyle.DISC_SMALL_LABEL
                        PieceCover.DISC_COVER -> PlayerCoverStyle.DISC_SMALL_FULL
                        else -> PlayerCoverStyle.TURNTABLE
                    },
                    artworkUrl = artwork,
                    mediaId = connection?.mediaMetadata?.value?.id.orEmpty(),
                    isPlaying = false,
                    spinActive = false,
                    editMode = true,
                    modifier = Modifier.size(if (cover == PieceCover.TURNTABLE) 64.dp else 56.dp),
                )
            }
        }
        PieceSlot.TITLE -> {
            val title = key?.let { name -> PieceTitle.entries.firstOrNull { it.name == name } }
            val middle = title == PieceTitle.CENTER
            Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp), horizontalAlignment = if (middle) Alignment.CenterHorizontally else Alignment.Start) {
                Text(track.title.ifBlank { "Aa" }, color = Color.White, fontSize = if (title == PieceTitle.BIG) 17.sp else 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(track.artist.ifBlank { "Aa" }, color = Color.White.copy(alpha = 0.65f), fontSize = 9.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        PieceSlot.BAR -> {
            val saved by rememberEnumPreference(SeekBarStyleKey, SeekBarStyle.DEFAULT)
            val style = key?.let { name -> SeekBarStyle.entries.firstOrNull { it.name == name } } ?: saved
            SeekBarTrack(
                style = style,
                fractionProvider = { 0.4f },
                activeColor = Color.White,
                inactiveColor = Color.White.copy(alpha = 0.24f),
                animateWave = false,
                clockRunning = false,
                modifier = Modifier.fillMaxWidth().height(28.dp).padding(horizontal = 6.dp),
            )
        }
        PieceSlot.BUTTONS -> {
            val buttons = key?.let { name -> PieceButtons.entries.firstOrNull { it.name == name } }
            val mochy = buttons?.style
            if (mochy == null) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(painterResource(R.drawable.ic_untitled_skip_previous), null, tint = Color.White, modifier = Modifier.size(18.dp))
                    Box(Modifier.size(34.dp).clip(CircleShape).background(Color.White), contentAlignment = Alignment.Center) {
                        Icon(painterResource(R.drawable.ic_untitled_play), null, tint = Color.Black, modifier = Modifier.size(16.dp))
                    }
                    Icon(painterResource(R.drawable.ic_untitled_skip_next), null, tint = Color.White, modifier = Modifier.size(18.dp))
                }
            } else {
                // the real buttons, drawn at their size and shrunk to fit the card
                Box(Modifier.requiredWidth(300.dp).graphicsLayer { scaleX = 0.34f; scaleY = 0.34f }) {
                    PlayerTransportButtons(
                        style = mochy,
                        isPlaying = false,
                        canSkipPrevious = true,
                        canSkipNext = true,
                        onPrevious = {},
                        onPlayPause = {},
                        onNext = {},
                        colors = TransportColors(),
                    )
                }
            }
        }
        PieceSlot.EXTRAS -> {
            when (key?.let { name -> PieceExtras.entries.firstOrNull { it.name == name } }) {
                PieceExtras.VOLUME -> Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Icon(painterResource(R.drawable.volume_down), null, tint = Color.White, modifier = Modifier.size(14.dp))
                    Box(Modifier.weight(1f).height(4.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.24f))) {
                        Box(Modifier.fillMaxWidth(0.6f).height(4.dp).background(Color.White))
                    }
                    Icon(painterResource(R.drawable.volume_up), null, tint = Color.White, modifier = Modifier.size(14.dp))
                }
                PieceExtras.NONE -> Box(Modifier.width(28.dp).height(3.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.5f)))
                else -> Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    listOf(R.drawable.lyrics, R.drawable.timer, R.drawable.queue_music).forEach {
                        Icon(painterResource(it), null, tint = Color.White.copy(alpha = 0.8f), modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
        PieceSlot.BACKGROUND -> {
            val kind = key?.let { name -> PieceBackground.entries.firstOrNull { it.name == name } }
            val accent = ArtworkPalette.from(LocalArtworkColor.current).accent
            when (kind) {
                null -> Icon(painterResource(R.drawable.palette), null, tint = Color.White.copy(alpha = 0.8f), modifier = Modifier.size(24.dp))
                PieceBackground.BLACK -> Box(Modifier.fillMaxSize().background(Color.Black))
                PieceBackground.GRADIENT -> Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(lerp(accent, Color.Black, 0.55f), Color.Black))))
                else -> {
                    artwork?.let { AsyncImage(it, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize().then(if (kind == PieceBackground.BLUR) Modifier.blur(10.dp) else Modifier)) }
                    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)))
                    if (kind == PieceBackground.CANVAS) {
                        Icon(painterResource(R.drawable.play), null, tint = Color.White, modifier = Modifier.size(20.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun CoverSquare(artwork: String?) {
    Box(Modifier.size(56.dp).clip(RoundedCornerShape(8.dp)).background(Color.White.copy(alpha = 0.12f))) {
        if (artwork != null) AsyncImage(artwork, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
    }
}

private val PanelColor = Color(0xE6121212)
