package com.mochyy.mochymusic.movies

import com.lagradost.cloudstream3.ui.player.VideoEnhancePreset
import com.lagradost.cloudstream3.ui.player.VideoEnhancerEnvironment
import com.lagradost.cloudstream3.ui.player.VideoEnhancerPauseReason
import com.lagradost.cloudstream3.ui.player.VideoEnhancerPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoEnhancerPolicyTest {
    private fun baseEnv(
        supported: Boolean = true,
        isDrm: Boolean = false,
        isHdr: Boolean = false,
        isPowerSaveMode: Boolean = false,
        batteryPercent: Int = 80,
        isCharging: Boolean = false,
        isThermalThrottling: Boolean = false,
        shaderFailed: Boolean = false,
    ) = VideoEnhancerEnvironment(
        supported = supported,
        isDrm = isDrm,
        isHdr = isHdr,
        isPowerSaveMode = isPowerSaveMode,
        batteryPercent = batteryPercent,
        isCharging = isCharging,
        isThermalThrottling = isThermalThrottling,
        shaderFailed = shaderFailed,
    )

    @Test
    fun `off preset stays off cleanly and unsupported hides effect`() {
        val policy = VideoEnhancerPolicy()
        assertEquals(VideoEnhancePreset.OFF, VideoEnhancePreset.fromId(999))

        val offEval = policy.evaluate(VideoEnhancePreset.OFF, baseEnv())
        assertEquals(VideoEnhancePreset.OFF, offEval.effectivePreset)
        assertEquals(VideoEnhancerPauseReason.NONE, offEval.pauseReason)

        val unsup = policy.evaluate(VideoEnhancePreset.CINEMA, baseEnv(supported = false))
        assertEquals(VideoEnhancePreset.OFF, unsup.effectivePreset)
        assertEquals(VideoEnhancerPauseReason.UNSUPPORTED, unsup.pauseReason)
    }

    @Test
    fun `skips HDR, DRM, and shader failures`() {
        val policy = VideoEnhancerPolicy()

        assertEquals(VideoEnhancerPauseReason.DRM, policy.evaluate(VideoEnhancePreset.SOFT, baseEnv(isDrm = true)).pauseReason)
        assertEquals(VideoEnhancerPauseReason.HDR, policy.evaluate(VideoEnhancePreset.CINEMA, baseEnv(isHdr = true)).pauseReason)
        assertEquals(VideoEnhancerPauseReason.SHADER_FAILED, policy.evaluate(VideoEnhancePreset.STRONG, baseEnv(shaderFailed = true)).pauseReason)
    }

    @Test
    fun `auto-pauses on battery saver, low battery unplugged, and thermal throttling, and auto-resumes when cleared`() {
        val policy = VideoEnhancerPolicy()

        val saver = policy.evaluate(VideoEnhancePreset.CINEMA, baseEnv(isPowerSaveMode = true))
        assertEquals(VideoEnhancePreset.OFF, saver.effectivePreset)
        assertEquals(VideoEnhancerPauseReason.BATTERY_SAVER, saver.pauseReason)

        val lowBatt = policy.evaluate(VideoEnhancePreset.CINEMA, baseEnv(batteryPercent = 14, isCharging = false))
        assertEquals(VideoEnhancePreset.OFF, lowBatt.effectivePreset)
        assertEquals(VideoEnhancerPauseReason.LOW_BATTERY, lowBatt.pauseReason)

        // Plugging charger in resumes even at 14%
        val lowCharging = policy.evaluate(VideoEnhancePreset.CINEMA, baseEnv(batteryPercent = 14, isCharging = true))
        assertEquals(VideoEnhancePreset.CINEMA, lowCharging.effectivePreset)
        assertEquals(VideoEnhancerPauseReason.NONE, lowCharging.pauseReason)

        // Thermal spike pauses and cooldown resumes
        val hot = policy.evaluate(VideoEnhancePreset.CINEMA, baseEnv(isThermalThrottling = true))
        assertEquals(VideoEnhancePreset.OFF, hot.effectivePreset)
        assertEquals(VideoEnhancerPauseReason.THERMAL, hot.pauseReason)

        val cooled = policy.evaluate(VideoEnhancePreset.CINEMA, baseEnv(isThermalThrottling = false))
        assertEquals(VideoEnhancePreset.CINEMA, cooled.effectivePreset)
    }

    @Test
    fun `sustained frame drops step intensity down one level at a time`() {
        val policy = VideoEnhancerPolicy()

        // Single brief drop burst does not downgrade immediately
        assertFalse(policy.recordDroppedFramesWindow(15, 2_000L))
        assertEquals(VideoEnhancePreset.STRONG, policy.evaluate(VideoEnhancePreset.STRONG, baseEnv()).effectivePreset)

        // Second sustained drop burst steps Strong -> Cinema
        assertTrue(policy.recordDroppedFramesWindow(14, 2_000L))
        assertEquals(VideoEnhancePreset.CINEMA, policy.evaluate(VideoEnhancePreset.STRONG, baseEnv()).effectivePreset)

        // Additional sustained drop steps Cinema -> Soft -> Off
        assertFalse(policy.recordDroppedFramesWindow(12, 2_000L))
        assertTrue(policy.recordDroppedFramesWindow(12, 2_000L))
        assertEquals(VideoEnhancePreset.SOFT, policy.evaluate(VideoEnhancePreset.STRONG, baseEnv()).effectivePreset)

        assertFalse(policy.recordDroppedFramesWindow(12, 2_000L))
        assertTrue(policy.recordDroppedFramesWindow(12, 2_000L))
        assertEquals(VideoEnhancePreset.OFF, policy.evaluate(VideoEnhancePreset.STRONG, baseEnv()).effectivePreset)

        policy.reset()
        assertEquals(VideoEnhancePreset.STRONG, policy.evaluate(VideoEnhancePreset.STRONG, baseEnv()).effectivePreset)
    }
}
