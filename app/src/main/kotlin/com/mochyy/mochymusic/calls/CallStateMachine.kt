// CallStateMachine.kt: the states of a call and what each message or tap does to them. Pure Kotlin (unit tested):
// it never touches WebRTC, the network or the screen. It answers "what should happen now" as a list of effects,
// and CallManager does them.

package com.mochyy.mochymusic.calls

enum class CallState { IDLE, CALLING, INCOMING, CONNECTING, CONNECTED, ENDED }

/** Who may make this phone ring. */
enum class WhoCanCall { FRIENDS, NOBODY }

enum class CallEnd {
    LOCAL_HANGUP,
    REMOTE_HANGUP,
    DECLINED_BY_ME,
    DECLINED_BY_PEER,
    BUSY,
    NO_ANSWER,
    MISSED,
    ANSWERED_ELSEWHERE,
    DECLINED_ELSEWHERE,
    FAILED,
}

enum class CallQuality { GOOD, FAIR, POOR }

object CallRules {
    /** The draft says 20 s; the pull request asks for 60 because phone clocks are often off. */
    const val MAX_AGE_SECONDS = 60L
    const val RING_TIMEOUT_MS = 60_000L
    /** "Terminada" stays this long on screen before the call goes back to inactive. */
    const val ENDED_SHOWN_MS = 2_000L

    fun isFresh(createdAtSeconds: Long, nowSeconds: Long): Boolean = nowSeconds - createdAtSeconds <= MAX_AGE_SECONDS

    /** "Hide my IP" only makes sense with a TURN server: it is the only way to reach the other phone without showing it. */
    fun canHideIp(turnCount: Int): Boolean = turnCount > 0

    fun hideIpEffective(wanted: Boolean, turnCount: Int): Boolean = wanted && canHideIp(turnCount)

    /** Round trip in milliseconds and the share of packets lost (0 to 100); null when it is not known yet. */
    fun quality(rttMs: Double?, lossPercent: Double?): CallQuality {
        val rtt = rttMs ?: 0.0
        val loss = lossPercent ?: 0.0
        return when {
            rtt > 400 || loss > 10 -> CallQuality.POOR
            rtt > 200 || loss > 3 -> CallQuality.FAIR
            else -> CallQuality.GOOD
        }
    }
}

/** What the person allowed, read when a call arrives. */
data class CallPolicy(val friends: Set<String>, val blocked: Set<String>, val who: WhoCanCall) {
    /** Only friends (following each other) ring, never someone blocked; everyone else is ignored without a sound. */
    fun mayRing(peer: String): Boolean = who == WhoCanCall.FRIENDS && peer in friends && peer !in blocked
}

data class CallInfo(
    val callId: String,
    val peer: String,
    val outgoing: Boolean,
    /** The SDP of the offer, kept while the phone rings. */
    val offerSdp: String?,
    val startedAt: Long,
    val connectedAt: Long? = null,
    /** True while this is a video call (as the offer said; "Answer with voice only" turns it false). */
    val video: Boolean = false,
)

sealed interface CallEffect {
    data class Ring(val info: CallInfo) : CallEffect
    data class SendBusy(val peer: String, val callId: String) : CallEffect
    data class ApplyAnswer(val sdp: String) : CallEffect
    data class RemoteIce(val candidate: IceCandidateData) : CallEffect
    /** [rollback]: a new offer of mine was in flight and theirs wins (higher key), so mine is taken back before theirs is read. */
    data class Renegotiate(val sdp: String, val rollback: Boolean = false) : CallEffect
    /** I tapped Answer: build the connection from [offerSdp] and send the answer; [earlyIce] is what arrived while it rang. */
    data class StartAnswer(val info: CallInfo, val offerSdp: String, val earlyIce: List<IceCandidateData>) : CallEffect
    data class Ended(val info: CallInfo, val reason: CallEnd) : CallEffect
}

class CallMachine(
    private val me: String,
    private val policy: () -> CallPolicy,
    private val clockMs: () -> Long = { System.currentTimeMillis() },
) {
    var state: CallState = CallState.IDLE
        private set
    var info: CallInfo? = null
        private set

    /** Candidates that came before there was a connection to give them to (see [EarlyIceBuffer]). */
    val early = EarlyIceBuffer()

    private val seen = LinkedHashSet<String>()

    /** True while a 25055 offer of mine waits for its answer (see [beginRenegotiation]). */
    var offering: Boolean = false
        private set

    private fun firstTime(id: String): Boolean {
        if (!seen.add(id)) return false
        if (seen.size > SEEN_MAX) seen.remove(seen.first())
        return true
    }

    private fun matches(s: CallSignal): Boolean = info?.let { it.callId == s.callId && it.peer == s.from } == true

    private fun end(reason: CallEnd): List<CallEffect> {
        val current = info ?: return emptyList()
        state = CallState.ENDED
        offering = false
        early.clear(current.peer)
        return listOf(CallEffect.Ended(current, reason))
    }

    /** A message arrived (already opened and signature-checked). */
    fun onSignal(s: CallSignal): List<CallEffect> {
        if (!CallRules.isFresh(s.createdAt, clockMs() / 1000)) return emptyList()
        if (!firstTime(s.eventId)) return emptyList()
        if (state == CallState.ENDED) reset()
        // my own copy has me as the sender and the caller as the target (it was wrapped for my own key)
        if (s.from == me) return onOwnCopy(s)
        if (s.to != me) return emptyList()
        return when (s.kind) {
            CallKinds.OFFER -> onOffer(s)
            CallKinds.ANSWER -> when {
                matches(s) && state == CallState.CALLING -> {
                    state = CallState.CONNECTING
                    listOf(CallEffect.ApplyAnswer(s.content))
                }
                matches(s) && (state == CallState.CONNECTING || state == CallState.CONNECTED) -> {
                    offering = false
                    listOf(CallEffect.ApplyAnswer(s.content))
                }
                else -> emptyList()
            }
            CallKinds.RENEGOTIATE -> when {
                // only the other person of this call may renegotiate it
                !matches(s) || (state != CallState.CONNECTING && state != CallState.CONNECTED) -> emptyList()
                // both sent a new offer at once: the higher public key wins (hex of the same length compares like a number)
                offering && me > s.from -> emptyList()
                offering -> {
                    offering = false
                    listOf(CallEffect.Renegotiate(s.content, rollback = true))
                }
                else -> listOf(CallEffect.Renegotiate(s.content))
            }
            CallKinds.ICE -> onIce(s)
            CallKinds.HANGUP -> when {
                !matches(s) -> emptyList()
                state == CallState.INCOMING -> end(CallEnd.MISSED)
                state == CallState.IDLE -> emptyList()
                else -> end(CallEnd.REMOTE_HANGUP)
            }
            CallKinds.REJECT ->
                if (matches(s) && state == CallState.CALLING) end(if (s.isBusy) CallEnd.BUSY else CallEnd.DECLINED_BY_PEER) else emptyList()
            else -> emptyList()
        }
    }

    /** My own copy of an answer or a rejection (sent by another phone of mine): only counts while this one rings and the call is the same. */
    private fun onOwnCopy(s: CallSignal): List<CallEffect> {
        val current = info ?: return emptyList()
        if (state != CallState.INCOMING || current.callId != s.callId) return emptyList()
        return when (s.kind) {
            CallKinds.ANSWER -> end(CallEnd.ANSWERED_ELSEWHERE)
            CallKinds.REJECT -> end(CallEnd.DECLINED_ELSEWHERE)
            else -> emptyList()
        }
    }

    private fun onOffer(s: CallSignal): List<CallEffect> {
        if (!policy().mayRing(s.from)) return emptyList()
        if (state != CallState.IDLE) {
            return if (info?.callId == s.callId) emptyList() else listOf(CallEffect.SendBusy(s.from, s.callId))
        }
        val call = CallInfo(s.callId, s.from, outgoing = false, offerSdp = s.content, startedAt = clockMs(), video = s.isVideo)
        info = call
        state = CallState.INCOMING
        return listOf(CallEffect.Ring(call))
    }

    private fun onIce(s: CallSignal): List<CallEffect> {
        val candidate = s.ice() ?: return emptyList()
        return when {
            matches(s) && state == CallState.INCOMING -> {
                early.add(s.from, s.callId, candidate)
                emptyList()
            }
            matches(s) && (state == CallState.CALLING || state == CallState.CONNECTING || state == CallState.CONNECTED) ->
                listOf(CallEffect.RemoteIce(candidate))
            // before the offer was read, or for a call that is not this one: kept only for people who may call
            policy().mayRing(s.from) -> {
                early.add(s.from, s.callId, candidate)
                emptyList()
            }
            else -> emptyList()
        }
    }

    // ───────────────────────────── What I do ─────────────────────────────

    /** I start a call. False when another one is going on. */
    fun startOutgoing(peer: String, callId: String, video: Boolean = false): Boolean {
        if (state == CallState.ENDED) reset()
        if (state != CallState.IDLE) return false
        info = CallInfo(callId, peer, outgoing = true, offerSdp = null, startedAt = clockMs(), video = video)
        state = CallState.CALLING
        return true
    }

    /** I tapped Answer. With [withVideo] false ("Answer with voice only") a video call becomes a voice call. */
    fun accept(withVideo: Boolean = true): List<CallEffect> {
        val current = info ?: return emptyList()
        val sdp = current.offerSdp
        if (state != CallState.INCOMING || sdp == null) return emptyList()
        state = CallState.CONNECTING
        val call = current.copy(video = current.video && withVideo)
        info = call
        return listOf(CallEffect.StartAnswer(call, sdp, early.take(current.peer, current.callId)))
    }

    /** I am about to send a 25055 offer. False when the call is not up or one of mine still waits for its answer. */
    fun beginRenegotiation(): Boolean {
        if (offering || (state != CallState.CONNECTING && state != CallState.CONNECTED)) return false
        offering = true
        return true
    }

    /** My 25055 offer could not be made or sent. */
    fun cancelRenegotiation() {
        offering = false
    }

    /** The call is, or stopped being, a video call (video added in the middle, or the other side took only the voice). */
    fun setVideo(on: Boolean) {
        info = info?.copy(video = on)
    }

    /** I tapped Decline. */
    fun decline(): List<CallEffect> = if (state == CallState.INCOMING) end(CallEnd.DECLINED_BY_ME) else emptyList()

    /** I hung up (or cancelled before they answered). */
    fun hangUp(): List<CallEffect> = when (state) {
        CallState.CALLING, CallState.CONNECTING, CallState.CONNECTED -> end(CallEnd.LOCAL_HANGUP)
        else -> emptyList()
    }

    fun onConnected() {
        val current = info ?: return
        if (state == CallState.CONNECTING) {
            state = CallState.CONNECTED
            info = current.copy(connectedAt = clockMs())
        }
    }

    fun onFailed(): List<CallEffect> =
        if (state == CallState.CALLING || state == CallState.CONNECTING || state == CallState.CONNECTED) end(CallEnd.FAILED) else emptyList()

    /** Call now and then: ends a call nobody answered after 60 seconds. */
    fun tick(): List<CallEffect> {
        val current = info ?: return emptyList()
        if (clockMs() - current.startedAt < CallRules.RING_TIMEOUT_MS) return emptyList()
        return when (state) {
            CallState.CALLING -> end(CallEnd.NO_ANSWER)
            CallState.INCOMING -> end(CallEnd.MISSED)
            else -> emptyList()
        }
    }

    /** After "Terminada" was shown: back to inactive. */
    fun reset() {
        state = CallState.IDLE
        info = null
        offering = false
    }

    private companion object {
        const val SEEN_MAX = 500
    }
}
