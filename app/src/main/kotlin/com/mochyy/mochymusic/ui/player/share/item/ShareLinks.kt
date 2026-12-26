// ShareLinks.kt: the link a shared card carries and the check of one that comes in; pure code with no Android, so it has its own test

package com.mochyy.mochymusic.ui.player.share.item

import java.net.URLDecoder
import java.net.URLEncoder

/** A link read back: the kind and the plain values, already checked. Still nothing to trust until the screen it opens checks its own ones. */
class ParsedShare(val kind: ShareKind, val data: Map<String, String>, val atMs: Long?)

object ShareLinks {
    const val Host = "dezzy-tele.vercel.app"
    private const val WebBase = "https://$Host/a/"
    private const val AppBase = "dezzy://open"

    private val KeyShape = Regex("[a-z][a-z0-9_]{0,15}")
    private const val MaxValue = 200
    private const val MaxPairs = 12
    private const val MaxLink = 1200

    /**
     * YouTube's own link when there is one (with the minute when asked), otherwise Dezzy's. The data sits after the # so it is never sent to any server.
     * Null when this kind can't be opened by Dezzy and has no YouTube link: the caller sends its old text.
     */
    fun of(item: ShareItem, withMoment: Boolean): String? {
        val moment = item.moment?.takeIf { withMoment }
        val youtube = item.publicLink?.trim()?.takeIf { isYouTube(it) }
        if (youtube != null) return if (moment != null) withTime(youtube, moment.ms / 1000L) else youtube
        if (!item.kind.opens) return null
        val data = item.open.filter { (key, value) -> key != "k" && key != "t" && KeyShape.matches(key) && validValue(key, value) }
        if (data.isEmpty()) return null
        val pairs = linkedMapOf("k" to item.kind.key)
        pairs.putAll(data)
        if (moment != null) pairs["t"] = (moment.ms / 1000L).coerceAtLeast(0L).toString()
        return WebBase + "#" + pairs.entries.joinToString("&") { (key, value) -> encode(key) + "=" + encode(value) }
    }

    /** Reads `https://dezzy-tele.vercel.app/a/#k=...` and `dezzy://open?k=...` (or with a #). Anything else, or anything odd inside, is null. */
    fun parse(raw: String): ParsedShare? {
        val text = raw.trim()
        if (text.length > MaxLink) return null
        val rest = when {
            text.startsWith(AppBase, ignoreCase = true) -> text.substring(AppBase.length)
            text.startsWith("https://$Host/a", ignoreCase = true) -> text.substring("https://$Host/a".length)
            else -> return null
        }
        val afterSlash = rest.removePrefix("/")
        if (afterSlash.isEmpty() || (afterSlash[0] != '?' && afterSlash[0] != '#')) return null
        val pairs = afterSlash.substring(1).replace('#', '&').split('&').filter { it.isNotEmpty() }
        if (pairs.isEmpty() || pairs.size > MaxPairs) return null
        val data = linkedMapOf<String, String>()
        for (pair in pairs) {
            val cut = pair.indexOf('=')
            if (cut <= 0) return null
            val key = decode(pair.substring(0, cut)) ?: return null
            val value = decode(pair.substring(cut + 1)) ?: return null
            if (!KeyShape.matches(key) || !validValue(key, value) || data.containsKey(key)) return null
            data[key] = value
        }
        val kind = ShareKind.fromKey(data.remove("k")) ?: return null
        if (!kind.opens) return null
        val at = data.remove("t")?.let { t -> if (t.length in 1..9 && t.all(Char::isDigit)) t.toLong() * 1000L else return null }
        if (data.isEmpty()) return null
        return ParsedShare(kind, data, at)
    }

    internal fun isYouTube(url: String): Boolean {
        if (!url.startsWith("https://", ignoreCase = true)) return false
        val host = url.substring(8).substringBefore('/').substringBefore('?').substringBefore('#').lowercase()
        return host == "youtu.be" || host == "youtube.com" || host.endsWith(".youtube.com")
    }

    private fun withTime(url: String, seconds: Long): String {
        val (head, fragment) = url.substringBefore('#') to url.substringAfter('#', "").let { if (url.contains('#')) "#$it" else "" }
        val base = head.substringBefore('?')
        val kept = head.substringAfter('?', "").split('&').filter { it.isNotEmpty() && !it.startsWith("t=") }
        val query = (kept + "t=${seconds.coerceAtLeast(0L)}s").joinToString("&")
        return "$base?$query$fragment"
    }

    // short plain values only: a value is never an address, never climbs a folder and never holds a control character
    // the one value that is an address is a podcast's public feed, and only a secure one
    private fun validValue(key: String, value: String): Boolean =
        value.length in 1..MaxValue &&
            value.none { it.isISOControl() } &&
            !value.contains("/..") && !value.contains("../") && !value.contains('\\') &&
            (!value.contains("://") || (key == "feed" && value.startsWith("https://")))

    private fun encode(text: String): String = URLEncoder.encode(text, "UTF-8").replace("+", "%20")

    private fun decode(text: String): String? = try {
        URLDecoder.decode(text, "UTF-8")
    } catch (_: IllegalArgumentException) {
        null
    }
}
