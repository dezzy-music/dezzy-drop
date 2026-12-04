// Adapted from Flow by A-EDev (https://github.com/Flow-Tube/Flow), GPL-3.0
package com.mochyy.mochymusic.video.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room.databaseBuilder
import androidx.room.RoomDatabase
import com.mochyy.mochymusic.video.data.local.dao.CacheDao
import com.mochyy.mochymusic.video.data.local.dao.DownloadCollectionDao
import com.mochyy.mochymusic.video.data.local.dao.DownloadDao
import com.mochyy.mochymusic.video.data.local.dao.HomeFeedCacheDao
import com.mochyy.mochymusic.video.data.local.dao.NoteDao
import com.mochyy.mochymusic.video.data.local.dao.NotificationDao
import com.mochyy.mochymusic.video.data.local.dao.PlaylistDao
import com.mochyy.mochymusic.video.data.local.dao.SubscriptionGroupDao
import com.mochyy.mochymusic.video.data.local.dao.VideoDao
import com.mochyy.mochymusic.video.data.local.dao.WatchHistoryDao
import com.mochyy.mochymusic.video.data.local.entity.DownloadCollectionEntity
import com.mochyy.mochymusic.video.data.local.entity.DownloadCollectionItemEntity
import com.mochyy.mochymusic.video.data.local.entity.DownloadEntity
import com.mochyy.mochymusic.video.data.local.entity.DownloadItemEntity
import com.mochyy.mochymusic.video.data.local.entity.HomeFeedCacheEntity
import com.mochyy.mochymusic.video.data.local.entity.NoteEntity
import com.mochyy.mochymusic.video.data.local.entity.NotificationEntity
import com.mochyy.mochymusic.video.data.local.entity.PlaylistEntity
import com.mochyy.mochymusic.video.data.local.entity.PlaylistVideoCrossRef
import com.mochyy.mochymusic.video.data.local.entity.SubscriptionFeedEntity
import com.mochyy.mochymusic.video.data.local.entity.SubscriptionGroupEntity
import com.mochyy.mochymusic.video.data.local.entity.VideoEntity
import com.mochyy.mochymusic.video.data.local.entity.WatchHistoryEntity

@Database(
    entities = [
        VideoEntity::class,
        PlaylistEntity::class,
        PlaylistVideoCrossRef::class,
        NotificationEntity::class,
        SubscriptionFeedEntity::class,
        DownloadEntity::class,
        DownloadItemEntity::class,
        WatchHistoryEntity::class,
        HomeFeedCacheEntity::class,
        SubscriptionGroupEntity::class,
        NoteEntity::class,
        DownloadCollectionEntity::class,
        DownloadCollectionItemEntity::class,
    ],
    version = 1,
    exportSchema = false,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun videoDao(): VideoDao

    abstract fun playlistDao(): PlaylistDao

    abstract fun notificationDao(): NotificationDao

    abstract fun noteDao(): NoteDao

    abstract fun cacheDao(): CacheDao

    abstract fun downloadDao(): DownloadDao

    abstract fun downloadCollectionDao(): DownloadCollectionDao

    abstract fun watchHistoryDao(): WatchHistoryDao

    abstract fun homeFeedCacheDao(): HomeFeedCacheDao

    abstract fun subscriptionGroupDao(): SubscriptionGroupDao

    companion object {
        const val DEFAULT_NAME = "dezzy_video.db"

        @Volatile
        private var deviceDatabase: AppDatabase? = null

        fun device(context: Context): AppDatabase =
            deviceDatabase ?: synchronized(this) {
                deviceDatabase ?: open(context.applicationContext, DEFAULT_NAME).also { deviceDatabase = it }
            }

        fun profile(context: Context): AppDatabase = device(context)

        internal fun open(
            context: Context,
            name: String,
        ): AppDatabase =
            databaseBuilder(context, AppDatabase::class.java, name)
                .fallbackToDestructiveMigration(dropAllTables = true)
                .build()
    }
}
