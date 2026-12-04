// Adapted from Flow by A-EDev (https://github.com/Flow-Tube/Flow), GPL-3.0
package com.mochyy.mochymusic.video.player.cache

import android.content.Context
import androidx.media3.datasource.cache.SimpleCache

object SharedPlayerCacheProvider {
    fun getOrCreate(context: Context, maxCacheSizeBytes: Long = 0L): SimpleCache? = null
    fun getExisting(): SimpleCache? = null
    fun existing(): SimpleCache? = null
}

fun googleVideoStreamKey(url: String): String? = url
fun googleVideoStreamKey(videoId: String, itag: Int, lmt: Long? = null, xtags: String? = null): String =
    "$videoId:$itag:${lmt ?: 0}:${xtags.orEmpty()}"
