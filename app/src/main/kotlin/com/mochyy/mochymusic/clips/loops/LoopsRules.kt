// LoopsRules.kt: the rules Dezzy follows with Loops videos, with no Android in them so they are unit tested.

package com.mochyy.mochymusic.clips.loops

import java.net.URI
import java.net.URLEncoder

object LoopsRules {
    const val DefaultServer = "https://loops.video"
    const val RedirectUri = "dezzy://loops-callback"
    const val Scope = "read write follow"

    /** the tags "Para ti" looks for when it only shows music */
    val MusicTags = listOf(
        "music", "música", "musica", "cover", "guitar", "guitarra", "piano", "singing",
        "canto", "dance", "baile", "producer", "beat",
    )
    private val musicSet = MusicTags.toSet()

    const val SeenLimit = 2000
    private const val MinWaitMs = 1_000L
    private const val MaxWaitMs = 15 * 60_000L
    const val DefaultWaitMs = 30_000L

    fun normTag(tag: String): String = tag.trim().removePrefix("#").lowercase()

    /** the trending tags that are musical, with the name Loops gave them (the tag feed asks for that exact name) */
    fun musicTagsAmong(trending: List<String>): List<String> =
        trending.filter { normTag(it) in musicSet }

    fun isMusical(video: LoopsVideo): Boolean = video.tags.any { normTag(it) in musicSet }

    /** Loops only lets a video play outside its own site when can_embed is true; ads are never shown */
    fun isShowable(video: LoopsVideo, hideSensitive: Boolean): Boolean =
        video.canEmbed == true &&
            video.playUrl != null &&
            !video.containsAd &&
            !(hideSensitive && video.isSensitive)

    /**
     * One list from several feeds: one video from each in turn, without repeats and without
     * what was already [seen] (or is hidden by [skip]).
     */
    fun mix(feeds: List<List<LoopsVideo>>, seen: Set<String>, skip: (LoopsVideo) -> Boolean = { false }): List<LoopsVideo> {
        val taken = HashSet<String>()
        val out = ArrayList<LoopsVideo>()
        val longest = feeds.maxOfOrNull { it.size } ?: 0
        for (i in 0 until longest) {
            for (feed in feeds) {
                val v = feed.getOrNull(i) ?: continue
                if (v.id in seen || skip(v) || !taken.add(v.id)) continue
                out += v
            }
        }
        return out
    }

    /** "Menos como este": the videos with the most disliked tags or creator go last, the order inside each group stays */
    fun demote(videos: List<LoopsVideo>, tagPenalty: Map<String, Int>, creatorPenalty: Map<String, Int>): List<LoopsVideo> {
        if (tagPenalty.isEmpty() && creatorPenalty.isEmpty()) return videos
        fun score(v: LoopsVideo) = v.tags.sumOf { tagPenalty[normTag(it)] ?: 0 } + (creatorPenalty[v.username.lowercase()] ?: 0) * 3
        return videos.sortedBy { score(it) }
    }

    /** the seen ids kept: the newest [SeenLimit] */
    fun trimSeen(ids: List<String>): List<String> = if (ids.size <= SeenLimit) ids else ids.takeLast(SeenLimit)

    /**
     * How long to wait after a 429, in ms. `Retry-After` is seconds; `X-RateLimit-Reset` is either a
     * unix time in seconds or the seconds left (the docs don't say), told apart by size.
     */
    fun rateLimitWaitMs(retryAfter: String?, reset: String?, nowMs: Long): Long {
        val retry = retryAfter?.trim()?.toLongOrNull()
        if (retry != null) return (retry * 1000).coerceIn(MinWaitMs, MaxWaitMs)
        val r = reset?.trim()?.toLongOrNull() ?: return DefaultWaitMs
        val ms = if (r > 1_000_000_000L) r * 1000 - nowMs else r * 1000
        return ms.coerceIn(MinWaitMs, MaxWaitMs)
    }

    /** a server address typed by a person turned into `https://host`; null when it isn't a plain https host */
    fun normalizeServer(input: String): String? {
        var text = input.trim()
        if (text.isEmpty()) return null
        if (!text.contains("://")) text = "https://$text"
        val uri = runCatching { URI(text) }.getOrNull() ?: return null
        val host = uri.host?.lowercase() ?: return null
        if (uri.scheme?.lowercase() != "https" || !host.contains('.') || uri.userInfo != null) return null
        val port = if (uri.port in 1..65535 && uri.port != 443) ":${uri.port}" else ""
        return "https://$host$port"
    }

    fun authorizeUrl(server: String, clientId: String, state: String, challenge: String): String {
        fun e(s: String) = URLEncoder.encode(s, "UTF-8")
        return "$server/oauth/authorize?client_id=${e(clientId)}&redirect_uri=${e(RedirectUri)}" +
            "&response_type=code&scope=${e(Scope)}&state=${e(state)}" +
            "&code_challenge=${e(challenge)}&code_challenge_method=S256"
    }
}
