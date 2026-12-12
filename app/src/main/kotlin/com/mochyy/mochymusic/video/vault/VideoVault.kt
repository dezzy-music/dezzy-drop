package com.mochyy.mochymusic.video.vault

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.security.KeyStore
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

internal data class VaultVideo(
    val id: String,
    val title: String,
    val mime: String,
    val duration: Long,
    val size: Long,
    val thumbnail: ByteArray?,
)

internal object VideoVault {
    const val Route = "vault"
    const val BlockSize = 1024 * 1024
    private const val IvBytes = 12
    private const val TagBytes = 16
    private const val KeyAlias = "dezzy.vault.videos.v1"
    private const val IndexAad = "dezzy.vault.index.v1"
    private val lock = Mutex()
    private val _changes = MutableStateFlow(0L)
    val changes = _changes.asStateFlow()

    fun prefs(context: Context) = context.getSharedPreferences("video_vault", Context.MODE_PRIVATE)
    fun savesDownloads(context: Context) = prefs(context).getBoolean("save_downloads", false)
    fun setSavesDownloads(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean("save_downloads", enabled).apply()
    }

    suspend fun erase(context: Context): Boolean = withContext(Dispatchers.IO) {
        lock.withLock {
            val folder = directory(context)
            if (folder.exists() && !folder.deleteRecursively()) return@withLock false
            val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            store.deleteEntry(KeyAlias)
            _changes.value++
            prefs(context).edit().clear().commit()
        }
    }

    private fun directory(context: Context) = File(context.filesDir, "vault")
    private fun index(context: Context) = AtomicFile(File(directory(context), "index"))
    private fun payload(context: Context, video: VaultVideo) = File(directory(context), video.id)

    @Synchronized
    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(KeyAlias, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(
                KeyGenParameterSpec.Builder(KeyAlias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build(),
            )
        }.generateKey()
    }

    private fun seal(key: SecretKey, aad: ByteArray, bytes: ByteArray, size: Int): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key)
        check(cipher.iv.size == IvBytes)
        cipher.updateAAD(aad)
        return cipher.iv + cipher.doFinal(bytes, 0, size)
    }

    private fun open(key: SecretKey, aad: ByteArray, bytes: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TagBytes * 8, bytes, 0, IvBytes))
        cipher.updateAAD(aad)
        return cipher.doFinal(bytes, IvBytes, bytes.size - IvBytes)
    }

    private fun blockAad(id: String, block: Long): ByteArray =
        id.encodeToByteArray() + ByteBuffer.allocate(Long.SIZE_BYTES).putLong(block).array()

    suspend fun videos(context: Context): List<VaultVideo> = withContext(Dispatchers.IO) {
        lock.withLock { readIndex(context) }
    }

    private fun readIndex(context: Context): List<VaultVideo> {
        val file = index(context)
        if (!file.baseFile.exists() && !File(file.baseFile.path + ".bak").exists()) return emptyList()
        val entries = JSONArray(open(key(), IndexAad.encodeToByteArray(), file.readFully()).decodeToString())
        return List(entries.length()) { position ->
            val entry = entries.getJSONObject(position)
            val id = entry.getString("id")
            check(UUID.fromString(id).toString() == id)
            VaultVideo(
                id, entry.getString("title"), entry.getString("mime"), entry.getLong("duration"), entry.getLong("size"),
                entry.optString("thumbnail").takeIf { it.isNotEmpty() }?.let { Base64.decode(it, Base64.NO_WRAP) },
            )
        }
    }

    private fun saveIndex(context: Context, videos: List<VaultVideo>) {
        val entries = JSONArray()
        for (video in videos) {
            entries.put(JSONObject()
                .put("id", video.id).put("title", video.title).put("mime", video.mime)
                .put("duration", video.duration).put("size", video.size)
                .put("thumbnail", video.thumbnail?.let { Base64.encodeToString(it, Base64.NO_WRAP) }))
        }
        val serialized = entries.toString().encodeToByteArray()
        val sealed = seal(key(), IndexAad.encodeToByteArray(), serialized, serialized.size)
        val file = index(context)
        val output = file.startWrite()
        try {
            output.write(sealed)
            file.finishWrite(output)
        } catch (error: Throwable) {
            file.failWrite(output)
            throw error
        }
    }

    suspend fun importVideo(context: Context, uri: Uri, title: String, mime: String, duration: Long = 0): VaultVideo =
        withContext(Dispatchers.IO) {
            val (videoDuration, thumbnail) = metadata(context, uri, duration)
            val resolver = context.contentResolver
            val source = if (uri.scheme == "file") File(requireNotNull(uri.path)).inputStream() else resolver.openInputStream(uri)
            source?.use { save(context, it, title, mime, videoDuration, thumbnail) }
                ?: throw IOException("Video unavailable")
        }

    private suspend fun save(
        context: Context,
        input: InputStream,
        title: String,
        mime: String,
        duration: Long,
        thumbnail: ByteArray?,
    ): VaultVideo = lock.withLock {
        val existing = readIndex(context)
        val id = UUID.randomUUID().toString()
        val folder = directory(context)
        if (!folder.isDirectory && !folder.mkdirs()) throw IOException("Vault directory unavailable")
        val file = File(folder, id)
        val cipherKey = key()
        val buffer = ByteArray(BlockSize)
        var size = 0L
        try {
            file.outputStream().use { target ->
                var block = 0L
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val length = readBlock(input, buffer)
                    if (length == 0) break
                    target.write(seal(cipherKey, blockAad(id, block), buffer, length))
                    size += length
                    block++
                }
                target.fd.sync()
            }
            if (size == 0L) throw IOException("Empty video")
            val video = VaultVideo(id, title, mime, duration, size, thumbnail)
            Reader(context, video).use { reader ->
                for (block in 0..(size - 1) / BlockSize) {
                    currentCoroutineContext().ensureActive()
                    reader.block(block).fill(0)
                }
            }
            saveIndex(context, listOf(video) + existing)
            _changes.value++
            video
        } catch (error: Throwable) {
            file.delete()
            throw error
        } finally {
            buffer.fill(0)
        }
    }

    private fun readBlock(source: InputStream, buffer: ByteArray): Int {
        var read = 0
        while (read < buffer.size) {
            val count = source.read(buffer, read, buffer.size - read)
            if (count < 0) break
            read += count
        }
        return read
    }

    suspend fun export(context: Context, video: VaultVideo, target: OutputStream, unlocked: () -> Boolean) {
        Reader(context, video).use { reader ->
            for (block in 0..(video.size - 1) / BlockSize) {
                currentCoroutineContext().ensureActive()
                if (!unlocked()) throw IOException("Vault locked")
                val plaintext = reader.block(block)
                try {
                    target.write(plaintext)
                } finally {
                    plaintext.fill(0)
                }
            }
        }
    }

    suspend fun forget(context: Context, video: VaultVideo) = withContext(Dispatchers.IO) {
        lock.withLock {
            saveIndex(context, readIndex(context).filterNot { it.id == video.id })
            payload(context, video).delete()
            _changes.value++
        }
    }

    internal class Reader(context: Context, private val video: VaultVideo) : AutoCloseable {
        private val source = RandomAccessFile(payload(context, video), "r")
        private val cipherKey = key()

        fun block(index: Long): ByteArray {
            val length = minOf(BlockSize.toLong(), video.size - index * BlockSize).toInt()
            if (index < 0 || length <= 0) throw IOException("Invalid video position")
            val bytes = ByteArray(length + IvBytes + TagBytes)
            source.seek(index * (BlockSize + IvBytes + TagBytes))
            source.readFully(bytes)
            return open(cipherKey, blockAad(video.id, index), bytes)
        }

        override fun close() = source.close()
    }

    private fun metadata(context: Context, uri: Uri, duration: Long): Pair<Long, ByteArray?> {
        val retriever = MediaMetadataRetriever()
        return try {
            if (uri.scheme == "file") retriever.setDataSource(uri.path) else retriever.setDataSource(context, uri)
            val videoDuration = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: duration
            val frame = if (Build.VERSION.SDK_INT >= 27) {
                retriever.getScaledFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 256, 144)
            } else null
            videoDuration to frame?.let {
                try {
                    ByteArrayOutputStream().apply { frame.compress(Bitmap.CompressFormat.JPEG, 78, this) }.toByteArray()
                } finally {
                    frame.recycle()
                }
            }
        } catch (_: RuntimeException) {
            duration to null
        } finally {
            runCatching { retriever.release() }
        }
    }
}
