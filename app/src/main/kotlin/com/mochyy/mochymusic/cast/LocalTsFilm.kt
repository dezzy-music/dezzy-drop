// LocalTsFilm.kt

package com.mochyy.mochymusic.cast

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.Locale
import kotlin.coroutines.coroutineContext

/**
 * A film saved on the phone as one long MPEG-TS (downloads of streamed films are, often under a .mp4 name), which a Chromecast does
 * not open. The file is read once to find where its pieces can start; [HlsToFmp4] then repackages those pieces like the ones of a
 * film on the internet. Nothing is copied or re-encoded.
 */
internal class LocalTsFilm private constructor(
    private val open: (Long) -> InputStream?,
    private val length: Long,
    private val tables: ByteArray,
    private val videoPid: Int,
    private val pieces: List<Piece>,
) {
    class Piece(val start: Long, val end: Long, val durationSec: Double, val jump: Boolean)

    val pieceCount: Int get() = pieces.size
    internal val totalDurationMs: Long get() = (pieces.sumOf { it.durationSec } * 1000.0).toLong()

    internal fun tsPlaylistBytes(): ByteArray {
        val target = maxOf(kotlin.math.ceil(pieces.maxOfOrNull { it.durationSec } ?: 4.0).toInt(), 1)
        val sb = StringBuilder("#EXTM3U\n#EXT-X-VERSION:3\n#EXT-X-TARGETDURATION:$target\n#EXT-X-PLAYLIST-TYPE:VOD\n#EXT-X-MEDIA-SEQUENCE:0\n")
        pieces.forEachIndexed { idx, p ->
            if (p.jump) sb.append("#EXT-X-DISCONTINUITY\n")
            sb.append("#EXTINF:").append(String.format(Locale.US, "%.5f", p.durationSec)).append(",\n")
            sb.append("seg").append(idx).append(".ts\n")
        }
        return sb.append("#EXT-X-ENDLIST\n").toString().toByteArray(Charsets.UTF_8)
    }

    internal suspend fun tsPieceBytes(index: Int): ByteArray = withContext(Dispatchers.IO) {
        val p = pieces[index]
        piece(p.start, p.end)
    }

    internal fun probeFirstPiece(): TsParsed? {
        val p = pieces.firstOrNull() ?: return null
        return runCatching {
            val raw = piece(p.start, p.end)
            val aligned = CastDeviceFormat.stripTsLeadingBytes(raw) ?: return@runCatching null
            TsDemuxer.parse(aligned, firstAligned = true)
        }.getOrNull()
    }
    private val audioPids by lazy {
        TsDemuxer.parse(tables, firstAligned = true).streams.filter { it.isAudio }.map { it.pid }.toSet()
    }

    internal fun mux(
        scope: CoroutineScope, options: HlsOptions = HlsOptions(),
        transcoderFactory: (() -> AudioToAacTranscoder)? = null,
    ): HlsToFmp4 = HlsToFmp4(ListUrl, ::fetch, scope, options, transcoderFactory).also { it.localFilm = this }

    internal data class Window(val data: ByteArray, val endOfPiece: Int)

    /** Retain audio from before the cut and enough packets after it to finish access units that cross it. */
    internal suspend fun window(index: Int): Window = withContext(Dispatchers.IO) {
        val current = pieces[index]
        val previous = pieces.getOrNull(index - 1)?.takeUnless { current.jump }
        val next = pieces.getOrNull(index + 1)?.takeUnless { it.jump }
        val from = previous?.start ?: current.start
        val input = open(from) ?: throw IOException("the file can't be opened")
        val out = ByteArrayOutputStream((current.end - current.start).toInt() + tables.size)
        out.write(tables)
        val tailStarts = HashMap<Int, Int>()
        var tail = 0
        var endOfPiece = -1
        input.use {
            val packets = TsPacketSync.Reader(it, from, firstAligned = true)
            while (packets.advance()) {
                val data = packets.data
                val at = packets.index
                val pid = pidOf(data, at)
                if (packets.offset < current.start && pid !in audioPids) continue
                if (packets.offset >= current.end) {
                    if (endOfPiece < 0) endOfPiece = out.size()
                    if (next == null || packets.offset >= next.end || tail++ >= WindowTailPackets) break
                    if (pid != videoPid && pid !in audioPids) continue
                    if (startsUnit(data, at)) tailStarts.merge(pid, 1, Int::plus)
                    if ((tailStarts[pid] ?: 0) >= 2) {
                        if ((tailStarts[videoPid] ?: 0) >= 2 && audioPids.all { (tailStarts[it] ?: 0) >= 2 }) break
                        continue
                    }
                }
                if (out.size().toLong() >= MaxPieceBytes + WindowTailPackets * Packet) throw IOException("Local TS window is too large")
                out.write(data, at, Packet)
            }
        }
        Window(out.toByteArray(), if (endOfPiece >= 0) endOfPiece else out.size())
    }

    /** what [HlsToFmp4] asks for: the list of pieces, or the bytes of one */
    suspend fun fetch(url: String, range: LongRange?): ByteArray = withContext(Dispatchers.IO) {
        if (url == ListUrl) return@withContext list().toByteArray(Charsets.UTF_8)
        val r = range ?: throw IOException("no range")
        piece(r.first, r.last + 1)
    }

    private fun list(): String {
        val sb = StringBuilder("#EXTM3U\n#EXT-X-MEDIA-SEQUENCE:0\n")
        for (p in pieces) {
            if (p.jump) sb.append("#EXT-X-DISCONTINUITY\n")
            sb.append("#EXTINF:").append(String.format(Locale.US, "%.5f", p.durationSec)).append(",\n")
            sb.append("#EXT-X-BYTERANGE:").append(p.end - p.start).append('@').append(p.start).append("\nfilm.ts\n")
        }
        return sb.append("#EXT-X-ENDLIST\n").toString()
    }

    private fun piece(start: Long, end: Long): ByteArray {
        if (end - start !in 1..MaxPieceBytes) throw IOException("Invalid local TS range")
        val out = ByteArrayOutputStream((end - start).toInt() + tables.size + TailPackets * Packet)
        out.write(tables)
        val input = open(start) ?: throw IOException("the file can't be opened")
        input.use {
            val packets = TsPacketSync.Reader(it, start, firstAligned = true)
            val finished = HashSet<Int>()
            var tail = 0
            while (packets.advance()) {
                val at = packets.index
                val data = packets.data
                if (packets.offset < end) {
                    out.write(data, at, Packet)
                    continue
                }
                // Complete audio PES packets split by the video cut, including across foreign prefixes.
                if (end == length || tail++ >= TailPackets) break
                val pid = pidOf(data, at)
                if (pid == videoPid || pid < 0x20 || pid == 0x1FFF || pid in finished) continue
                if (startsUnit(data, at)) finished.add(pid) else out.write(data, at, Packet)
            }
        }
        return out.toByteArray()
    }

    fun writeIndex(stream: OutputStream) {
        val out = DataOutputStream(stream)
        out.writeInt(IndexVersion)
        out.writeLong(length)
        out.writeInt(videoPid)
        out.writeInt(tables.size)
        out.write(tables)
        out.writeInt(pieces.size)
        for (piece in pieces) {
            out.writeLong(piece.start)
            out.writeLong(piece.end)
            out.writeDouble(piece.durationSec)
            out.writeBoolean(piece.jump)
        }
        out.flush()
    }

    companion object {
        const val ListUrl = "file:///film.m3u8"
        private const val Packet = TsPacketSync.Packet
        private const val MaxPieceBytes = 48L * 1024 * 1024
        private const val IndexVersion = 1
        private const val TailPackets = 400
        private const val WindowTailPackets = 8192
        private const val MinPieceTicks = 5L * 90_000L
        private const val BackTicks = 2L * 90_000L
        private const val MaxGapTicks = 60L * 90_000L
        private const val ChunkPackets = 4096

        private fun pidOf(b: ByteArray, p: Int) = ((b[p + 1].toInt() and 0x1F) shl 8) or (b[p + 2].toInt() and 0xFF)
        private fun startsUnit(b: ByteArray, p: Int) = (b[p + 1].toInt() and 0x40) != 0

        fun readIndex(stream: InputStream, length: Long, open: (Long) -> InputStream?): LocalTsFilm? {
            return try {
                val input = DataInputStream(stream)
                if (input.readInt() != IndexVersion || input.readLong() != length) return null
                val videoPid = input.readInt()
                val tableSize = input.readInt()
                if (videoPid !in 1..8190 || tableSize !in Packet..(256 * Packet) || tableSize % Packet != 0) return null
                val tables = ByteArray(tableSize).also(input::readFully)
                val count = input.readInt()
                if (count !in 1..50_000) return null
                val pieces = ArrayList<Piece>(count)
                repeat(count) {
                    val start = input.readLong()
                    val end = input.readLong()
                    val duration = input.readDouble()
                    val jump = input.readBoolean()
                    if (start < 0L || end > length || end - start !in 1..MaxPieceBytes ||
                        duration !in 0.001..300.0 || pieces.lastOrNull()?.let { it.end != start } == true
                    ) return null
                    pieces.add(Piece(start, end, duration, jump))
                }
                if (pieces.last().end != length) return null
                LocalTsFilm(open, length, tables, videoPid, pieces)
            } catch (_: IOException) {
                null
            }
        }

        /** null when the file is not MPEG-TS with a picture (the usual case: an ordinary mp4) */
        suspend fun read(length: Long, open: (Long) -> InputStream?): LocalTsFilm? = withContext(Dispatchers.IO) {
            if (length < Packet * 5L) return@withContext null
            val head = open(0L)?.use { input ->
                val packets = TsPacketSync.Reader(input, 0)
                val clean = ByteArrayOutputStream(Packet * ChunkPackets)
                repeat(ChunkPackets) {
                    if (!packets.advance()) return@use clean.toByteArray()
                    clean.write(packets.data, packets.index, Packet)
                }
                clean.toByteArray()
            } ?: return@withContext null
            val video = TsDemuxer.parse(head).video ?: return@withContext null
            val tables = tablesOf(head, head.size) ?: return@withContext null
            open(0L)?.use { scan(it, length, open, tables, video.pid) }
        }

        private suspend fun scan(
            input: InputStream, length: Long, open: (Long) -> InputStream?, tables: ByteArray, videoPid: Int,
        ): LocalTsFilm? {
            class Cut(val at: Long, val pts: Long, var last: Long)
            val cuts = ArrayList<Cut>()
            val packets = TsPacketSync.Reader(input, 0)
            var checked = 0
            while (packets.advance()) {
                if (checked++ % ChunkPackets == 0) coroutineContext.ensureActive()
                val data = packets.data
                val p = packets.index
                if (pidOf(data, p) != videoPid || !startsUnit(data, p)) continue
                val pts = ptsOf(data, p)
                if (pts < 0L) continue
                val current = cuts.lastOrNull()
                val since = if (current == null) Long.MAX_VALUE else signed33(pts - current.pts)
                // Joined source segments may reset the clock, unlike reordered pictures.
                val restarted = current != null && signed33(pts - current.last) < -BackTicks
                if ((since >= MinPieceTicks || restarted) && startsPicture(data, p)) {
                    cuts.add(Cut(packets.offset, pts, pts))
                } else if (current != null && signed33(pts - current.last) in 1L..MaxGapTicks) {
                    current.last = pts
                }
            }
            if (cuts.isEmpty()) return null

            val pieces = ArrayList<Piece>(cuts.size)
            var jump = false
            for (i in cuts.indices) {
                val c = cuts[i]
                val next = cuts.getOrNull(i + 1)
                val toNext = if (next == null) -1L else signed33(next.pts - c.pts)
                val follows = next != null && toNext in 1L..MaxGapTicks && signed33(next.pts - c.last) >= -BackTicks
                val ticks = if (follows) toNext else signed33(c.last - c.pts).coerceAtLeast(0L) + 3_600L
                pieces.add(Piece(c.at, next?.at ?: length, ticks / 90_000.0, jump))
                jump = !follows
            }
            return LocalTsFilm(open, length, tables, videoPid, pieces)
        }

        // the packets that say what is inside the file, put in front of every piece so each can be read alone
        private fun tablesOf(b: ByteArray, size: Int): ByteArray? {
            val out = ByteArrayOutputStream()
            var pmtPid = -1
            var inTable = false
            var p = 0
            while (p + Packet <= size) {
                if (b[p].toInt() != 0x47) return null
                val pid = pidOf(b, p)
                if (pmtPid < 0 && pid == 0 && startsUnit(b, p)) {
                    val at = payloadOf(b, p)
                    val section = at + 1 + (b.getOrNull(at)?.toInt()?.and(0xFF) ?: return null)
                    val end = p + Packet
                    var o = section + 8
                    while (o + 4 <= end) {
                        val program = ((b[o].toInt() and 0xFF) shl 8) or (b[o + 1].toInt() and 0xFF)
                        if (program != 0) { pmtPid = ((b[o + 2].toInt() and 0x1F) shl 8) or (b[o + 3].toInt() and 0xFF); break }
                        o += 4
                    }
                    if (pmtPid < 0) return null
                    out.write(b, p, Packet)
                } else if (pid == pmtPid) {
                    if (startsUnit(b, p)) {
                        if (inTable) return out.toByteArray()
                        inTable = true
                    }
                    if (inTable) out.write(b, p, Packet)
                } else if (inTable && startsUnit(b, p) && pid >= 0x20) {
                    return out.toByteArray()
                }
                p += Packet
            }
            return if (inTable) out.toByteArray() else null
        }

        private fun payloadOf(b: ByteArray, p: Int): Int =
            if ((b[p + 3].toInt() and 0x20) != 0) p + 5 + (b[p + 4].toInt() and 0xFF) else p + 4

        private fun ptsOf(b: ByteArray, p: Int): Long {
            val o = payloadOf(b, p)
            if (o + 14 > p + Packet || b[o].toInt() != 0 || b[o + 1].toInt() != 0 || b[o + 2].toInt() != 1) return -1L
            if ((b[o + 7].toInt() and 0x80) == 0) return -1L
            return ((b[o + 9].toLong() and 0x0E) shl 29) or ((b[o + 10].toLong() and 0xFF) shl 22) or ((b[o + 11].toLong() and 0xFE) shl 14) or
                ((b[o + 12].toLong() and 0xFF) shl 7) or ((b[o + 13].toLong() and 0xFF) shr 1)
        }

        // a whole picture starts here: the file says so, or the packet carries the headers (or the picture) that only those have
        private fun startsPicture(b: ByteArray, p: Int): Boolean {
            if ((b[p + 3].toInt() and 0x20) != 0 && (b[p + 4].toInt() and 0xFF) > 0 && (b[p + 5].toInt() and 0x40) != 0) return true
            val end = p + Packet
            var i = payloadOf(b, p).let { it + 9 + (b.getOrNull(it + 8)?.toInt()?.and(0xFF) ?: return false) }
            while (i + 3 < end) {
                if (b[i].toInt() == 0 && b[i + 1].toInt() == 0 && b[i + 2].toInt() == 1) {
                    val type = b[i + 3].toInt() and 0x1F
                    if (type == 5 || type == 7) return true
                    i += 3
                } else i++
            }
            return false
        }
    }
}
