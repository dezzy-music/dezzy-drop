// Adapted from Seal Plus (github.com/MaheshTechnicals/Sealplus), GPL-3.0: ThumbnailUtil.kt.
// Finds the biggest picture of a video. YouTube's largest one does not exist for every video, so it is checked first.
package com.mochyy.mochymusic.downloader.seal

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URI

object SealThumbnails {
    /** Below this size YouTube is sending its grey "no picture" image. */
    private const val MIN_BYTES = 2000

    private val youtube = Regex(
        """(?:youtube(?:-nocookie)?\.com/(?:watch\?(?:.*&)?v=|shorts/|embed/|v/|live/)|youtu\.be/)([\w-]{6,})""",
        RegexOption.IGNORE_CASE,
    )

    fun youtubeId(url: String): String? = youtube.find(url.trim())?.groupValues?.getOrNull(1)

    suspend fun best(youtubeId: String?, fallback: String?): String? {
        if (youtubeId == null) return fallback?.takeIf { it.isNotBlank() }
        val largest = "https://i.ytimg.com/vi/$youtubeId/maxresdefault.jpg"
        return when {
            exists(largest) -> largest
            !fallback.isNullOrBlank() -> fallback
            else -> "https://i.ytimg.com/vi/$youtubeId/hqdefault.jpg"
        }
    }

    private suspend fun exists(url: String): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val connection = URI(url).toURL().openConnection() as HttpURLConnection
            connection.requestMethod = "HEAD"
            connection.connectTimeout = 10_000
            connection.readTimeout = 10_000
            try {
                val size = connection.contentLength
                connection.responseCode == 200 && (size < 0 || size > MIN_BYTES)
            } finally {
                connection.disconnect()
            }
        }.getOrDefault(false)
    }
}
