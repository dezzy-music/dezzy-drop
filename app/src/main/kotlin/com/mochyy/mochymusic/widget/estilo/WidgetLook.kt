// how each placed widget looks: its style, its background and its two switches, kept per widget

package com.mochyy.mochymusic.widget.estilo

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import androidx.annotation.StringRes
import androidx.core.content.edit
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.widget.NowPlaying2x2WidgetReceiver
import com.mochyy.mochymusic.widget.NowPlaying4x1WidgetReceiver
import com.mochyy.mochymusic.widget.NowPlaying4x2WidgetReceiver
import com.mochyy.mochymusic.widget.NowPlayingWidgetReceiver

/** The three sizes, each with the dp it is designed at and the receiver the launcher places. */
enum class WidgetSize(
    val width: Float,
    val height: Float,
    val receiver: Class<out NowPlayingWidgetReceiver>,
    @StringRes val label: Int,
) {
    LARGE(350f, 164f, NowPlaying4x2WidgetReceiver::class.java, R.string.wst_size_large),
    SQUARE(167f, 167f, NowPlaying2x2WidgetReceiver::class.java, R.string.wst_size_square),
    BAR(350f, 76f, NowPlaying4x1WidgetReceiver::class.java, R.string.wst_size_bar);

    val styles: List<WidgetStyle> get() = WidgetStyle.entries.filter { it.size == this }

    companion object {
        fun of(receiver: String?): WidgetSize? = entries.firstOrNull { it.receiver.name == receiver }
    }
}

enum class WidgetStyle(
    val size: WidgetSize,
    @StringRes val label: Int,
    val hasBackdrop: Boolean = true,
    val hasLike: Boolean = false,
    val hasProgress: Boolean = false,
    val progressByDefault: Boolean = false,
    val showsLyrics: Boolean = false,
) {
    LARGE_LYRICS(WidgetSize.LARGE, R.string.wst_lyrics, hasProgress = true, progressByDefault = true, showsLyrics = true),
    LARGE_DISC(WidgetSize.LARGE, R.string.wst_disc, hasLike = true, hasProgress = true),
    LARGE_COVER(WidgetSize.LARGE, R.string.wst_full_cover, hasBackdrop = false, hasProgress = true, progressByDefault = true),
    LARGE_CONTROLS(WidgetSize.LARGE, R.string.wst_controls, hasLike = true, hasProgress = true, progressByDefault = true),
    LARGE_POLAROID(WidgetSize.LARGE, R.string.wst_polaroid, hasProgress = true),
    LARGE_RECENT(WidgetSize.LARGE, R.string.wst_recent),
    SQUARE_VINYL(WidgetSize.SQUARE, R.string.wst_vinyl, hasBackdrop = false),
    SQUARE_COVER(WidgetSize.SQUARE, R.string.wst_cover, hasBackdrop = false, hasProgress = true),
    SQUARE_LYRICS(WidgetSize.SQUARE, R.string.wst_lyrics, hasProgress = true, progressByDefault = true, showsLyrics = true),
    SQUARE_MINI(WidgetSize.SQUARE, R.string.wst_mini, hasLike = true),
    BAR(WidgetSize.BAR, R.string.wst_size_bar, hasLike = true, hasProgress = true);

    val look: WidgetLook get() = WidgetLook(this, progress = progressByDefault)
}

enum class WidgetBackdrop(@StringRes val label: Int) {
    COVER(R.string.wst_bg_cover),
    LIGHT(R.string.wst_bg_light),
    DARK(R.string.wst_bg_dark),
    CLEAR(R.string.wst_bg_clear),
}

data class WidgetLook(
    val style: WidgetStyle,
    val backdrop: WidgetBackdrop = WidgetBackdrop.COVER,
    val like: Boolean = true,
    val progress: Boolean = false,
) {
    val showsLike get() = style.hasLike && like
    val showsProgress get() = style.hasProgress && progress

    fun encoded() = "${style.name}|${backdrop.name}|$like|$progress"

    companion object {
        fun decode(text: String?): WidgetLook? {
            val parts = text?.split('|')?.takeIf { it.size == 4 } ?: return null
            val style = WidgetStyle.entries.firstOrNull { it.name == parts[0] } ?: return null
            val backdrop = WidgetBackdrop.entries.firstOrNull { it.name == parts[1] } ?: WidgetBackdrop.COVER
            return WidgetLook(style, backdrop, parts[2].toBoolean(), parts[3].toBoolean())
        }
    }
}

/** A widget with nothing saved here keeps the look it had before styles existed. */
object WidgetLooks {
    const val ACTION_PINNED = "com.mochyy.mochymusic.widget.PINNED"
    const val EXTRA_LOOK = "widgetLook"

    private fun prefs(context: Context) = context.getSharedPreferences("widget_looks", Context.MODE_PRIVATE)

    fun of(context: Context, id: Int): WidgetLook? = WidgetLook.decode(prefs(context).getString(id.toString(), null))
    fun save(context: Context, id: Int, look: WidgetLook) = prefs(context).edit(commit = true) { putString(id.toString(), look.encoded()) }
    fun remove(context: Context, ids: IntArray) = prefs(context).edit { ids.forEach { remove(it.toString()) } }
    fun from(intent: Intent): WidgetLook? = WidgetLook.decode(intent.getStringExtra(EXTRA_LOOK))
}

class RecentCover(val songId: String, val title: String, val cover: Bitmap?)

/** Everything a widget shows at one moment. */
data class WidgetFrame(
    val songId: String?,
    val title: String,
    val artist: String,
    val isPlaying: Boolean = false,
    val isLiked: Boolean = false,
    val position: Long = 0,
    val duration: Long = 0,
    val lyric: String = "",
    val nextLyric: String = "",
    /** the lines are still being looked up: bones stand in for them */
    val lyricLoading: Boolean = false,
    val repeatMode: Int = 0,
    val shuffle: Boolean = false,
    val cover: Bitmap? = null,
    /** the cover blurred, for the Cover background */
    val backdrop: Bitmap? = null,
    val accent: Int = 0xFF3A3A3D.toInt(),
    val recents: List<RecentCover> = emptyList(),
    /** the player has nothing loaded: play starts [songId], the last one heard */
    val idle: Boolean = false,
) {
    val level: Int get() = if (duration > 0) (position * 10_000 / duration).toInt().coerceIn(0, 10_000) else 0
}
