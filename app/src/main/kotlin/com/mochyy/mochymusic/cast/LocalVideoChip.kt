package com.mochyy.mochymusic.cast

import android.content.Context
import android.media.MediaCodecInfo
import android.media.MediaCodecInfo.CodecProfileLevel
import android.media.MediaCodecList
import android.net.Uri
import android.os.Build
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.effect.FrameDropEffect
import androidx.media3.effect.Presentation
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import androidx.media3.transformer.EncoderSelector
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.VideoEncoderSettings
import com.google.common.collect.ImmutableList
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Media3 connects MediaCodec to the GL pipeline using surfaces. Audio is mapped separately by stream index. */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal suspend fun exportCastVideoOnChip(
    context: Context, source: String, video: LocalVideoRules.Video, level: LocalVideoRules.Level,
    startMs: Long, durationMs: Long, out: File,
) = withContext(Dispatchers.Main.immediate) {
    val uri = Uri.parse(source).takeIf { it.scheme != null } ?: Uri.fromFile(File(source))
    val media = MediaItem.Builder().setUri(uri).setClippingConfiguration(
        MediaItem.ClippingConfiguration.Builder().setStartPositionMs(startMs).setEndPositionMs(startMs + durationMs).build(),
    ).build()
    val (width, height) = level.size(video)
    val effects = Effects(emptyList(), listOf(
        Presentation.createForWidthAndHeight(width, height, Presentation.LAYOUT_SCALE_TO_FIT),
        FrameDropEffect.createDefaultFrameDropEffect(level.fps.toFloat()),
    ))
    val item = EditedMediaItem.Builder(media).setRemoveAudio(true).setEffects(effects).build()
    val composition = Composition.Builder(EditedMediaItemSequence.withVideoFrom(listOf(item)))
        .setHdrMode(Composition.HDR_MODE_TONE_MAP_HDR_TO_SDR_USING_OPEN_GL)
        .build()
    val encoders = DefaultEncoderFactory.Builder(context)
        .setVideoEncoderSelector { mime ->
            ImmutableList.copyOf(EncoderSelector.DEFAULT.selectEncoderInfos(mime).filter(::hardwareCodec))
        }
        .setRequestedVideoEncoderSettings(
            VideoEncoderSettings.Builder().setBitrate(level.bitrate)
                .setEncodingProfileLevel(CodecProfileLevel.AVCProfileHigh, CodecProfileLevel.AVCLevel41)
                .setMaxBFrames(0).setiFrameIntervalSeconds(4f).build(),
        )
        .setEnableFallback(false)
        .build()
    var transformer: Transformer? = null
    try {
        suspendCancellableCoroutine { result ->
            transformer = Transformer.Builder(context)
                .setVideoMimeType(MimeTypes.VIDEO_H264)
                .setPortraitEncodingEnabled(true)
                .setEnsureFileStartsOnVideoFrameEnabled(true)
                .setEncoderFactory(encoders)
                .addListener(object : Transformer.Listener {
                    override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                        if (result.isActive) result.resume(Unit)
                    }
                    override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) {
                        if (result.isActive) result.resumeWithException(exportException)
                    }
                })
                .build()
            transformer?.start(composition, out.absolutePath)
        }
    } finally {
        transformer?.cancel()
    }
}

internal fun hasHardwareVideoDecoder(mime: String): Boolean =
    MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.any { codec ->
        !codec.isEncoder && hardwareCodec(codec) && codec.supportedTypes.any { it.equals(mime, ignoreCase = true) }
    }

private fun hardwareCodec(codec: MediaCodecInfo): Boolean =
    if (Build.VERSION.SDK_INT >= 29) codec.isHardwareAccelerated else
        !codec.name.startsWith("OMX.google.") && !codec.name.startsWith("c2.android.")

