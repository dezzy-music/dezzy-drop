// DjMood.kt: the moods on the DJ's dial and every colour the DJ pages tint themselves with, all in one place

package com.mochyy.mochymusic.ui.screens.dj

import androidx.annotation.StringRes
import androidx.compose.ui.graphics.Color
import com.mochyy.mochymusic.R

/** [request] is the sentence sent to the DJ; null means "choose for me" */
internal enum class DjMood(
    @StringRes val label: Int,
    @StringRes val request: Int?,
    val glow: Color,
    val deep: Color,
    val button: Color,
) {
    PICK(R.string.dj_dial_pick, null, Color(0xFF8C2F52), Color(0xFF3A1226), Color(0xFFE0567F)),
    CALM(R.string.dj_dial_calm, R.string.dj_mood_calm_request, Color(0xFF3D5F9C), Color(0xFF182A4D), Color(0xFF8FB4F2)),
    ENERGY(R.string.dj_dial_energy, R.string.dj_mood_energy_request, Color(0xFFC9791C), Color(0xFF4A2208), Color(0xFFFFB35C)),
    STUDY(R.string.dj_dial_study, R.string.dj_mood_study_request, Color(0xFF2F7F6A), Color(0xFF0F2F28), Color(0xFF7FE0C0)),
    PARTY(R.string.dj_dial_party, R.string.dj_mood_party_request, Color(0xFF8E3BC9), Color(0xFF2E1050), Color(0xFFD58CFF)),
}

internal object DjTints {
    val Searching = Color(0xFF5B3A8E)
    val SearchingDeep = Color(0xFF21143A)
    val NoKey = Color(0xFF5B3A8E)
    val NoKeyDeep = Color(0xFF21143A)
    val Settings = Color(0xFF8C2F52)
    val SettingsDeep = Color(0xFF3A1226)
    val RingAccent = Color(0xFFFFB35C)
    val ButtonInk = Color(0xFF1B0A10)
    val PlayPeach = Color(0xFFFFC2A8)
    val Page = Color.Black
    val Card = Color(0xFF1C1C1E)
    val Glass = Color.White.copy(alpha = 0.12f)
    val Soft = Color.White.copy(alpha = 0.7f)
    val Faint = Color.White.copy(alpha = 0.45f)
    val Sheet = Color(0xFF141416)
    val OfflineSaturation = 0.12f

    /** the three style tiles in settings, brightest corner first */
    val StyleRadio = listOf(Color(0xFFA5335C), Color(0xFF4D1530))
    val StyleParty = listOf(Color(0xFFA85F12), Color(0xFF4F2806))
    val StyleChill = listOf(Color(0xFF3D5F9C), Color(0xFF182A4D))
}
