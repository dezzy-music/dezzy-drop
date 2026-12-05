// Adapted from Flow by A-EDev (https://github.com/Flow-Tube/Flow), GPL-3.0
package com.mochyy.mochymusic.video.di

import android.content.Context
import androidx.media3.database.DatabaseProvider
import androidx.media3.datasource.cache.NoOpCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import com.mochyy.mochymusic.video.player.cache.PlayerCacheManager
import com.mochyy.mochymusic.video.player.cache.SharedPlayerCacheProvider
import java.io.File
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DownloadModule {
    @Provides
    @Singleton
    @VideoScope
    fun provideDatabaseProvider(
        @ApplicationContext context: Context,
    ): DatabaseProvider = SharedPlayerCacheProvider.databaseProvider(context)

    @Provides
    @Singleton
    @DownloadCache
    fun provideDownloadCache(
        @ApplicationContext context: Context,
        @VideoScope databaseProvider: DatabaseProvider,
    ): SimpleCache {
        val downloadContentDirectory = File(context.getExternalFilesDir(null), "video_downloads")
        return SimpleCache(downloadContentDirectory, NoOpCacheEvictor(), databaseProvider)
    }

    @Provides
    @Singleton
    @PlayerCache
    fun providePlayerCache(
        @ApplicationContext context: Context,
    ): SimpleCache =
        SharedPlayerCacheProvider.getOrCreate(
            context,
            maxCacheSizeBytes = PlayerCacheManager.configuredLimits(context).videoBytes,
        )
}
