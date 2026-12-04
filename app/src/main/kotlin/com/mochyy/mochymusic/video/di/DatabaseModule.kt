// Adapted from Flow by A-EDev (https://github.com/Flow-Tube/Flow), GPL-3.0
package com.mochyy.mochymusic.video.di

import android.content.Context
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import com.mochyy.mochymusic.video.data.local.AppDatabase
import com.mochyy.mochymusic.video.data.local.dao.NotificationDao
import com.mochyy.mochymusic.video.data.local.dao.PlaylistDao
import com.mochyy.mochymusic.video.data.local.dao.VideoDao
import javax.inject.Qualifier
import javax.inject.Singleton

/** The running profile's database. With Default running it is the same instance as [DeviceDb]. */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class ProfileDb

/** Default's database, which holds the download tables every profile shares. */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class DeviceDb

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {
    @Provides
    @Singleton
    @ProfileDb
    fun provideProfileDatabase(
        @ApplicationContext context: Context,
    ): AppDatabase = AppDatabase.profile(context)

    @Provides
    @Singleton
    @DeviceDb
    fun provideDeviceDatabase(
        @ApplicationContext context: Context,
    ): AppDatabase = AppDatabase.device(context)

    @Provides
    fun provideVideoDao(
        @ProfileDb database: AppDatabase,
    ): VideoDao = database.videoDao()

    @Provides
    fun providePlaylistDao(
        @ProfileDb database: AppDatabase,
    ): PlaylistDao = database.playlistDao()

    @Provides
    fun provideNotificationDao(
        @ProfileDb database: AppDatabase,
    ): NotificationDao = database.notificationDao()

    @Provides
    fun provideNoteDao(
        @ProfileDb database: AppDatabase,
    ): com.mochyy.mochymusic.video.data.local.dao.NoteDao = database.noteDao()

    @Provides
    fun provideCacheDao(
        @ProfileDb database: AppDatabase,
    ): com.mochyy.mochymusic.video.data.local.dao.CacheDao = database.cacheDao()

    @Provides
    fun provideHomeFeedCacheDao(
        @ProfileDb database: AppDatabase,
    ): com.mochyy.mochymusic.video.data.local.dao.HomeFeedCacheDao = database.homeFeedCacheDao()

    @Provides
    fun provideDownloadDao(
        @DeviceDb database: AppDatabase,
    ): com.mochyy.mochymusic.video.data.local.dao.DownloadDao = database.downloadDao()

    @Provides
    fun provideDownloadCollectionDao(
        @DeviceDb database: AppDatabase,
    ): com.mochyy.mochymusic.video.data.local.dao.DownloadCollectionDao = database.downloadCollectionDao()

    @Provides
    fun provideSubscriptionGroupDao(
        @ProfileDb database: AppDatabase,
    ): com.mochyy.mochymusic.video.data.local.dao.SubscriptionGroupDao = database.subscriptionGroupDao()

    @Provides
    fun provideWatchHistoryDao(
        @ProfileDb database: AppDatabase,
    ): com.mochyy.mochymusic.video.data.local.dao.WatchHistoryDao = database.watchHistoryDao()
}
