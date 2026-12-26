/*
 * Dezzy Project Original (2026)
 * Dezzy (github.com/dezzy-music)
 * Licensed Under GPL-3.0 | see git history for contributors
 */

package com.mochyy.mochymusic.ui.player.pieces

import androidx.annotation.StringRes
import androidx.compose.runtime.compositionLocalOf
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.constants.PlayerStyle
import com.mochyy.mochymusic.ui.component.ButtonStyle
import com.mochyy.mochymusic.ui.component.SeekBarStyle

// the pieces a player can swap for others, each one staying where its style puts it; a null piece is the style's own, so a player nobody edited looks exactly as before

/** where a piece comes from, shown as a small tag on each choice */
enum class PieceSource { DEZZY, MOCHY }

/** the six places of a player that can change */
enum class PieceSlot(@StringRes val labelRes: Int) {
    COVER(R.string.pe_slot_cover),
    TITLE(R.string.pe_slot_title),
    BAR(R.string.ps_studio_seek_bar),
    BUTTONS(R.string.pe_slot_buttons),
    EXTRAS(R.string.pe_slot_extras),
    BACKGROUND(R.string.pe_slot_background),
}

enum class PieceCover(@StringRes val labelRes: Int, val source: PieceSource) {
    SQUARE(R.string.pe_cover_square, PieceSource.DEZZY),
    /** a record with the cover on its label */
    ROUND_DISC(R.string.pe_cover_round_disc, PieceSource.MOCHY),
    /** a whole record printed with the cover */
    DISC_COVER(R.string.pe_cover_disc_cover, PieceSource.MOCHY),
    TURNTABLE(R.string.pe_cover_turntable, PieceSource.MOCHY),
    CANVAS(R.string.pe_cover_canvas, PieceSource.MOCHY),
}

enum class PieceTitle(@StringRes val labelRes: Int, val source: PieceSource = PieceSource.DEZZY) {
    LEFT(R.string.pe_title_left),
    CENTER(R.string.pe_title_center),
    BIG(R.string.pe_title_big),
}

/** [style] null is the round Dezzy buttons every style has today; the rest are Mochy's button styles */
enum class PieceButtons(@StringRes val labelRes: Int, val source: PieceSource, val style: ButtonStyle?) {
    ROUND(R.string.pe_buttons_round, PieceSource.DEZZY, null),
    M3_EXPRESSIVE(R.string.pc_button_m3_expressive, PieceSource.MOCHY, ButtonStyle.M3_EXPRESSIVE),
    M3_EXPRESSIVE_PLAIN(R.string.pc_button_m3_expressive_plain, PieceSource.MOCHY, ButtonStyle.M3_EXPRESSIVE_PLAIN),
    M3_TONAL(R.string.pc_button_m3_tonal, PieceSource.MOCHY, ButtonStyle.M3_TONAL),
    LEGACY(R.string.pc_button_legacy, PieceSource.MOCHY, ButtonStyle.LEGACY),
}

enum class PieceExtras(@StringRes val labelRes: Int, val source: PieceSource) {
    ICONS(R.string.pe_extras_icons, PieceSource.DEZZY),
    /** Mochy's volume line with its lyrics and queue buttons */
    VOLUME(R.string.pe_extras_volume, PieceSource.MOCHY),
    NONE(R.string.pe_extras_none, PieceSource.DEZZY),
}

enum class PieceBackground(@StringRes val labelRes: Int, val source: PieceSource = PieceSource.DEZZY) {
    BLUR(R.string.pe_bg_blur),
    GRADIENT(R.string.pe_bg_gradient),
    CANVAS(R.string.pe_bg_canvas),
    BLACK(R.string.pe_bg_black),
}

/** one choice in a slot's panel: [key] is what is stored (null is the style's own) */
class PieceChoice(val key: String?, @StringRes val labelRes: Int, val source: PieceSource)

data class PlayerPieces(
    val cover: PieceCover? = null,
    val title: PieceTitle? = null,
    val bar: SeekBarStyle? = null,
    val buttons: PieceButtons? = null,
    val extras: PieceExtras? = null,
    val background: PieceBackground? = null,
) {
    val isEmpty: Boolean get() = cover == null && title == null && bar == null && buttons == null && extras == null && background == null

    /** the key of what [slot] holds, null when it is the style's own */
    fun keyOf(slot: PieceSlot): String? = when (slot) {
        PieceSlot.COVER -> cover?.name
        PieceSlot.TITLE -> title?.name
        PieceSlot.BAR -> bar?.name
        PieceSlot.BUTTONS -> buttons?.name
        PieceSlot.EXTRAS -> extras?.name
        PieceSlot.BACKGROUND -> background?.name
    }

    /** a copy with [slot] set to the choice named [key] (null for the style's own); an unknown key changes nothing */
    fun with(slot: PieceSlot, key: String?): PlayerPieces = when (slot) {
        PieceSlot.COVER -> copy(cover = enumOrNull<PieceCover>(key))
        PieceSlot.TITLE -> copy(title = enumOrNull<PieceTitle>(key))
        PieceSlot.BAR -> copy(bar = enumOrNull<SeekBarStyle>(key))
        PieceSlot.BUTTONS -> copy(buttons = enumOrNull<PieceButtons>(key))
        PieceSlot.EXTRAS -> copy(extras = enumOrNull<PieceExtras>(key))
        PieceSlot.BACKGROUND -> copy(background = enumOrNull<PieceBackground>(key))
    }

    /** only the slots a style has, so a code written for another style (or a stale one) never changes what the style can't take */
    fun only(slots: Set<PieceSlot>): PlayerPieces = PlayerPieces(
        cover = cover.takeIf { PieceSlot.COVER in slots },
        title = title.takeIf { PieceSlot.TITLE in slots },
        bar = bar.takeIf { PieceSlot.BAR in slots },
        buttons = buttons.takeIf { PieceSlot.BUTTONS in slots },
        extras = extras.takeIf { PieceSlot.EXTRAS in slots },
        background = background.takeIf { PieceSlot.BACKGROUND in slots },
    )

    /** short and stable, only the fields that are set: v1;c=TURNTABLE;b=DEZZY_NEON; the same text is what a share carries */
    fun encode(): String = buildString {
        append(Version)
        cover?.let { append(";c=").append(it.name) }
        title?.let { append(";t=").append(it.name) }
        bar?.let { append(";b=").append(it.name) }
        buttons?.let { append(";u=").append(it.name) }
        extras?.let { append(";x=").append(it.name) }
        background?.let { append(";g=").append(it.name) }
    }

    companion object {
        private const val Version = "v1"
        private const val MaxLength = 400

        /** never throws: what it doesn't know (from a code of someone else's) is left out */
        fun decode(text: String?): PlayerPieces {
            if (text.isNullOrBlank()) return PlayerPieces()
            return runCatching {
                val parts = text.take(MaxLength).trim().split(';')
                if (parts.firstOrNull() != Version) return@runCatching PlayerPieces()
                var pieces = PlayerPieces()
                for (part in parts.drop(1)) {
                    val at = part.indexOf('=')
                    if (at <= 0) continue
                    val value = part.substring(at + 1)
                    pieces = when (part.substring(0, at)) {
                        "c" -> pieces.with(PieceSlot.COVER, value)
                        "t" -> pieces.with(PieceSlot.TITLE, value)
                        "b" -> pieces.with(PieceSlot.BAR, value)
                        "u" -> pieces.with(PieceSlot.BUTTONS, value)
                        "x" -> pieces.with(PieceSlot.EXTRAS, value)
                        "g" -> pieces.with(PieceSlot.BACKGROUND, value)
                        else -> pieces
                    }
                }
                pieces
            }.getOrDefault(PlayerPieces())
        }

        private inline fun <reified E : Enum<E>> enumOrNull(key: String?): E? =
            if (key == null) null else enumValues<E>().firstOrNull { it.name == key }
    }
}

/** what the player in view wears: provided by the style itself (from what was saved for it), or by hand to preview a code that was received; empty is the style's own */
val LocalPlayerPieces = compositionLocalOf { PlayerPieces() }

/** the places each style lets change: Classic keeps its own background picker and Matrix has its own composition, Cinema's title is part of its poster */
fun piecesFor(style: PlayerStyle): Set<PieceSlot> = when (style) {
    PlayerStyle.GLASS, PlayerStyle.DEEZER, PlayerStyle.SPOTIFY, PlayerStyle.AURORA -> PieceSlot.entries.toSet()
    PlayerStyle.CINEMA -> setOf(PieceSlot.BAR, PieceSlot.BUTTONS, PieceSlot.EXTRAS, PieceSlot.BACKGROUND)
    PlayerStyle.OPEN_CLASSIC -> setOf(PieceSlot.COVER, PieceSlot.TITLE, PieceSlot.BAR, PieceSlot.BUTTONS, PieceSlot.EXTRAS)
    PlayerStyle.OPEN_MATRIX -> setOf(PieceSlot.BAR)
    else -> emptySet()
}

/** the choices of [slot], the style's own first */
fun choicesFor(slot: PieceSlot): List<PieceChoice> {
    val own = PieceChoice(null, R.string.pe_original, PieceSource.DEZZY)
    return listOf(own) + when (slot) {
        PieceSlot.COVER -> PieceCover.entries.map { PieceChoice(it.name, it.labelRes, it.source) }
        PieceSlot.TITLE -> PieceTitle.entries.map { PieceChoice(it.name, it.labelRes, it.source) }
        PieceSlot.BAR -> SeekBarStyle.entries.map { PieceChoice(it.name, it.labelRes, if (it.isDezzy) PieceSource.DEZZY else PieceSource.MOCHY) }
        PieceSlot.BUTTONS -> PieceButtons.entries.map { PieceChoice(it.name, it.labelRes, it.source) }
        PieceSlot.EXTRAS -> PieceExtras.entries.map { PieceChoice(it.name, it.labelRes, it.source) }
        PieceSlot.BACKGROUND -> PieceBackground.entries.map { PieceChoice(it.name, it.labelRes, it.source) }
    }
}
