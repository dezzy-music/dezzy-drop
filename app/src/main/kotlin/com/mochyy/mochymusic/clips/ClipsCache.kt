// ClipsCache.kt: the temporary video cache for clips. Loops only allows personal, transient viewing, so videos
// live only here, in cacheDir, capped at 200 MB (oldest out first), and are never copied anywhere else.

package com.mochyy.mochymusic.clips

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.datasource.okhttp.OkHttpDataSource
import com.mochyy.mochymusic.clips.loops.LoopsHttp
import java.io.File

@OptIn(UnstableApi::class)
object ClipsCache {
    private const val Folder = "loops_clips"
    private const val MaxBytes = 200L * 1024 * 1024

    @Volatile private var cache: SimpleCache? = null

    private fun get(context: Context): SimpleCache =
        cache ?: synchronized(this) {
            cache ?: SimpleCache(
                File(context.applicationContext.cacheDir, Folder),
                LeastRecentlyUsedCacheEvictor(MaxBytes),
                StandaloneDatabaseProvider(context.applicationContext),
            ).also { cache = it }
        }

    /** streams from Loops and keeps what it played in the temporary cache */
    fun dataSourceFactory(context: Context): DataSource.Factory =
        CacheDataSource.Factory()
            .setCache(get(context))
            .setUpstreamDataSourceFactory(OkHttpDataSource.Factory(LoopsHttp.client))
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)

    /** a video that is gone from Loops (404) leaves the cache too */
    fun remove(context: Context, url: String) {
        runCatching { get(context).removeResource(url) }
    }
}
