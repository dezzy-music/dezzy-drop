package com.lagradost.cloudstream3.utils

import com.sun.net.httpserver.HttpServer
import dev.whyoleg.cryptography.CryptographyProvider
import dev.whyoleg.cryptography.DelicateCryptographyApi
import dev.whyoleg.cryptography.algorithms.AES
import kotlinx.coroutines.runBlocking
import java.net.InetSocketAddress
import java.util.Collections
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(DelicateCryptographyApi::class)
class M3u8HelperTest {
    private lateinit var server: HttpServer
    private lateinit var host: String
    private val requestedPaths: MutableList<String> = Collections.synchronizedList(mutableListOf())
    private val keyRequests = AtomicInteger(0)
    private val seg0Attempts = AtomicInteger(0)
    private val segment = ByteArray(256) { (it or 0x80).toByte() }
    private val plainSeg1 = ByteArray(188 * 2) { if (it % 188 == 0) 0x47 else ((it + 7) or 0x80).toByte() }
    private val plainSeg2 = ByteArray(188 * 2) { if (it % 188 == 0) 0x47 else ((it + 23) or 0x80).toByte() }
    private val initPlain = byteArrayOf(0, 0, 0, 24, 'f'.code.toByte(), 't'.code.toByte(), 'y'.code.toByte(), 'p'.code.toByte(), 1, 2, 3, 4)

    private val keyA = ByteArray(16) { (0x10 + it).toByte() }
    private val keyB = ByteArray(16) { (0xA0 + it).toByte() }
    private val explicitIvHex = "0x0123456789abcdef0011223344556677"
    private val explicitIvBytes = byteArrayOf(
        0x01, 0x23, 0x45, 0x67, 0x89.toByte(), 0xab.toByte(), 0xcd.toByte(), 0xef.toByte(),
        0x00, 0x11, 0x22, 0x33, 0x44, 0x55, 0x66, 0x77,
    )
    private val aesCbc = CryptographyProvider.Default.get(AES.CBC)

    private fun encryptAes(key: ByteArray, iv: ByteArray, plain: ByteArray): ByteArray {
        val aesKey = aesCbc.keyDecoder().decodeFromByteArrayBlocking(AES.Key.Format.RAW, key)
        return aesKey.cipher(padding = true).encryptWithIvBlocking(iv, plain)
    }

    private fun seqIv(seq: Long): ByteArray = ByteArray(16).apply {
        var v = seq
        for (i in 15 downTo 8) {
            this[i] = (v and 0xFFL).toByte()
            v = v ushr 8
        }
    }

    @BeforeTest
    fun setUp() {
        seg0Attempts.set(0)
        keyRequests.set(0)
        requestedPaths.clear()
        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        host = "127.0.0.1:${server.address.port}"
        server.createContext("/") { exchange ->
            val path = exchange.requestURI.path
            requestedPaths += path
            when (path) {
                "/a/b/index.m3u8" -> writeBytes(exchange, 200, playlist(key = null).encodeToByteArray())
                "/a/b/encrypted.m3u8" -> writeBytes(exchange, 200, playlist(key = "/keys/k.bin").encodeToByteArray())
                "/a/b/explicit_iv.m3u8" -> writeBytes(
                    exchange,
                    200,
                    """
                    #EXTM3U
                    #EXT-X-KEY:METHOD=AES-128,URI="/keys/a.bin",IV=$explicitIvHex,KEYFORMAT="identity"
                    #EXTINF:6.0,
                    enc_iv.ts
                    #EXT-X-ENDLIST
                    """.trimIndent().encodeToByteArray()
                )
                "/a/b/seq500.m3u8" -> writeBytes(
                    exchange,
                    200,
                    """
                    #EXTM3U
                    #EXT-X-MEDIA-SEQUENCE:500
                    #EXT-X-KEY:METHOD=AES-128,URI="/keys/a.bin"
                    #EXTINF:4.0,
                    enc_seq500.ts
                    #EXTINF:4.0,
                    enc_seq501.ts
                    #EXT-X-ENDLIST
                    """.trimIndent().encodeToByteArray()
                )
                "/a/b/rotating_keys.m3u8" -> writeBytes(
                    exchange,
                    200,
                    """
                    #EXTM3U
                    #EXT-X-MEDIA-SEQUENCE:10
                    #EXT-X-KEY:METHOD=AES-128,URI="/keys/a.bin"
                    #EXTINF:5.0,
                    rot_a10.ts
                    #EXTINF:5.0,
                    rot_a11.ts
                    #EXT-X-KEY:METHOD=NONE
                    #EXTINF:5.0,
                    rot_none12.ts
                    #EXT-X-KEY:METHOD=AES-128,URI="/keys/b.bin"
                    #EXTINF:5.0,
                    rot_b13.ts
                    #EXT-X-ENDLIST
                    """.trimIndent().encodeToByteArray()
                )
                "/a/b/encrypted_map.m3u8" -> writeBytes(
                    exchange,
                    200,
                    """
                    #EXTM3U
                    #EXT-X-KEY:METHOD=AES-128,URI="/keys/a.bin",IV=$explicitIvHex
                    #EXT-X-MAP:URI="/a/b/init_enc.mp4"
                    #EXTINF:5.0,
                    rot_a10.ts
                    #EXT-X-ENDLIST
                    """.trimIndent().encodeToByteArray()
                )
                "/a/b/sample_aes.m3u8" -> writeBytes(
                    exchange,
                    200,
                    """
                    #EXTM3U
                    #EXT-X-KEY:METHOD=SAMPLE-AES,URI="/keys/a.bin"
                    #EXTINF:5.0,
                    seg0.ts
                    #EXT-X-ENDLIST
                    """.trimIndent().encodeToByteArray()
                )
                "/a/b/truncated.m3u8" -> writeBytes(
                    exchange,
                    200,
                    """
                    #EXTM3U
                    #EXTINF:5.0,
                    /a/b/flaky_trunc.ts
                    #EXT-X-ENDLIST
                    """.trimIndent().encodeToByteArray()
                )
                "/a/b/seg0.ts", "/root/seg1.ts", "/proto/seg2.ts" -> writeBytes(exchange, 200, segment)
                "/keys/k.bin" -> writeBytes(exchange, 200, ByteArray(16))
                "/keys/a.bin" -> {
                    keyRequests.incrementAndGet()
                    writeBytes(exchange, 200, keyA)
                }
                "/keys/b.bin" -> {
                    keyRequests.incrementAndGet()
                    writeBytes(exchange, 200, keyB)
                }
                "/a/b/enc_iv.ts" -> writeBytes(exchange, 200, encryptAes(keyA, explicitIvBytes, plainSeg1))
                "/a/b/enc_seq500.ts" -> writeBytes(exchange, 200, encryptAes(keyA, seqIv(500L), plainSeg1))
                "/a/b/enc_seq501.ts" -> writeBytes(exchange, 200, encryptAes(keyA, seqIv(501L), plainSeg2))
                "/a/b/rot_a10.ts" -> writeBytes(exchange, 200, encryptAes(keyA, seqIv(10L), plainSeg1))
                "/a/b/rot_a11.ts" -> writeBytes(exchange, 200, encryptAes(keyA, seqIv(11L), plainSeg2))
                "/a/b/rot_none12.ts" -> writeBytes(exchange, 200, plainSeg1)
                "/a/b/rot_b13.ts" -> writeBytes(exchange, 200, encryptAes(keyB, seqIv(13L), plainSeg2))
                "/a/b/init_enc.mp4" -> writeBytes(exchange, 200, encryptAes(keyA, explicitIvBytes, initPlain))
                "/a/b/flaky_trunc.ts" -> {
                    if (seg0Attempts.incrementAndGet() == 1) {
                        // Advertise 512 bytes, close early after 200 bytes
                        exchange.sendResponseHeaders(200, 512L)
                        exchange.responseBody.use { it.write(plainSeg1.copyOfRange(0, 200)) }
                    } else {
                        writeBytes(exchange, 200, plainSeg1)
                    }
                }
                else -> writeBytes(exchange, 404, "404 not found".encodeToByteArray())
            }
        }
        server.start()
    }

    private fun writeBytes(exchange: com.sun.net.httpserver.HttpExchange, code: Int, data: ByteArray) {
        exchange.sendResponseHeaders(code, data.size.toLong())
        exchange.responseBody.use { it.write(data) }
    }

    @AfterTest
    fun tearDown() {
        server.stop(0)
    }

    private fun playlist(key: String?): String = buildString {
        appendLine("#EXTM3U")
        appendLine("#EXT-X-TARGETDURATION:10")
        if (key != null) appendLine("#EXT-X-KEY:METHOD=AES-128,URI=\"$key\"")
        appendLine("#EXTINF:10.0,")
        appendLine("seg0.ts")
        appendLine("#EXTINF:10.0,")
        appendLine("/root/seg1.ts")
        appendLine("#EXTINF:10.0,")
        appendLine("//$host/proto/seg2.ts")
        appendLine("#EXT-X-ENDLIST")
    }

    @Test
    fun hslLazyResolvesSegmentUrlsAgainstPlaylistUrl() = runBlocking {
        val data = M3u8Helper2.hslLazy(
            M3u8Helper.M3u8Stream("http://$host/a/b/index.m3u8?token=abc"),
            requireAudio = false,
        )

        assertEquals(
            listOf(
                "http://$host/a/b/seg0.ts",
                "http://$host/root/seg1.ts",
                "http://$host/proto/seg2.ts",
            ),
            data.allTsLinks.map { it.url },
        )
        for (index in 0 until data.size) {
            assertContentEquals(segment, data.resolveLink(index))
        }
    }

    @Test
    fun hslLazyResolvesKeyUrlAgainstPlaylistUrl() = runBlocking {
        M3u8Helper2.hslLazy(
            M3u8Helper.M3u8Stream("http://$host/a/b/encrypted.m3u8"),
            requireAudio = false,
        )

        assertTrue("/keys/k.bin" in requestedPaths, "requested: $requestedPaths")
    }

    @Test
    fun parsesExplicitHexIvStoppingBeforeTrailingAttributes() = runBlocking {
        val data = M3u8Helper2.hslLazy(
            M3u8Helper.M3u8Stream("http://$host/a/b/explicit_iv.m3u8"),
            requireAudio = false,
        )
        assertContentEquals(plainSeg1, data.resolveLink(0))
    }

    @Test
    fun usesMediaSequencePlusIndexAsDefaultIv() = runBlocking {
        val data = M3u8Helper2.hslLazy(
            M3u8Helper.M3u8Stream("http://$host/a/b/seq500.m3u8"),
            requireAudio = false,
        )
        assertContentEquals(plainSeg1, data.resolveLink(0))
        assertContentEquals(plainSeg2, data.resolveLink(1))
    }

    @Test
    fun handlesPerSegmentKeysAndMethodNoneWithInMemoryKeyCache() = runBlocking {
        val data = M3u8Helper2.hslLazy(
            M3u8Helper.M3u8Stream("http://$host/a/b/rotating_keys.m3u8"),
            requireAudio = false,
        )
        assertEquals(2, keyRequests.get()) // keyA cached cleanly across 2+ occurrences
        assertContentEquals(plainSeg1, data.resolveLink(0))
        assertContentEquals(plainSeg2, data.resolveLink(1))
        assertContentEquals(plainSeg1, data.resolveLink(2))
        assertContentEquals(plainSeg2, data.resolveLink(3))
    }

    @Test
    fun decryptsEncryptedInitMapSegment() = runBlocking {
        val data = M3u8Helper2.hslLazy(
            M3u8Helper.M3u8Stream("http://$host/a/b/encrypted_map.m3u8"),
            requireAudio = false,
        )
        assertContentEquals(initPlain, data.resolveInitialization())
    }

    @Test
    fun rejectsUnsupportedSampleAesEncryption() = runBlocking {
        assertFailsWith<UnsupportedHlsEncryptionException> {
            M3u8Helper2.hslLazy(
                M3u8Helper.M3u8Stream("http://$host/a/b/sample_aes.m3u8"),
                requireAudio = false,
            )
        }
        Unit
    }

    @Test
    fun rejectsTruncatedSegmentAndSucceedsOnRetry() = runBlocking {
        val data = M3u8Helper2.hslLazy(
            M3u8Helper.M3u8Stream("http://$host/a/b/truncated.m3u8"),
            requireAudio = false,
        )
        val out = data.resolveLinkSafe(0, tries = 3, failDelay = 10L)
        assertContentEquals(plainSeg1, out)
        assertEquals(2, seg0Attempts.get())
    }

    @Test
    fun playlistFingerprintDetectsChangedListAndKeepsLegacyResumeBackwardCompatible() = runBlocking {
        val list1 = M3u8Helper2.hslLazy(M3u8Helper.M3u8Stream("http://$host/a/b/index.m3u8?token=one"), requireAudio = false)
        val list1DifferentToken = M3u8Helper2.hslLazy(M3u8Helper.M3u8Stream("http://$host/a/b/index.m3u8?token=two"), requireAudio = false)
        val list2 = M3u8Helper2.hslLazy(M3u8Helper.M3u8Stream("http://$host/a/b/seq500.m3u8"), requireAudio = false)

        // Token in query params does not change the fingerprint; different segments/sequence does
        assertEquals(list1.fingerprint, list1DifferentToken.fingerprint)
        assertNotEquals(list1.fingerprint, list2.fingerprint)

        val saved = M3u8Helper2.encodeResumeExtra(42, list1.fingerprint)
        val parsed = M3u8Helper2.parseResumeExtra(saved)!!
        assertEquals(42, parsed.writtenSegments)
        assertEquals(list1.fingerprint, parsed.fingerprint)
        assertFalse(parsed.fingerprint == list2.fingerprint)

        // Legacy partial download had only integer progress without fingerprint
        val legacy = M3u8Helper2.parseResumeExtra("17")!!
        assertEquals(17, legacy.writtenSegments)
        assertNull(legacy.fingerprint)
    }
}
