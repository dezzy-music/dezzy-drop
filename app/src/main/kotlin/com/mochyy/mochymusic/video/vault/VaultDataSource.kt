package com.mochyy.mochymusic.video.vault

import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSpec
import java.io.IOException

@OptIn(UnstableApi::class)
internal class VaultDataSource(
    private val context: Context,
    private val video: VaultVideo,
    private val unlocked: () -> Boolean,
) : BaseDataSource(false) {
    private var reader: VideoVault.Reader? = null
    private var uri: Uri? = null
    private var position = 0L
    private var remaining = 0L
    private var block = -1L
    private var plaintext = ByteArray(0)

    override fun open(dataSpec: DataSpec): Long {
        transferInitializing(dataSpec)
        checkUnlocked()
        position = dataSpec.position
        if (position > video.size) throw IOException("Position past end of vault video")
        val available = video.size - position
        remaining = if (dataSpec.length == C.LENGTH_UNSET.toLong()) available else minOf(dataSpec.length, available)
        reader = VideoVault.Reader(context, video)
        uri = dataSpec.uri
        transferStarted(dataSpec)
        return remaining
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        checkUnlocked()
        if (remaining == 0L) return C.RESULT_END_OF_INPUT
        val nextBlock = position / VideoVault.BlockSize
        if (block != nextBlock) {
            plaintext.fill(0)
            plaintext = try {
                requireNotNull(reader).block(nextBlock)
            } catch (error: Exception) {
                throw IOException("Could not read encrypted video", error)
            }
            block = nextBlock
        }
        val inBlock = (position % VideoVault.BlockSize).toInt()
        val used = minOf(length.toLong(), (plaintext.size - inBlock).toLong(), remaining).toInt()
        plaintext.copyInto(buffer, offset, inBlock, inBlock + used)
        position += used
        remaining -= used
        bytesTransferred(used)
        return used
    }

    override fun getUri(): Uri? = uri

    override fun close() {
        val opened = reader
        reader = null
        uri = null
        block = -1
        plaintext.fill(0)
        plaintext = ByteArray(0)
        if (opened != null) {
            try {
                opened.close()
            } finally {
                transferEnded()
            }
        }
    }

    private fun checkUnlocked() {
        if (!unlocked()) throw IOException("Vault locked")
    }
}
