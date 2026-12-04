// Adapted from Flow by A-EDev (https://github.com/Flow-Tube/Flow), GPL-3.0
package com.mochyy.mochymusic.video.player.audio

object LoudnessGain {
    fun fromDb(db: Float?): Float = 1f
    fun trackAbsoluteLoudnessLkfs(loudnessDb: Float?): Float? = loudnessDb
    fun gainDb(audioConfig: Any?, loudnessDb: Double?, trackAbsoluteLoudnessLkfs: Double?): Float? = loudnessDb?.toFloat()
}
