// ShareableFeed.kt: decides if a podcast's feed address is safe to put in a shared link; private feeds carry the listener's own key in the address

package com.mochyy.mochymusic.ui.player.share.item

/** The feed to share, or null when it could be private (then the card goes without a link or QR). Pure, no Android. */
fun shareableFeed(url: String?): String? {
    val text = url?.trim().orEmpty()
    if (!text.startsWith("https://", ignoreCase = true) || text.length > 200) return null
    if ('?' in text || '#' in text || '@' in text || text.any { it.isWhitespace() || it.isISOControl() }) return null
    val rest = text.substring("https://".length)
    val host = rest.substringBefore('/').lowercase().substringBefore(':')
    if (host.isBlank() || '.' !in host) return null
    if (PrivateHosts.any { host == it || host.endsWith(".$it") }) return null
    if (PrivateWords.any { host.contains(it) }) return null
    val segments = rest.substringAfter('/', "").split('/').filter { it.isNotEmpty() }
    if (segments.any(::looksLikeKey)) return null
    return text
}

private val PrivateHosts = listOf(
    "patreon.com", "supercast.com", "supercast.tech", "supportingcast.fm", "memberful.com", "plus.acast.com",
    "substack.com", "steadyhq.com", "glow.fm",
)
private val PrivateWords = listOf("patreon", "supercast", "supportingcast", "memberful", "acast-plus", "private")

// 24 or more letters, digits, - _ = that mix letters and numbers: it reads like a token, not a name
private fun looksLikeKey(segment: String): Boolean {
    if (segment.length < 24) return false
    if (!segment.all { it.isLetterOrDigit() || it == '-' || it == '_' || it == '=' }) return false
    return segment.any { it.isDigit() } && segment.any { it.isLetter() }
}
