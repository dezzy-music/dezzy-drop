// GroupModels.kt: group chats (NIP-17 with several people). The plain data of a group, the pure rules (limit of 25, who may join, the stable id)
// and how a group message or a change of the group is written to / read from a kind 14 rumor. No Android here, so it is unit tested.
//
// A group message is a normal chat rumor with one `p` tag per member and a `subject` tag (the group name), sealed once for each member (and once for me),
// so any NIP-17 app shows it as a group chat. Dezzy adds `dezzy_gid` (the group id, which stays the same when people join or leave), `dezzy_cover`
// (a song picture) and, for changes of the group, `dezzy=group` plus `dezzy_event`.

package com.mochyy.mochymusic.social

import androidx.compose.runtime.Immutable
import com.mochyy.mochymusic.p2p.crypto.CryptoUtils
import com.mochyy.mochymusic.p2p.crypto.toHex
import com.mochyy.mochymusic.p2p.nostr.Kinds
import com.mochyy.mochymusic.p2p.nostr.NostrEvent
import kotlinx.serialization.Serializable

/** A group as saved on the phone. [members] are sorted and include me. */
@Serializable
@Immutable
data class ChatGroup(
    val id: String,
    val name: String,
    /** A song picture: an https link, or a YouTube video id. Empty = no cover. */
    val cover: String = "",
    val members: List<String>,
    val createdAt: Long,
    /** The time of the newest change (name, cover, members) that was applied; older ones are ignored. */
    val updatedAt: Long = createdAt,
    val muted: Boolean = false,
    /** Not 0 when I left (seconds): the group is not shown any more. */
    val leftAt: Long = 0,
) {
    val left: Boolean get() = leftAt > 0
}

/** What a group rumor says once read: which group, the name and cover it carries, who is in it, and the message (or change) itself. */
internal data class GroupIncoming(
    val id: String,
    val name: String,
    val cover: String,
    val members: List<String>,
    val message: ChatMessage,
)

object GroupRules {
    const val MAX_MEMBERS = 25
    const val MIN_MEMBERS = 3
    const val NAME_MAX = 40
    private const val URL_MAX = 500
    private val hex64 = Regex("[0-9a-f]{64}")
    private val videoId = Regex("[A-Za-z0-9_-]{6,32}")

    /** The same people always give the same id, whatever the order. */
    fun idOf(members: Collection<String>): String =
        CryptoUtils.sha256(members.map { it.lowercase() }.distinct().sorted().joinToString(",").toByteArray()).toHex()

    fun cleanName(name: String): String = name.trim().replace(Regex("\\s+"), " ").take(NAME_MAX)

    /** A cover as it travels: an https link or a video id; anything else is no cover. */
    fun cleanCover(value: String?): String {
        val v = value?.trim().orEmpty()
        return if ((v.startsWith("https://") && v.length <= URL_MAX) || videoId.matches(v)) v else ""
    }

    /** The picture to load for a cover. */
    fun coverUrl(cover: String): String? = when {
        cover.isEmpty() -> null
        cover.startsWith("https://") -> cover
        else -> "https://i.ytimg.com/vi/$cover/hqdefault.jpg"
    }

    /**
     * Who of [candidates] may join [current]: only friends, never blocked people or me, no repeats, no one already in,
     * and no more than [MAX_MEMBERS] people in all (the first candidates win).
     */
    fun eligible(current: Collection<String>, candidates: Collection<String>, me: String, friends: Set<String>, blocked: Set<String>): List<String> {
        val inside = current.toMutableSet().apply { add(me) }
        val room = MAX_MEMBERS - inside.size
        if (room <= 0) return emptyList()
        return candidates.filter { it.matches(hex64) && it in friends && it !in blocked && it != me && it !in inside }.distinct().take(room)
    }
}

object GroupCodec {
    const val CONTROL = "group"
    const val EVENT_TAG = "dezzy_event"
    const val COVER_TAG = "dezzy_cover"
    const val GID_TAG = "dezzy_gid"
    const val SUBJECT_TAG = "subject"
    const val CREATED = "created"
    const val RENAMED = "renamed"
    const val ADDED = "added"
    const val LEFT = "left"
    private val types = setOf(CREATED, RENAMED, ADDED, LEFT)
    private val hex64 = Regex("[0-9a-f]{64}")

    /** The author and everyone tagged with `p`, sorted. */
    internal fun membersOf(rumor: NostrEvent): List<String> =
        (listOf(rumor.pubkey) + rumor.tagValues("p")).filter { it.matches(hex64) }.distinct().sorted()

    private fun tagsOf(me: String, group: ChatGroup): List<List<String>> = buildList {
        group.members.filter { it != me }.forEach { add(listOf("p", it)) }
        add(listOf(SUBJECT_TAG, group.name))
        add(listOf(GID_TAG, group.id))
        if (group.cover.isNotEmpty()) add(listOf(COVER_TAG, group.cover))
    }

    /** Puts a rumor written for one person into the group: the `p` tags are replaced by the members, and the name, id and cover are added. */
    private fun regroup(me: String, group: ChatGroup, rumor: NostrEvent): NostrEvent =
        NostrEvent.rumor(me, rumor.kind, rumor.tags.filter { it.firstOrNull() != "p" } + tagsOf(me, group), rumor.content, rumor.createdAt)

    /** A new message for [group]: its rumor and the message that goes in my chat (still "sending"). The id is the id of the group rumor. */
    fun compose(me: String, group: ChatGroup, text: String, song: ChatSong?, invite: String?, createdAt: Long): Pair<NostrEvent, ChatMessage> {
        val (plain, message) = ChatCodec.compose(me, group.id, text, song, invite, createdAt)
        val rumor = regroup(me, group, plain)
        return rumor to message.copy(id = rumor.id, sender = me)
    }

    /** A voice note whose audio is uploaded, for [group]. */
    fun composeVoice(me: String, group: ChatGroup, voice: ChatVoice, createdAt: Long): Pair<NostrEvent, ChatMessage> {
        val (plain, message) = ChatCodec.composeVoice(me, group.id, voice, createdAt)
        val rumor = regroup(me, group, plain)
        return rumor to message.copy(id = rumor.id, sender = me)
    }

    /** The rumor of [message] rebuilt for [group] (a retry). */
    fun rumorOf(me: String, message: ChatMessage, group: ChatGroup): NostrEvent = regroup(me, group, ChatCodec.rumorOf(me, message))

    /** A change of the group. [group] is the group as it is after the change (for "left", without me). */
    fun eventRumor(me: String, group: ChatGroup, type: String, who: List<String>, createdAt: Long): Pair<NostrEvent, ChatMessage> {
        val tags = tagsOf(me, group) + listOf(listOf(SocialUser.APP_TAG, CONTROL), listOf(EVENT_TAG, type) + who)
        val rumor = NostrEvent.rumor(me, Kinds.CHAT_MESSAGE, tags, "", createdAt)
        val message = ChatMessage(rumor.id, group.id, fromMe = true, createdAt = createdAt, sender = me, event = GroupEvent(type, who, group.name))
        return rumor to message
    }

    /**
     * Reads a rumor as a group message or change. Null when it is not one: another kind, a control message of the app that is not
     * about groups (follow requests, clip keys), a chat with one person (no group id and fewer than 3 people), too many people, or I am not in it.
     */
    internal fun parse(rumor: NostrEvent, me: String): GroupIncoming? {
        if (rumor.kind != Kinds.CHAT_MESSAGE && rumor.kind != Kinds.FILE_MESSAGE) return null
        val control = rumor.tagValues(SocialUser.APP_TAG)
        if (control.isNotEmpty() && control.first() != CONTROL) return null
        val members = membersOf(rumor)
        val gid = rumor.tag(GID_TAG)?.takeIf { it.matches(hex64) }
        if (members.size > GroupRules.MAX_MEMBERS || me !in members) return null
        if (members.size < 3 && gid == null) return null
        if (members.size < 2) return null
        val id = gid ?: GroupRules.idOf(members)
        val name = GroupRules.cleanName(rumor.tag(SUBJECT_TAG).orEmpty())
        val cover = GroupRules.cleanCover(rumor.tag(COVER_TAG))
        val fromMe = rumor.pubkey == me
        val message = if (control.isNotEmpty()) {
            val tag = rumor.fullTag(EVENT_TAG) ?: return null
            val type = tag.getOrNull(1)?.takeIf { it in types } ?: return null
            val who = tag.drop(2).filter { it.matches(hex64) }.distinct().take(GroupRules.MAX_MEMBERS)
            ChatMessage(rumor.id, id, fromMe, rumor.createdAt, sender = rumor.pubkey, event = GroupEvent(type, who, name))
        } else {
            ChatCodec.parse(rumor, me)?.copy(peer = id, sender = rumor.pubkey) ?: return null
        }
        return GroupIncoming(id, name, cover, members, message)
    }

    /** The group after a change read from [incoming], or the same group when the change is older than what is already applied. */
    internal fun applyEvent(group: ChatGroup, incoming: GroupIncoming, me: String): ChatGroup {
        val event = incoming.message.event ?: return group
        val at = incoming.message.createdAt
        if (at < group.updatedAt) return group
        val name = incoming.name.ifEmpty { group.name }
        return when (event.type) {
            CREATED, RENAMED -> group.copy(name = name, cover = incoming.cover, members = incoming.members, updatedAt = at)
            ADDED -> group.copy(
                name = name,
                cover = incoming.cover.ifEmpty { group.cover },
                members = incoming.members,
                updatedAt = at,
                leftAt = if (me in event.who && at > group.leftAt) 0 else group.leftAt,
            )
            else -> group.copy(
                members = incoming.members.filter { it !in event.who },
                updatedAt = at,
                leftAt = if (me in event.who) at else group.leftAt,
            )
        }
    }
}
