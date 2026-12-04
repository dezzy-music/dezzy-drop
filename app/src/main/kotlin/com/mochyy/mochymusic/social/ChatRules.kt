// ChatRules.kt: the pure rules of chats (who may write, where a conversation shows up, merging and ordering messages). No Android here, so they are unit tested.

package com.mochyy.mochymusic.social

object ChatRules {
    const val MAX_MESSAGES = 2000

    /** Chat requests kept at most; more strangers than this are ignored until some are answered. */
    const val MAX_REQUESTS = 100

    /**
     * Where a conversation goes when [sender] writes to me, or null when the message is thrown away.
     * Blocked people never get through. A deleted request stays hidden unless they became a friend.
     * With "friends only" a stranger lands in "Chat requests"; with "everyone" they land in Chats.
     */
    fun stateForIncoming(existing: ChatState?, blocked: Boolean, whoCanWrite: WhoCanWrite, isFriend: Boolean): ChatState? = when {
        blocked -> null
        isFriend -> ChatState.NORMAL
        existing == ChatState.HIDDEN -> null
        existing == ChatState.NORMAL -> ChatState.NORMAL
        whoCanWrite == WhoCanWrite.EVERYONE -> ChatState.NORMAL
        else -> ChatState.REQUEST
    }

    /** Adds [incoming] to [existing]: no repeated ids (the saved copy wins, so a "sent" mark is not lost), oldest first, newest [max] kept. */
    fun merge(existing: List<ChatMessage>, incoming: List<ChatMessage>, max: Int = MAX_MESSAGES): List<ChatMessage> {
        if (incoming.isEmpty()) return existing
        val known = HashSet<String>(existing.size + incoming.size)
        existing.forEach { known.add(it.id) }
        val added = incoming.filter { known.add(it.id) }
        if (added.isEmpty()) return existing
        val all = (existing + added).sortedWith(compareBy<ChatMessage> { it.createdAt }.thenBy { it.id })
        return if (all.size > max) all.takeLast(max) else all
    }

    /** The Chats list and the "Chat requests" list: newest first. Blocked people and deleted requests are left out. */
    fun views(threads: Collection<ChatThread>, blocked: Set<String>, friends: Set<String>): ChatViews {
        val chats = ArrayList<ChatSummary>()
        val requests = ArrayList<ChatSummary>()
        for (thread in threads) {
            if (thread.peer in blocked || thread.messages.isEmpty()) continue
            val summary = ChatSummary(thread.peer, thread.messages.last(), thread.unread)
            when {
                thread.state == ChatState.NORMAL -> chats.add(summary)
                thread.state == ChatState.REQUEST && thread.peer in friends -> chats.add(summary)
                thread.state == ChatState.REQUEST -> requests.add(summary)
            }
        }
        val newestFirst = compareByDescending<ChatSummary> { it.last?.createdAt ?: 0L }
        return ChatViews(chats.sortedWith(newestFirst), requests.sortedWith(newestFirst))
    }
}
