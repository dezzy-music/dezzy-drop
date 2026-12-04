// Geohash.kt: a small geohash (encode, centre, 8 neighbours, distance, direction) for "Cerca de ti" and the map.
// Only the zone is ever shared: 6 characters (a cell of about 1.2 x 0.6 km), never the exact place. Nothing here logs.

package com.mochyy.mochymusic.social

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

object Geohash {
    private const val ALPHABET = "0123456789bcdefghjkmnpqrstuvwxyz"
    private const val EARTH_KM = 6371.0

    /** What [approxKm] answers when the zones are further than [FAR_AFTER_KM]: shown as "more than 10 km". */
    const val FAR_KM = 11
    const val FAR_AFTER_KM = 10

    /** The middle of a zone. */
    data class Point(val lat: Double, val lon: Double)

    /** True when [hash] is 1 to 12 characters of the geohash alphabet (lowercase). */
    fun isValid(hash: String): Boolean = hash.length in 1..12 && hash.all { it in ALPHABET }

    /** The zone that holds a place, [precision] characters long. */
    fun encode(lat: Double, lon: Double, precision: Int = 6): String {
        require(precision in 1..12)
        var latMin = -90.0
        var latMax = 90.0
        var lonMin = -180.0
        var lonMax = 180.0
        val out = StringBuilder(precision)
        var bit = 0
        var index = 0
        var evenBit = true // the first bit is longitude
        val clampedLat = lat.coerceIn(-90.0, 90.0)
        val clampedLon = lon.coerceIn(-180.0, 180.0)
        while (out.length < precision) {
            if (evenBit) {
                val mid = (lonMin + lonMax) / 2
                if (clampedLon >= mid) {
                    index = index * 2 + 1
                    lonMin = mid
                } else {
                    index *= 2
                    lonMax = mid
                }
            } else {
                val mid = (latMin + latMax) / 2
                if (clampedLat >= mid) {
                    index = index * 2 + 1
                    latMin = mid
                } else {
                    index *= 2
                    latMax = mid
                }
            }
            evenBit = !evenBit
            if (++bit == 5) {
                out.append(ALPHABET[index])
                bit = 0
                index = 0
            }
        }
        return out.toString()
    }

    /** The cell as (lat min, lat max, lon min, lon max); null for text that is not a geohash. */
    private fun bounds(hash: String): DoubleArray? {
        if (!isValid(hash)) return null
        var latMin = -90.0
        var latMax = 90.0
        var lonMin = -180.0
        var lonMax = 180.0
        var evenBit = true
        for (c in hash) {
            val value = ALPHABET.indexOf(c)
            for (shift in 4 downTo 0) {
                val one = (value shr shift) and 1 == 1
                if (evenBit) {
                    val mid = (lonMin + lonMax) / 2
                    if (one) lonMin = mid else lonMax = mid
                } else {
                    val mid = (latMin + latMax) / 2
                    if (one) latMin = mid else latMax = mid
                }
                evenBit = !evenBit
            }
        }
        return doubleArrayOf(latMin, latMax, lonMin, lonMax)
    }

    /** The middle of the zone, or null when [hash] is not a geohash. */
    fun center(hash: String): Point? = bounds(hash)?.let { Point((it[0] + it[1]) / 2, (it[2] + it[3]) / 2) }

    /**
     * The zone [dy] steps north and [dx] steps east of [hash] (negative = south / west); null past a pole or for a bad hash.
     * Longitude wraps around the date line.
     */
    fun shift(hash: String, dy: Int, dx: Int): String? {
        val b = bounds(hash) ?: return null
        val nLat = (b[0] + b[1]) / 2 + dy * (b[1] - b[0])
        if (nLat > 90.0 || nLat < -90.0) return null
        var nLon = (b[2] + b[3]) / 2 + dx * (b[3] - b[2])
        while (nLon >= 180.0) nLon -= 360.0
        while (nLon < -180.0) nLon += 360.0
        return encode(nLat, nLon, hash.length)
    }

    /**
     * The zones around [hash] (up to 8, north first, then clockwise). At the poles the zones that would be
     * past the pole are left out, so there can be fewer than 8.
     */
    fun neighbors(hash: String): List<String> {
        if (!isValid(hash)) return emptyList()
        val steps = listOf(1 to 0, 1 to 1, 0 to 1, -1 to 1, -1 to 0, -1 to -1, 0 to -1, 1 to -1)
        return steps.mapNotNull { (dy, dx) -> shift(hash, dy, dx) }.distinct().filter { it != hash }
    }

    /** The zone and its neighbours: the nine zones "near you" looks at. */
    fun withNeighbors(hash: String): List<String> = listOf(hash) + neighbors(hash)

    /** Straight-line distance between the middles of two zones, in km (haversine); null when one is not a geohash. */
    fun distanceKm(a: String, b: String): Double? {
        val p = center(a) ?: return null
        val q = center(b) ?: return null
        val dLat = Math.toRadians(q.lat - p.lat)
        val dLon = Math.toRadians(q.lon - p.lon)
        val h = sin(dLat / 2) * sin(dLat / 2) +
            cos(Math.toRadians(p.lat)) * cos(Math.toRadians(q.lat)) * sin(dLon / 2) * sin(dLon / 2)
        return 2 * EARTH_KM * atan2(sqrt(h), sqrt(1 - h))
    }

    /**
     * The distance the screens show: whole km, never less than 1 (a zone is about 1 km wide), and [FAR_KM]
     * when it is over [FAR_AFTER_KM] ("more than 10 km"). Two zones tell nothing finer than that.
     */
    fun approxKm(a: String, b: String): Int {
        val km = distanceKm(a, b) ?: return FAR_KM
        if (km > FAR_AFTER_KM) return FAR_KM
        return max(1, km.roundToInt())
    }

    /** Direction from zone [from] to zone [to], in degrees clockwise from north (0 to 360); 0 for the same zone. */
    fun bearing(from: String, to: String): Double {
        val p = center(from) ?: return 0.0
        val q = center(to) ?: return 0.0
        if (from == to) return 0.0
        val lat1 = Math.toRadians(p.lat)
        val lat2 = Math.toRadians(q.lat)
        val dLon = Math.toRadians(q.lon - p.lon)
        val y = sin(dLon) * cos(lat2)
        val x = cos(lat1) * sin(lat2) - sin(lat1) * cos(lat2) * cos(dLon)
        val degrees = atan2(y, x) * 180.0 / PI
        return (degrees + 360.0) % 360.0
    }

    /** Is this a real place on Earth? (a reading that is not is thrown away) */
    fun isPlace(lat: Double, lon: Double): Boolean =
        !lat.isNaN() && !lon.isNaN() && abs(lat) <= 90.0 && abs(lon) <= 180.0
}
