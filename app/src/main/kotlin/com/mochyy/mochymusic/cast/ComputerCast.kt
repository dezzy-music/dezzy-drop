// ComputerCast.kt

package com.mochyy.mochymusic.cast

/**
 * Sending a file to Dezzy on a computer (`media:1` in Dezzy Connect). The pure rules live here:
 * whether the computer said it can take a file, which formats it listed, and the messages
 * (written in docs/protocol: design/protocolo/PROTOCOLO-DEZZY.md, section "media").
 */
object ComputerCast {
    const val CAP = "media:1"
    private const val FORMAT_PREFIX = "mf:"

    /** an old computer that never said `media:1` is not a destination for files */
    fun acceptsMedia(caps: List<String>): Boolean = CAP in caps

    /** what the computer opens by itself, from its `mf:` entries (h264, hevc, vp9, av1, aac, ac3, eac3, mkv, 4k, 60fps) */
    fun formats(caps: List<String>): Set<String> =
        caps.filter { it.startsWith(FORMAT_PREFIX) }.map { it.removePrefix(FORMAT_PREFIX) }.toSet()

    /** the table the film and video code reads, narrowed to what the computer listed */
    fun profile(formats: Set<String>): DeviceFormatProfile {
        val base = CastDeviceFormat.profileFor(CastDeviceKind.COMPUTER)
        return base.copy(
            maxWidth = if ("4k" in formats) 3840 else 1920,
            maxHeight = if ("4k" in formats) 2160 else 1080,
            maxFps = if ("60fps" in formats) 60.5 else 30.5,
            allowVp9Webm = "vp9" in formats,
            allowMkvDirect = "mkv" in formats,
            allowAc3 = "ac3" in formats,
            allowEac3 = "eac3" in formats,
        )
    }

    /** a state message only counts when it is about the load in course; an old one is dropped */
    fun isCurrentLoad(messageLoadId: Long?, currentLoadId: Long): Boolean =
        messageLoadId != null && currentLoadId != 0L && messageLoadId == currentLoadId

    /** the computer's state word to what the app understands */
    fun applyState(
        previous: RemoteState,
        state: String,
        positionMs: Long?,
        durationMs: Long?,
    ): RemoteState {
        val moved = previous.copy(
            positionMs = positionMs ?: previous.positionMs,
            durationMs = durationMs?.takeIf { it > 0L } ?: previous.durationMs,
            confirmed = true,
        )
        return when (state) {
            "loading" -> moved.copy(buffering = true, playing = false)
            "playing" -> moved.copy(playing = true, buffering = false)
            "paused" -> moved.copy(playing = false, buffering = false)
            "ended" -> moved.copy(playing = false, buffering = false, finished = true)
            "failed" -> moved.copy(playing = false, buffering = false, failed = true)
            // the person closed the video on the computer: the transmission ends, the phone keeps going
            "closed" -> moved.copy(playing = false, buffering = false, lost = true)
            else -> previous
        }
    }
}
