package com.lagradost.cloudstream3.ui.player

enum class VideoEnhancePreset(val id: Int) {
    OFF(0),
    SOFT(1),
    CINEMA(2),
    STRONG(3);

    companion object {
        fun fromId(id: Int): VideoEnhancePreset = entries.firstOrNull { it.id == id } ?: OFF
    }
}

enum class VideoEnhancerPauseReason {
    NONE,
    UNSUPPORTED,
    DRM,
    HDR,
    SHADER_FAILED,
    BATTERY_SAVER,
    LOW_BATTERY,
    THERMAL,
}

data class VideoEnhancerEnvironment(
    val supported: Boolean,
    val isDrm: Boolean,
    val isHdr: Boolean,
    val isPowerSaveMode: Boolean,
    val batteryPercent: Int,
    val isCharging: Boolean,
    val isThermalThrottling: Boolean,
    val shaderFailed: Boolean,
)

data class VideoEnhancerEvaluation(
    val effectivePreset: VideoEnhancePreset,
    val pauseReason: VideoEnhancerPauseReason,
)

/**
 * Pure policy rules for "Mejorar imagen": decides whether enhancement runs and when it pauses
 * or steps down automatically due to battery, thermal throttling, HDR/DRM, errors, or frame drops.
 */
class VideoEnhancerPolicy {
    private var sustainedDropStreak = 0
    var downgradeSteps: Int = 0
        private set

    fun recordDroppedFramesWindow(droppedFrames: Int, windowMs: Long): Boolean {
        if (windowMs < MIN_DROP_WINDOW_MS) return false
        val ratePerSec = droppedFrames.toDouble() * 1000.0 / windowMs.toDouble()
        if (droppedFrames >= MIN_DROPPED_IN_WINDOW && ratePerSec >= MIN_DROP_RATE_PER_SEC) {
            sustainedDropStreak++
            if (sustainedDropStreak >= STREAK_FOR_DOWNGRADE) {
                sustainedDropStreak = 0
                if (downgradeSteps < VideoEnhancePreset.STRONG.id) {
                    downgradeSteps++
                    return true
                }
            }
        } else {
            sustainedDropStreak = 0
        }
        return false
    }

    fun reset() {
        sustainedDropStreak = 0
        downgradeSteps = 0
    }

    fun evaluate(selected: VideoEnhancePreset, env: VideoEnhancerEnvironment): VideoEnhancerEvaluation {
        if (!env.supported) return VideoEnhancerEvaluation(VideoEnhancePreset.OFF, VideoEnhancerPauseReason.UNSUPPORTED)
        if (selected == VideoEnhancePreset.OFF) return VideoEnhancerEvaluation(VideoEnhancePreset.OFF, VideoEnhancerPauseReason.NONE)
        if (env.shaderFailed) return VideoEnhancerEvaluation(VideoEnhancePreset.OFF, VideoEnhancerPauseReason.SHADER_FAILED)
        if (env.isDrm) return VideoEnhancerEvaluation(VideoEnhancePreset.OFF, VideoEnhancerPauseReason.DRM)
        if (env.isHdr) return VideoEnhancerEvaluation(VideoEnhancePreset.OFF, VideoEnhancerPauseReason.HDR)
        if (env.isThermalThrottling) return VideoEnhancerEvaluation(VideoEnhancePreset.OFF, VideoEnhancerPauseReason.THERMAL)
        if (env.isPowerSaveMode) return VideoEnhancerEvaluation(VideoEnhancePreset.OFF, VideoEnhancerPauseReason.BATTERY_SAVER)
        if (env.batteryPercent in 0 until LOW_BATTERY_PERCENT && !env.isCharging) {
            return VideoEnhancerEvaluation(VideoEnhancePreset.OFF, VideoEnhancerPauseReason.LOW_BATTERY)
        }
        val targetId = (selected.id - downgradeSteps).coerceAtLeast(0)
        return VideoEnhancerEvaluation(VideoEnhancePreset.fromId(targetId), VideoEnhancerPauseReason.NONE)
    }

    companion object {
        const val LOW_BATTERY_PERCENT = 15
        const val MIN_DROP_WINDOW_MS = 1_500L
        const val MIN_DROPPED_IN_WINDOW = 10
        const val MIN_DROP_RATE_PER_SEC = 5.0
        const val STREAK_FOR_DOWNGRADE = 2
    }
}
