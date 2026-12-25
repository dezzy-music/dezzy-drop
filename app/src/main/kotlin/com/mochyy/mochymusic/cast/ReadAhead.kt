// ReadAhead.kt

package com.mochyy.mochymusic.cast

import timber.log.Timber
import java.io.IOException
import java.util.concurrent.Executor
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Keeps the next few pieces of an internet file in memory while a tv reads it, so one slow answer from the internet
 * is not a pause on the tv. A piece is handed over while it is still arriving, so nothing starts later than before.
 *
 * [read] brings the bytes from start to end (both included) and gives them in order.
 */
internal class ReadAhead(
    private val length: Long,
    private val ahead: Executor,
    private val urgent: Executor,
    private val blockBytes: Int = 1024 * 1024,
    private val aheadBlocks: Int = 4,
    private val retryDelayMs: Long = 250L,
    private val read: (start: Long, end: Long, into: (ByteArray, Int) -> Unit) -> Unit,
) {
    private class BlockFailed(cause: Throwable?) : IOException("Piece unavailable", cause)

    private inner class Block(val index: Long) : Runnable {
        val start = index * blockBytes
        val size = minOf(blockBytes.toLong(), length - start).toInt()

        // guarded by blocks
        var readers = 0

        private val claimed = AtomicBoolean(false)
        private val lock = Object()

        // guarded by lock
        private var data: ByteArray? = null
        private var filled = 0
        private var failure: IOException? = null

        val waitsItsTurn get() = !claimed.get()
        val complete get() = synchronized(lock) { filled == size }

        override fun run() {
            if (!claimed.compareAndSet(false, true)) return
            try {
                synchronized(lock) {
                    if (failure != null) return
                    data = ByteArray(size)
                }
                var tries = 0
                while (true) {
                    val from = synchronized(lock) { failure?.let { throw it }; filled }
                    if (from == size) return
                    try {
                        read(start + from, start + size - 1L, ::add)
                        if (!complete) throw IOException("Ended early")
                    } catch (e: IOException) {
                        if (++tries > MaxRetries || synchronized(lock) { failure != null }) {
                            Timber.tag("DezzyCast").w("Piece %d given up: %s", index, e.javaClass.simpleName)
                            throw e
                        }
                        Timber.tag("DezzyCast").d("Piece %d read again (%d): %s", index, tries, e.javaClass.simpleName)
                        Thread.sleep(retryDelayMs * tries)
                    }
                }
            } catch (e: InterruptedException) {
                fail(e)
                Thread.currentThread().interrupt()
            } catch (e: Throwable) {
                // an unexpected fault must also wake whoever waits for this piece
                fail(e)
            }
        }

        private fun add(bytes: ByteArray, count: Int) = synchronized(lock) {
            failure?.let { throw it }
            val room = minOf(count, size - filled)
            System.arraycopy(bytes, 0, checkNotNull(data), filled, room)
            filled += room
            lock.notifyAll()
        }

        fun fail(cause: Throwable?) {
            synchronized(lock) {
                if (filled < size && failure == null) failure = BlockFailed(cause)
                lock.notifyAll()
            }
            synchronized(blocks) { if (blocks[index] === this && !complete) blocks.remove(index) }
        }

        /** waits until there is something past [at]; the array and how far it is filled, which never changes again up to there */
        fun await(at: Int, onWait: (Long) -> Unit): Pair<ByteArray, Int> = synchronized(lock) {
            if (filled <= at && failure == null) {
                val began = System.nanoTime()
                while (filled <= at && failure == null) lock.wait()
                onWait((System.nanoTime() - began) / 1_000_000L)
            }
            if (filled <= at) throw checkNotNull(failure)
            checkNotNull(data) to filled
        }
    }

    private val blocks = LinkedHashMap<Long, Block>()
    private var closed = false

    /** Gives the bytes from [start] to [end] (both included) to [out]; [onWait] hears each time the internet was waited for, in ms. */
    fun copy(start: Long, end: Long, onWait: (Long) -> Unit = {}, out: (ByteArray, Int, Int) -> Unit) {
        var offset = start
        var misses = 0
        while (offset <= end) {
            val block = open(offset / blockBytes)
            try {
                var looked = false
                while (offset <= end && offset < block.start + block.size) {
                    val at = (offset - block.start).toInt()
                    val (bytes, filled) = block.await(at, onWait)
                    val count = minOf((filled - at).toLong(), end - offset + 1L).toInt()
                    out(bytes, at, count)
                    offset += count
                    misses = 0
                    // a tv that only looks at the header of the file, or jumps about, doesn't set off the next pieces
                    if (!looked && offset - start >= blockBytes / 4) {
                        looked = true
                        lookAhead(block.index)
                    }
                }
            } catch (e: BlockFailed) {
                if (++misses > 1) throw e
                // The producer can wake the reader before it removes the failed block.
                synchronized(blocks) { if (blocks[block.index] === block) blocks.remove(block.index) }
            } finally {
                synchronized(blocks) { block.readers-- }
            }
        }
    }

    fun close() {
        val all = synchronized(blocks) {
            closed = true
            blocks.values.toList().also { blocks.clear() }
        }
        all.forEach { it.fail(null) }
    }

    private fun open(index: Long): Block {
        var follows = false
        val block = synchronized(blocks) {
            if (closed) throw IOException("Closed")
            follows = blocks.containsKey(index - 1)
            blocks.getOrPut(index) { Block(index) }.also { it.readers++ }
        }
        // the one needed now never waits behind those wanted for later
        if (block.waitsItsTurn) start(urgent, block)
        if (follows) lookAhead(index)
        return block
    }

    private fun lookAhead(index: Long) {
        val last = minOf(index + aheadBlocks, (length - 1L) / blockBytes)
        val dropped = ArrayList<Block>()
        val wanted = ArrayList<Block>()
        synchronized(blocks) {
            if (closed) return
            val each = blocks.values.iterator()
            while (each.hasNext()) {
                val block = each.next()
                if (block.readers == 0 && block.index !in index - 1..last) {
                    each.remove()
                    dropped.add(block)
                }
            }
            for (next in index + 1..last) {
                if (next !in blocks) wanted.add(Block(next).also { blocks[next] = it })
            }
        }
        dropped.forEach { it.fail(null) }
        wanted.forEach { start(ahead, it) }
    }

    private fun start(on: Executor, block: Block) {
        try {
            on.execute(block)
        } catch (e: RejectedExecutionException) {
            block.fail(e)
        }
    }

    private companion object {
        const val MaxRetries = 3
    }
}
