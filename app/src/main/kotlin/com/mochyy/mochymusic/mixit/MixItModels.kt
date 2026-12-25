// MixItModels.kt

package com.mochyy.mochymusic.mixit

import androidx.compose.runtime.Immutable
import com.mochyy.mochymusic.db.entities.PlaylistTransition
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.i18n.appText
import androidx.annotation.StringRes

// audio effects a user can put on the outgoing track song 1 or incoming track song 2 inside the mix it transition editor, every entry maps directly onto the crossmix transition audio processor
enum class MixItEffect(
    @StringRes private val labelRes: Int,
    @StringRes private val shortLabelRes: Int,
    @StringRes private val descriptionRes: Int,
    val forOutgoing: Boolean = true,
    val forIncoming: Boolean = true,
    /** Beats the outgoing effect keeps ringing after the window ends (echo/reverb tails). */
    val tailBeats: Int = 0,
) {
    NONE(
        labelRes = R.string.xmix_effect_none,
        shortLabelRes = R.string.ap_canvas_none,
        descriptionRes = R.string.txt_clean_volume_curve_only_no,
    ),
    CROSSFADE(
        labelRes = R.string.xmix_title,
        shortLabelRes = R.string.fade,
        descriptionRes = R.string.txt_smooth_natural_blend_with_gentle,
    ),
    ECHO(
        labelRes = R.string.xmix_effect_echo,
        shortLabelRes = R.string.xmix_effect_echo,
        descriptionRes = R.string.txt_beat_synced_echo_repeats_that,
        tailBeats = 10,
    ),
    DUB_ECHO(
        labelRes = R.string.txt_dub_echo,
        shortLabelRes = R.string.txt_dub,
        descriptionRes = R.string.txt_bouncing_left_right_stereo_echo,
        forIncoming = false,
        tailBeats = 12,
    ),
    REVERB(
        labelRes = R.string.txt_reverb_wash,
        shortLabelRes = R.string.lab_effect_reverb,
        descriptionRes = R.string.txt_spacious_hall_tail_that_melts,
        tailBeats = 12,
    ),
    LOW_PASS(
        labelRes = R.string.txt_low_pass_sweep,
        shortLabelRes = R.string.txt_lpf,
        descriptionRes = R.string.txt_warm_muffled_sweep_like_music,
    ),
    HIGH_PASS(
        labelRes = R.string.txt_high_pass_lift_2,
        shortLabelRes = R.string.txt_hpf,
        descriptionRes = R.string.txt_airy_sweep_that_lifts_the,
    ),
    BACKSPIN(
        labelRes = R.string.txt_vinyl_backspin,
        shortLabelRes = R.string.fx_knob_spin,
        descriptionRes = R.string.txt_classic_dj_turntable_pull_back,
        forIncoming = false,
    ),
    TAPE_STOP(
        labelRes = R.string.txt_tape_stop,
        shortLabelRes = R.string.account_import_stop,
        descriptionRes = R.string.txt_slows_the_track_down_to,
        forIncoming = false,
    ),
    LOOP_ROLL(
        labelRes = R.string.txt_loop_roll_2,
        shortLabelRes = R.string.txt_roll,
        descriptionRes = R.string.txt_beat_repeats_faster_and_faster,
        forIncoming = false,
    ),
    STUTTER_GATE(
        labelRes = R.string.txt_stutter_gate_2,
        shortLabelRes = R.string.fx_kind_gate,
        descriptionRes = R.string.txt_rhythmic_beat_synced_chopper_pulsing,
        forIncoming = false,
    ),
    RISER(
        labelRes = R.string.txt_energy_riser,
        shortLabelRes = R.string.txt_riser,
        descriptionRes = R.string.txt_sweeping_white_noise_swell_that,
        forIncoming = false,
        tailBeats = 4,
    ),
    PHASER(
        labelRes = R.string.txt_phaser_glide_2,
        shortLabelRes = R.string.txt_phase,
        descriptionRes = R.string.txt_swooshing_jet_plane_stereo_swirl,
    ),
    LOFI_MELT(
        labelRes = R.string.txt_lo_fi_melt_2,
        shortLabelRes = R.string.txt_lo_fi,
        descriptionRes = R.string.txt_warm_retro_bit_crushed_texture,
    ),
    ORBIT(
        labelRes = R.string.txt_3d_orbit,
        shortLabelRes = R.string.txt_orbit,
        descriptionRes = R.string.txt_circling_spatial_stereo_movement_wrapping,
        tailBeats = 6,
    ),
    DAMPEN(
        labelRes = R.string.txt_fade_to_far,
        shortLabelRes = R.string.txt_far,
        descriptionRes = R.string.txt_softly_pulls_the_song_into,
        forIncoming = false,
        tailBeats = 6,
    );

    val label: String get() = appText(labelRes)
    val shortLabel: String get() = appText(shortLabelRes)
    val description: String get() = appText(descriptionRes)

    companion object {
        fun fromName(name: String?): MixItEffect =
            entries.firstOrNull { it.name == name } ?: CROSSFADE

        val outgoingOptions: List<MixItEffect> = entries.filter { it.forOutgoing }
        val incomingOptions: List<MixItEffect> = entries.filter { it.forIncoming }
    }
}

/** How tempos align across a Mix It transition — plain English, no DJ jargon. */
enum class MixItBeatMatchMode(
    @StringRes private val labelRes: Int,
    @StringRes private val subtitleRes: Int,
) {
    AUTO(
        labelRes = R.string.txt_smart_auto,
        subtitleRes = R.string.txt_automatically_locks_beats_when_tempos,
    ),
    MATCH_OUT(
        labelRes = R.string.txt_match_song_1,
        subtitleRes = R.string.txt_adjusts_song_2_to_match,
    ),
    MATCH_IN(
        labelRes = R.string.txt_match_song_2,
        subtitleRes = R.string.txt_gently_ramps_song_1_up,
    ),
    OFF(
        labelRes = R.string.txt_original_speeds,
        subtitleRes = R.string.txt_never_changes_either_song_s,
    );

    val label: String get() = appText(labelRes)
    val subtitle: String get() = appText(subtitleRes)

    companion object {
        fun fromName(name: String?): MixItBeatMatchMode =
            entries.firstOrNull { it.name == name } ?: AUTO
    }
}

/** What unconfigured pairs in a Mix It playlist do. */
enum class MixItFallbackMode(
    @StringRes private val labelRes: Int,
    @StringRes private val descriptionRes: Int,
) {
    APP_DEFAULT(
        labelRes = R.string.txt_your_transition_setting,
        descriptionRes = R.string.txt_follows_whatever_you_chose_in,
    ),
    CROSSMIX(
        labelRes = R.string.lab_transition_crossmix,
        descriptionRes = R.string.txt_smart_automatic_dj_transitions_for,
    ),
    AUTO_CROSSFADE(
        labelRes = R.string.xmix_auto,
        descriptionRes = R.string.txt_simple_5_second_smooth_fade,
    ),
    OFF(
        labelRes = R.string.txt_no_transition,
        descriptionRes = R.string.txt_play_unconfigured_songs_straight_through,
    );

    val label: String get() = appText(labelRes)
    val description: String get() = appText(descriptionRes)

    companion object {
        fun fromName(name: String?): MixItFallbackMode =
            entries.firstOrNull { it.name == name } ?: APP_DEFAULT
    }
}

/** One-tap curated DJ presets so anyone can sound like a pro instantly and tweak from there. */
enum class MixItPreset(
    @StringRes private val titleRes: Int,
    @StringRes private val subtitleRes: Int,
    val durationBeats: Int,
    val outEffect: MixItEffect,
    val inEffect: MixItEffect,
    val outFadeStart: Float,
    val outFadeEnd: Float,
    val inFadeStart: Float,
    val inFadeEnd: Float,
    val bassSwap: Boolean,
    val swapFrac: Float,
    val beatMatchMode: MixItBeatMatchMode = MixItBeatMatchMode.AUTO,
) {
    SMOOTH_BLEND(
        titleRes = R.string.txt_smooth_blend,
        subtitleRes = R.string.txt_effortless_balanced_fade_with_clean,
        durationBeats = 12,
        outEffect = MixItEffect.CROSSFADE,
        inEffect = MixItEffect.CROSSFADE,
        outFadeStart = 0.20f,
        outFadeEnd = 0.95f,
        inFadeStart = 0.05f,
        inFadeEnd = 0.80f,
        bassSwap = true,
        swapFrac = 0.50f,
    ),
    CLUB_BASS_SWAP(
        titleRes = R.string.txt_club_bass_swap,
        subtitleRes = R.string.txt_both_tracks_ride_together_then,
        durationBeats = 16,
        outEffect = MixItEffect.CROSSFADE,
        inEffect = MixItEffect.HIGH_PASS,
        outFadeStart = 0.52f,
        outFadeEnd = 0.98f,
        inFadeStart = 0.02f,
        inFadeEnd = 0.48f,
        bassSwap = true,
        swapFrac = 0.50f,
    ),
    ECHO_DROP(
        titleRes = R.string.txt_echo_drop,
        subtitleRes = R.string.txt_song_1_echoes_out_on,
        durationBeats = 8,
        outEffect = MixItEffect.ECHO,
        inEffect = MixItEffect.NONE,
        outFadeStart = 0.55f,
        outFadeEnd = 0.82f,
        inFadeStart = 0.72f,
        inFadeEnd = 0.92f,
        bassSwap = false,
        swapFrac = 0.78f,
    ),
    FILTER_RIDE(
        titleRes = R.string.txt_filter_ride,
        subtitleRes = R.string.txt_warm_low_pass_melt_out,
        durationBeats = 16,
        outEffect = MixItEffect.LOW_PASS,
        inEffect = MixItEffect.HIGH_PASS,
        outFadeStart = 0.35f,
        outFadeEnd = 0.98f,
        inFadeStart = 0.05f,
        inFadeEnd = 0.65f,
        bassSwap = true,
        swapFrac = 0.50f,
    ),
    DREAMY_REVERB(
        titleRes = R.string.txt_dreamy_reverb,
        subtitleRes = R.string.txt_floating_hall_wash_that_melts,
        durationBeats = 16,
        outEffect = MixItEffect.REVERB,
        inEffect = MixItEffect.REVERB,
        outFadeStart = 0.15f,
        outFadeEnd = 0.88f,
        inFadeStart = 0.25f,
        inFadeEnd = 0.92f,
        bassSwap = true,
        swapFrac = 0.55f,
    ),
    VINYL_BACKSPIN(
        titleRes = R.string.txt_vinyl_backspin,
        subtitleRes = R.string.txt_quick_dj_turntable_spin_back,
        durationBeats = 6,
        outEffect = MixItEffect.BACKSPIN,
        inEffect = MixItEffect.NONE,
        outFadeStart = 0.75f,
        outFadeEnd = 0.88f,
        inFadeStart = 0.82f,
        inFadeEnd = 0.92f,
        bassSwap = false,
        swapFrac = 0.85f,
    ),
    TAPE_STOP_DROP(
        titleRes = R.string.txt_tape_stop,
        subtitleRes = R.string.txt_deck_powers_down_to_a,
        durationBeats = 6,
        outEffect = MixItEffect.TAPE_STOP,
        inEffect = MixItEffect.NONE,
        outFadeStart = 0.72f,
        outFadeEnd = 0.88f,
        inFadeStart = 0.84f,
        inFadeEnd = 0.93f,
        bassSwap = false,
        swapFrac = 0.86f,
    ),
    HYPE_LOOP_ROLL(
        titleRes = R.string.txt_hype_loop_roll,
        subtitleRes = R.string.txt_rapid_fire_beat_roll_build,
        durationBeats = 8,
        outEffect = MixItEffect.LOOP_ROLL,
        inEffect = MixItEffect.NONE,
        outFadeStart = 0.82f,
        outFadeEnd = 0.94f,
        inFadeStart = 0.88f,
        inFadeEnd = 0.95f,
        bassSwap = false,
        swapFrac = 0.90f,
    ),
    LOFI_MELT(
        titleRes = R.string.txt_lo_fi_melt_2,
        subtitleRes = R.string.txt_retro_crushed_shimmer_dissolving_into,
        durationBeats = 12,
        outEffect = MixItEffect.LOFI_MELT,
        inEffect = MixItEffect.LOFI_MELT,
        outFadeStart = 0.22f,
        outFadeEnd = 0.95f,
        inFadeStart = 0.12f,
        inFadeEnd = 0.82f,
        bassSwap = true,
        swapFrac = 0.50f,
    ),
    SPATIAL_ORBIT(
        titleRes = R.string.txt_3d_orbit,
        subtitleRes = R.string.txt_songs_swirl_around_your_head,
        durationBeats = 16,
        outEffect = MixItEffect.ORBIT,
        inEffect = MixItEffect.ORBIT,
        outFadeStart = 0.25f,
        outFadeEnd = 0.95f,
        inFadeStart = 0.10f,
        inFadeEnd = 0.80f,
        bassSwap = true,
        swapFrac = 0.50f,
    );

    val title: String get() = appText(titleRes)
    val subtitle: String get() = appText(subtitleRes)

    fun applyTo(base: PlaylistTransition, beatMs: Double): PlaylistTransition {
        val targetDuration = (durationBeats * beatMs).toLong().coerceIn(MixItLimits.MinDurationMs, MixItLimits.MaxDurationMs)
        return base.copy(
            durationMs = targetDuration,
            outEffect = outEffect.name,
            inEffect = inEffect.name,
            outFadeStart = outFadeStart,
            outFadeEnd = outFadeEnd,
            inFadeStart = inFadeStart,
            inFadeEnd = inFadeEnd,
            bassSwap = bassSwap,
            swapFrac = swapFrac,
            beatMatchMode = beatMatchMode.name,
            // the stable id is saved; the name is translated when it is shown
            presetName = name,
        )
    }

    companion object {
        /** The shown name of a saved preset: its id translated, or the old text saved before ids (kept as it was) */
        fun displayName(saved: String?): String? =
            saved?.takeIf { it.isNotBlank() }?.let { s -> entries.firstOrNull { it.name == s }?.title ?: s }
    }
}

// immutable dsp specification carried by the crossmix plan and the audio processor's script wehn playing a user crafted mix it transition
@Immutable
data class MixItSpec(
    val outEffect: MixItEffect,
    val inEffect: MixItEffect,
    val outFadeStart: Float,
    val outFadeEnd: Float,
    val inFadeStart: Float,
    val inFadeEnd: Float,
    val bassSwap: Boolean,
    val swapFrac: Float,
    val label: String,
    val outVoiceLevel: Float = 1f,
    val outBassLevel: Float = 1f,
    val outInstrumentLevel: Float = 1f,
    val inVoiceLevel: Float = 1f,
    val inBassLevel: Float = 1f,
    val inInstrumentLevel: Float = 1f,
) {
    val tailBeats: Int get() = outEffect.tailBeats

    companion object {
        private fun Float.finiteIn(min: Float, max: Float, fallback: Float): Float =
            if (isFinite()) coerceIn(min, max) else fallback

        fun from(t: PlaylistTransition): MixItSpec {
            val outFx = MixItEffect.fromName(t.outEffect)
            val inFx = MixItEffect.fromName(t.inEffect)
            val oStart = t.outFadeStart.finiteIn(0f, 0.95f, 0.2f)
            val oEnd = t.outFadeEnd.finiteIn(oStart + 0.03f, 1f, 0.95f)
            val iStart = t.inFadeStart.finiteIn(0f, 0.95f, 0.05f)
            val iEnd = t.inFadeEnd.finiteIn(iStart + 0.03f, 1f, 0.8f)
            return MixItSpec(
                outEffect = outFx,
                inEffect = inFx,
                outFadeStart = oStart,
                outFadeEnd = oEnd,
                inFadeStart = iStart,
                inFadeEnd = iEnd,
                bassSwap = t.bassSwap,
                swapFrac = t.swapFrac.finiteIn(0.1f, 0.95f, 0.5f),
                label = MixItPreset.displayName(t.presetName) ?: outFx.label,
                outVoiceLevel = t.outVoiceLevel.finiteIn(0f, 1f, 1f),
                outBassLevel = t.outBassLevel.finiteIn(0f, 1f, 1f),
                outInstrumentLevel = t.outInstrumentLevel.finiteIn(0f, 1f, 1f),
                inVoiceLevel = t.inVoiceLevel.finiteIn(0f, 1f, 1f),
                inBassLevel = t.inBassLevel.finiteIn(0f, 1f, 1f),
                inInstrumentLevel = t.inInstrumentLevel.finiteIn(0f, 1f, 1f),
            )
        }
    }
}

object MixItLimits {
    const val MinDurationMs = 500L
    const val MaxDurationMs = 28_000L
    const val DefaultDurationMs = 8_000L
    const val MinTrackMs = 2_000L
    const val MaxAutoSpeedUp = 0.15f
    const val MaxManualSpeedShift = 0.25f
    const val MaxNudgeMs = 200
}
