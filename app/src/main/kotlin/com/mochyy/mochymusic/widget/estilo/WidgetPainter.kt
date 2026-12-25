// draws a widget as one picture, the same one for the home screen and for the style picker's previews

package com.mochyy.mochymusic.widget.estilo

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import androidx.annotation.DrawableRes
import androidx.annotation.FontRes
import androidx.annotation.StringRes
import androidx.appcompat.content.res.AppCompatResources
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.ColorUtils
import androidx.media3.common.Player
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.ui.player.customize.drawVinyl
import com.mochyy.mochymusic.widget.MusicWidgetReceiver
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** A place to tap: where it is in pixels and what it does. */
class WidgetZone(val rect: RectF, val action: String, val songId: String?, val label: String)

class WidgetArt(val bitmap: Bitmap, val zones: List<WidgetZone>, val bar: RectF?, val barColor: Int)

class WidgetPainter(private val context: Context) {
    private val fonts = HashMap<Int, Typeface>()

    private fun font(@FontRes id: Int): Typeface =
        fonts.getOrPut(id) { runCatching { ResourcesCompat.getFont(context, id) }.getOrNull() ?: Typeface.DEFAULT }

    /** [widthDp] by [heightDp] is the room the launcher gives; [density] turns it into the picture's pixels. */
    fun paint(look: WidgetLook, frame: WidgetFrame, widthDp: Float, heightDp: Float, density: Float): WidgetArt {
        val size = look.style.size
        // everything keeps its proportions, and what room is left over goes between the parts
        val fit = min(widthDp / size.width, heightDp / size.height).coerceIn(0.42f, 1.6f)
        val bitmap = Bitmap.createBitmap(
            max(1, (widthDp * density).roundToInt()),
            max(1, (heightDp * density).roundToInt()),
            Bitmap.Config.ARGB_8888,
        )
        val scale = fit * density
        val canvas = Canvas(bitmap)
        canvas.scale(scale, scale)
        val sheet = Sheet(canvas, look, frame, bitmap.width / scale, bitmap.height / scale)
        sheet.draw()
        fun RectF.px() = RectF(left * scale, top * scale, right * scale, bottom * scale)
        return WidgetArt(
            bitmap,
            sheet.zones.map { WidgetZone(it.rect.px(), it.action, it.songId, it.label) },
            sheet.bar?.px(),
            sheet.ink,
        )
    }

    private inner class Sheet(val canvas: Canvas, val look: WidgetLook, val frame: WidgetFrame, val w: Float, val h: Float) {
        val zones = ArrayList<WidgetZone>()
        var bar: RectF? = null
        // styles that are all cover are always white on dark, whatever background was picked before
        private val backdrop = if (look.style.hasBackdrop) look.backdrop else WidgetBackdrop.COVER
        private val light = backdrop == WidgetBackdrop.LIGHT
        val ink = if (light) 0xFF111216.toInt() else Color.WHITE
        private val soft = ColorUtils.setAlphaComponent(ink, 176)
        private val faint = ColorUtils.setAlphaComponent(ink, 70)
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        private val card = RectF(0f, 0f, w, h)

        fun draw() {
            when (look.style) {
                WidgetStyle.LARGE_LYRICS -> largeLyrics()
                WidgetStyle.LARGE_DISC -> largeDisc()
                WidgetStyle.LARGE_COVER -> largeCover()
                WidgetStyle.LARGE_CONTROLS -> largeControls()
                WidgetStyle.LARGE_POLAROID -> largePolaroid()
                WidgetStyle.LARGE_RECENT -> largeRecent()
                WidgetStyle.SQUARE_VINYL -> squareVinyl()
                WidgetStyle.SQUARE_COVER -> squareCover()
                WidgetStyle.SQUARE_LYRICS -> squareLyrics()
                WidgetStyle.SQUARE_MINI -> squareMini()
                WidgetStyle.BAR -> bar()
            }
        }

        private fun largeLyrics() {
            card()
            val art = 70f
            cover(RectF(w - 16f - art, 16f, w - 16f, 16f + art), 14f)
            val room = w - 48f - art
            text(line(frame.title, frame.artist), 16f, 27f, room, 12f, R.font.inter_semibold, soft)
            if (frame.lyricLoading) {
                bone(16f, 48f, room * 0.86f, 18f)
                bone(16f, 76f, room * 0.55f, 12f)
            } else {
                val end = block(frame.lyric.ifBlank { frame.title }, 16f, 44f, room, 19f, R.font.inter_bold, ink, 2)
                if (frame.nextLyric.isNotBlank() && end + 20f < h - 44f) {
                    text(frame.nextLyric, 16f, end + 17f, room, 14f, R.font.inter_semibold, soft)
                }
            }
            val y = h - 32f
            skip(w - 30f, y, next = true)
            play(w - 72f, y, 34f, filled = false)
            progress(16f, y, w - 116f)
        }

        private fun largeDisc() {
            card()
            val side = h - 30f
            val left = 15f + side * 0.55f
            vinyl(left + side / 2f, h / 2f, side / 2f, label = 0.4f)
            cover(RectF(15f, 15f, 15f + side, 15f + side), 18f)
            val x = left + side + 14f
            val room = w - x - 14f
            text(frame.title, x, 40f, room, 18f, R.font.inter_bold, ink)
            text(frame.artist, x, 60f, room, 13f, R.font.inter_regular, soft)
            progress(x, 82f, w - 16f)
            play(w - 39f, h - 39f, 46f)
            if (look.showsLike) heart(w - 85f, h - 39f)
        }

        private fun largeCover() {
            image(frame.cover, card, CardCorner)
            shade(card, 0.05f, 0.82f)
            val y = h - if (look.showsProgress) 48f else 38f
            text(frame.title, 18f, y - 2f, w - 172f, 21f, R.font.inter_bold, ink)
            text(frame.artist, 18f, y + 17f, w - 172f, 13.5f, R.font.inter_regular, soft)
            transport(w - 80f, y, 46f, 48f)
            progress(18f, h - 16f, w - 18f)
        }

        private fun largeControls() {
            card()
            cover(RectF(16f, 16f, 70f, 70f), 14f)
            val room = w - 83f - if (look.showsLike) 54f else 16f
            text(frame.title, 83f, 40f, room, 17f, R.font.inter_bold, ink)
            text(frame.artist, 83f, 59f, room, 13f, R.font.inter_regular, soft)
            if (look.showsLike) heart(w - 28f, 43f)
            progress(16f, (70f + h - 58f) / 2f + 1f, w - 16f)
            val y = h - 36f
            tool(if (frame.shuffle) R.drawable.shuffle_on else R.drawable.shuffle, 27f, y, 20f, MusicWidgetReceiver.ACTION_SHUFFLE, R.string.wst_shuffle, if (frame.shuffle) ink else soft)
            transport(w / 2f, y, 42f, 48f)
            val repeat = when (frame.repeatMode) {
                Player.REPEAT_MODE_ALL -> R.drawable.repeat_on
                Player.REPEAT_MODE_ONE -> R.drawable.repeat_one_on
                else -> R.drawable.repeat
            }
            tool(repeat, w - 27f, y, 20f, MusicWidgetReceiver.ACTION_REPEAT, R.string.widget_np_repeat, if (frame.repeatMode != 0) ink else soft)
        }

        private fun largePolaroid() {
            card()
            val side = h - 60f
            val paper = RectF(24f, 14f, 24f + side + 16f, h - 14f)
            canvas.save()
            canvas.rotate(-5f, paper.centerX(), paper.centerY())
            shadow(paper, 4f)
            paint.color = 0xFFFBF9F4.toInt()
            canvas.drawRoundRect(paper, 4f, 4f, paint)
            image(frame.cover, RectF(paper.left + 8f, paper.top + 8f, paper.right - 8f, paper.top + 8f + side), 2f)
            canvas.restore()
            val x = paper.right + 28f
            val room = w - x - 16f
            text(frame.title, x, 48f, room, 20f, R.font.inter_bold, ink)
            text(frame.artist, x, 68f, room, 13.5f, R.font.inter_regular, soft)
            progress(x, 86f, w - 18f)
            transport(x + min(room / 2f, 72f), h - 40f, 44f, 50f)
        }

        private fun largeRecent() {
            card()
            text(context.getString(R.string.wst_recent_title), 18f, 37f, w - 36f, 20f, R.font.inter_bold, ink)
            text(context.getString(R.string.wst_recent_hint), 18f, 57f, w - 36f, 13f, R.font.inter_regular, soft)
            val gap = (w - 36f - 4 * 70f) / 3f
            val side = if (gap < 6f) (w - 36f - 24f) / 4f else 70f
            val step = side + max(gap, 8f)
            val top = h - 18f - side
            repeat(4) { i ->
                val spot = RectF(18f + i * step, top, 18f + i * step + side, top + side)
                val song = frame.recents.getOrNull(i)
                if (song == null) {
                    bone(spot.left, spot.top, side, side, 16f)
                } else {
                    image(song.cover, spot, 16f)
                    zone(spot, MusicWidgetReceiver.ACTION_PLAY_SONG, song.title, song.songId)
                }
            }
        }

        private fun squareVinyl() {
            val r = min(w, h) / 2f - 3f
            vinyl(w / 2f, h / 2f, r, label = 0.42f)
            play(w / 2f + r - 21f, h / 2f + r - 21f, 48f)
        }

        private fun squareCover() {
            image(frame.cover, card, CardCorner)
            shade(card, 0f, 0.78f)
            val y = h - if (look.showsProgress) 40f else 34f
            text(frame.title, 14f, y, w - 76f, 17f, R.font.inter_bold, ink)
            text(frame.artist, 14f, y + 17f, w - 76f, 12.5f, R.font.inter_regular, soft)
            play(w - 34f, y, 40f)
            progress(14f, h - 11f, w - 14f)
        }

        private fun squareLyrics() {
            card()
            cover(RectF(14f, 14f, 48f, 48f), 10f)
            text(frame.title, 57f, 36f, w - 71f, 13f, R.font.inter_semibold, soft)
            if (frame.lyricLoading) {
                bone(14f, 72f, w * 0.72f, 16f)
                bone(14f, 96f, w * 0.48f, 16f)
            } else {
                block(frame.lyric.ifBlank { frame.title }, 14f, 66f, w - 28f, 18f, R.font.inter_bold, ink, 3)
            }
            progress(14f, h - 16f, w - 14f)
            zone(RectF(0f, 56f, w, h), playAction(), playLabel(), idleSong())
        }

        private fun squareMini() {
            card()
            cover(RectF(14f, 14f, 14f + h - 101f, h - 87f), 16f)
            if (look.showsLike) heart(w - 25f, 25f)
            text(frame.title, 14f, h - 64f, w - 28f, 16f, R.font.inter_bold, ink)
            text(frame.artist, 14f, h - 47f, w - 28f, 12.5f, R.font.inter_regular, soft)
            val y = h - 25f
            skip(26f, y, next = false)
            play(w / 2f, y, 34f, filled = false)
            skip(w - 26f, y, next = true)
        }

        private fun bar() {
            card()
            val side = h - 22f
            if (frame.idle) {
                val spot = RectF(11f, 11f, 11f + side, 11f + side)
                paint.color = faint
                canvas.drawRoundRect(spot, 15f, 15f, paint)
                icon(R.drawable.small_icon_d, spot.centerX(), spot.centerY(), side * 0.52f, ink)
            } else {
                cover(RectF(11f, 11f, 11f + side, 11f + side), 15f)
            }
            val x = 11f + side + 13f
            var right = w - 16f
            if (!frame.idle) {
                skip(right - 11f, h / 2f, next = true)
                right -= 34f
            }
            play(right - 22f, h / 2f, 44f)
            right -= 56f
            if (look.showsLike && !frame.idle) {
                heart(right - 12f, h / 2f)
                right -= 32f
            }
            val title = if (frame.idle) context.getString(R.string.wst_idle_title) else frame.title
            val under = when {
                !frame.idle -> frame.artist
                frame.songId == null -> context.getString(R.string.tap_to_open)
                else -> context.getString(R.string.wst_idle_hint, frame.title)
            }
            text(title, x, h / 2f - 2f, right - x, 16f, R.font.inter_bold, ink)
            text(under, x, h / 2f + 16f, right - x, 13f, R.font.inter_regular, soft)
            if (!frame.idle) progress(x, h - 7f, w - 18f)
        }

        // the pieces the styles are made of

        private fun card() {
            when (backdrop) {
                WidgetBackdrop.COVER -> {
                    image(frame.backdrop ?: frame.cover, card, CardCorner)
                    shade(card, 0.22f, 0.62f)
                }
                WidgetBackdrop.LIGHT -> fill(0xF2FFFFFF.toInt())
                WidgetBackdrop.DARK -> fill(0xFF141416.toInt())
                WidgetBackdrop.CLEAR -> fill(0x2EFFFFFF)
            }
        }

        private fun fill(color: Int) {
            paint.color = color
            canvas.drawRoundRect(card, CardCorner, CardCorner, paint)
        }

        private fun cover(spot: RectF, corner: Float) = image(frame.cover, spot, corner)

        // drawn as a paint instead of clipped, so the corners come out smooth on every android version
        private fun image(source: Bitmap?, spot: RectF, corner: Float) {
            if (source == null) {
                paint.color = ColorUtils.blendARGB(frame.accent, Color.BLACK, 0.35f)
                canvas.drawRoundRect(spot, corner, corner, paint)
                icon(R.drawable.small_icon_d, spot.centerX(), spot.centerY(), min(spot.width(), spot.height()) * 0.42f, Color.WHITE)
                return
            }
            val zoom = max(spot.width() / source.width, spot.height() / source.height)
            val place = Matrix().apply {
                setScale(zoom, zoom)
                postTranslate(spot.centerX() - source.width * zoom / 2f, spot.centerY() - source.height * zoom / 2f)
            }
            paint.color = Color.BLACK
            paint.shader = BitmapShader(source, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply { setLocalMatrix(place) }
            canvas.drawRoundRect(spot, corner, corner, paint)
            paint.shader = null
        }

        private fun shade(spot: RectF, top: Float, bottom: Float) {
            paint.color = Color.BLACK
            paint.shader = LinearGradient(
                0f, spot.top, 0f, spot.bottom,
                Color.argb((top * 255).toInt(), 0, 0, 0), Color.argb((bottom * 255).toInt(), 0, 0, 0),
                Shader.TileMode.CLAMP,
            )
            canvas.drawRoundRect(spot, CardCorner, CardCorner, paint)
            paint.shader = null
        }

        private fun shadow(spot: RectF, corner: Float) {
            for (i in 5 downTo 1) {
                paint.color = Color.argb(14, 0, 0, 0)
                canvas.drawRoundRect(RectF(spot.left - i, spot.top - i + 3f, spot.right + i, spot.bottom + i + 3f), corner + i, corner + i, paint)
            }
        }

        // the players' own record, tinted with the cover's colour, the cover as its label
        private fun vinyl(cx: Float, cy: Float, r: Float, label: Float) {
            CanvasDrawScope().draw(
                Density(1f),
                LayoutDirection.Ltr,
                androidx.compose.ui.graphics.Canvas(canvas),
                Size(w, h),
            ) { drawVinyl(Offset(cx, cy), r, label) }
            paint.color = ColorUtils.setAlphaComponent(frame.accent, 168)
            canvas.drawCircle(cx, cy, r, paint)
            image(frame.cover, RectF(cx - r * label, cy - r * label, cx + r * label, cy + r * label), r * label)
            paint.color = Color.WHITE
            canvas.drawCircle(cx, cy, r * 0.03f, paint)
        }

        private fun bone(x: Float, y: Float, width: Float, height: Float, corner: Float = height / 2f) {
            paint.color = ColorUtils.setAlphaComponent(ink, 44)
            canvas.drawRoundRect(RectF(x, y, x + width, y + height), corner, corner, paint)
        }

        private fun textPaint(size: Float, @FontRes face: Int, color: Int) =
            TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
                textSize = size
                typeface = font(face)
                this.color = color
                letterSpacing = -0.02f
            }

        private fun text(value: String, x: Float, y: Float, room: Float, size: Float, @FontRes face: Int, color: Int) {
            if (room <= 0f) return
            val pen = textPaint(size, face, color)
            val shown = TextUtils.ellipsize(value, pen, room, TextUtils.TruncateAt.END)
            canvas.drawText(shown, 0, shown.length, x, y, pen)
        }

        /** Several lines from [top] down; answers where they end. */
        private fun block(value: String, x: Float, top: Float, room: Float, size: Float, @FontRes face: Int, color: Int, lines: Int): Float {
            // laid out bigger and drawn back down: line widths are whole numbers, too coarse at this scale
            val fine = 8f
            val pen = textPaint(size * fine, face, color)
            val layout = StaticLayout.Builder.obtain(value, 0, value.length, pen, max(1, (room * fine).toInt()))
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setMaxLines(lines)
                .setEllipsize(TextUtils.TruncateAt.END)
                .setIncludePad(false)
                .build()
            canvas.save()
            canvas.translate(x, top)
            canvas.scale(1f / fine, 1f / fine)
            layout.draw(canvas)
            canvas.restore()
            return top + layout.height / fine
        }

        // drawn from a picture of its own: vector icons round their bounds to whole numbers, too coarse at this scale
        private fun icon(@DrawableRes id: Int, cx: Float, cy: Float, size: Float, color: Int) {
            val drawable = AppCompatResources.getDrawable(context, id)?.mutate() ?: return
            drawable.setTint(color)
            val fine = 192
            drawable.setBounds(0, 0, fine, fine)
            canvas.save()
            canvas.translate(cx - size / 2f, cy - size / 2f)
            canvas.scale(size / fine, size / fine)
            drawable.draw(canvas)
            canvas.restore()
        }

        private fun zone(spot: RectF, action: String, label: String, songId: String? = null) {
            zones += WidgetZone(spot, action, songId, label)
        }

        private fun around(cx: Float, cy: Float, side: Float) =
            RectF(max(0f, cx - side / 2f), max(0f, cy - side / 2f), min(w, cx + side / 2f), min(h, cy + side / 2f))

        private fun tool(@DrawableRes id: Int, cx: Float, cy: Float, size: Float, action: String, @StringRes label: Int, color: Int) {
            icon(id, cx, cy, size, color)
            zone(around(cx, cy, 44f), action, context.getString(label))
        }

        private fun idleSong() = frame.songId.takeIf { frame.idle }
        private fun playAction() = if (idleSong() != null) MusicWidgetReceiver.ACTION_PLAY_SONG else MusicWidgetReceiver.ACTION_PLAY_PAUSE
        private fun playLabel() = context.getString(if (frame.isPlaying) R.string.wst_pause else R.string.wst_play)

        private fun play(cx: Float, cy: Float, size: Float, filled: Boolean = true) {
            val glyph = if (frame.isPlaying) R.drawable.pause else R.drawable.play
            if (filled) {
                paint.color = ink
                canvas.drawCircle(cx, cy, size / 2f, paint)
                icon(glyph, cx, cy, size * 0.56f, if (light) Color.WHITE else 0xFF0B0B0C.toInt())
            } else {
                icon(glyph, cx, cy, size * 0.88f, ink)
            }
            zone(around(cx, cy, max(size, 44f)), playAction(), playLabel(), idleSong())
        }

        private fun skip(cx: Float, cy: Float, next: Boolean) = tool(
            if (next) R.drawable.skip_next else R.drawable.skip_previous,
            cx, cy, 28f,
            if (next) MusicWidgetReceiver.ACTION_NEXT else MusicWidgetReceiver.ACTION_PREVIOUS,
            if (next) R.string.widget_np_next else R.string.widget_np_previous,
            ink,
        )

        private fun transport(cx: Float, cy: Float, size: Float, step: Float) {
            skip(cx - step, cy, next = false)
            play(cx, cy, size)
            skip(cx + step, cy, next = true)
        }

        private fun heart(cx: Float, cy: Float) = tool(
            if (frame.isLiked) R.drawable.favorite else R.drawable.favorite_border,
            cx, cy, 24f, MusicWidgetReceiver.ACTION_LIKE, R.string.wst_like, ink,
        )

        // only the track is drawn, the fill is a view of its own that moves without drawing the widget again
        private fun progress(left: Float, y: Float, right: Float) {
            if (!look.showsProgress || right - left < 12f) return
            val spot = RectF(left, y - 1.75f, right, y + 1.75f)
            paint.color = faint
            canvas.drawRoundRect(spot, 1.75f, 1.75f, paint)
            bar = spot
        }

        private fun line(title: String, artist: String) = if (artist.isBlank()) title else "$title · $artist"
    }

    companion object {
        const val CardCorner = 26f

        /** The cover out of focus: shrunk to a few dots and grown back a little at a time. */
        fun blurred(cover: Bitmap): Bitmap {
            var picture = Bitmap.createScaledBitmap(cover, 64, 64, true)
            for (side in intArrayOf(32, 16, 8, 12, 20, 36, 64, 128)) picture = Bitmap.createScaledBitmap(picture, side, side, true)
            return picture
        }
    }
}
