// IceBuffer.kt: ICE candidates arrive by trickle, often before the phone is ready for them. Two waiting rooms:
//  - EarlyIceBuffer: one for the whole app, by public key. Holds candidates that come before the PeerConnection exists
//    (while the phone is still ringing, or even before the offer was read).
//  - SessionIceBuffer: one per call. Holds candidates that come before setRemoteDescription, then lets them all through.
// Both are capped so a stranger cannot fill the memory. Pure Kotlin (unit tested).

package com.mochyy.mochymusic.calls

class EarlyIceBuffer(private val maxPeers: Int = 16, private val maxPerPeer: Int = 64) {
    private class Entry(val callId: String, val candidate: IceCandidateData)

    private val byPeer = LinkedHashMap<String, MutableList<Entry>>()

    @Synchronized
    fun add(peer: String, callId: String, candidate: IceCandidateData) {
        if (peer !in byPeer && byPeer.size >= maxPeers) byPeer.remove(byPeer.keys.first())
        val list = byPeer.getOrPut(peer) { mutableListOf() }
        if (list.size >= maxPerPeer) list.removeAt(0)
        list.add(Entry(callId, candidate))
    }

    /** Hands over what [peer] sent for [callId] (oldest first) and forgets everything held for that person. */
    @Synchronized
    fun take(peer: String, callId: String): List<IceCandidateData> =
        byPeer.remove(peer).orEmpty().filter { it.callId == callId }.map { it.candidate }

    @Synchronized
    fun clear(peer: String) {
        byPeer.remove(peer)
    }

    @Synchronized
    fun clear() = byPeer.clear()

    @Synchronized
    fun size(peer: String): Int = byPeer[peer]?.size ?: 0
}

class SessionIceBuffer(private val max: Int = 128) {
    private var remoteReady = false
    private val waiting = mutableListOf<IceCandidateData>()

    /** The candidate to apply right now, or null when it was kept to wait for the remote description. */
    @Synchronized
    fun offer(candidate: IceCandidateData): IceCandidateData? {
        if (remoteReady) return candidate
        if (waiting.size >= max) waiting.removeAt(0)
        waiting.add(candidate)
        return null
    }

    /** The remote description is set: everything kept comes out (oldest first) and later ones pass straight through. */
    @Synchronized
    fun remoteDescriptionSet(): List<IceCandidateData> {
        remoteReady = true
        val out = waiting.toList()
        waiting.clear()
        return out
    }

    @Synchronized
    fun pending(): Int = waiting.size
}
