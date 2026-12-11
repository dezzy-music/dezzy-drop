package com.mochyy.mochymusic.musicmap

import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

internal data class OrthoPoint(
    val x: Float,
    val y: Float,
    val cosC: Float,
)

internal data class FlatBounds(
    val lonMin: Float = -180f,
    val lonMax: Float = 180f,
    val latMax: Float = 82f,
    val latMin: Float = -56f,
)

internal object MusicMapProjection {
    private const val DEG_TO_RAD = (PI / 180.0).toFloat()
    private const val RAD_TO_DEG = (180.0 / PI).toFloat()

    /**
     * Proyección ortográfica normalizada (radio = 1).
     * `cosC > 0` indica que el punto está en la cara visible del globo.
     */
    fun orthographic(
        lonDeg: Float,
        latDeg: Float,
        centerLonDeg: Float,
        centerLatDeg: Float,
    ): OrthoPoint {
        val lo = lonDeg * DEG_TO_RAD
        val la = latDeg * DEG_TO_RAD
        val l0 = centerLonDeg * DEG_TO_RAD
        val p0 = centerLatDeg * DEG_TO_RAD

        val sinLa = sin(la)
        val cosLa = cos(la)
        val sinP0 = sin(p0)
        val cosP0 = cos(p0)
        val dLon = lo - l0
        val cosDLon = cos(dLon)

        val cosC = sinP0 * sinLa + cosP0 * cosLa * cosDLon
        val x = cosLa * sin(dLon)
        val y = cosP0 * sinLa - sinP0 * cosLa * cosDLon
        return OrthoPoint(x = x, y = y, cosC = cosC)
    }

    /**
     * Inversa de la proyección ortográfica normalizada: `(x, y)` en `[-1, 1]` -> `(lonDeg, latDeg)`.
     * Devuelve `null` si el punto cae fuera del disco del globo.
     */
    fun inverseOrthographic(
        x: Float,
        y: Float,
        centerLonDeg: Float,
        centerLatDeg: Float,
    ): Pair<Float, Float>? {
        val rho = sqrt(x * x + y * y)
        if (rho > 1f) return null
        if (rho < 1e-6f) return centerLonDeg to centerLatDeg

        val c = asin(rho.coerceIn(-1f, 1f))
        val sinC = sin(c)
        val cosC = cos(c)
        val p0 = centerLatDeg * DEG_TO_RAD
        val l0 = centerLonDeg * DEG_TO_RAD
        val sinP0 = sin(p0)
        val cosP0 = cos(p0)

        val lat = asin((cosC * sinP0 + (y * sinC * cosP0) / rho).coerceIn(-1f, 1f))
        val lon = l0 + atan2(x * sinC, rho * cosP0 * cosC - y * sinP0 * sinC)
        return normalizeLon(lon * RAD_TO_DEG) to (lat * RAD_TO_DEG)
    }

    /** Proyección equirectangular dentro de [bounds] y tamaño `[width, height]`. */
    fun equirectangular(
        lonDeg: Float,
        latDeg: Float,
        width: Float,
        height: Float,
        bounds: FlatBounds = FlatBounds(),
    ): Pair<Float, Float> {
        val x = (lonDeg - bounds.lonMin) / (bounds.lonMax - bounds.lonMin) * width
        val y = (bounds.latMax - latDeg) / (bounds.latMax - bounds.latMin) * height
        return x to y
    }

    /** Inversa de la proyección equirectangular: `(x, y)` -> `(lonDeg, latDeg)`. */
    fun inverseEquirectangular(
        x: Float,
        y: Float,
        width: Float,
        height: Float,
        bounds: FlatBounds = FlatBounds(),
    ): Pair<Float, Float> {
        val lon = bounds.lonMin + (x / width) * (bounds.lonMax - bounds.lonMin)
        val lat = bounds.latMax - (y / height) * (bounds.latMax - bounds.latMin)
        return lon to lat
    }

    /**
     * Interpola un punto entre el globo (`morph = 0f`) y el mapa plano (`morph = 1f`).
     */
    fun morphGlobeToFlat(
        lonDeg: Float,
        latDeg: Float,
        globeCx: Float,
        globeCy: Float,
        globeRadius: Float,
        centerLonDeg: Float,
        centerLatDeg: Float,
        flatLeft: Float,
        flatTop: Float,
        flatWidth: Float,
        flatHeight: Float,
        bounds: FlatBounds,
        morph: Float,
    ): Triple<Float, Float, Float> {
        val m = morph.coerceIn(0f, 1f)
        val ortho = orthographic(lonDeg, latDeg, centerLonDeg, centerLatDeg)
        val gx = globeCx + ortho.x * globeRadius
        val gy = globeCy - ortho.y * globeRadius
        val (fxRaw, fyRaw) = equirectangular(lonDeg, latDeg, flatWidth, flatHeight, bounds)
        val fx = flatLeft + fxRaw
        val fy = flatTop + fyRaw

        val x = gx + (fx - gx) * m
        val y = gy + (fy - gy) * m
        val visibility = if (m <= 0.01f) {
            ortho.cosC
        } else {
            // Al desenrollarse hacia el mapa plano, la cara trasera va apareciendo suave.
            val backFade = ((m - 0.15f) / 0.55f).coerceIn(0f, 1f)
            if (ortho.cosC > 0f) ortho.cosC else backFade * 0.85f
        }
        return Triple(x, y, visibility)
    }

    private fun normalizeLon(lon: Float): Float {
        var v = (lon + 180f) % 360f
        if (v < 0f) v += 360f
        return v - 180f
    }
}
