package com.mochyy.mochymusic.ui.screens.audiolab

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.stringResource
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.eq.AtmosphereSettings
import com.mochyy.mochymusic.viewmodels.AudioLabViewModel
import kotlin.math.roundToInt

@Composable
internal fun AtmosphereCard(viewModel: AudioLabViewModel) {
    val store = viewModel.store
    val state by store.atmosphere.collectAsState()
    val presets = listOf(
        R.string.atmosphere_original to AtmosphereSettings.Original,
        R.string.atmosphere_underwater to AtmosphereSettings.Underwater,
        R.string.atmosphere_next_room to AtmosphereSettings.NextRoom,
        R.string.atmosphere_ethereal to AtmosphereSettings.Ethereal,
        R.string.atmosphere_cathedral to AtmosphereSettings.Cathedral,
    )
    fun percent(value: Float) = "${(value * 100).roundToInt()}%"
    LabPanel {
        Text(stringResource(R.string.atmosphere_title))
        LabChips(
            chips = presets.map { (id, _) -> LabChip(id.toString(), stringResource(id)) },
            selectedKey = presets.firstOrNull { it.second == state }?.first?.toString().orEmpty(),
            onSelect = { key ->
                presets.firstOrNull { it.first.toString() == key }?.second?.let { preset ->
                    store.updateAtmosphere { preset }
                }
            },
        )
        LabSlider(stringResource(R.string.atmosphere_muffled), percent(state.muffled), state.muffled,
            { value -> store.updateAtmosphere { it.copy(muffled = value) } }, 0f..1f)
        LabSlider(stringResource(R.string.fx_mix), percent(state.mix), state.mix,
            { value -> store.updateAtmosphere { it.copy(mix = value) } }, 0f..1f)
        LabSlider(stringResource(R.string.fx_room_size), percent(state.room), state.room,
            { value -> store.updateAtmosphere { it.copy(room = value) } }, 0f..1f)
    }
}
