package com.mochyy.mochymusic.cast

import android.content.Context
import android.os.Debug
import android.os.SystemClock
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.util.Locale
import kotlin.coroutines.coroutineContext

internal class LocalVideoRoute(
    private val context: Context,
    private val directory: File,
    private val ffmpeg: LocalVideoFfmpeg,
    private val source: String,
    private val input: String,
    private val info: LocalVideoFfmpeg.Info,
    private val audio: LocalVideoRules.Audio?,
    private val plan: LocalVideoRules.Plan,
    val timeline: LocalVideoTimeline,
    val level: LocalVideoRules.Level,
    val backend: VideoBackend,
    val segmentFormat: LocalSegmentFormat = LocalSegmentFormat.FMP4,
) : CastRoute {
    private data class Cached(val file: File, val piece: LocalVideoFragment.Piece)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Any()
    private val cached = mutableMapOf<Int, Cached>()
    private val playlist by lazy { timeline.playlist(segmentFormat) }
    private var init: ByteArray? = null
    private var job: Job? = null
    private var head = 0
    private var batchEnd = -1
    private var generation = 0
    private var closed = false
    private var paused = false
    private var slow = false
    private var convertedMs = 0L
    private var workMs = 0L
    private var peakPssKb = 0
    private var seekStarted: Long? = null
    private var requestedSeek: Int? = null
    private var seekDeadline = 0L

    @Volatile var failed = false
        private set
    @Volatile var slowPieces = 0
        private set

    suspend fun prepare(positionMs: Long): Double {
        val started = SystemClock.elapsedRealtime()
        val index = timeline.pieceAt(positionMs)
        synchronized(lock) { head = index }
        make(index, 0)
        val speed = LocalVideoRules.speed(timeline.length(index), SystemClock.elapsedRealtime() - started)
        localVideoLog("convert sample " + metric(speed) + "x, " + backend.name.lowercase(Locale.ROOT))
        return speed
    }

    suspend fun warm(positionMs: Long, tooSlow: Boolean) {
        val index = timeline.pieceAt(positionMs)
        val count = if (tooSlow) LocalVideoRules.aheadSeconds(directory.usableSpace, true) / 4 else 3
        synchronized(lock) { slow = tooSlow }
        for (next in index + 1 until minOf(timeline.count, index + count)) {
            if (!make(next, 0)) break
        }
        synchronized(lock) { logWindow() }
    }

    fun seek(positionMs: Long) {
        synchronized(lock) {
            if (closed) return
            val index = timeline.pieceAt(positionMs)
            if (index != head) redirect(index, waitForReceiver = true)
        }
    }

    fun increaseAhead() {
        synchronized(lock) { slow = true }
    }

    fun playback(positionMs: Long, playing: Boolean) {
        synchronized(lock) {
            if (closed || failed) return
            val index = timeline.pieceAt(positionMs)
            paused = !playing
            if (paused) {
                job?.cancel()
                job = null
                return
            }
            requestedSeek?.let { requested ->
                if (index !in requested..(requested + 1) && SystemClock.elapsedRealtime() < seekDeadline) return
                requestedSeek = null
            }
            if (index < head - 1 || index > batchEnd + 1) redirect(index)
            head = maxOf(head, index)
            val ahead = LocalVideoRules.aheadSeconds(directory.usableSpace, slow)
            prune(timeline.pieceAt(timeline.start(head) + ahead * 1000L))
            if (job?.isActive != true && (batchEnd < head || timeline.start(batchEnd + 1) - positionMs <= ahead * 500L)) {
                schedule(head, timeline.pieceAt(positionMs + ahead * 1000L))
            }
        }
    }

    /** Move the window immediately when the receiver seeks, even before it reports a new playback position. */
    private fun redirect(index: Int, waitForReceiver: Boolean = false) {
        job?.cancel()
        job = null
        head = index
        batchEnd = index - 1
        generation++
        val now = SystemClock.elapsedRealtime()
        seekStarted = now
        if (waitForReceiver) {
            requestedSeek = index
            seekDeadline = now + ReplyWaitMs
        }
        prune(timeline.pieceAt(timeline.start(index) + LocalVideoRules.aheadSeconds(directory.usableSpace, slow) * 1000L))
    }

    private fun schedule(index: Int, end: Int) {
        val ticket = generation
        batchEnd = end
        job = scope.launch {
            try {
                for (next in index..end) {
                    if (!make(next, ticket)) {
                        synchronized(lock) { if (generation == ticket) batchEnd = next - 1 }
                        break
                    }
                }
                synchronized(lock) { if (ticket == generation && !closed) logWindow() }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                synchronized(lock) {
                    if (ticket == generation && !closed) failed = true
                }
                localVideoLog("convert failed: " + e.javaClass.simpleName)
            }
        }
    }

    override suspend fun reply(path: String): RouteReply? {
        if (path == "index.m3u8") return RouteReply(Fmp4HlsRoute.PlaylistMime, playlist)
        if (path == "init.mp4") return if (segmentFormat == LocalSegmentFormat.FMP4) synchronized(lock) { init?.let { RouteReply("video/mp4", it) } } else null
        val match = (if (segmentFormat == LocalSegmentFormat.TS) TsSegment else Segment).matchEntire(path)
        val index = match?.groupValues?.get(1)?.toIntOrNull()
            ?.takeIf { it in 0 until timeline.count } ?: return null
        val replyMime = if (segmentFormat == LocalSegmentFormat.TS) "video/mp2t" else "video/mp4"
        return withTimeoutOrNull(ReplyWaitMs) {
            while (true) {
                var pending: Job? = null
                synchronized(lock) {
                    if (closed) return@withTimeoutOrNull null
                    cached[index]?.let { entry ->
                        seekStarted?.let { localVideoLog("convert seek ${SystemClock.elapsedRealtime() - it} ms") }
                        seekStarted = null
                        return@withTimeoutOrNull RouteReply(replyMime, RandomAccessFile(entry.file, "r").use { file ->
                            file.seek(entry.piece.offset)
                            ByteArray(entry.piece.bytes).also(file::readFully)
                        })
                    }
                    if (failed) return@withTimeoutOrNull null
                    // If the receiver skips work that is still queued, generate the requested piece first.
                    val skipsQueuedPieces = index > head + 2 && (head until index).any { it !in cached }
                    if (index < head - 1 || index > batchEnd + 1 || skipsQueuedPieces) {
                        redirect(index, waitForReceiver = true)
                    }
                    // A piece explicitly requested during a seek takes precedence over the paused background window.
                    if (job?.isActive != true) schedule(index, if (paused) index else maxOf(index, batchEnd))
                    pending = job
                }
                // The producer can fill a whole window. Check as soon as the requested piece is ready.
                kotlinx.coroutines.delay(if (pending?.isActive == true) 40L else 10L)
            }
            @Suppress("UNREACHABLE_CODE")
            null
        }
    }

    private suspend fun make(index: Int, ticket: Int): Boolean = conversionLock.withLock {
        synchronized(lock) {
            if (closed || ticket != generation) return false
            if (cached.containsKey(index)) return true
            val diskUsed = cached.values.sumOf { it.file.length() }
            if (diskUsed + LocalVideoRules.PieceLimit * 2 > LocalVideoRules.budget(directory.usableSpace, diskUsed)) {
                if (index == head) throw IOException("Local video cache is full")
                return false
            }
        }
        val ext = if (segmentFormat == LocalSegmentFormat.TS) "ts" else "mp4"
        val output = File(directory, "piece-$ticket-$index.$ext")
        val chipOutput = File(directory, "chip-$ticket-$index.mp4")
        val start = SystemClock.elapsedRealtime()
        var kept = false
        val startMs = timeline.start(index)
        val lengthMs = timeline.length(index)
        try {
            if (backend == VideoBackend.CHIP) {
                if (withTimeoutOrNull(45_000L) {
                        exportCastVideoOnChip(context, source, info.video, level, startMs, lengthMs, chipOutput)
                        true
                    } != true
                ) throw IOException("Local video chip timeout")
                if (chipOutput.length() !in 1..LocalVideoRules.PieceLimit) throw IOException("Local video chip output size")
            }
            ffmpeg.fragment(input, info, audio, plan, level, backend, startMs, lengthMs, output, chipOutput.takeIf { backend == VideoBackend.CHIP }, segmentFormat)
            coroutineContext.ensureActive()
            val piece =
                if (segmentFormat == LocalSegmentFormat.TS) {
                    val fileSize = output.length().toInt()
                    require(fileSize in 1..LocalVideoRules.PieceLimit.toInt()) { "Invalid local TS piece size" }
                    LocalVideoFragment.Piece(ByteArray(0), 0L, fileSize)
                } else {
                    LocalVideoFragment.place(output, startMs, index)
                }
            synchronized(lock) {
                if (closed || ticket != generation) return false
                if (segmentFormat == LocalSegmentFormat.FMP4) {
                    val previous = init
                    if (previous == null) init = piece.init
                    else if (!previous.contentEquals(piece.init)) throw IOException("Local video track format changed")
                }
                cached[index] = Cached(output, piece)
                val elapsed = (SystemClock.elapsedRealtime() - start).coerceAtLeast(1)
                convertedMs += lengthMs
                workMs += elapsed
                val memory = Debug.MemoryInfo()
                Debug.getMemoryInfo(memory)
                peakPssKb = maxOf(peakPssKb, memory.totalPss)
                slowPieces = if (LocalVideoRules.needsLower(LocalVideoRules.speed(lengthMs, elapsed), false)) slowPieces + 1 else 0
                kept = true
            }
            true
        } finally {
            chipOutput.delete()
            if (!kept) output.delete()
        }
    }

    private fun prune(lastAhead: Int) {
        val entries = cached.entries.iterator()
        while (entries.hasNext()) {
            val entry = entries.next()
            if (!LocalVideoRules.keepPiece(entry.key, head, lastAhead) && entry.value.file.delete()) entries.remove()
        }
    }

    private fun logWindow() {
        var through = head
        while (through < timeline.count && cached.containsKey(through)) through++
        localVideoLog("convert speed ${metric(LocalVideoRules.speed(convertedMs, workMs))}x, ahead ${(timeline.start(through) - timeline.start(head)) / 1000} s")
    }

    override fun close() {
        synchronized(lock) {
            if (closed) return
            closed = true
            scope.cancel()
            cached.values.forEach { it.file.delete() }
            cached.clear()
            if (workMs > 0) {
                localVideoLog("convert end: ${convertedMs / 1000}s, ${metric(LocalVideoRules.speed(convertedMs, workMs))}x, ${level.shortSide}p, max PSS ${peakPssKb}KB")
            }
        }
        scope.coroutineContext[Job]?.invokeOnCompletion {
            directory.listFiles()?.forEach { it.delete() }
            directory.delete()
        }
    }

    companion object {
        private val conversionLock = Mutex()
        private const val ReplyWaitMs = 27_000L
        private val Segment = Regex("""seg(\d{1,7})\.m4s""")
        private val TsSegment = Regex("""seg(\d{1,7})\.ts""")
        private fun metric(number: Double) = String.format(Locale.ROOT, "%.2f", number)
    }
}

internal fun localVideoLog(message: String) {
    Log.i("DezzyCast", message)
}


private val currentCachePrefix = "cast_video_" + java.util.UUID.randomUUID() + "_"

internal fun localVideoDirectory(context: Context): File =
    File(context.cacheDir, currentCachePrefix + java.util.UUID.randomUUID()).also {
        check(it.mkdir()) { "Could not open local video cache" }
    }

internal fun clearOldLocalVideoPieces(context: Context) {
    context.cacheDir.listFiles()?.filter {
        it.isDirectory && it.name.startsWith("cast_video_") && !it.name.startsWith(currentCachePrefix)
    }?.forEach { directory ->
        directory.listFiles()?.filter(File::isFile)?.forEach(File::delete)
        directory.delete()
    }
}
