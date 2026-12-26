// ShareItem.kt: what any section hands to the share (an album, a radio, a room...), and the host that shows it over everything

package com.mochyy.mochymusic.ui.player.share.item

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** The kinds of thing that can be shared with a card. [opens] is true when Dezzy itself can open that kind from a shared link. */
enum class ShareKind(val key: String, val opens: Boolean) {
    ALBUM("album", false),
    ARTIST("artist", false),
    PLAYLIST("playlist", false),
    ROULETTE("roulette", false),
    RADIO("radio", true),
    TV("tv", true),
    PODCAST("podcast", true),
    AUDIOBOOK("audiobook", true),
    MOVIE("movie", true),
    VIDEO("video", true),
    CLIP("clip", true),
    MUSIC_MAP("map", true),
    RECOGNIZED("found", true),
    ROOM("room", true),
    PROFILE("profile", true),
    POST("post", false),
    /** a player design: its style and pieces, drawn with an example song; the link carries the design and never a song */
    PLAYER("player", true),
    ;

    companion object {
        fun fromKey(key: String?): ShareKind? = entries.firstOrNull { it.key == key }
    }
}

/** One line that shows when the card is pulled open: a chapter, a song, a top 5 place. */
data class ShareRow(val left: String, val right: String = "")

/** "12:40" or "chapter 5" for the switch, and where that is in milliseconds. */
data class ShareMoment(val label: String, val ms: Long)

/**
 * Everything a card, its text and its link are made from.
 * Never put in here: IPTV list addresses, video links from extensions, keys, tokens or files of the phone.
 */
data class ShareItem(
    val kind: ShareKind,
    val title: String,
    val subtitle: String? = null,
    /** a third small line: city and genre, year and length, a country */
    val detail: String? = null,
    val imageUrl: String? = null,
    /** more pictures when a card shows several (a playlist's collage, the people in a room, the song of a post) */
    val extraImages: List<String> = emptyList(),
    val rows: List<ShareRow> = emptyList(),
    /** a link that already works for everyone; only YouTube ones are used as they are */
    val publicLink: String? = null,
    /** what Dezzy needs to open it again: short keys and plain values, never an address */
    val open: Map<String, String> = emptyMap(),
    val moment: ShareMoment? = null,
    /** the text that was sent before cards existed, used when the picture can't be made */
    val text: String? = null,
    /** the room's code, big on its card */
    val code: String? = null,
    /** the map's country, two letters */
    val countryCode: String? = null,
    /** a small tag over the picture: the length of a video, the genre of a podcast */
    val badge: String? = null,
)

/** "share ..." from any menu or screen: the caller hands the item over and the host in MainActivity shows the share. */
object ItemShare {
    internal var item by mutableStateOf<ShareItem?>(null)
        private set

    fun open(item: ShareItem) {
        this.item = item
    }

    internal fun close() {
        item = null
    }
}

@Composable
fun ItemShareHost() {
    val item = ItemShare.item ?: return
    key(item) { ItemShareDialog(item, onDismiss = ItemShare::close) }
}
