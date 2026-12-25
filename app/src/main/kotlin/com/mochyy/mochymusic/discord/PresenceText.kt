// PresenceText.kt

package com.mochyy.mochymusic.discord

import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.i18n.appText

/** The words the user can drop into any status line or button, and Discord's length rules. */
object PresenceText {
    const val AppName = "Dezzy"

    /** the placeholder, and what it means, in the order the Discord page lists them */
    val Placeholders: List<Pair<String, String>> get() = listOf(
        "{name}" to appText(R.string.discord_ph_name),
        "{artist}" to appText(R.string.discord_ph_artist),
        "{album}" to appText(R.string.fx_rg_album),
        "{app}" to AppName,
        "{quality}" to appText(R.string.discord_ph_quality),
        "{apple}" to appText(R.string.discord_ph_apple),
    )

    fun fill(template: String, track: NowPlaying): String = template
        .replace("{name}", track.title)
        .replace("{artist}", track.artist)
        .replace("{album}", track.album.orEmpty())
        .replace("{app}", AppName)
        .replace("{quality}", track.quality.orEmpty())
        .replace("{apple}", "")

    // a filled in line as discord takes it, null when there's nothing left to show so the line is left off, padded when it's one letter since discord turns those down, and cut at discord's limit
    fun line(template: String, track: NowPlaying, maxLength: Int = 128): String? {
        val text = fill(template, track).trim().replace(Whitespace, " ")
        return when {
            text.isEmpty() -> null
            text.length == 1 -> text + Blank
            text.length > maxLength -> text.take(maxLength - 1).trimEnd() + "…"
            else -> text
        }
    }

    private val Whitespace = Regex("\\s+")

    /** an empty-looking character that still counts as one, for Discord's two-letter minimum */
    private const val Blank = "⠀"
}
