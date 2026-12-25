// ClimaNow.kt: the weather right now from Open-Meteo (no key). Off until the person turns it on. Uses the approximate
// location (coarse, rounded to 1 decimal, about 10 km) or a city typed by hand, and keeps the answer 30 minutes.

package com.mochyy.mochymusic.extras.clima

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlin.math.roundToInt

enum class Condicion { SOL, NUBES, NIEBLA, LLUVIA, TORMENTA, NIEVE, VIENTO }

data class ClimaDato(val tempC: Int, val condicion: Condicion, val lugar: String?)

object ClimaNow {
    private const val PREFS = "dezzy_clima"
    private const val CACHE_MS = 30 * 60 * 1000L
    private const val WIND_KMH = 35.0

    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun isEnabled(context: Context): Boolean = prefs(context).getBoolean("enabled", false)

    fun setEnabled(context: Context, on: Boolean) {
        prefs(context).edit().putBoolean("enabled", on).apply()
    }

    /** The city typed by hand; empty means "use the approximate location". */
    fun city(context: Context): String = prefs(context).getString("city", "").orEmpty()

    fun setCity(context: Context, city: String) {
        prefs(context).edit().putString("city", city.trim().take(60)).remove("cache_at").apply()
    }

    fun hasLocationPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    /** The weather, or null when it is off, there is no place to ask about or there is no network. */
    suspend fun current(context: Context): ClimaDato? = withContext(Dispatchers.IO) {
        if (!isEnabled(context)) return@withContext null
        val p = prefs(context)
        val now = System.currentTimeMillis()
        val key = city(context).ifEmpty { "gps" }
        if (p.getString("cache_key", null) == key && now - p.getLong("cache_at", 0L) < CACHE_MS) {
            return@withContext ClimaDato(
                p.getInt("cache_temp", 0),
                runCatching { Condicion.valueOf(p.getString("cache_cond", "") ?: "") }.getOrDefault(Condicion.SOL),
                p.getString("cache_place", null)?.takeIf { it.isNotEmpty() },
            )
        }
        val fresh = runCatching { fetch(context) }.getOrNull()
        if (fresh == null) {
            // an old answer is better than none while offline
            if (p.getString("cache_key", null) == key && p.contains("cache_temp")) {
                return@withContext ClimaDato(
                    p.getInt("cache_temp", 0),
                    runCatching { Condicion.valueOf(p.getString("cache_cond", "") ?: "") }.getOrDefault(Condicion.SOL),
                    p.getString("cache_place", null)?.takeIf { it.isNotEmpty() },
                )
            }
            return@withContext null
        }
        p.edit()
            .putString("cache_key", key).putLong("cache_at", now)
            .putInt("cache_temp", fresh.tempC).putString("cache_cond", fresh.condicion.name)
            .putString("cache_place", fresh.lugar.orEmpty()).apply()
        fresh
    }

    private fun fetch(context: Context): ClimaDato? {
        val typed = city(context)
        val lat: Double
        val lon: Double
        var place: String? = null
        if (typed.isNotEmpty()) {
            val geo = JSONObject(get("https://geocoding-api.open-meteo.com/v1/search?count=1&name=${URLEncoder.encode(typed, "UTF-8")}"))
            val hit = geo.optJSONArray("results")?.optJSONObject(0) ?: return null
            lat = hit.getDouble("latitude")
            lon = hit.getDouble("longitude")
            place = hit.optString("name").ifEmpty { typed }
        } else {
            val loc = lastCoarse(context) ?: return null
            lat = Math.round(loc.first * 10) / 10.0
            lon = Math.round(loc.second * 10) / 10.0
        }
        val json = JSONObject(get("https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon&current=temperature_2m,weather_code,wind_speed_10m"))
        val cur = json.optJSONObject("current") ?: return null
        val temp = cur.getDouble("temperature_2m").roundToInt()
        val wind = cur.optDouble("wind_speed_10m", 0.0)
        return ClimaDato(temp, condicionDe(cur.optInt("weather_code", 0), wind), place)
    }

    internal fun condicionDe(code: Int, windKmh: Double): Condicion = when (code) {
        0, 1, 2, 3 -> if (windKmh >= WIND_KMH) Condicion.VIENTO else if (code <= 1) Condicion.SOL else Condicion.NUBES
        45, 48 -> Condicion.NIEBLA
        in 51..67, in 80..82 -> Condicion.LLUVIA
        in 71..77, 85, 86 -> Condicion.NIEVE
        in 95..99 -> Condicion.TORMENTA
        else -> Condicion.NUBES
    }

    @SuppressLint("MissingPermission")
    private fun lastCoarse(context: Context): Pair<Double, Double>? {
        if (!hasLocationPermission(context)) return null
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        val best = lm.getProviders(true)
            .mapNotNull { runCatching { lm.getLastKnownLocation(it) }.getOrNull() }
            .maxByOrNull { it.time } ?: return null
        return best.latitude to best.longitude
    }

    private fun get(url: String): String {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 8000
        c.readTimeout = 8000
        return try {
            c.inputStream.bufferedReader().use { it.readText() }
        } finally {
            c.disconnect()
        }
    }
}
