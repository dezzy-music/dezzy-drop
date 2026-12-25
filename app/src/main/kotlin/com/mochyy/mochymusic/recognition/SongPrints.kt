// SongPrints.kt: finds a song among the ones saved on this phone, with no internet. Each saved song leaves a small file of
// prints (about 8 KB a minute) in the app's own folder; a recording is compared with all of them.

package com.mochyy.mochymusic.recognition

import android.content.Context
import com.mochyy.mochymusic.lyrics.AudioPrinter
import com.mochyy.mochymusic.lyrics.AudioPrints
import timber.log.Timber
import java.io.File
import java.nio.ByteBuffer
import java.nio.ShortBuffer
import java.util.UUID

/** Where a recording belongs: the song and the moment of it the recording starts at. */
internal class PrintHit(val songId: String, val startMs: Long, val errors: Float)

/** Looks for one recording in many songs, one after another, so only one song's prints are in memory at a time. */
internal class PrintSearch(private val sample: AudioPrints) {
    // every print of the recording and its one-bit slips, with the frame it was heard at, sorted by print
    private val probes: LongArray = LongArray(sample.loud.count { it } * 33).also { out ->
        var at = 0
        for (frame in 0 until sample.size) {
            if (!sample.loud[frame]) continue
            for (bit in -1 until 32) {
                val print = if (bit < 0) sample.prints[frame] else sample.prints[frame] xor (1 shl bit)
                out[at++] = (print.toLong() shl 32) or frame.toLong()
            }
        }
        out.sort()
    }

    // says "not in the recording" for nearly every print without searching the list
    private val seen = LongArray(1 shl (FilterBits - 6)).also { bits ->
        for (probe in probes) slot((probe shr 32).toInt()).let { bits[it ushr 6] = bits[it ushr 6] or (1L shl (it and 63)) }
    }

    var best: PrintHit? = null
        private set

    fun look(songId: String, song: AudioPrints) {
        if (song.size < sample.size / 2) return
        val votes = IntArray(song.size + sample.size)
        for (at in 0 until song.size) {
            if (!song.loud[at]) continue
            val print = song.prints[at]
            val slot = slot(print)
            if (seen[slot ushr 6] and (1L shl (slot and 63)) == 0L) continue
            var i = firstOf(print)
            while (i < probes.size && (probes[i] shr 32).toInt() == print) {
                votes[at - probes[i].toInt() + sample.size]++
                i++
            }
        }
        repeat(MaxCandidates) {
            var top = -1
            var topVotes = 1
            for (i in 1 until votes.size - 1) {
                val near = votes[i - 1] + votes[i] + votes[i + 1]
                if (near > topVotes) {
                    topVotes = near
                    top = i
                }
            }
            if (top < 0) return
            for (offset in top - sample.size - 1..top - sample.size + 1) {
                val errors = errors(song, offset)
                if (errors <= (if (sample.size >= LongSample) MaxErrors else MaxErrorsShort) && errors < (best?.errors ?: Float.MAX_VALUE)) {
                    best = PrintHit(songId, (song.originMs + offset * AudioPrints.FrameMs).coerceAtLeast(0), errors)
                }
            }
            for (i in maxOf(0, top - 3)..minOf(votes.lastIndex, top + 3)) votes[i] = 0
        }
    }

    // how many of the 32 bits differ on average with the recording laid on that part of the song
    private fun errors(song: AudioPrints, offset: Int): Float {
        var errors = 0
        var compared = 0
        for (frame in 0 until sample.size) {
            val at = frame + offset
            if (!sample.loud[frame] || at !in 0 until song.size) continue
            errors += Integer.bitCount(sample.prints[frame] xor song.prints[at])
            compared++
        }
        return if (compared < maxOf(MinCompared, sample.size / 2)) Float.MAX_VALUE else errors.toFloat() / compared
    }

    private fun firstOf(print: Int): Int {
        val wanted = print.toLong() shl 32
        var low = 0
        var high = probes.size
        while (low < high) {
            val middle = (low + high) ushr 1
            if (probes[middle] < wanted) low = middle + 1 else high = middle
        }
        return low
    }

    private fun slot(print: Int): Int = (print * -0x61c88647) ushr (32 - FilterBits)

    companion object {
        private const val FilterBits = 20
        private const val MaxCandidates = 3

        // unrelated music differs in 16 bits of 32; through a loudspeaker and a microphone the same music stays around 8 to 11
        private const val MaxErrors = 11f
        private const val MaxErrorsShort = 9.5f
        private const val LongSample = 180
        private const val MinCompared = 45

        /** The prints of a recording at [SoundTap.SampleRate], or null when it is too short. */
        fun printsOf(samples: ShortArray): AudioPrints? =
            AudioPrinter(MinFrames).run {
                feed(ShortBuffer.wrap(samples), 1, SoundTap.SampleRate, 0)
                finish()
            }

        private const val MinFrames = 60
    }
}

/** The prints kept on the phone, one file per song. */
internal object SongPrints {
    private const val Version = 1

    private fun folder(context: Context) = File(context.filesDir, "recognize/prints")

    private fun file(context: Context, songId: String) =
        File(folder(context), UUID.nameUUIDFromBytes(songId.toByteArray()).toString())

    fun has(context: Context, songId: String): Boolean = file(context, songId).exists()

    /** Keeps a song's prints; null leaves a mark, so a song that can't be read isn't tried every day. */
    fun save(context: Context, songId: String, prints: AudioPrints?) {
        val target = file(context, songId)
        target.parentFile?.mkdirs()
        val part = File(target.path + ".part")
        part.writeBytes(write(songId, prints))
        if (!part.renameTo(target)) part.delete()
    }

    /** Forgets the songs that are no longer on the phone. */
    fun keepOnly(context: Context, songIds: Collection<String>) {
        val names = songIds.mapTo(HashSet()) { file(context, it).name }
        folder(context).listFiles()?.forEach { if (it.name !in names) it.delete() }
    }

    /** The song among those saved that [samples] was taken from, or null. */
    fun find(context: Context, samples: ShortArray): PrintHit? {
        val files = folder(context).listFiles()?.filter { !it.name.endsWith(".part") }.orEmpty()
        if (files.isEmpty()) return null
        val search = PrintSearch(PrintSearch.printsOf(samples) ?: return null)
        for (file in files) {
            runCatching { read(file.readBytes()) }
                .onFailure { Timber.tag("Recognize").w(it, "unreadable prints") }
                .getOrNull()?.let { (id, prints) -> search.look(id, prints) }
        }
        return search.best
    }

    internal fun write(songId: String, prints: AudioPrints?): ByteArray {
        val id = songId.toByteArray()
        val size = prints?.size ?: 0
        val out = ByteBuffer.allocate(4 + 4 + id.size + 8 + 4 + size * 4 + (size + 7) / 8)
        out.putInt(Version).putInt(id.size).put(id).putLong(prints?.originMs ?: 0L).putInt(size)
        if (prints != null) {
            prints.prints.forEach { out.putInt(it) }
            for (from in 0 until size step 8) {
                var byte = 0
                for (bit in 0 until 8) if (from + bit < size && prints.loud[from + bit]) byte = byte or (1 shl bit)
                out.put(byte.toByte())
            }
        }
        return out.array()
    }

    internal fun read(bytes: ByteArray): Pair<String, AudioPrints>? {
        val input = ByteBuffer.wrap(bytes)
        if (input.int != Version) return null
        val id = ByteArray(input.int).also { input.get(it) }.decodeToString()
        val origin = input.long
        val size = input.int
        if (size == 0) return null
        val prints = IntArray(size) { input.int }
        val start = input.position()
        return id to AudioPrints(prints, BooleanArray(size) { bytes[start + it / 8].toInt() shr (it % 8) and 1 == 1 }, origin)
    }
}
