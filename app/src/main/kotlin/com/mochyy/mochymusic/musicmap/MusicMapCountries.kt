/*
 * Dezzy Project Original (2026)
 * Dezzy (github.com/dezzy-music)
 * Licensed Under GPL-3.0 | see git history for contributors
 */

package com.mochyy.mochymusic.musicmap

import android.content.Context
import com.mochyy.mochymusic.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.DataInputStream
import java.util.Locale
import com.mochyy.mochymusic.i18n.appText

internal data class Country(
    val code: String,
    private val fallbackName: String,
    val latitude: Double,
    val longitude: Double,
    val minZoom: Double = 0.0,
) {
    /** The country name in the app language, worked out each time it is read so a language change shows. */
    val name: String
        get() = if (code == "ZZ") appText(R.string.radio_world)
        else Locale.forLanguageTag("und-" + code).getDisplayCountry(Locale.getDefault()).ifBlank { fallbackName }
}

internal object MusicMapCountries {
    val WORLD = Country("ZZ", "Mundial", 15.0, 0.0)

    private fun chartCountry(code: String, lat: Double, lon: Double): Country =
        Country(code, Locale.forLanguageTag("und-" + code).getDisplayCountry(Locale.getDefault()).ifBlank { code }, lat, lon)

    val ALL: List<Country> = listOf(
        Country("US", "Estados Unidos", 39.8, -98.6),
        Country("MX", "México", 23.6, -102.5),
        Country("ES", "España", 40.4, -3.7),
        Country("GB", "Reino Unido", 54.0, -2.0),
        Country("BR", "Brasil", -14.2, -51.9),
        Country("AR", "Argentina", -38.4, -63.6),
        Country("CO", "Colombia", 4.6, -74.1),
        Country("CL", "Chile", -35.7, -71.5),
        Country("FR", "Francia", 46.6, 2.2),
        Country("DE", "Alemania", 51.2, 10.4),
        Country("IT", "Italia", 41.9, 12.6),
        Country("JP", "Japón", 36.2, 138.3),
        Country("KR", "Corea del Sur", 35.9, 127.8),
        Country("IN", "India", 20.6, 78.9),
        Country("CA", "Canadá", 56.1, -106.3),
        Country("AU", "Australia", -25.3, 133.8),
        Country("PE", "Perú", -9.2, -75.0),
        Country("EC", "Ecuador", -1.8, -78.2, minZoom = 4.0),
        Country("BO", "Bolivia", -16.3, -63.6, minZoom = 4.0),
        Country("PY", "Paraguay", -23.4, -58.4, minZoom = 4.0),
        Country("UY", "Uruguay", -32.5, -55.8, minZoom = 4.0),
        Country("GT", "Guatemala", 15.8, -90.2, minZoom = 4.0),
        Country("SV", "El Salvador", 13.8, -88.9, minZoom = 5.0),
        Country("HN", "Honduras", 15.2, -86.2, minZoom = 5.0),
        Country("CR", "Costa Rica", 9.7, -83.8, minZoom = 4.5),
        Country("DO", "República Dominicana", 18.7, -70.2, minZoom = 4.0),
        Country("PT", "Portugal", 39.4, -8.2, minZoom = 4.0),
        Country("NL", "Países Bajos", 52.1, 5.3, minZoom = 4.0),
        Country("SE", "Suecia", 62.0, 15.0),
        Country("PL", "Polonia", 51.9, 19.1, minZoom = 4.0),
        Country("UA", "Ucrania", 48.4, 31.2, minZoom = 4.0),
        Country("RU", "Rusia", 61.5, 95.0),
        Country("TR", "Turquía", 39.0, 35.2),
        Country("EG", "Egipto", 26.8, 30.8),
        Country("SA", "Arabia Saudí", 23.9, 45.1, minZoom = 3.5),
        Country("NG", "Nigeria", 9.1, 8.7),
        Country("ZA", "Sudáfrica", -30.6, 22.9),
        Country("PH", "Filipinas", 12.9, 121.8),
        Country("ID", "Indonesia", -0.8, 113.9),
        Country("NZ", "Nueva Zelanda", -40.9, 174.9),
        chartCountry("AD", 42.51, 1.52),
        chartCountry("AT", 47.60, 14.10),
        chartCountry("BY", 53.70, 27.90),
        chartCountry("BE", 50.80, 4.50),
        chartCountry("BG", 42.70, 25.50),
        chartCountry("CY", 35.10, 33.20),
        chartCountry("CZ", 49.80, 15.50),
        chartCountry("DK", 56.00, 10.00),
        chartCountry("EE", 58.70, 25.60),
        chartCountry("FI", 62.20, 25.70),
        chartCountry("GR", 38.80, 23.00),
        chartCountry("HK", 22.32, 114.17),
        chartCountry("HU", 47.10, 19.50),
        chartCountry("IS", 64.90, -18.60),
        chartCountry("IE", 53.40, -8.10),
        chartCountry("IL", 31.50, 34.90),
        chartCountry("KZ", 48.20, 67.30),
        chartCountry("LV", 56.90, 24.60),
        chartCountry("LT", 55.20, 24.00),
        chartCountry("LU", 49.80, 6.10),
        chartCountry("MY", 4.20, 102.30),
        chartCountry("MT", 35.90, 14.40),
        chartCountry("MA", 31.80, -7.10),
        chartCountry("NI", 12.90, -85.10),
        chartCountry("NO", 62.20, 10.60),
        chartCountry("PK", 30.40, 69.30),
        chartCountry("PA", 8.60, -80.80),
        chartCountry("RO", 45.90, 24.90),
        chartCountry("SG", 1.35, 103.82),
        chartCountry("SK", 48.70, 19.70),
        chartCountry("CH", 46.80, 8.20),
        chartCountry("TW", 23.70, 120.90),
        chartCountry("TH", 15.20, 101.00),
        chartCountry("AE", 24.20, 54.40),
        chartCountry("VE", 7.10, -66.30),
        chartCountry("VN", 16.20, 107.80),
    )

    private val byCode = ALL.associateBy { it.code }

    fun find(code: String): Country? = byCode[code.uppercase()] ?: if (code == WORLD.code) WORLD else null
}

/**
 * Puntos de tierra del mundo cargados desde `res/raw/world_dots.bin` (Natural Earth 110m).
 * Array plano `[lon0, lat0, lon1, lat1, ...]` para no crear miles de objetos en memoria.
 */
internal object WorldDots {
    @Volatile
    private var cached: FloatArray? = null

    private val vectorLock = kotlinx.coroutines.sync.Mutex()
    private var cachedVectors: FloatArray? = null

    suspend fun vectors(context: Context): FloatArray = vectorLock.withLock {
        cachedVectors ?: withContext(Dispatchers.Default) {
            val coords = load(context)
            val packed = FloatArray(coords.size / 2 * 3)
            for (i in 0 until coords.size / 2) {
                val lon = coords[i * 2] * (Math.PI / 180).toFloat()
                val lat = coords[i * 2 + 1] * (Math.PI / 180).toFloat()
                val cosLat = kotlin.math.cos(lat)
                packed[i * 3] = cosLat * kotlin.math.cos(lon)
                packed[i * 3 + 1] = cosLat * kotlin.math.sin(lon)
                packed[i * 3 + 2] = kotlin.math.sin(lat)
            }
            packed
        }.also { cachedVectors = it }
    }

    suspend fun load(context: Context): FloatArray {
        cached?.let { return it }
        return withContext(Dispatchers.IO) {
            cached?.let { return@withContext it }
            val result = context.resources.openRawResource(R.raw.world_dots).use { stream ->
                val data = DataInputStream(stream.buffered())
                val count = data.readInt()
                val arr = FloatArray(count * 2)
                for (i in 0 until count) {
                    arr[i * 2] = data.readShort() / 100f
                    arr[i * 2 + 1] = data.readShort() / 100f
                }
                arr
            }
            cached = result
            result
        }
    }
}
