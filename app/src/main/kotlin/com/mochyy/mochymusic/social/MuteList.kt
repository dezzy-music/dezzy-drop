// MuteList.kt: the muted and blocked people as a NIP-51 list (kind 10000), with the people hidden inside the encrypted content

package com.mochyy.mochymusic.social

import com.mochyy.mochymusic.p2p.crypto.Nip44
import com.mochyy.mochymusic.p2p.crypto.hexToBytes
import com.mochyy.mochymusic.p2p.crypto.isHex64
import com.mochyy.mochymusic.p2p.nostr.Kinds
import com.mochyy.mochymusic.p2p.nostr.NostrEvent
import com.mochyy.mochymusic.p2p.nostr.NostrKeys
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive

/**
 * Nobody can see who I muted or blocked: the `p` entries are encrypted with NIP-44 to my own key and the
 * event itself carries no tags. Other Nostr apps read a muted entry as a mute; a blocked one carries a
 * third value ([BLOCK_MARK]) that only Dezzy looks at.
 */
object MuteList {
    const val BLOCK_MARK = "dezzy_block"

    data class Entries(val muted: Set<String> = emptySet(), val blocked: Set<String> = emptySet())

    private fun selfKey(keys: NostrKeys): ByteArray = Nip44.conversationKey(keys.privateKey, keys.publicKey.hexToBytes())

    /** The signed kind 10000 event. A blocked person is never also listed as merely muted. */
    fun build(keys: NostrKeys, entries: Entries, createdAt: Long = NostrEvent.now()): NostrEvent {
        val blocked = entries.blocked.filter { it.isHex64() }.sorted()
        val muted = entries.muted.filter { it.isHex64() && it !in entries.blocked }.sorted()
        val tags = JsonArray(
            muted.map { JsonArray(listOf(JsonPrimitive("p"), JsonPrimitive(it))) } +
                blocked.map { JsonArray(listOf(JsonPrimitive("p"), JsonPrimitive(it), JsonPrimitive(BLOCK_MARK))) },
        )
        val content = Nip44.encrypt(tags.toString(), selfKey(keys))
        return NostrEvent.sign(keys, Kinds.MUTE_LIST, emptyList(), content, createdAt)
    }

    /** Opens my own kind 10000 event; null if it is not mine, not that kind, or cannot be decrypted. */
    fun parse(event: NostrEvent, keys: NostrKeys): Entries? {
        if (event.kind != Kinds.MUTE_LIST || event.pubkey != keys.publicKey) return null
        return runCatching {
            val muted = LinkedHashSet<String>()
            val blocked = LinkedHashSet<String>()
            if (event.content.isNotBlank()) {
                val items = NostrEvent.json.parseToJsonElement(Nip44.decrypt(event.content, selfKey(keys))).jsonArray
                for (item in items) {
                    val tag = item.jsonArray.map { it.jsonPrimitive.content }
                    if (tag.size < 2 || tag[0] != "p" || !tag[1].isHex64()) continue
                    if (tag.getOrNull(2) == BLOCK_MARK) blocked += tag[1] else muted += tag[1]
                }
            }
            Entries(muted = muted - blocked, blocked = blocked)
        }.getOrNull()
    }
}
