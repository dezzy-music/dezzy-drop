// CallJuntos.kt: "Listen together in the call". The pure part (no Android, no WebRTC): the messages that go over the call's
// data channel, who is host and who follows, where the music should be, and the volume ducking. Nothing here logs anything.

package com.mochyy.mochymusic.calls

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlin.math.abs

/** The song that is shared, as the screens show it. */
data class JuntosTrack(val videoId: String, val title: String, val artist: String, val cover: String?)

/** Whether the other phone opened the data channel (only Dezzy does): [CHECKING] for the first seconds, then [READY] or [UNAVAILABLE]. */
enum class JuntosChannel { CHECKING, READY, UNAVAILABLE }

/** [WAITING]: I switched it on and the other person has not answered. [INVITED]: they switched it on and I have not answered. */
enum class JuntosPhase { OFF, WAITING, INVITED, HOST, GUEST }

/** What the call screens need to know about listening together. */
data class JuntosUi(
    val channel: JuntosChannel = JuntosChannel.CHECKING,
    val phase: JuntosPhase = JuntosPhase.OFF,
    val track: JuntosTrack? = null,
    val playing: Boolean = false,
    /** True once, right after switching on, when no headphones are connected. The screen shows the tip and calls juntosHintShown(). */
    val headsetHint: Boolean = false,
) {
    val active: Boolean get() = phase == JuntosPhase.HOST || phase == JuntosPhase.GUEST
}

sealed interface JuntosMessage {
    data class Hello(val caps: List<String>) : JuntosMessage
    /** "I want to listen together and I am the host". */
    data class Start(val host: String) : JuntosMessage
    /** The invited person said yes. */
    data object Accept : JuntosMessage
    data class State(
        val videoId: String,
        val title: String,
        val artist: String,
        val cover: String?,
        val playing: Boolean,
        val positionMs: Long,
        /** The sender's wall clock when [positionMs] was read. */
        val sentAt: Long,
        val seq: Long,
    ) : JuntosMessage
    /** A guest asks the host for "play", "pause" or "next". */
    data class Request(val action: String) : JuntosMessage
    data object Stop : JuntosMessage
}

object JuntosCodec {
    const val VERSION = 1
    const val MAX_BYTES = 4096
    const val CAP_JUNTOS = "juntos"
    val ACTIONS = setOf("play", "pause", "next")
    private val ID = Regex("[A-Za-z0-9_-]{1,32}")
    private val json = Json

    fun encode(m: JuntosMessage): String = buildJsonObject {
        put("v", VERSION)
        when (m) {
            is JuntosMessage.Hello -> { put("t", "hello"); putJsonArray("caps") { m.caps.forEach { add(JsonPrimitive(it)) } } }
            is JuntosMessage.Start -> { put("t", "start"); put("host", m.host) }
            JuntosMessage.Accept -> put("t", "accept")
            is JuntosMessage.State -> {
                put("t", "state")
                put("videoId", m.videoId)
                put("title", m.title.take(200))
                put("artist", m.artist.take(200))
                m.cover?.takeIf { it.length <= 500 }?.let { put("cover", it) }
                put("playing", m.playing)
                put("positionMs", m.positionMs)
                put("sentAt", m.sentAt)
                put("seq", m.seq)
            }
            is JuntosMessage.Request -> { put("t", "req"); put("a", m.action) }
            JuntosMessage.Stop -> put("t", "stop")
        }
    }.toString()

    /** Null for anything that is not a well formed message of version 1, or that is bigger than 4 KB. */
    fun decode(raw: String): JuntosMessage? {
        if (raw.length > MAX_BYTES || raw.toByteArray(Charsets.UTF_8).size > MAX_BYTES) return null
        val o = runCatching { json.parseToJsonElement(raw) as? JsonObject }.getOrNull() ?: return null
        if (o.long("v") != VERSION.toLong()) return null
        return when (o.str("t")) {
            "hello" -> JuntosMessage.Hello((o["caps"] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.content }.orEmpty())
            "start" -> JuntosMessage.Start(o.str("host")?.takeIf { it.isNotBlank() } ?: return null)
            "accept" -> JuntosMessage.Accept
            "stop" -> JuntosMessage.Stop
            "req" -> JuntosMessage.Request(o.str("a")?.takeIf { it in ACTIONS } ?: return null)
            "state" -> {
                val id = o.str("videoId")?.takeIf { ID.matches(it) } ?: return null
                val position = o.long("positionMs")?.takeIf { it >= 0 } ?: return null
                JuntosMessage.State(
                    videoId = id,
                    title = o.str("title").orEmpty().take(200),
                    artist = o.str("artist").orEmpty().take(200),
                    cover = o.str("cover")?.takeIf { it.startsWith("https://") && it.length <= 500 },
                    playing = o.bool("playing") ?: return null,
                    positionMs = position,
                    sentAt = o.long("sentAt") ?: return null,
                    seq = o.long("seq")?.takeIf { it >= 0 } ?: return null,
                )
            }
            else -> null
        }
    }

    private fun JsonObject.str(k: String): String? = (this[k] as? JsonPrimitive)?.takeIf { it.isString }?.content
    private fun JsonObject.long(k: String): Long? = (this[k] as? JsonPrimitive)?.takeIf { !it.isString }?.longOrNull
    private fun JsonObject.bool(k: String): Boolean? = (this[k] as? JsonPrimitive)?.takeIf { !it.isString }?.booleanOrNull
}

sealed interface JuntosEffect {
    data class Send(val message: JuntosMessage) : JuntosEffect
    /** The guest must follow this state of the host. */
    data class Follow(val state: JuntosMessage.State) : JuntosEffect
    /** The host must apply a guest's request. */
    data class Apply(val action: String) : JuntosEffect
}

/**
 * Who is host and who follows. Pure: it only says what to send and what to do, the controller does it.
 * If both switch it on at the same moment, the higher public key is the host.
 */
class JuntosCore(private val me: String, private val peer: String) {
    var phase: JuntosPhase = JuntosPhase.OFF
        private set
    var peerHasJuntos: Boolean = false
        private set
    private var lastSeq = -1L

    fun turnOn(): List<JuntosEffect> = when (phase) {
        JuntosPhase.OFF -> {
            phase = JuntosPhase.WAITING
            listOf(JuntosEffect.Send(JuntosMessage.Start(me)))
        }
        JuntosPhase.INVITED -> accept()
        else -> emptyList()
    }

    fun accept(): List<JuntosEffect> {
        if (phase != JuntosPhase.INVITED) return emptyList()
        phase = JuntosPhase.GUEST
        lastSeq = -1L
        return listOf(JuntosEffect.Send(JuntosMessage.Accept))
    }

    /** "Not now": the host is told with a stop. */
    fun decline(): List<JuntosEffect> = if (phase == JuntosPhase.INVITED) turnOff() else emptyList()

    fun turnOff(): List<JuntosEffect> {
        if (phase == JuntosPhase.OFF) return emptyList()
        phase = JuntosPhase.OFF
        return listOf(JuntosEffect.Send(JuntosMessage.Stop))
    }

    /** A guest's play, pause or next: only a message, the guest's player does not change until the host's state comes. */
    fun request(action: String): List<JuntosEffect> =
        if (phase == JuntosPhase.GUEST && action in JuntosCodec.ACTIONS) listOf(JuntosEffect.Send(JuntosMessage.Request(action))) else emptyList()

    fun onMessage(m: JuntosMessage): List<JuntosEffect> = when (m) {
        is JuntosMessage.Hello -> {
            peerHasJuntos = JuntosCodec.CAP_JUNTOS in m.caps
            emptyList()
        }
        is JuntosMessage.Start -> onStart(m)
        JuntosMessage.Accept -> {
            if (phase == JuntosPhase.WAITING) phase = JuntosPhase.HOST
            emptyList()
        }
        JuntosMessage.Stop -> {
            phase = JuntosPhase.OFF
            emptyList()
        }
        is JuntosMessage.State ->
            if (phase == JuntosPhase.GUEST && m.seq > lastSeq) {
                lastSeq = m.seq
                listOf(JuntosEffect.Follow(m))
            } else emptyList()
        is JuntosMessage.Request -> if (phase == JuntosPhase.HOST) listOf(JuntosEffect.Apply(m.action)) else emptyList()
    }

    private fun onStart(m: JuntosMessage.Start): List<JuntosEffect> {
        if (m.host != peer) return emptyList()
        return when (phase) {
            JuntosPhase.OFF -> {
                phase = JuntosPhase.INVITED
                emptyList()
            }
            JuntosPhase.WAITING ->
                // both switched it on: the higher key hosts, the other one follows without asking again
                if (peer > me) {
                    phase = JuntosPhase.GUEST
                    lastSeq = -1L
                    listOf(JuntosEffect.Send(JuntosMessage.Accept))
                } else emptyList()
            else -> emptyList()
        }
    }
}

object JuntosSync {
    const val DRIFT_MS = 1_500L
    const val MAX_LATENCY_MS = 5_000L
    const val DUCK_VOLUME = 0.35f

    /** How old a position is when it arrives: half the round trip when it is known, otherwise now minus the sender's clock. */
    fun latencyMs(nowWall: Long, sentAt: Long, rttMs: Double?): Long =
        if (rttMs != null && rttMs >= 0) (rttMs / 2).toLong().coerceAtMost(MAX_LATENCY_MS)
        else (nowWall - sentAt).coerceIn(0L, MAX_LATENCY_MS)

    /** Where the song should be now, [ageMs] after the host read [JuntosMessage.State.positionMs]. A paused song does not move. */
    fun targetPosition(state: JuntosMessage.State, ageMs: Long): Long =
        if (state.playing) state.positionMs + ageMs.coerceAtLeast(0L) else state.positionMs

    /** The guest only jumps when it is further away than 1.5 seconds. */
    fun needsSeek(currentMs: Long, targetMs: Long): Boolean = abs(currentMs - targetMs) > DRIFT_MS
}

/** The player volume while listening together: lowered so the voices are heard, and given back as it was. */
class JuntosVolume(private val duckTo: Float = JuntosSync.DUCK_VOLUME) {
    private var saved: Float? = null

    /** The volume to set now. The first call keeps [current] to give back later. */
    fun duck(current: Float): Float {
        if (saved == null) saved = current
        return duckTo
    }

    /** The volume to set again, once; null when nothing was lowered. */
    fun restore(): Float? = saved.also { saved = null }
}
