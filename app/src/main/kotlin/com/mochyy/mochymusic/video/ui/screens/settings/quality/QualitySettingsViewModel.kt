// Adapted from Flow by A-EDev (https://github.com/Flow-Tube/Flow), GPL-3.0
package com.mochyy.mochymusic.video.ui.screens.settings.quality

import androidx.annotation.OptIn
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import dagger.hilt.android.lifecycle.HiltViewModel
import com.mochyy.mochymusic.video.data.local.DEFAULT_METERED_WIFI_AS_MOBILE
import com.mochyy.mochymusic.video.data.local.MusicAudioQuality
import com.mochyy.mochymusic.video.data.local.PlayerPreferences
import com.mochyy.mochymusic.video.data.local.ThumbnailQuality
import com.mochyy.mochymusic.video.data.local.VideoCodec
import com.mochyy.mochymusic.video.data.local.VideoQuality
import com.mochyy.mochymusic.video.player.quality.VideoDecoderSupport
import com.mochyy.mochymusic.video.ui.screens.settings.SettingsViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import javax.inject.Inject

@HiltViewModel
@OptIn(UnstableApi::class)
class QualitySettingsViewModel
    @Inject
    constructor(
        private val preferences: PlayerPreferences,
    ) : SettingsViewModel() {
        val videoWifi = preferences.defaultQualityWifi.asState(VideoQuality.AUTO)
        val videoMobile = preferences.defaultQualityCellular.asState(VideoQuality.AUTO)
        val meteredWifiAsMobile = preferences.meteredWifiAsMobile.asState(DEFAULT_METERED_WIFI_AS_MOBILE)
        val rememberVideo = preferences.rememberVideoQuality.asState(false)
        val lowerWhenSmall = preferences.lowerQualityWhenSmall.asState(true)
        val limitFrameRate = preferences.limitFrameRate30.asState(false)
        val sizes = preferences.qualitySizesEnabled.asState(false)
        val shortsWifi = preferences.shortsQualityWifi.asState(VideoQuality.Q_720P)
        val shortsMobile = preferences.shortsQualityCellular.asState(VideoQuality.Q_480P)
        val music = preferences.musicAudioQuality.asState(MusicAudioQuality.AUTO)
        val thumbnailsWifi = preferences.thumbnailQualityWifi.asState(ThumbnailQuality.HIGH)
        val thumbnailsMobile = preferences.thumbnailQualityCellular.asState(ThumbnailQuality.HIGH)
        val codec = preferences.defaultVideoCodec.asState(VideoCodec.H264)
        val fallbackCodec = preferences.fallbackVideoCodec.asState(VideoCodec.AUTO)
        val hardwareAv1 =
            flow { emit(VideoDecoderSupport.hasHardwareDecoder(MimeTypes.VIDEO_AV1)) }
                .flowOn(Dispatchers.Default)
                .asState(false)

        fun setVideoWifi(value: VideoQuality) = write { preferences.setDefaultQualityWifi(value) }

        fun setVideoMobile(value: VideoQuality) = write { preferences.setDefaultQualityCellular(value) }

        fun setMeteredWifiAsMobile(enabled: Boolean) = write { preferences.setMeteredWifiAsMobile(enabled) }

        fun setRememberVideo(enabled: Boolean) = write { preferences.setRememberVideoQuality(enabled) }

        fun setLowerWhenSmall(enabled: Boolean) = write { preferences.setLowerQualityWhenSmall(enabled) }

        fun setLimitFrameRate(enabled: Boolean) = write { preferences.setLimitFrameRate30(enabled) }

        fun setSizes(enabled: Boolean) = write { preferences.setQualitySizesEnabled(enabled) }

        fun setShortsWifi(value: VideoQuality) = write { preferences.setShortsQualityWifi(value) }

        fun setShortsMobile(value: VideoQuality) = write { preferences.setShortsQualityCellular(value) }

        fun setMusic(value: MusicAudioQuality) = write { preferences.setMusicAudioQuality(value) }

        fun setThumbnailsWifi(value: ThumbnailQuality) = write { preferences.setThumbnailQualityWifi(value) }

        fun setThumbnailsMobile(value: ThumbnailQuality) = write { preferences.setThumbnailQualityCellular(value) }

        fun setCodec(value: VideoCodec) =
            write {
                preferences.setDefaultVideoCodec(value)
                val fallback = fallbackAfterPreferredChange(value, fallbackCodec.value)
                if (fallback != fallbackCodec.value) preferences.setFallbackVideoCodec(fallback)
            }

        fun setFallbackCodec(value: VideoCodec) = write { preferences.setFallbackVideoCodec(value) }
    }
