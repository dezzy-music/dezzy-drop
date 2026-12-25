// keeps the queue mixed while smart shuffle is on: new songs between yours, more of them as it plays, and none once it's off

package com.mochyy.mochymusic.playback.smart

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ShuffleOrder.DefaultShuffleOrder
import com.mochyy.mochymusic.extensions.isAutoplay
import com.mochyy.mochymusic.extensions.isManualQueued
import com.mochyy.mochymusic.extensions.isSmart
import com.mochyy.mochymusic.extensions.withSmart
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import timber.log.Timber

@OptIn(UnstableApi::class)
class SmartQueue(
    /** the main thread's, like everything that touches the player */
    private val scope: CoroutineScope,
    /** asked every time, a crossfade changes which one is playing */
    private val player: () -> ExoPlayer,
    /** on, shuffling and with internet */
    private val active: () -> Boolean,
    /** false while a queue is loading or when it's a radio, a podcast or a book */
    private val mixable: () -> Boolean,
    private val loading: () -> Boolean,
    /** goes up with every new queue */
    private val generation: () -> Int,
    private val listId: () -> String,
    private val find: suspend (listId: String, list: List<MediaItem>, want: Int, skip: Set<String>) -> List<MediaItem>,
    private val changed: () -> Unit,
) {
    private var job: Job? = null
    private var again = false
    private var shaped = -1

    /** brings the queue up to date; calls that land while it's working make it look once more */
    fun sync() {
        if (job?.isActive == true) { again = true; return }
        job = scope.launch(Failed) {
            do { again = false; pass() } while (again)
        }
    }

    /** starts the mix over, for a new amount */
    fun remix() {
        shaped = -1
        sync()
    }

    private suspend fun pass() {
        if (loading() || player().mediaItemCount == 0) return
        if (!active() || !mixable()) {
            if (strip()) changed()
            shaped = -1
            return
        }
        val now = generation()
        if (shaped != now) {
            strip()
            keepArtistsApart()
            shaped = now
            changed()
        }
        val every = SmartShuffleStore.amount.value.every
        val want = SmartPicker.room(ahead().map(::slot), every).coerceAtMost(Batch)
        if (want == 0) return
        val items = items()
        val list = items.filterNot { it.isSmart || it.isAutoplay }
        val found = find(listId(), list, want, items.mapTo(HashSet()) { it.mediaId })
        // the search took a while; anything could have happened to the queue
        if (found.isEmpty() || now != generation() || shaped != now || loading() || !active()) return
        insert(found, every)
        changed()
    }

    private fun insert(found: List<MediaItem>, every: Int) {
        val player = player()
        val queued = items().mapTo(HashSet()) { it.mediaId }
        val fresh = found.filter { it.mediaId !in queued }.map { it.withSmart(true) }
        val order = order()
        val here = order.indexOf(player.currentMediaItemIndex)
        val ahead = ahead()
        val plan = SmartPicker.weave(ahead.map(::slot), fresh.map { it.toSmartSong().artist }, every)
        val used = plan.filter { it < 0 }.map { -1 - it }
        if (used.isEmpty() || here < 0) return
        val at = (player.currentMediaItemIndex + 1 until player.mediaItemCount)
            .firstOrNull { player.getMediaItemAt(it).isAutoplay } ?: player.mediaItemCount
        player.addMediaItems(at, used.map { fresh[it] })
        fun moved(index: Int) = if (index >= at) index + used.size else index
        val next = order.take(here + 1).map(::moved) +
            plan.map { if (it < 0) at + used.indexOf(-1 - it) else moved(ahead[it]) } +
            order.drop(here + 1 + ahead.size).map(::moved)
        setOrder(next)
    }

    /** takes out the new songs still to come; the one playing plays on */
    private fun strip(): Boolean {
        val player = player()
        val coming = order().let { it.drop(it.indexOf(player.currentMediaItemIndex) + 1) }
            .filter { player.getMediaItemAt(it).isSmart }.sortedDescending()
        var i = 0
        while (i < coming.size) {
            val end = coming[i]
            var start = end
            while (i + 1 < coming.size && coming[i + 1] == start - 1) { start--; i++ }
            player.removeMediaItems(start, end + 1)
            i++
        }
        return coming.isNotEmpty()
    }

    private fun keepArtistsApart() {
        val player = player()
        val order = order()
        val here = order.indexOf(player.currentMediaItemIndex)
        val ahead = ahead(SpreadWindow)
        val queued = ahead.takeWhile { player.getMediaItemAt(it).isManualQueued }
        val rest = ahead.drop(queued.size)
        if (here < 0 || rest.size < 2) return
        fun artist(index: Int) = player.getMediaItemAt(index).toSmartSong().artist
        val spread = SmartPicker.spread(rest, artist(queued.lastOrNull() ?: player.currentMediaItemIndex), ::artist)
        setOrder(order.take(here + 1) + queued + spread + order.drop(here + 1 + ahead.size))
    }

    private fun slot(index: Int): SmartPicker.Slot {
        val item = player().getMediaItemAt(index)
        return SmartPicker.Slot(item.toSmartSong().artist, item.isSmart, item.isManualQueued)
    }

    private fun items(): List<MediaItem> = player().let { p -> List(p.mediaItemCount, p::getMediaItemAt) }

    /** the next songs in the order they'll play, up to where autoplay takes over */
    private fun ahead(limit: Int = Window): List<Int> {
        val player = player()
        val order = order()
        return order.subList(order.indexOf(player.currentMediaItemIndex) + 1, order.size)
            .asSequence().takeWhile { !player.getMediaItemAt(it).isAutoplay }.take(limit).toList()
    }

    private fun order(): List<Int> {
        val player = player()
        val timeline = player.currentTimeline
        val shuffled = player.shuffleModeEnabled
        val order = ArrayList<Int>(timeline.windowCount)
        var index = timeline.getFirstWindowIndex(shuffled)
        while (index != C.INDEX_UNSET && order.size < timeline.windowCount) {
            order += index
            index = timeline.getNextWindowIndex(index, Player.REPEAT_MODE_OFF, shuffled)
        }
        return order
    }

    private fun setOrder(order: List<Int>) {
        val player = player()
        if (order.size != player.mediaItemCount || order.toHashSet().size != order.size) return
        player.setShuffleOrder(DefaultShuffleOrder(order.toIntArray(), System.currentTimeMillis()))
    }

    private companion object {
        const val Batch = 12
        const val Window = 36
        const val SpreadWindow = 200
        val Failed = CoroutineExceptionHandler { _, e -> Timber.tag("SmartQueue").w(e, "Smart shuffle pass failed") }
    }
}
