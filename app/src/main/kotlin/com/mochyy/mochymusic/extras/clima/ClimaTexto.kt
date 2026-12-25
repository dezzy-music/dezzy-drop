package com.mochyy.mochymusic.extras.clima

import android.content.Context
import com.mochyy.mochymusic.R

/** The weather in words, in the app language ("light rain"). */
fun Condicion.label(context: Context): String = context.getString(
    when (this) {
        Condicion.SOL -> R.string.extras_cond_sun
        Condicion.NUBES -> R.string.extras_cond_clouds
        Condicion.NIEBLA -> R.string.extras_cond_fog
        Condicion.LLUVIA -> R.string.extras_cond_rain
        Condicion.TORMENTA -> R.string.extras_cond_storm
        Condicion.NIEVE -> R.string.extras_cond_snow
        Condicion.VIENTO -> R.string.extras_cond_wind
    },
)

/** "16 degrees, sunny" */
fun ClimaDato.sentence(context: Context): String = context.getString(R.string.extras_weather_now, tempC, condicion.label(context))
