/*
 * Dezzy Project Original (2026)
 * Dezzy (github.com/dezzy-music)
 * Licensed Under GPL-3.0 | see git history for contributors
 */

package com.mochyy.mochymusic.ui.player.pieces

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.datastore.preferences.core.edit
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.constants.PlayerDesignsKey
import com.mochyy.mochymusic.constants.PlayerStyle
import com.mochyy.mochymusic.constants.PlayerStyleKey
import com.mochyy.mochymusic.constants.playerPiecesKey
import com.mochyy.mochymusic.ui.component.TopToaster
import com.mochyy.mochymusic.ui.player.share.item.ItemShare
import com.mochyy.mochymusic.ui.player.share.item.ShareItem
import com.mochyy.mochymusic.ui.player.share.item.ShareKind
import com.mochyy.mochymusic.ui.player.share.item.ShareLinks
import com.mochyy.mochymusic.utils.dataStore
import com.mochyy.mochymusic.utils.rememberPreference
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

// "My players": a design (a style with the pieces swapped in it) with a name, kept in a short list, shared as a link and read back from one

/** a named design: [pieces] only holds places [style] has */
data class PlayerDesign(val name: String, val style: PlayerStyle, val pieces: PlayerPieces)

object PlayerDesigns {
    const val MaxDesigns = 40
    const val MaxName = 40

    /** a name a person typed or a link carried: no control characters, nothing a share link refuses, at most 40 letters; empty when nothing is left */
    fun cleanName(raw: String?): String {
        var text = raw.orEmpty().filter { !it.isISOControl() && it != '\\' }
        // a link never carries an address or a way up a folder, so the name can't either
        while (text.contains("://")) text = text.replace("://", ":")
        while (text.contains("/..")) text = text.replace("/..", "/")
        while (text.contains("../")) text = text.replace("../", "/")
        return text.trim().take(MaxName).trim()
    }

    /** only the designs Dezzy can wear: a style with pieces to swap */
    fun styleOf(name: String?): PlayerStyle? = PlayerStyle.entries.firstOrNull { it.name == name && it.piecesEditable }

    /** the saved list; never throws, and anything odd in it is left out */
    fun read(json: String?): List<PlayerDesign> {
        if (json.isNullOrBlank()) return emptyList()
        return runCatching {
            JsonParser.parseString(json).asJsonArray.mapNotNull { element ->
                runCatching {
                    val entry = element.asJsonObject
                    val style = styleOf(entry.get("s")?.asString) ?: return@runCatching null
                    val name = cleanName(entry.get("n")?.asString).ifEmpty { style.name }
                    PlayerDesign(name, style, PlayerPieces.decode(entry.get("p")?.asString).only(piecesFor(style)))
                }.getOrNull()
            }.take(MaxDesigns)
        }.getOrDefault(emptyList())
    }

    fun write(designs: List<PlayerDesign>): String {
        val array = JsonArray()
        designs.take(MaxDesigns).forEach { design ->
            array.add(
                JsonObject().apply {
                    addProperty("n", design.name)
                    addProperty("s", design.style.name)
                    addProperty("p", design.pieces.encode())
                },
            )
        }
        return array.toString()
    }

    /**
     * what a share link carries for [design]: short keys and plain values, the same three the link is read back from.
     * The pieces use . and - where they are saved with ; and =, which a link spells in one letter instead of three.
     */
    fun linkData(design: PlayerDesign): Map<String, String> =
        mapOf("s" to design.style.name, "p" to design.pieces.only(piecesFor(design.style)).encode().replace(';', '.').replace('=', '-'), "n" to design.name)

    /** who each piece in [pieces] comes from, in the order of the places */
    fun originsOf(pieces: PlayerPieces): List<Pair<PieceSlot, PieceSource>> =
        PieceSlot.entries.mapNotNull { slot ->
            val key = pieces.keyOf(slot) ?: return@mapNotNull null
            choicesFor(slot).firstOrNull { it.key == key }?.let { slot to it.source }
        }

    /**
     * A design from what a link carried, which is never trusted: a style that isn't one with pieces gives null, pieces are read leniently
     * and cut to the places the style has, the name is cleaned. [fallbackName] stands in when the link has no usable name.
     */
    fun fromLink(style: String?, pieces: String?, name: String?, fallbackName: String): PlayerDesign? {
        val checked = styleOf(style) ?: return null
        val worn = PlayerPieces.decode(pieces?.replace('.', ';')?.replace('-', '=')).only(piecesFor(checked))
        return PlayerDesign(cleanName(name).ifEmpty { cleanName(fallbackName) }, checked, worn)
    }

    /** the share item for a design: the card draws the design (never the song), the link carries style, pieces and name, the text is the name and the link */
    fun shareItem(design: PlayerDesign): ShareItem {
        val base = ShareItem(
            kind = ShareKind.PLAYER,
            title = design.name,
            open = linkData(design),
        )
        val link = ShareLinks.of(base, false)
        return base.copy(text = if (link != null) "${design.name}\n$link" else design.name)
    }

    fun share(design: PlayerDesign) = ItemShare.open(shareItem(design))
}

/** a design that came in from a link or a scanned code, waiting for the person to look at it: nothing changes until they tap */
object PlayerDesignInbox {
    var waiting by mutableStateOf<PlayerDesign?>(null)
        private set

    fun offer(design: PlayerDesign) {
        waiting = design
    }

    fun take(): PlayerDesign? = waiting.also { waiting = null }
}

/** the saved designs and what can be done to them; changes are written at once */
@Stable
class MyPlayers internal constructor(
    val designs: List<PlayerDesign>,
    private val context: Context,
    private val scope: CoroutineScope,
    private val store: (List<PlayerDesign>) -> Unit,
) {
    val isFull: Boolean get() = designs.size >= PlayerDesigns.MaxDesigns

    /** false when the list is full or the name is empty; says so on screen either way */
    fun save(design: PlayerDesign): Boolean {
        val named = design.copy(name = PlayerDesigns.cleanName(design.name))
        if (named.name.isEmpty()) return false
        if (isFull) {
            TopToaster.show(context.getString(R.string.pe_full))
            return false
        }
        store(designs + named)
        TopToaster.show(context.getString(R.string.pe_saved))
        return true
    }

    fun rename(index: Int, name: String) {
        val clean = PlayerDesigns.cleanName(name)
        if (clean.isEmpty() || index !in designs.indices) return
        store(designs.toMutableList().also { it[index] = it[index].copy(name = clean) })
    }

    fun delete(index: Int) {
        if (index !in designs.indices) return
        store(designs.toMutableList().also { it.removeAt(index) })
    }

    /** the design's pieces go to its style and that style becomes the player */
    fun use(design: PlayerDesign) {
        scope.launch {
            val worn = design.pieces.only(piecesFor(design.style))
            context.dataStore.edit { prefs ->
                if (worn.isEmpty) prefs.remove(playerPiecesKey(design.style)) else prefs[playerPiecesKey(design.style)] = worn.encode()
                prefs[PlayerStyleKey] = design.style.name
            }
            TopToaster.show(context.getString(R.string.pe_used))
        }
    }
}

@Composable
fun rememberMyPlayers(): MyPlayers {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var json by rememberPreference(PlayerDesignsKey, defaultValue = "")
    val designs = remember(json) { PlayerDesigns.read(json) }
    return remember(designs, context, scope) {
        MyPlayers(designs, context, scope) { next -> json = PlayerDesigns.write(next) }
    }
}
