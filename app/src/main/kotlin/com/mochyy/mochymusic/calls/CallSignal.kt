// CallSignal.kt: the messages two phones send each other to set up a voice call (NIP-AC draft, nostr-protocol/nips#2301).
// Pure Kotlin on purpose: no Android in here, so it is unit tested. Nothing here is ever logged (SDP and ICE show IP addresses).

package com.mochyy.mochymusic.calls

import com.mochyy.mochymusic.p2p.nostr.NostrEvent
import com.mochyy.mochymusic.p2p.nostr.NostrKeys
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/** The inner event kinds of a call. */
object CallKinds {
    const val OFFER = 25050
    const val ANSWER = 25051
    const val ICE = 25052
    const val HANGUP = 25053
    const val REJECT = 25054
    const val RENEGOTIATE = 25055

    val all = setOf(OFFER, ANSWER, ICE, HANGUP, REJECT, RENEGOTIATE)

    /** What the `alt` tag says for each kind. */
    fun alt(kind: Int): String = when (kind) {
        OFFER -> "WebRTC call offer"
        ANSWER, RENEGOTIATE -> "WebRTC call answer"
        ICE -> "WebRTC ICE candidate"
        HANGUP -> "WebRTC call hangup"
        else -> "WebRTC call rejection"
    }
}

/** One ICE candidate as it travels in a 25052 event: `{"candidate","sdpMid","sdpMLineIndex"}`. */
data class IceCandidateData(val candidate: String, val sdpMid: String?, val sdpMLineIndex: Int) {
    /** "host", "srflx" (seen through STUN), "prflx" or "relay" (through TURN), read from the candidate line; null when it has none. */
    val type: String? get() = Regex(" typ ([a-z]+)").find(candidate)?.groupValues?.get(1)

    fun toJson(): String = buildJsonObject {
        put("candidate", candidate)
        put("sdpMid", sdpMid)
        put("sdpMLineIndex", sdpMLineIndex)
    }.toString()

    companion object {
        fun fromJson(text: String): IceCandidateData? = runCatching {
            val o = Json.parseToJsonElement(text).jsonObject
            val candidate = o["candidate"]?.jsonPrimitive?.contentOrNull ?: return null
            IceCandidateData(
                candidate = candidate,
                sdpMid = o["sdpMid"]?.takeIf { it is JsonPrimitive }?.jsonPrimitive?.contentOrNull,
                sdpMLineIndex = o["sdpMLineIndex"]?.jsonPrimitive?.intOrNull ?: 0,
            )
        }.getOrNull()
    }
}

/** A call message that was opened and checked: [from] signed it, [to] is who it was for. */
data class CallSignal(
    val kind: Int,
    val callId: String,
    val from: String,
    val to: String,
    val content: String,
    val createdAt: Long,
    /** The id of the inner event (to ignore repeats). */
    val eventId: String,
    /** "voice" or "video" on an offer, null on everything else. */
    val callType: String?,
) {
    val isVideo: Boolean get() = callType == VIDEO

    val isBusy: Boolean get() = kind == CallKinds.REJECT && content == BUSY

    fun ice(): IceCandidateData? = if (kind == CallKinds.ICE) IceCandidateData.fromJson(content) else null

    companion object {
        const val BUSY = "busy"
        const val VOICE = "voice"
        const val VIDEO = "video"
    }
}

object CallCodec {
    private val uuid = Regex("[0-9a-fA-F-]{8,64}")
    private val hex64 = Regex("[0-9a-f]{64}")

    /** Builds and signs the inner event. [callType] ("voice" or "video") only goes on an offer, never on an answer. */
    fun build(
        keys: NostrKeys,
        kind: Int,
        to: String,
        callId: String,
        content: String,
        createdAt: Long = NostrEvent.now(),
        callType: String = CallSignal.VOICE,
    ): NostrEvent {
        val tags = buildList {
            add(listOf("p", to))
            add(listOf("call-id", callId))
            add(listOf("alt", CallKinds.alt(kind)))
            if (kind == CallKinds.OFFER) add(listOf("call-type", if (callType == CallSignal.VIDEO) CallSignal.VIDEO else CallSignal.VOICE))
        }
        return NostrEvent.sign(keys, kind, tags, content, createdAt)
    }

    /** Reads an inner event that was already verified. Null when it is not a call message or lacks its tags. */
    fun parse(event: NostrEvent): CallSignal? {
        if (event.kind !in CallKinds.all) return null
        val callId = event.tag("call-id")?.takeIf { uuid.matches(it) } ?: return null
        val to = event.tag("p")?.takeIf { hex64.matches(it) } ?: return null
        if (!hex64.matches(event.pubkey) || event.id.isEmpty()) return null
        val type = if (event.kind == CallKinds.OFFER) event.tag("call-type") else null
        // voice and video only: an offer for anything else is not ours to ring
        if (event.kind == CallKinds.OFFER && type != CallSignal.VOICE && type != CallSignal.VIDEO) return null
        return CallSignal(event.kind, callId, event.pubkey, to, event.content, event.createdAt, event.id, type)
    }
}
