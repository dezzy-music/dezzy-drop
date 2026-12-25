// puts the styled widgets on the home screen: with the player's news while it runs, with the last song heard while it doesn't

package com.mochyy.mochymusic.widget.estilo

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.RemoteViews
import androidx.core.graphics.ColorUtils
import androidx.palette.graphics.Palette
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.request.crossfade
import coil3.toBitmap
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.db.MusicDatabase
import com.mochyy.mochymusic.playback.MusicService
import com.mochyy.mochymusic.widget.MusicWidgetReceiver
import com.mochyy.mochymusic.widget.NowPlayingWidgetIntents
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.min
import kotlin.math.roundToInt

@Singleton
class WidgetDrawer @Inject constructor(
    @ApplicationContext private val context: Context,
    private val database: MusicDatabase,
) {
    private val drawing = Mutex()
    private var artUri: String? = null
    private var art: Art? = null
    private var recents: List<RecentCover> = emptyList()
    private val recentCovers = HashMap<String, Bitmap>()

    // what each widget's picture was last drawn from, so a tick that only moves the bar never draws it again
    private val drawn = HashMap<Int, Any>()

    private class Art(val cover: Bitmap, val backdrop: Bitmap, val accent: Int)

    /** The placed widgets of [size] that were given a style. */
    fun styled(size: WidgetSize): Map<Int, WidgetLook> = AppWidgetManager.getInstance(context)
        .getAppWidgetIds(ComponentName(context, size.receiver))
        .asSequence()
        .mapNotNull { id -> WidgetLooks.of(context, id)?.takeIf { it.style.size == size }?.let { id to it } }
        .toMap()

    suspend fun draw(looks: Map<Int, WidgetLook>, frame: WidgetFrame, artworkUri: String?, progressOnly: Boolean) {
        if (looks.isEmpty()) return
        drawing.withLock {
            // nothing loaded in the player: the last song heard stands there, ready to be played again
            val shown = if (frame.songId == null) idleFrame() else dressed(frame, artworkUri)
            put(looks, if (looks.values.any { it.style == WidgetStyle.LARGE_RECENT }) withRecents(shown, progressOnly) else shown, progressOnly)
        }
    }

    /** With the player stopped. */
    suspend fun drawIdle(ids: IntArray) = withContext(Dispatchers.Default) {
        val looks = ids.asSequence().mapNotNull { id -> WidgetLooks.of(context, id)?.let { id to it } }.toMap()
        if (looks.isEmpty()) return@withContext
        drawing.withLock {
            drawn.keys.removeAll(looks.keys)
            put(looks, withRecents(idleFrame(), false), false)
        }
    }

    /** A widget got a style just now: the service draws it if it runs, otherwise it is drawn here. */
    suspend fun redraw(id: Int) {
        drawing.withLock { drawn.remove(id) }
        if (MusicService.isRunning) {
            val asked = runCatching {
                context.startService(Intent(context, MusicService::class.java).setAction(MusicWidgetReceiver.ACTION_UPDATE_WIDGET))
            }
            if (asked.isSuccess) return
        }
        drawIdle(intArrayOf(id))
    }

    /** The song to show in the style picker, with its lines standing in as bones. */
    suspend fun sample(): WidgetFrame = withContext(Dispatchers.Default) {
        drawing.withLock { withRecents(idleFrame(), false) }.copy(idle = false, position = 38, duration = 100)
    }

    suspend fun trim() = drawing.withLock {
        artUri = null
        art = null
        recents = emptyList()
        recentCovers.clear()
        drawn.clear()
    }

    private suspend fun idleFrame(): WidgetFrame {
        val last = runCatching { database.recentEvents(1).first().firstOrNull()?.song }.getOrNull()
            ?: return WidgetFrame(
                songId = null,
                title = context.getString(R.string.wst_idle_title),
                artist = context.getString(R.string.tap_to_open),
                accent = PlainAccent,
                idle = true,
            )
        return dressed(
            WidgetFrame(
                songId = last.song.id,
                title = last.song.title,
                artist = last.artists.joinToString(", ") { it.name },
                isLiked = last.song.liked,
                idle = true,
            ),
            last.song.thumbnailUrl,
        )
    }

    private suspend fun dressed(frame: WidgetFrame, uri: String?): WidgetFrame {
        if (uri != artUri || art == null) {
            art = uri?.let { load(it, CoverPx) }?.let { Art(it, WidgetPainter.blurred(it), accentOf(it)) }
            artUri = uri
        }
        val made = art ?: return frame.copy(accent = PlainAccent)
        return frame.copy(cover = made.cover, backdrop = made.backdrop, accent = made.accent)
    }

    private suspend fun withRecents(frame: WidgetFrame, progressOnly: Boolean): WidgetFrame {
        if (!progressOnly || recents.isEmpty()) {
            val songs = runCatching { database.recentEvents(40).first() }.getOrDefault(emptyList())
                .map { it.song }.distinctBy { it.song.id }.take(4)
            val urls = songs.mapNotNull { it.song.thumbnailUrl }.toSet()
            recentCovers.keys.retainAll(urls)
            recents = songs.map { song ->
                val url = song.song.thumbnailUrl
                val cover = url?.let { recentCovers[it] ?: load(it, RecentPx)?.also { made -> recentCovers[url] = made } }
                RecentCover(song.song.id, song.song.title, cover)
            }
        }
        return frame.copy(recents = recents)
    }

    private fun put(looks: Map<Int, WidgetLook>, frame: WidgetFrame, progressOnly: Boolean) {
        val manager = AppWidgetManager.getInstance(context)
        val painter by lazy(LazyThreadSafetyMode.NONE) { WidgetPainter(context) }
        looks.forEach { (id, look) ->
            val (width, height) = sizeOf(manager.getAppWidgetOptions(id), look.style.size)
            val sung = if (look.style.showsLyrics) listOf(frame.lyric, frame.nextLyric, frame.lyricLoading) else null
            val state = listOf(
                look, width, height, frame.songId, frame.title, frame.artist, frame.isPlaying, frame.isLiked, frame.repeatMode,
                frame.shuffle, frame.idle, frame.cover != null, sung,
                if (look.style == WidgetStyle.LARGE_RECENT) frame.recents.map { it.songId to (it.cover != null) } else null,
            )
            if (progressOnly && drawn[id] == state) {
                if (look.showsProgress) {
                    val tick = RemoteViews(context.packageName, R.layout.widget_dz)
                    tick.setInt(R.id.widget_dz_bar, "setImageLevel", frame.level)
                    manager.partiallyUpdateAppWidget(id, tick)
                }
                return@forEach
            }
            runCatching { manager.updateAppWidget(id, views(id, look, painter.paint(look, frame, width, height, density(width, height)), frame)) }
                .onSuccess { drawn[id] = state }
        }
    }

    private fun views(id: Int, look: WidgetLook, art: WidgetArt, frame: WidgetFrame): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget_dz)
        val metrics = context.resources.displayMetrics
        val (widthDp, _) = sizeOf(AppWidgetManager.getInstance(context).getAppWidgetOptions(id), look.style.size)
        // the picture may be made smaller than the screen's pixels, the boxes over it are always in the screen's
        val scale = widthDp * metrics.density / art.bitmap.width
        val w = art.bitmap.width * scale
        val h = art.bitmap.height * scale
        fun place(box: Int, left: Float, top: Float, right: Float, bottom: Float) {
            views.setViewVisibility(box, View.VISIBLE)
            views.setViewPadding(
                box,
                (left * scale).roundToInt(), (top * scale).roundToInt(),
                (w - right * scale).roundToInt().coerceAtLeast(0), (h - bottom * scale).roundToInt().coerceAtLeast(0),
            )
        }
        views.setImageViewBitmap(R.id.widget_dz_art, art.bitmap)
        views.setContentDescription(R.id.widget_dz_art, listOf(frame.title, frame.artist).filter { it.isNotBlank() }.joinToString(" · "))
        views.setOnClickPendingIntent(R.id.widget_dz_art, NowPlayingWidgetIntents.openApp(context))
        val bar = art.bar
        if (bar == null) {
            views.setViewVisibility(R.id.widget_dz_bar_box, View.GONE)
        } else {
            place(R.id.widget_dz_bar_box, bar.left, bar.top, bar.right, bar.bottom)
            views.setInt(R.id.widget_dz_bar, "setColorFilter", art.barColor)
            views.setInt(R.id.widget_dz_bar, "setImageLevel", frame.level)
        }
        Boxes.forEachIndexed { i, (box, tap) ->
            val zone = art.zones.getOrNull(i)
            if (zone == null) {
                views.setViewVisibility(box, View.GONE)
            } else {
                place(box, zone.rect.left, zone.rect.top, zone.rect.right, zone.rect.bottom)
                views.setContentDescription(tap, zone.label)
                views.setOnClickPendingIntent(tap, pressed(look.style.size.receiver, zone))
            }
        }
        return views
    }

    private fun pressed(receiver: Class<*>, zone: WidgetZone): PendingIntent {
        val intent = Intent(context, receiver).setAction(zone.action)
        zone.songId?.let {
            // the address keeps one song's tap from replacing another's
            intent.data = Uri.fromParts("dezzywidget", it, null)
            intent.putExtra(MusicWidgetReceiver.EXTRA_SONG_ID, it)
        }
        return PendingIntent.getBroadcast(context, 200, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    /** The room the launcher gives, in dp: its least width goes with its most height upright, the other way round on its side. */
    private fun sizeOf(options: Bundle, size: WidgetSize): Pair<Float, Float> {
        val upright = context.resources.configuration.orientation != Configuration.ORIENTATION_LANDSCAPE
        val width = options.getInt(if (upright) AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH else AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH)
        val height = options.getInt(if (upright) AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT else AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT)
        return (if (width > 0) width.toFloat() else size.width) to (if (height > 0) height.toFloat() else size.height)
    }

    // a widget's picture goes through a small door between apps, so a big one is drawn with fewer pixels
    private fun density(width: Float, height: Float): Float {
        val screen = min(context.resources.displayMetrics.density, 2.5f)
        val most = kotlin.math.sqrt(MostPixels / (width * height).coerceAtLeast(1f))
        return min(screen, most)
    }

    private suspend fun load(uri: String, size: Int): Bitmap? = withContext(Dispatchers.IO) {
        runCatching {
            val request = ImageRequest.Builder(context)
                .data(uri)
                .size(size, size)
                .allowHardware(false)
                .memoryCachePolicy(coil3.request.CachePolicy.DISABLED)
                .crossfade(false)
                .build()
            coil3.SingletonImageLoader.get(context).execute(request).image?.toBitmap()
        }.getOrNull()
    }

    private fun accentOf(cover: Bitmap): Int {
        val palette = Palette.from(cover).maximumColorCount(16).generate()
        val color = palette.vibrantSwatch?.rgb ?: palette.mutedSwatch?.rgb ?: palette.dominantSwatch?.rgb ?: return PlainAccent
        return if (ColorUtils.calculateLuminance(color) > 0.6) ColorUtils.blendARGB(color, Color.BLACK, 0.25f) else color
    }

    private companion object {
        const val CoverPx = 640
        const val RecentPx = 256
        const val MostPixels = 900_000f
        const val PlainAccent = 0xFF3A3A3D.toInt()
        val Boxes = listOf(
            R.id.widget_dz_box_0 to R.id.widget_dz_tap_0,
            R.id.widget_dz_box_1 to R.id.widget_dz_tap_1,
            R.id.widget_dz_box_2 to R.id.widget_dz_tap_2,
            R.id.widget_dz_box_3 to R.id.widget_dz_tap_3,
            R.id.widget_dz_box_4 to R.id.widget_dz_tap_4,
            R.id.widget_dz_box_5 to R.id.widget_dz_tap_5,
        )
    }
}
