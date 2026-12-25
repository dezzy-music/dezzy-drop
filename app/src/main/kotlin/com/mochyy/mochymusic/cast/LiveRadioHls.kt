// LiveRadioHls.kt

package com.mochyy.mochymusic.cast

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.ByteArrayOutputStream
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import kotlin.math.ceil

/**
 * Turns an endless MP3 or ADTS AAC byte stream into a live HLS playlist of about 4 second MPEG-TS segments, without re-encoding.
 * Keeps [windowSize] segments in the playlist plus [keepOld] older ones in memory (a late request still finds its segment).
 * Everything in here is plain JVM; the caller owns the network (open the station, retry, headers) and the HTTP serving.
 */
class LiveRadioHls(
    val codec: AudioCodec,
    private val segmentUrl: (Long) -> String = { "seg$it.ts" },
    private val targetSeconds: Int = 4,
    private val windowSize: Int = 6,
    private val keepOld: Int = 2,
) {
    private class Seg(val seq: Long, val bytes: ByteArray, val durationSec: Double, val discontinuity: Boolean)

    private val lock = Any()
    private val splitter = AudioFrameSplitter(codec, startPts = StartPts)
    private val writer = TsAudioWriter(codec)
    private val segs = ArrayDeque<Seg>()
    private val pending = ArrayList<AudioFrame>()
    private var pendingTicks = 0L
    private var nextSeq = 0L
    private var discontinuityNext = false
    private var evictedDiscontinuities = 0L
    private val produced = MutableStateFlow(0L)
    private val scratch = ArrayList<AudioFrame>()

    /** pushes raw bytes from the station; safe to call from one reader thread while another thread serves requests */
    fun feed(buf: ByteArray, off: Int, n: Int) {
        synchronized(lock) {
            scratch.clear()
            splitter.feed(buf, off, n, scratch)
            for (f in scratch) {
                // close the segment before it would pass the target, so no segment is longer than the target and TARGETDURATION stays put
                if (pending.isNotEmpty() && pendingTicks + f.durationTicks > targetSeconds * 90000L) cut()
                pending.add(f)
                pendingTicks += f.durationTicks
            }
            scratch.clear()
        }
    }

    /** call after a reconnect: closes what was collected and marks the next segment with EXT-X-DISCONTINUITY */
    fun markDiscontinuity() {
        synchronized(lock) {
            splitter.reset()
            if (pending.isNotEmpty()) cut()
            discontinuityNext = true
        }
    }

    /** total segments cut so far, never goes down */
    val segmentsProduced: Long get() = produced.value

    /** waits until at least [count] segments exist; false if [timeoutMs] passes first */
    suspend fun awaitSegments(count: Int, timeoutMs: Long): Boolean =
        withTimeoutOrNull(timeoutMs) { produced.first { it >= count } } != null

    /** the live playlist, null while there is no segment yet */
    fun playlist(): String? = synchronized(lock) {
        if (segs.isEmpty()) return null
        val listed = segs.toList().takeLast(windowSize)
        val first = listed.first()
        val discSeq = evictedDiscontinuities + segs.count { it.seq < first.seq && it.discontinuity }
        var target = targetSeconds
        for (s in listed) target = maxOf(target, ceil(s.durationSec).toInt())
        val sb = StringBuilder("#EXTM3U\n#EXT-X-VERSION:3\n")
        sb.append("#EXT-X-TARGETDURATION:").append(target).append('\n')
        sb.append("#EXT-X-MEDIA-SEQUENCE:").append(first.seq).append('\n')
        if (discSeq > 0) sb.append("#EXT-X-DISCONTINUITY-SEQUENCE:").append(discSeq).append('\n')
        for (s in listed) {
            if (s.discontinuity) sb.append("#EXT-X-DISCONTINUITY\n")
            sb.append("#EXTINF:").append(String.format(java.util.Locale.US, "%.3f", s.durationSec)).append(",\n")
            sb.append(segmentUrl(s.seq)).append('\n')
        }
        sb.toString()
    }

    /** the bytes of one segment, null if it is too old or does not exist yet */
    fun segment(seq: Long): ByteArray? = synchronized(lock) { segs.firstOrNull { it.seq == seq }?.bytes }

    /**
     * Reads [input] until it ends, fails or the coroutine is cancelled; closes it in every case.
     * Returns normally at the end of the stream so the caller can reconnect, call [markDiscontinuity] and pump again.
     */
    suspend fun pump(input: InputStream) {
        coroutineScope {
            // a blocked socket read does not see coroutine cancellation, closing the stream is what wakes it up
            val closer = launch(Dispatchers.Default) {
                try { awaitCancellation() } finally { try { input.close() } catch (_: Exception) { } }
            }
            try {
                withContext(Dispatchers.IO) {
                    val buf = ByteArray(16 * 1024)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val n = try { input.read(buf) } catch (e: CancellationException) { throw e } catch (e: Exception) { -1 }
                        if (n < 0) break
                        if (n > 0) feed(buf, 0, n)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } finally {
                closer.cancel()
            }
        }
    }

    private fun cut() {
        if (pending.isEmpty()) return
        val out = ByteArrayOutputStream(pendingTicks.toInt().coerceAtLeast(0) / 90 + 4096)
        writer.writeSegment(out, pending)
        val s = Seg(nextSeq++, out.toByteArray(), pendingTicks / 90000.0, discontinuityNext)
        discontinuityNext = false
        pending.clear()
        pendingTicks = 0
        segs.addLast(s)
        while (segs.size > windowSize + keepOld) {
            val gone = segs.removeFirst()
            if (gone.discontinuity) evictedDiscontinuities++
        }
        produced.value = nextSeq
    }

    companion object {
        /** one second of offset so the first PTS is never zero or negative against the PCR */
        const val StartPts = 90_000L
    }
}

/** strips the in-band "icy-metaint" blocks from a SHOUTcast stream and reports the StreamTitle; audio goes through untouched */
class IcyInputStream(
    source: InputStream,
    private val metaInt: Int,
    private val onTitle: (String) -> Unit,
) : FilterInputStream(source) {
    private var untilMeta = metaInt

    override fun read(): Int {
        val one = ByteArray(1)
        while (true) {
            val n = read(one, 0, 1)
            if (n < 0) return -1
            if (n == 1) return one[0].toInt() and 0xFF
        }
    }

    override fun read(b: ByteArray, off: Int, len: Int): Int {
        if (len == 0) return 0
        if (metaInt <= 0) return `in`.read(b, off, len)
        if (untilMeta == 0) {
            readMeta()
            untilMeta = metaInt
        }
        val n = `in`.read(b, off, minOf(len, untilMeta))
        if (n > 0) untilMeta -= n
        return n
    }

    private fun readMeta() {
        val lenByte = `in`.read()
        if (lenByte <= 0) return
        val size = lenByte * 16
        val meta = ByteArray(size)
        var got = 0
        while (got < size) {
            val n = `in`.read(meta, got, size - got)
            if (n < 0) throw IOException("stream ended inside metadata")
            got += n
        }
        val text = String(meta, Charsets.UTF_8).trimEnd('\u0000')
        val start = text.indexOf("StreamTitle='")
        if (start >= 0) {
            val end = text.indexOf("';", start + 13).let { if (it < 0) text.length else it }
            val title = text.substring(start + 13, end).trim()
            if (title.isNotEmpty() && title.length < 300) onTitle(title)
        }
    }

    override fun skip(n: Long): Long {
        var left = n
        val tmp = ByteArray(4096)
        while (left > 0) {
            val r = read(tmp, 0, minOf(left, tmp.size.toLong()).toInt())
            if (r < 0) break
            left -= r
        }
        return n - left
    }

    override fun markSupported() = false
}
