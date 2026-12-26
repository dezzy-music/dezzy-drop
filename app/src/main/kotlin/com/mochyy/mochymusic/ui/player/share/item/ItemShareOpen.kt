// ItemShareOpen.kt: a shared link (or a scanned QR) coming back in, taken to the screen Dezzy already has for it; everything in it is untrusted and checked again here

package com.mochyy.mochymusic.ui.player.share.item

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.navigation.NavController
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.audiobook.Audiobook
import com.mochyy.mochymusic.movies.openLiveTv
import com.mochyy.mochymusic.movies.openStream
import com.mochyy.mochymusic.radio.RadioBrowser
import com.mochyy.mochymusic.radio.RadioCatalogCursor
import com.mochyy.mochymusic.radio.RadioStore
import com.mochyy.mochymusic.social.SocialFeatures
import com.mochyy.mochymusic.ui.component.TopToaster
import com.mochyy.mochymusic.ui.player.pieces.PlayerDesignInbox
import com.mochyy.mochymusic.ui.player.pieces.PlayerDesigns
import com.mochyy.mochymusic.ui.screens.search.searchRoute
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** A room's code carried in by a link: it is only written in the "Listen together" box, joining stays the person's own tap. */
object ItemShareInbox {
    var roomCode by mutableStateOf<String?>(null)
        private set

    fun offerRoomCode(code: String) {
        roomCode = code
    }

    /** read once by the screen that has the box */
    fun takeRoomCode(): String? = roomCode.also { roomCode = null }
}

object ItemShareOpen {
    private val Hex64 = Regex("[0-9a-f]{64}")
    private val RoomCode = Regex("[A-Za-z0-9]{4,12}")

    /** True when [raw] is one of ours (and was handled, even if it could only say it couldn't open it); false to let the rest of the app look at it. */
    fun handle(context: Context, navController: NavController, scope: CoroutineScope, raw: String): Boolean {
        val parsed = ShareLinks.parse(raw) ?: return false
        val opened = runCatching { open(context, navController, scope, parsed) }.getOrDefault(false)
        if (!opened) TopToaster.show(context.getString(R.string.share_item_open_failed))
        return true
    }

    private fun open(context: Context, navController: NavController, scope: CoroutineScope, link: ParsedShare): Boolean {
        val data = link.data
        when (link.kind) {
            ShareKind.RADIO -> {
                val name = data["n"] ?: return false
                val id = data["id"]
                // the station is looked up again by name, so nothing from the link is ever played as it is
                scope.launch {
                    val found = runCatching {
                        RadioBrowser.stationsPage(null, name, null, null, RadioCatalogCursor()).stations
                    }.getOrNull().orEmpty()
                    val station = found.firstOrNull { it.id == id } ?: found.firstOrNull()
                    if (station != null) {
                        RadioStore.select(station)
                        navController.navigate("radio") { launchSingleTop = true }
                    } else {
                        TopToaster.show(context.getString(R.string.share_item_open_failed))
                    }
                }
            }
            ShareKind.PODCAST -> {
                val feed = data["feed"]?.takeIf { it.startsWith("https://") } ?: return false
                navController.navigate("podcasts/show/${Uri.encode(feed)}")
            }
            ShareKind.AUDIOBOOK -> {
                val id = data["id"] ?: return false
                navController.navigate("audiobook/${Uri.encode(id)}") { launchSingleTop = true }
            }
            ShareKind.MUSIC_MAP -> navController.navigate("music_map") { launchSingleTop = true }
            ShareKind.PROFILE -> {
                val pubkey = data["pk"]?.lowercase()?.takeIf { Hex64.matches(it) } ?: return false
                if (!SocialFeatures.Enabled) return false
                navController.navigate("social/user/$pubkey")
            }
            ShareKind.ROOM -> {
                val code = data["c"]?.takeIf { RoomCode.matches(it) } ?: return false
                ItemShareInbox.offerRoomCode(code.uppercase())
                navController.navigate("listen_together") { launchSingleTop = true }
            }
            ShareKind.RECOGNIZED -> {
                val query = data["q"] ?: return false
                navController.navigate(searchRoute(query))
            }
            ShareKind.PLAYER -> {
                // nothing is applied here: the design waits in My players for the person to look at it and tap
                val design = PlayerDesigns.fromLink(data["s"], data["p"], data["n"], context.getString(R.string.pe_name_default)) ?: return false
                PlayerDesignInbox.offer(design)
                navController.navigate(com.mochyy.mochymusic.ui.player.pieces.MyPlayersRoute) { launchSingleTop = true }
            }
            ShareKind.VIDEO, ShareKind.CLIP -> navController.navigate("videos") { launchSingleTop = true }
            ShareKind.TV -> openLiveTv(context)
            ShareKind.MOVIE -> openStream(context)
            else -> return false
        }
        return true
    }
}

/** A YouTube video or short as a share item: the link is YouTube's own, the card is Dezzy's. [startSeconds] fills the "from minute" switch. */
fun videoShareItem(videoId: String, title: String, isShort: Boolean, link: String, startSeconds: Long? = null, subtitle: String? = null): ShareItem =
    ShareItem(
        kind = if (isShort) ShareKind.CLIP else ShareKind.VIDEO,
        title = title,
        subtitle = subtitle,
        imageUrl = "https://i.ytimg.com/vi/${Uri.encode(videoId)}/hqdefault.jpg",
        publicLink = link,
        moment = startSeconds?.takeIf { it > 0 }?.let { ShareMoment(clock(it), it * 1000L) },
        text = link,
    )

private fun clock(seconds: Long): String {
    val h = seconds / 3600
    val m = seconds % 3600 / 60
    val s = seconds % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}

/** An audiobook as a share item: the card shows its cover and first chapters, the link carries only the book's id. */
internal fun audiobookShareItem(book: Audiobook): ShareItem =
    ShareItem(
        kind = ShareKind.AUDIOBOOK,
        title = book.title,
        subtitle = book.author.ifBlank { null },
        detail = book.narrator.ifBlank { null },
        imageUrl = book.coverUrl,
        rows = book.chapters.take(5).map { ShareRow(it.title) },
        open = mapOf("id" to book.id),
        text = listOf(book.title, book.author).filter { it.isNotBlank() }.joinToString(" - "),
    )
