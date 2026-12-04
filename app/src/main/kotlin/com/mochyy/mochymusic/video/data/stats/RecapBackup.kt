// Adapted from Flow by A-EDev (https://github.com/Flow-Tube/Flow), GPL-3.0
package com.mochyy.mochymusic.video.data.stats

import kotlinx.serialization.Serializable

@Serializable
internal data class RecapBackup(
    val version: Int = VERSION,
    val video: VideoStatsSnapshot? = null,
    val music: String? = null,
) {
    fun encode(): ByteArray = LedgerJson.encodeToString(serializer(), this).encodeToByteArray()

    companion object {
        const val VERSION = 1

        fun decode(bytes: ByteArray): RecapBackup? =
            runCatching { LedgerJson.decodeFromString(serializer(), bytes.decodeToString()) }.getOrNull()
    }
}
