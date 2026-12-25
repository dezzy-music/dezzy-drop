// MusicMapShapes.kt: which country every dot of the globe belongs to, and the dotted outline of each country.
// The data is res/raw/music_map_shapes.bin, made by tools/world-dots/generate_map_shapes.py from Natural Earth (public domain).

package com.mochyy.mochymusic.musicmap

import android.content.Context
import com.mochyy.mochymusic.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.DataInputStream
import kotlin.math.cos
import kotlin.math.sin

/** The outline of one country as a honeycomb of dots; odd rows sit half a column to the right. */
internal class CountryShape(
    val west: Float, val south: Float, val east: Float, val north: Float,
    val cols: Int, val rows: Int, private val bits: ByteArray,
) {
    fun has(col: Int, row: Int): Boolean {
        val i = row * cols + col
        return (bits[i shr 3].toInt() shr (7 - (i and 7))) and 1 == 1
    }

    /** Where a point of the globe falls inside the country box, 0..1 from the north west corner. */
    fun u(lon: Float): Float = (((if (lon < west - 1f) lon + 360f else lon) - west) / (east - west).coerceAtLeast(0.01f)).coerceIn(0f, 1f)
    fun v(lat: Float): Float = ((north - lat) / (north - south).coerceAtLeast(0.01f)).coerceIn(0f, 1f)
}

/** [vectors] holds x, y, z of each dot on a sphere of radius 1; [owner] is the position in [codes], or -1. */
internal class MapShapes(
    val lon: FloatArray, val lat: FloatArray, val vectors: FloatArray, val owner: IntArray,
    val codes: List<String>, val shapes: List<CountryShape>,
) {
    val size: Int get() = lon.size
    fun shape(code: String): CountryShape? = shapes.getOrNull(codes.indexOf(code))

    companion object {
        @Volatile private var cached: MapShapes? = null
        private val lock = Mutex()

        suspend fun load(context: Context): MapShapes = cached ?: lock.withLock {
            cached ?: withContext(Dispatchers.IO) {
                context.resources.openRawResource(R.raw.music_map_shapes).use { read(DataInputStream(it.buffered())) }
            }.also { cached = it }
        }

        private fun read(data: DataInputStream): MapShapes {
            val n = data.readInt()
            val lon = FloatArray(n)
            val lat = FloatArray(n)
            val vectors = FloatArray(n * 3)
            val owner = IntArray(n)
            for (i in 0 until n) {
                lon[i] = data.readShort() / 100f
                lat[i] = data.readShort() / 100f
                owner[i] = data.readUnsignedByte().let { if (it == 255) -1 else it }
                val a = Math.toRadians(lon[i].toDouble()).toFloat()
                val b = Math.toRadians(lat[i].toDouble()).toFloat()
                vectors[i * 3] = cos(b) * cos(a)
                vectors[i * 3 + 1] = cos(b) * sin(a)
                vectors[i * 3 + 2] = sin(b)
            }
            val count = data.readUnsignedByte()
            val codes = ArrayList<String>(count)
            val shapes = ArrayList<CountryShape>(count)
            repeat(count) {
                codes += String(ByteArray(2).also(data::readFully), Charsets.US_ASCII)
                val west = data.readShort() / 100f
                val south = data.readShort() / 100f
                val east = data.readShort() / 100f
                val north = data.readShort() / 100f
                val cols = data.readUnsignedByte()
                val rows = data.readUnsignedByte()
                shapes += CountryShape(west, south, east, north, cols, rows, ByteArray((cols * rows + 7) / 8).also(data::readFully))
            }
            return MapShapes(lon, lat, vectors, owner, codes, shapes)
        }
    }
}
