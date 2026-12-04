// Adapted from Flow by A-EDev (https://github.com/Flow-Tube/Flow), GPL-3.0
package com.mochyy.mochymusic.video.di

import android.content.Context
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import com.mochyy.mochymusic.video.data.local.PlayerPreferences
import com.mochyy.mochymusic.video.data.repository.YouTubeRepository
import com.mochyy.mochymusic.video.platform.memory.DeviceTier
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object RepositoryModule {
    @Provides
    @Singleton
    fun provideYouTubeRepository(
        playerPreferences: PlayerPreferences,
        deviceTier: DeviceTier,
    ): YouTubeRepository = YouTubeRepository.getInstance(playerPreferences).also { it.limitWatchCache(deviceTier.watchCacheEntries) }

    @Provides
    @Singleton
    fun provideSubscriptionRepository(
        @ApplicationContext context: Context,
    ): com.mochyy.mochymusic.video.data.local.SubscriptionRepository =
        com.mochyy.mochymusic.video.data.local.SubscriptionRepository
            .getInstance(context)

    @Provides
    @Singleton
    fun provideLikedVideosRepository(
        @ApplicationContext context: Context,
    ): com.mochyy.mochymusic.video.data.local.LikedVideosRepository =
        com.mochyy.mochymusic.video.data.local.LikedVideosRepository
            .getInstance(context)

    @Provides
    @Singleton
    fun provideViewHistory(
        @ApplicationContext context: Context,
    ): com.mochyy.mochymusic.video.data.local.ViewHistory =
        com.mochyy.mochymusic.video.data.local.ViewHistory
            .getInstance(context)

    @Provides
    @Singleton
    fun provideHomeFeedCacheRepository(
        @ApplicationContext context: Context,
    ): com.mochyy.mochymusic.video.data.local.HomeFeedCacheRepository =
        com.mochyy.mochymusic.video.data.local
            .HomeFeedCacheRepository(context)

    // VideoDownloadManager is now @Singleton @Inject — Hilt provides it automatically
    @Provides
    @Singleton
    fun providePlayerPreferences(
        @ApplicationContext context: Context,
    ): com.mochyy.mochymusic.video.data.local.PlayerPreferences =
        com.mochyy.mochymusic.video.data.local
            .PlayerPreferences(context)

    @Provides
    @Singleton
    fun provideBackupRepository(
        @ApplicationContext context: Context,
    ): com.mochyy.mochymusic.video.data.local.BackupRepository =
        com.mochyy.mochymusic.video.data.local
            .BackupRepository(context)
}
