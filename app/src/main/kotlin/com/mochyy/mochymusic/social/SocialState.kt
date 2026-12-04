// SocialState.kt: everything the social network keeps on the phone (cache + my lists), and the pure rules on top of it

package com.mochyy.mochymusic.social

import kotlinx.serialization.Serializable

/**
 * One JSON file in `filesDir/social/`. It is a cache plus my own lists: anything lost here can be fetched
 * again from the relays, except pending requests that have not been sent yet.
 */
@Serializable
internal data class SocialState(
    /** The public key this cache belongs to. A different key starts from nothing. */
    val owner: String? = null,
    val profiles: Map<String, SocialUser> = emptyMap(),
    val following: Set<String> = emptySet(),
    val followers: Set<String> = emptySet(),
    /** My last kind 3 event as JSON, so a new follow keeps the tags and content other apps wrote. */
    val contactsEvent: String? = null,
    val incoming: List<SocialRequest> = emptyList(),
    val outgoing: List<SocialRequest> = emptyList(),
    /** Requests that arrive with a date up to this one are old news (already answered), per person. */
    val handledUntil: Map<String, Long> = emptyMap(),
    val muted: Set<String> = emptySet(),
    val blocked: Set<String> = emptySet(),
    val reported: Set<String> = emptySet(),
    val hiddenPosts: Set<String> = emptySet(),
    val privacy: PrivacySettings = PrivacySettings(),
    val dmRelaysPublished: Boolean = false,
    val lastInboxSync: Long = 0,
    /** Seconds. Chats older than this were recovered from the relays: they are not "new" (no unread, no notice). 0 = not set yet. */
    val chatsSince: Long = 0,
) {
    /** Following me and followed by me, and not blocked. */
    val friends: Set<String> get() = (following intersect followers) - blocked

    val hidden: Set<String> get() = muted + blocked + reported

    fun followState(pubkey: String): FollowState = when {
        pubkey in friends -> FollowState.FRIENDS
        pubkey in following -> FollowState.FOLLOWING
        outgoing.any { it.pubkey == pubkey } -> FollowState.REQUESTED
        else -> FollowState.NONE
    }

    /** Can this person write to me? Blocked never; "friends only" lets friends through. */
    fun canWriteToMe(pubkey: String): Boolean = when {
        pubkey in blocked -> false
        privacy.whoCanWrite == WhoCanWrite.EVERYONE -> true
        else -> pubkey in friends
    }
}
