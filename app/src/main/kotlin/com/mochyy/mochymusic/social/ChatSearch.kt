// ChatSearch.kt: the search of the Chats screen. In memory only; ignores capital letters and accents. No Android here, so it is unit tested.

package com.mochyy.mochymusic.social

import java.text.Normalizer
import java.util.Locale

/** A message that matches, with the piece of text around the match. */
data class ChatHit(val peer: String, val message: ChatMessage, val snippet: String)

/** [people]: chats and friends whose name matches (newest chat first, friends with no chat after). [hits]: messages, newest first. */
data class ChatSearchResult(val people: List<ChatSummary> = emptyList(), val hits: List<ChatHit> = emptyList())

object ChatSearch {
    const val MAX_HITS = 50
    private const val SNIPPET_BEFORE = 20
    private const val SNIPPET_LENGTH = 90
    private val marks = Regex("\\p{Mn}+")

    /** Lower case and without accents: "Canción" and "cancion" are the same. */
    fun normalize(text: String): String =
        Normalizer.normalize(text, Normalizer.Form.NFD).replace(marks, "").lowercase(Locale.ROOT)

    /** [threads] must already leave out blocked people and deleted requests. [nameOf] gives the name shown for a key. */
    fun search(query: String, threads: Collection<ChatThread>, friends: Collection<String>, nameOf: (String) -> String): ChatSearchResult {
        val needle = normalize(query.trim())
        if (needle.isEmpty()) return ChatSearchResult()
        val newestFirst = compareByDescending<ChatSummary> { it.last?.createdAt ?: 0L }
        val withChat = threads.filter { it.messages.isNotEmpty() }
        val people = ArrayList<ChatSummary>()
        withChat.filter { normalize(nameOf(it.peer)).contains(needle) }
            .mapTo(people) { ChatSummary(it.peer, it.messages.last(), it.unread) }
        people.sortWith(newestFirst)
        val known = withChat.mapTo(HashSet()) { it.peer }
        friends.filter { it !in known && normalize(nameOf(it)).contains(needle) }.sorted().forEach { people.add(ChatSummary(it, null, 0)) }

        val hits = ArrayList<ChatHit>()
        for (thread in withChat) {
            for (message in thread.messages) {
                val text = searchable(message)
                val at = normalize(text).indexOf(needle)
                if (at >= 0) hits.add(ChatHit(thread.peer, message, snippet(text, at)))
            }
        }
        hits.sortByDescending { it.message.createdAt }
        return ChatSearchResult(people, hits.take(MAX_HITS))
    }

    private fun searchable(message: ChatMessage): String = listOfNotNull(
        message.text.takeIf { it.isNotBlank() },
        message.song?.title?.takeIf { it.isNotBlank() },
        message.song?.artist?.takeIf { it.isNotBlank() },
    ).joinToString(" · ")

    /** A short piece of [text] around [at]. The position only fits the original when normalizing kept the length; otherwise it starts at the top. */
    private fun snippet(text: String, at: Int): String {
        val line = text.replace('\n', ' ')
        val start = if (normalize(text).length == text.length) maxOf(0, at - SNIPPET_BEFORE) else 0
        val end = minOf(line.length, start + SNIPPET_LENGTH)
        return (if (start > 0) "…" else "") + line.substring(start, end) + (if (end < line.length) "…" else "")
    }
}
