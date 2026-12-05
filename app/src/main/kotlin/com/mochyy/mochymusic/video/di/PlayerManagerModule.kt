// Adapted from Flow by A-EDev (https://github.com/Flow-Tube/Flow), GPL-3.0
package com.mochyy.mochymusic.video.di

import dagger.Lazy
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import com.mochyy.mochymusic.video.data.localmedia.LocalMediaIds
import com.mochyy.mochymusic.video.data.localmedia.LocalSubtitles
import com.mochyy.mochymusic.video.data.recommendation.FlowNeuroEngine
import com.mochyy.mochymusic.video.data.video.OfflineSubtitleStore
import com.mochyy.mochymusic.video.data.video.VideoDownloadManager
import com.mochyy.mochymusic.video.player.EnhancedPlayerManager
import com.mochyy.mochymusic.video.player.FeedExclusionsSource
import com.mochyy.mochymusic.video.player.LocalCaptionSource
import com.mochyy.mochymusic.video.player.LocalCaptions
import com.mochyy.mochymusic.video.player.LocalCopySource
import com.mochyy.mochymusic.video.player.WatchedSuggestions
import com.mochyy.mochymusic.video.player.WatchedSuggestionsSource
import com.mochyy.mochymusic.video.player.shorts.ShortsPlayerPool
import com.mochyy.mochymusic.video.utils.PerformanceDispatcher
import kotlinx.coroutines.CoroutineDispatcher
import javax.inject.Qualifier

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class NetworkIoDispatcher

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class IoDispatcher

@Module
@InstallIn(SingletonComponent::class)
object PlayerManagerModule {
    @Provides
    fun provideEnhancedPlayerManager(
        videoDownloadManager: VideoDownloadManager,
        neuroEngine: Lazy<FlowNeuroEngine>,
        localSubtitles: Lazy<LocalSubtitles>,
        offlineSubtitleStore: Lazy<OfflineSubtitleStore>,
        watchedSuggestions: Lazy<WatchedSuggestions>,
    ): EnhancedPlayerManager =
        EnhancedPlayerManager.getInstance().also {
            it.localCopySource =
                LocalCopySource { videoId ->
                    LocalMediaIds.videoUri(videoId)?.toString() ?: videoDownloadManager.localCopyPath(videoId)
                }
            it.localCaptionSource =
                LocalCaptionSource { videoId, path ->
                    val subtitles = localSubtitles.get()
                    val own =
                        if (LocalMediaIds.isLocal(videoId)) subtitles.beside(path) else offlineSubtitleStore.get().load(videoId)
                    LocalCaptions(own + subtitles.picked(videoId), subtitles.offsetMs(videoId))
                }
            it.feedExclusionsSource = FeedExclusionsSource { neuroEngine.get().feedExclusions() }
            it.watchedSuggestionsSource = WatchedSuggestionsSource { videos -> watchedSuggestions.get().watchedAmong(videos) }
        }

    @Provides
    fun provideShortsPlayerPool(): ShortsPlayerPool = ShortsPlayerPool.getInstance()

    @Provides
    @NetworkIoDispatcher
    fun provideNetworkIoDispatcher(): CoroutineDispatcher = PerformanceDispatcher.networkIO

    @Provides
    @IoDispatcher
    fun provideIoDispatcher(): CoroutineDispatcher = PerformanceDispatcher.diskIO
}
