// ComputerRenderer.kt

package com.mochyy.mochymusic.cast

import com.mochyy.mochymusic.connect.DezzyConnect
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import java.io.IOException

/**
 * Dezzy on a computer as a receiver. Everything goes inside the encrypted Dezzy Connect channel
 * (`media.load`, `media.play`, `media.pause`, `media.seek`, `media.stop` out, `media.state` back);
 * the file itself is read by the computer from [CastMediaProxy] over the home network.
 */
class ComputerRenderer(
    val deviceId: String,
    val formats: Set<String>,
) : RemoteRenderer {
    private val _state = MutableStateFlow(RemoteState())
    override val state: StateFlow<RemoteState> = _state.asStateFlow()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var listener: Job? = null
    @Volatile private var wireLoadId = 0L
    @Volatile private var reportedAt = 0L

    /** the address the computer is reached at (where the bridge also answers, and only there) */
    val host: String get() = DezzyConnect.peerHost(deviceId).orEmpty()

    override suspend fun connect() {
        val error = DezzyConnect.open(deviceId)
        if (error != null) throw IOException("computer unreachable")
        listener?.cancel()
        listener = scope.launch {
            DezzyConnect.messages.collect { incoming ->
                if (incoming.from != deviceId || (incoming.msg["t"] as? JsonPrimitive)?.contentOrNull != "media.state") return@collect
                onState(incoming.msg)
            }
        }
        scope.launch {
            // the link dropped for good (the computer closed it or went away)
            DezzyConnect.peers.collect { peers ->
                if (peers.none { it.id == deviceId } && wireLoadId != 0L) _state.update { it.copy(lost = true) }
            }
        }
    }

    private fun onState(msg: JsonObject) {
        val id = (msg["loadId"] as? JsonPrimitive)?.longOrNull
        if (!ComputerCast.isCurrentLoad(id, wireLoadId)) return
        val word = (msg["state"] as? JsonPrimitive)?.contentOrNull ?: return
        val pos = (msg["posMs"] as? JsonPrimitive)?.longOrNull
        val dur = (msg["durMs"] as? JsonPrimitive)?.longOrNull
        reportedAt = System.currentTimeMillis()
        _state.update { ComputerCast.applyState(it, word, pos, dur).copy(loadId = it.loadId) }
    }

    override suspend fun load(media: RemoteMedia, startMs: Long) {
        // goes up with every load, even after the app restarts: the computer drops any number that is not newer
        wireLoadId = maxOf(System.currentTimeMillis(), wireLoadId + 1)
        _state.value = RemoteState(buffering = true, loadId = media.loadId, positionMs = startMs, durationMs = media.durationMs)
        reportedAt = System.currentTimeMillis()
        DezzyConnect.send(
            buildJsonObject {
                put("t", "media.load")
                put("loadId", wireLoadId)
                put("url", media.url)
                put("mime", media.mimeType)
                put("title", media.title)
                put("startMs", startMs)
                put(
                    "subtitles",
                    buildJsonArray {
                        media.subtitles.forEach { s ->
                            add(buildJsonObject { put("lang", s.language); put("url", s.url) })
                        }
                    },
                )
            },
            to = deviceId,
        )
    }

    private fun command(t: String, ms: Long? = null) {
        if (wireLoadId == 0L) return
        DezzyConnect.send(
            buildJsonObject {
                put("t", t)
                put("loadId", wireLoadId)
                if (ms != null) put("ms", ms)
            },
            to = deviceId,
        )
    }

    override suspend fun play() {
        command("media.play")
        _state.update { it.copy(playing = true) }
    }

    override suspend fun pause() {
        command("media.pause")
        _state.update { it.copy(playing = false) }
    }

    override suspend fun seek(positionMs: Long) {
        command("media.seek", positionMs.coerceAtLeast(0L))
        reportedAt = System.currentTimeMillis()
        _state.update { it.copy(positionMs = positionMs) }
    }

    // the computer keeps its own volume
    override suspend fun setVolume(volume: Float) = Unit

    override fun positionNow(): Long {
        val s = _state.value
        if (!s.playing) return s.positionMs
        val elapsed = (System.currentTimeMillis() - reportedAt).coerceAtLeast(0L)
        return (s.positionMs + elapsed).let { if (s.durationMs > 0L) it.coerceAtMost(s.durationMs) else it }
    }

    override suspend fun close(stopPlayback: Boolean) {
        // a closed video or a dropped link: stopping now could stop what the person started there
        if (stopPlayback && !_state.value.lost) command("media.stop")
        listener?.cancel()
        scope.cancel()
    }
}
