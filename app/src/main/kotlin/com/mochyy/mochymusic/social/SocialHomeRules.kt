// SocialHomeRules.kt: what "your people" on Home shows and in which order. Plain functions with no phone in them, so the tests can run them.

package com.mochyy.mochymusic.social

import androidx.compose.runtime.Immutable

/** What the top of Home draws: nothing, the invitation (no account), the circles, or the one-line version when nobody is listening. */
enum class HomeSocialMode { HIDDEN, INVITE, CIRCLES, COMPACT }

/** A group where a member is listening to something now. */
@Immutable
data class GroupMusic(val group: ChatGroup, val status: ListeningStatus)

/** The one urgent thing under the circles. [at] (seconds) is when it happened: closing it hides everything up to that moment. */
sealed interface HomeUrgent {
    val at: Long

    data class MissedCall(val peer: String, val video: Boolean, override val at: Long) : HomeUrgent
    data class Requests(val count: Int, val first: String, override val at: Long) : HomeUrgent
}

object SocialHomeRules {
    const val MISSED_CALL_SECONDS = 24 * 3600L

    fun mode(show: Boolean, hasAccount: Boolean, inviteClosed: Boolean, someoneListening: Boolean): HomeSocialMode = when {
        !show -> HomeSocialMode.HIDDEN
        !hasAccount -> if (inviteClosed) HomeSocialMode.HIDDEN else HomeSocialMode.INVITE
        someoneListening -> HomeSocialMode.CIRCLES
        else -> HomeSocialMode.COMPACT
    }

    /** Friends with a status that has not run out, most recent first. Never me, never someone hidden (muted or blocked). */
    fun friendCircles(
        statuses: Map<String, ListeningStatus>,
        friends: Collection<String>,
        hidden: Set<String>,
        me: String?,
        now: Long,
    ): List<ListeningStatus> =
        statuses.values
            .filter { it.isLive(now) && it.pubkey in friends && it.pubkey !in hidden && it.pubkey != me }
            .sortedWith(compareByDescending<ListeningStatus> { it.createdAt }.thenBy { it.pubkey })

    /** Groups I am in where someone else listens now, the group with the most recent status first. Left and muted groups stay out. */
    fun groupsWithMusic(
        groups: Collection<ChatGroup>,
        circles: List<ListeningStatus>,
        me: String?,
    ): List<GroupMusic> {
        val byKey = circles.associateBy { it.pubkey }
        return groups.filter { !it.left && !it.muted }
            .mapNotNull { g ->
                g.members.filter { it != me }.mapNotNull { byKey[it] }.maxByOrNull { it.createdAt }?.let { GroupMusic(g, it) }
            }
            .sortedByDescending { it.status.createdAt }
    }

    /** The newest missed call from one person in the last 24 hours (group chats have no calls). */
    fun missedCall(chats: List<ChatSummary>, groupIds: Set<String>, now: Long): HomeUrgent.MissedCall? =
        chats.mapNotNull { c ->
            val m = c.last ?: return@mapNotNull null
            val call = m.call ?: return@mapNotNull null
            if (c.peer in groupIds || m.fromMe || call.outcome != CallOutcome.MISSED || now - m.createdAt !in 0..MISSED_CALL_SECONDS) null
            else HomeUrgent.MissedCall(c.peer, call.video, m.createdAt)
        }.maxByOrNull { it.at }

    /** A missed call first, then friend requests, then nothing. What was closed ([dismissedAt] or older) does not come back. */
    fun urgent(missed: HomeUrgent.MissedCall?, requests: List<SocialRequest>, dismissedAt: Long): HomeUrgent? {
        if (missed != null && missed.at > dismissedAt) return missed
        val newest = requests.maxByOrNull { it.createdAt } ?: return null
        return if (newest.createdAt > dismissedAt) HomeUrgent.Requests(requests.size, newest.pubkey, newest.createdAt) else null
    }

    /** The song title of a status text ("Title · Artist"). */
    fun title(text: String): String = text.substringBefore(" · ")

    /** The artist of a status text, empty when there is none. */
    fun artist(text: String): String = if (" · " in text) text.substringAfter(" · ") else ""
}
