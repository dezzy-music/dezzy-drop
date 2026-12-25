package com.mochyy.mochymusic.movies

import android.app.ActivityManager
import android.content.Context
import android.opengl.GLES20
import android.os.Build
import androidx.annotation.OptIn
import androidx.media3.common.Effect
import androidx.media3.common.VideoFrameProcessingException
import androidx.media3.common.util.GlProgram
import androidx.media3.common.util.GlUtil
import androidx.media3.common.util.Size
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BaseGlShaderProgram
import androidx.media3.effect.GlEffect
import androidx.media3.effect.GlShaderProgram
import com.lagradost.cloudstream3.ui.player.VideoEnhancePreset
import com.lagradost.cloudstream3.ui.player.VideoEnhancerBridge

/**
 * Media3 GL video effect for subtle image enhancement (clarity without halos + shadows + contrast).
 * Only attached to ExoPlayer when the user picks a non-Off preset and environment checks allow it.
 */
@OptIn(UnstableApi::class)
internal object MoviesVideoEnhancer : VideoEnhancerBridge {
    private data class Tuning(
        val sharpness: Float,
        val shadowLift: Float,
        val contrast: Float,
        val maxHalo: Float,
    )

    @Volatile
    private var activePreset: VideoEnhancePreset = VideoEnhancePreset.OFF

    private fun tuningFor(preset: VideoEnhancePreset): Tuning = when (preset) {
        VideoEnhancePreset.OFF -> Tuning(0f, 0f, 1f, 0f)
        VideoEnhancePreset.SOFT -> Tuning(sharpness = 0.18f, shadowLift = 0.06f, contrast = 1.05f, maxHalo = 0.06f)
        VideoEnhancePreset.CINEMA -> Tuning(sharpness = 0.24f, shadowLift = 0.10f, contrast = 1.09f, maxHalo = 0.08f)
        VideoEnhancePreset.STRONG -> Tuning(sharpness = 0.34f, shadowLift = 0.14f, contrast = 1.13f, maxHalo = 0.10f)
    }

    override fun isSupported(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < 26) return false
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return false
        return am.deviceConfigurationInfo.reqGlEsVersion >= 0x20000
    }

    override fun createEffects(preset: VideoEnhancePreset): List<Effect> {
        activePreset = preset
        if (preset == VideoEnhancePreset.OFF) return emptyList()
        return listOf(EnhanceGlEffect())
    }

    override fun updateActivePreset(preset: VideoEnhancePreset) {
        activePreset = preset
    }

    private class EnhanceGlEffect : GlEffect {
        override fun toGlShaderProgram(context: Context, useHdr: Boolean): GlShaderProgram {
            if (useHdr) {
                // Never run SDR enhancer curves over HDR transfer streams.
                return EnhanceShaderProgram(useHdr = true, forceBypass = true)
            }
            return EnhanceShaderProgram(useHdr = false, forceBypass = false)
        }
    }

    private class EnhanceShaderProgram(
        useHdr: Boolean,
        private val forceBypass: Boolean,
    ) : BaseGlShaderProgram(useHdr, 1) {
        private var program: GlProgram? = null
        private var width = 1
        private var height = 1

        override fun configure(inputWidth: Int, inputHeight: Int): Size {
            width = inputWidth.coerceAtLeast(1)
            height = inputHeight.coerceAtLeast(1)
            if (program == null) {
                try {
                    val created = GlProgram(VERTEX_SHADER, FRAGMENT_SHADER)
                    created.setBufferAttribute(
                        "aFramePosition",
                        GlUtil.getNormalizedCoordinateBounds(),
                        GlUtil.HOMOGENEOUS_COORDINATE_VECTOR_SIZE,
                    )
                    created.setBufferAttribute(
                        "aTexSamplingCoord",
                        GlUtil.getTextureCoordinateBounds(),
                        4,
                    )
                    program = created
                } catch (e: Exception) {
                    throw VideoFrameProcessingException(e)
                }
            }
            return Size(width, height)
        }

        override fun drawFrame(inputTexId: Int, presentationTimeUs: Long) {
            val glProgram = program ?: throw VideoFrameProcessingException("Video enhance shader not initialized")
            val preset = if (forceBypass) VideoEnhancePreset.OFF else activePreset
            val tuning = tuningFor(preset)
            try {
                glProgram.use()
                glProgram.setSamplerTexIdUniform("uTexSampler", inputTexId, 0)
                glProgram.setFloatsUniform("uTexelSize", floatArrayOf(1f / width.toFloat(), 1f / height.toFloat()))
                glProgram.setFloatsUniform(
                    "uParams",
                    floatArrayOf(tuning.sharpness, tuning.shadowLift, tuning.contrast, tuning.maxHalo),
                )
                glProgram.bindAttributesAndUniforms()
                GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
            } catch (e: Exception) {
                throw VideoFrameProcessingException(e)
            }
        }

        override fun release() {
            super.release()
            try {
                program?.delete()
            } catch (e: Exception) {
                throw VideoFrameProcessingException(e)
            } finally {
                program = null
            }
        }
    }

    private const val VERTEX_SHADER = """
        attribute vec4 aFramePosition;
        attribute vec4 aTexSamplingCoord;
        varying vec2 vTexSamplingCoord;
        void main() {
          gl_Position = aFramePosition;
          vTexSamplingCoord = aTexSamplingCoord.xy;
        }
    """

    private const val FRAGMENT_SHADER = """
        precision mediump float;
        uniform sampler2D uTexSampler;
        uniform vec2 uTexelSize;
        uniform vec4 uParams;
        varying vec2 vTexSamplingCoord;

        float luma(vec3 c) {
          return dot(c, vec3(0.2126, 0.7152, 0.0722));
        }

        void main() {
          vec4 centerSample = texture2D(uTexSampler, vTexSamplingCoord);
          vec3 c = centerSample.rgb;
          float sharp = uParams.x;
          float shadowLift = uParams.y;
          float contrast = uParams.z;
          float maxHalo = uParams.w;

          if (sharp <= 0.0001 && shadowLift <= 0.0001 && abs(contrast - 1.0) <= 0.0001) {
            gl_FragColor = centerSample;
            return;
          }

          vec3 n = texture2D(uTexSampler, vTexSamplingCoord + vec2(0.0, uTexelSize.y)).rgb;
          vec3 s = texture2D(uTexSampler, vTexSamplingCoord - vec2(0.0, uTexelSize.y)).rgb;
          vec3 e = texture2D(uTexSampler, vTexSamplingCoord + vec2(uTexelSize.x, 0.0)).rgb;
          vec3 w = texture2D(uTexSampler, vTexSamplingCoord - vec2(uTexelSize.x, 0.0)).rgb;

          float lc = luma(c);
          float ln = luma(n);
          float ls = luma(s);
          float le = luma(e);
          float lw = luma(w);

          float avgNeighbor = 0.25 * (ln + ls + le + lw);
          float minNeighbor = min(min(ln, ls), min(le, lw));
          float maxNeighbor = max(max(ln, ls), max(le, lw));

          // Halo-free sharpening: bound detail to neighboring luma envelope and maxHalo cap
          float detail = (lc - avgNeighbor) * sharp;
          detail = clamp(detail, max(-maxHalo, minNeighbor - lc), min(maxHalo, maxNeighbor - lc));
          vec3 enhanced = clamp(c + vec3(detail), 0.0, 1.0);

          // Gentle shadow lift preserving pure blacks and highlight headroom
          float l = luma(enhanced);
          float lift = shadowLift * l * (1.0 - l) * (1.0 - l);
          enhanced = clamp(enhanced + vec3(lift), 0.0, 1.0);

          // Mild midtone contrast
          enhanced = clamp((enhanced - 0.5) * contrast + 0.5, 0.0, 1.0);
          gl_FragColor = vec4(enhanced, centerSample.a);
        }
    """
}
