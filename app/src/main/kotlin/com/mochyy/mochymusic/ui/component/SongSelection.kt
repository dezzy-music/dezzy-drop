// picking up songs by their cover and carrying them to a playlist, ported from Mochy Music

package com.mochyy.mochymusic.ui.component

import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import com.mochyy.mochymusic.db.entities.Playlist
import com.mochyy.mochymusic.models.MediaMetadata
import kotlin.math.min

internal val LocalSongSelection = staticCompositionLocalOf<SongSelection?> { null }

// the gesture lives above the navigation host, since the row it started on can be recycled, scrolled away or removed while the finger is still down
internal class SongSelection(private val view: View, private val send: (MotionEvent) -> Boolean) {
    // what the overlay hears as the gesture goes, all in window pixels, so it can move the pile along
    interface Listener {
        fun lifted(song: MediaMetadata, key: Any, cover: Rect, at: Offset)
        fun picked(song: MediaMetadata, key: Any, cover: Rect, added: Boolean)
        fun hovered(target: Target?)
        // [held] is true when the finger never moved: that was a plain long press, so its cover just goes back
        fun released(target: Target?, held: Boolean)
    }

    private val slop = ViewConfiguration.get(view.context).scaledTouchSlop
    private class Pick(val song: MediaMetadata, val queueUid: Int?) {
        val key: Any get() = queueUid ?: song.id
    }
    private val songs = LinkedHashMap<Any, Pick>()
    var count by mutableIntStateOf(0)
        private set
    fun tracks() = songs.values.map { it.song }
    // the newest picks with their covers, for the sheet's little pile
    fun pile(size: Int): List<Pair<Any, String?>> = songs.values.toList().takeLast(size).map { it.key to it.song.thumbnailUrl }
    fun contains(key: Any): Boolean = count > 0 && key in songs
    fun clear() {
        songs.clear()
        count = 0
        settling = false
        liftedKey = null
    }

    private fun toggle(song: Pick) {
        if (songs.remove(song.key) == null) songs[song.key] = song
        count = songs.size
    }

    var listener: Listener? = null
    // the song the pile started with, its row shows an empty place where the cover was
    var liftedKey: Any? = null
        private set
    // the playlist reacting to the pile, the one under it or the one it just landed in, and how big it's drawn
    var reactingId by mutableStateOf<String?>(null)
    var targetScale by mutableFloatStateOf(1f)
    // from a drop on a playlist until its sheet closes, so nothing new is picked under the sheet
    var settling = false
    val screenWidth: Int get() = view.width
    var hovering by mutableStateOf<Playlist?>(null)
        private set
    private var hoverTarget: Target? = null
    var finger by mutableStateOf(Offset.Unspecified)
        private set
    // a playlist the pile can drop on; a whole page only counts once the pile is carried onto it, so lifting a song on its own page never drops it back in
    class Target(val playlist: Playlist, val wholePage: Boolean) {
        var node: LayoutCoordinates? = null
        var since = 0L
    }
    val targets = mutableSetOf<Target>()
    var busy by mutableStateOf(false)
    private var consumeTail = false
    private var source: (() -> Pick)? = null
    private var pressCover = Rect.Zero
    private var origin = Offset.Zero
    private var primary = -1
    private var secondary = -1
    private var secondaryDown = 0L
    private var downTime = 0L
    private var tracking = false
    private var liftedAt = 0L
    private var liftedFrom = Offset.Zero
    private var moved = false

    private val lift = Runnable {
        val song = source?.invoke() ?: return@Runnable
        if (!tracking || primary != -1) return@Runnable
        cancelPress()
        sendTouch(downTime, android.os.SystemClock.uptimeMillis(), MotionEvent.ACTION_CANCEL, origin)
        primary = pressedId
        finger = origin
        liftedAt = android.os.SystemClock.uptimeMillis()
        liftedFrom = origin
        moved = false
        liftedKey = song.key
        if (!contains(song.key)) toggle(song)
        view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        listener?.lifted(song.song, song.key, pressCover, origin)
    }
    private var pressedId = 0

    // a row marks itself only on a real compose hit, so nothing searches song bounds on scroll or hits lists under a sheet or the player
    fun hit(onCover: Boolean, queueUid: Int?, local: Offset, cover: Rect, read: () -> MediaMetadata) {
        if (!tracking || busy || settling) return
        source = { Pick(read(), queueUid) }
        pressCover = cover.translate(origin - local)
        if (primary == -1 && onCover) {
            view.removeCallbacks(lift)
            // a little before the row's own long press, so only one of the two answers
            view.postDelayed(lift, (ViewConfiguration.getLongPressTimeout() * 4L / 5L))
        }
    }

    // a cover held and let go without moving still means "open the menu": the row gets the long press it was kept from
    private var replaying = false
    private var replayedAt = 0L
    private val endReplay = Runnable { stopReplay() }

    private fun replayLongPress(at: Offset) {
        replaying = true
        replayedAt = android.os.SystemClock.uptimeMillis()
        sendTouch(replayedAt, replayedAt, MotionEvent.ACTION_DOWN, at)
        view.postDelayed(endReplay, ViewConfiguration.getLongPressTimeout() + 80L)
    }

    private fun stopReplay() {
        if (!replaying) return
        replaying = false
        view.removeCallbacks(endReplay)
        sendTouch(replayedAt, android.os.SystemClock.uptimeMillis(), MotionEvent.ACTION_CANCEL, liftedFrom)
    }

    private fun cancelPress() {
        tracking = false
        source = null
        view.removeCallbacks(lift)
    }

    private fun sendTouch(start: Long, time: Long, action: Int, point: Offset): Boolean {
        val event = MotionEvent.obtain(start, time, action, point.x, point.y, 0)
        event.source = android.view.InputDevice.SOURCE_TOUCHSCREEN
        return try { send(event) } finally { event.recycle() }
    }

    private fun press(action: Int, point: Offset, time: Long, id: Int, forward: () -> Boolean): Boolean {
        if (action == MotionEvent.ACTION_DOWN) {
            cancelPress()
            tracking = true
            pressedId = id
            downTime = time
            origin = point
        } else if (tracking && (action == MotionEvent.ACTION_CANCEL || action == MotionEvent.ACTION_POINTER_DOWN ||
                (point - origin).getDistanceSquared() > slop * slop)) {
            cancelPress()
        }
        if (action == MotionEvent.ACTION_UP) {
            // a tap on another song while one finger carries the pile adds it, or takes it back out
            val song = source?.takeIf { count > 0 }?.invoke()
            val row = pressCover
            cancelPress()
            if (song != null) {
                sendTouch(downTime, time, MotionEvent.ACTION_CANCEL, point)
                toggle(song)
                listener?.picked(song.song, song.key, row, added = song.key in songs)
                return true
            }
        }
        return forward()
    }

    fun dispatch(event: MotionEvent): Boolean {
        val action = event.actionMasked
        if (action == MotionEvent.ACTION_DOWN) {
            consumeTail = false
            stopReplay()
        }
        if (consumeTail) return true
        if (primary == -1) return press(action, Offset(event.x, event.y), event.eventTime, event.getPointerId(0)) { send(event) }
        val i = event.findPointerIndex(primary)
        if (i < 0 || action == MotionEvent.ACTION_CANCEL) {
            reset()
            release(null, held = false)
            return true
        }
        finger = Offset(event.getX(i), event.getY(i))
        if ((finger - liftedFrom).getDistanceSquared() > slop * slop) moved = true
        val changed = event.getPointerId(event.actionIndex)
        if (action == MotionEvent.ACTION_POINTER_DOWN && secondary == -1) {
            secondary = changed
            secondaryDown = event.eventTime
        }
        // while the first finger carries the covers, the second gets a normal single-touch stream for scrolling, going places and picking more songs
        val j = event.findPointerIndex(secondary)
        if (j >= 0 && (action == MotionEvent.ACTION_MOVE || changed == secondary)) {
            val mapped = when (action) {
                MotionEvent.ACTION_POINTER_DOWN -> MotionEvent.ACTION_DOWN
                MotionEvent.ACTION_POINTER_UP -> MotionEvent.ACTION_UP
                else -> MotionEvent.ACTION_MOVE
            }
            val point = Offset(event.getX(j), event.getY(j))
            press(mapped, point, event.eventTime, secondary) {
                sendTouch(secondaryDown, event.eventTime, mapped, point)
            }
            if (mapped == MotionEvent.ACTION_UP) secondary = -1
        }
        val over = targets.lastOrNull { target ->
            val node = target.node
            node != null && node.isAttached && (!target.wholePage || target.since > liftedAt) && node.boundsInWindow().contains(finger)
        }
        if (over?.playlist?.id != hovering?.id) {
            hovering = over?.playlist
            hoverTarget = over
            listener?.hovered(over)
        }
        if (changed == primary && (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_POINTER_UP)) {
            val target = hoverTarget
            val held = !moved && count == 1 && target == null && action == MotionEvent.ACTION_UP
            consumeTail = action == MotionEvent.ACTION_POINTER_UP
            reset()
            release(target, held)
            if (held) replayLongPress(liftedFrom)
        }
        return true
    }

    // the overlay decides what a release means; without one there's nowhere to drop, so the picks just go
    private fun release(target: Target?, held: Boolean) {
        val overlay = listener
        if (overlay == null) clear() else overlay.released(target, held)
    }

    fun reset() {
        cancelPress()
        if (secondary != -1) sendTouch(secondaryDown, android.os.SystemClock.uptimeMillis(), MotionEvent.ACTION_CANCEL, origin)
        primary = -1
        secondary = -1
        hovering = null
        hoverTarget = null
        finger = Offset.Unspecified
    }
}

// where a row keeps its cover: [size] wide, [inset] in from the row's start; without a size it's a tile, whose cover is the square on top
internal class CoverSpot(val size: Dp? = null, val inset: Dp = 0.dp) {
    fun rect(row: Size, density: Density, rtl: Boolean): Rect = with(density) {
        val start = inset.toPx()
        val side = size?.toPx() ?: (min(row.width, row.height) - start * 2f)
        val left = if (rtl) row.width - start - side else start
        val top = if (size == null) start else (row.height - side) / 2f
        Rect(left, top, left + side, top + side)
    }
}

@Composable
internal fun Modifier.selectableSong(
    id: String?,
    spot: CoverSpot = CoverSpot(),
    queueUid: Int? = null,
    song: () -> MediaMetadata,
): Modifier {
    if (id == null) return this
    val selection = LocalSongSelection.current ?: return this
    val latest by rememberUpdatedState(song)
    val latestSpot by rememberUpdatedState(spot)
    val key: Any = queueUid ?: id
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    return this.pointerInput(id, selection, queueUid, rtl) {
        awaitEachGesture {
            val down = awaitFirstDown(false, PointerEventPass.Initial)
            // the end of a row is its menu button's
            if (latestSpot.size == null || down.position.x < size.width - 44.dp.toPx()) {
                val cover = latestSpot.rect(size.toSize(), this, rtl)
                selection.hit(cover.inflate(6.dp.toPx()).contains(down.position), queueUid, down.position, cover) { latest() }
            }
        }
    }.drawWithContent {
        drawContent()
        if (selection.contains(key)) {
            drawPicked(latestSpot.rect(size, this, layoutDirection == LayoutDirection.Rtl), lifted = selection.liftedKey == key)
        }
    }
}

// the picked look: the first song leaves a dashed place behind, the ones tapped in after it get a tick
private fun DrawScope.drawPicked(cover: Rect, lifted: Boolean) {
    val round = CornerRadius(min(12.dp.toPx(), cover.width * 0.24f))
    drawRoundRect(PickedBand, cornerRadius = CornerRadius(14.dp.toPx()))
    drawRoundRect(PickedVeil, cover.topLeft, cover.size, round)
    if (lifted) {
        val line = 1.5.dp.toPx()
        drawRoundRect(
            Color.White.copy(alpha = 0.75f),
            Offset(cover.left + line, cover.top + line),
            Size(cover.width - line * 2f, cover.height - line * 2f),
            round,
            Stroke(line, pathEffect = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx()))),
        )
        return
    }
    val radius = min(12.dp.toPx(), cover.width * 0.3f)
    val at = cover.center
    drawCircle(PickedTick, radius, at)
    val tick = Path().apply {
        moveTo(at.x - radius * 0.42f, at.y + radius * 0.02f)
        lineTo(at.x - radius * 0.1f, at.y + radius * 0.34f)
        lineTo(at.x + radius * 0.46f, at.y - radius * 0.3f)
    }
    drawPath(tick, Color.White, style = Stroke(radius * 0.2f, cap = StrokeCap.Round, join = StrokeJoin.Round))
}

// grey enough to show on light, dark and picture backgrounds alike
private val PickedBand = Color.Gray.copy(alpha = 0.24f)
private val PickedVeil = Color.Black.copy(alpha = 0.55f)
private val PickedTick = Color(0xFF2FA866)

@Composable
internal fun Modifier.songRow(id: String?, title: String, subtitle: String?, artwork: String?, spot: CoverSpot = CoverSpot()) =
    selectableSong(id, spot) {
        val artist = subtitle.orEmpty().substringBefore(" • ").trim()
        MediaMetadata(id.orEmpty(), title, if (artist.isEmpty()) emptyList() else listOf(MediaMetadata.Artist(null, artist)), -1, artwork)
    }

@Composable
internal fun Modifier.queuePick(item: com.mochyy.mochymusic.ui.player.models.QueueItemData, spot: CoverSpot) =
    selectableSong(item.mediaId, spot, queueUid = item.uid) {
        MediaMetadata(
            item.mediaId,
            item.title,
            listOf(MediaMetadata.Artist(null, item.artist)),
            (item.duration / 1000L).toInt(),
            item.artworkUri?.toString(),
        )
    }

@Composable
internal fun Modifier.playlistDrop(playlist: Playlist?, wholePage: Boolean = false): Modifier {
    if (playlist == null || !playlist.playlist.isEditable) return this
    val selection = LocalSongSelection.current ?: return this
    val sheet = LocalPlayerBottomSheetState.current
    val obscured by remember(sheet) { derivedStateOf { (sheet?.progress ?: 0f) > 0.01f } }
    if (obscured) return this
    val target = remember(playlist, wholePage) { SongSelection.Target(playlist, wholePage) }
    DisposableEffect(selection, target) {
        target.since = android.os.SystemClock.uptimeMillis()
        selection.targets.add(target)
        onDispose { selection.targets.remove(target) }
    }
    return onGloballyPositioned { target.node = it }.drawWithContent {
        // only the playlist the pile is over, or just landed in, reads the per-frame scale; every other one just draws
        if (selection.reactingId == playlist.id) {
            // a whole page leans in far less than a row would, or the screen would lurch
            val scale = if (wholePage) 1f + (selection.targetScale - 1f) * 0.3f else selection.targetScale
            scale(scale) {
                this@drawWithContent.drawContent()
                if (!wholePage) {
                    val line = 2.dp.toPx()
                    val corner = CornerRadius(16.dp.toPx())
                    drawRoundRect(PickedTick.copy(alpha = 0.22f), cornerRadius = corner)
                    drawRoundRect(PickedTick, Offset(line / 2f, line / 2f), Size(size.width - line, size.height - line), corner, Stroke(line))
                }
            }
        } else {
            drawContent()
        }
    }
}
