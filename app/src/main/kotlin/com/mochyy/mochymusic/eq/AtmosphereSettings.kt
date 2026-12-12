package com.mochyy.mochymusic.eq

import kotlinx.serialization.Serializable

@Serializable
data class AtmosphereSettings(
    val muffled: Float = 0f,
    val mix: Float = 0f,
    val room: Float = 0.72f,
    val damping: Float = 0.58f,
) {
    val enabled: Boolean get() = muffled > 0f || mix > 0f

    companion object {
        val Original = AtmosphereSettings()
        val Underwater = AtmosphereSettings(0.78f, 0.42f, 0.72f, 0.58f)
        val NextRoom = AtmosphereSettings(0.56f, 0.28f, 0.52f, 0.65f)
        val Ethereal = AtmosphereSettings(0f, 0.48f, 0.85f, 0.35f)
        val Cathedral = AtmosphereSettings(0.12f, 0.58f, 0.94f, 0.42f)
    }
}
