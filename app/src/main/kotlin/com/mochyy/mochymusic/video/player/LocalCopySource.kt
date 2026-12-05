// Adapted from Flow by A-EDev (https://github.com/Flow-Tube/Flow), GPL-3.0
package com.mochyy.mochymusic.video.player

/** Finished downloads, so a queue that advances onto one plays the file instead of streaming it. */
fun interface LocalCopySource {
    /** Path of a finished, still-present download of [videoId], or null. */
    suspend fun localCopyPath(videoId: String): String?
}
