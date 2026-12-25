package com.mochyy.mochymusic.connect

import com.mochyy.mochymusic.connect.link.DesktopLink
import com.mochyy.mochymusic.p2p.crypto.CryptoUtils
import com.mochyy.mochymusic.p2p.crypto.Nip44
import com.mochyy.mochymusic.p2p.crypto.hexToBytes
import com.mochyy.mochymusic.p2p.crypto.toHex
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Verifies Kotlin implementation against the shared protocol vectors in
 * `design/protocolo/vectores/` JSON files (same files Rust tests read in Parte 4).
 */
class DezzyProtocolVectorsTest {
    private val json = Json { ignoreUnknownKeys = true }

    private fun readVector(name: String): JsonObject {
        val candidates = listOf(
            File("../design/protocolo/vectores/$name"),
            File("design/protocolo/vectores/$name"),
            File(System.getProperty("user.dir").orEmpty(), "../design/protocolo/vectores/$name"),
        )
        val file = candidates.firstOrNull { it.exists() }
            ?: error("Vector file not found: $name (cwd=${System.getProperty("user.dir")})")
        return json.parseToJsonElement(file.readText(Charsets.UTF_8)).jsonObject
    }

    @Test
    fun pbkdf2AndNormalizationMatchVectors() {
        val vec = readVector("pbkdf2-lookup-auth.json")
        val code = vec["code"]!!.jsonPrimitive.content
        val derived = DesktopLink.derive(code)
        assertEquals(vec["lookup"]!!.jsonPrimitive.content, derived.lookup)
        assertEquals(vec["auth"]!!.jsonPrimitive.content, derived.auth.toHex())

        for (raw in vec["normalizationCases"]!!.jsonArray) {
            val c = raw.jsonObject
            val input = c["input"]!!.jsonPrimitive.content
            val valid = c["valid"]!!.jsonPrimitive.boolean
            val parsed = DesktopLink.parseCode(input)
            if (valid) {
                assertEquals(c["expected"]!!.jsonPrimitive.content, parsed)
            } else {
                assertNull("Expected invalid for $input", parsed)
            }
        }
    }

    @Test
    fun hmacOfferAndSessionsMatchVectors() {
        val vec = readVector("hmac-offer-sessions.json")
        val auth = vec["auth"]!!.jsonPrimitive.content.hexToBytes()
        val offerInput = vec["offerMessageInput"]!!.jsonPrimitive.content
        val sessionsInput = vec["sessionsMessageInput"]!!.jsonPrimitive.content
        assertEquals(
            vec["offerMac"]!!.jsonPrimitive.content,
            CryptoUtils.hmacSha256(auth, offerInput.toByteArray(Charsets.UTF_8)).toHex(),
        )
        assertEquals(
            vec["sessionsMac"]!!.jsonPrimitive.content,
            CryptoUtils.hmacSha256(auth, sessionsInput.toByteArray(Charsets.UTF_8)).toHex(),
        )
    }

    @Test
    fun nip44RoundtripMatchesVectors() {
        val vec = readVector("nip44-roundtrip.json")
        val senderSk = vec["senderSk_TEST_ONLY"]!!.jsonPrimitive.content.hexToBytes()
        val recipientSk = vec["recipientSk_TEST_ONLY"]!!.jsonPrimitive.content.hexToBytes()
        val senderPk = vec["senderPk"]!!.jsonPrimitive.content.hexToBytes()
        val recipientPk = vec["recipientPk"]!!.jsonPrimitive.content.hexToBytes()

        val convA = Nip44.conversationKey(senderSk, recipientPk)
        val convB = Nip44.conversationKey(recipientSk, senderPk)
        assertEquals(vec["conversationKey"]!!.jsonPrimitive.content, convA.toHex())
        assertEquals(convA.toHex(), convB.toHex())

        val plaintext = vec["plaintext"]!!.jsonPrimitive.content
        val ciphertext = vec["ciphertext"]!!.jsonPrimitive.content
        assertEquals(plaintext, Nip44.decrypt(ciphertext, convB))

        // Fresh encrypt/decrypt roundtrip
        val reEncrypted = Nip44.encrypt(plaintext, convA)
        assertEquals(plaintext, Nip44.decrypt(reEncrypted, convB))
    }

    @Test
    fun qrOffersSessionsAndAcksMatchVectors() {
        val vec = readVector("qr-messages.json")

        // Offers: desktop, legacy (no kind), phone, unknown fields
        for (raw in vec["offers"]!!.jsonArray) {
            val c = raw.jsonObject
            val offer = DezzyProtocol.parseOffer(c["payload"]!!.jsonObject)
            assertNotNull("Failed to parse offer ${c["name"]}", offer)
            val expectedKind = c["expectedKind"]?.jsonPrimitive?.contentOrNull
            assertEquals(expectedKind, offer!!.kind)
            assertEquals(c["allowAccountTransfer"]!!.jsonPrimitive.boolean, offer.allowAccountTransfer)
        }

        // Sessions: valid, invalid cookie, http:// repo, 5000 items, no social/spotify emitted
        for (raw in vec["sessions"]!!.jsonArray) {
            val c = raw.jsonObject
            val name = c["name"]!!.jsonPrimitive.content
            val payload = c["payload"]!!.jsonObject
            when (name) {
                "sessions_invalid_cookie_too_long",
                "sessions_invalid_cookie_crlf",
                "sessions_invalid_cookie_missing_sapisid",
                -> {
                    val cookie = payload["youtube"]!!.jsonObject["cookie"]!!.jsonPrimitive.content
                    assertFalse("Expected invalid cookie for $name", DezzyProtocol.isValidYoutubeCookie(cookie))
                }
                "sessions_invalid_stream_http_url" -> {
                    val repos = payload["stream"]!!.jsonObject["repos"]!!.jsonArray.map { it.jsonPrimitive.content }
                    val filtered = DezzyProtocol.filterHttpsRepos(repos)
                    val expected = c["expectedFilteredRepos"]!!.jsonArray.map { it.jsonPrimitive.content }
                    assertEquals(expected, filtered)
                }
                "sessions_library_oversized_5000_items" -> {
                    val podcasts = payload["library"]!!.jsonObject["podcasts"]!!.jsonArray.map { it.jsonPrimitive.content }
                    val built = DezzyProtocol.buildSessionsPayload(
                        mac = payload["mac"]!!.jsonPrimitive.content,
                        device = "Moto Test",
                        connectKey = payload["connect"]!!.jsonObject["key"]!!.jsonPrimitive.content,
                        allowExtras = true,
                        library = DezzyProtocol.LinkLibrary(podcasts = podcasts),
                    )
                    val libOut = built["library"]!!.jsonObject
                    val outPodcasts = libOut["podcasts"]!!.jsonArray
                    assertTrue(outPodcasts.size <= 500)
                    assertTrue(libOut["more"]!!.jsonPrimitive.boolean)
                    assertTrue(built.toString().toByteArray(Charsets.UTF_8).size <= DezzyProtocol.MAX_QR_PLAINTEXT_BYTES)
                }
                "sessions_invalid_connect_key" -> {
                    val key = payload["connect"]!!.jsonObject["key"]!!.jsonPrimitive.content
                    assertFalse(DezzyProtocol.isValidConnectKey(key))
                }
                "sessions_desktop_full_no_social_no_spotify" -> {
                    val yt = payload["youtube"]!!.jsonObject
                    val built = DezzyProtocol.buildSessionsPayload(
                        mac = payload["mac"]!!.jsonPrimitive.content,
                        device = payload["device"]!!.jsonPrimitive.content,
                        connectKey = payload["connect"]!!.jsonObject["key"]!!.jsonPrimitive.content,
                        allowExtras = true,
                        youtube = DezzyProtocol.LinkYoutube(
                            cookie = yt["cookie"]!!.jsonPrimitive.content,
                            name = yt["name"]!!.jsonPrimitive.content,
                            handle = yt["handle"]!!.jsonPrimitive.content,
                        ),
                        streamRepos = payload["stream"]!!.jsonObject["repos"]!!.jsonArray.map { it.jsonPrimitive.content },
                        library = DezzyProtocol.LinkLibrary(
                            podcasts = payload["library"]!!.jsonObject["podcasts"]!!.jsonArray.map { it.jsonPrimitive.content },
                            audiobooks = payload["library"]!!.jsonObject["audiobooks"]!!.jsonArray.map { it.jsonPrimitive.content },
                            radio = payload["library"]!!.jsonObject["radio"]!!.jsonArray.map { it.jsonPrimitive.content },
                        ),
                    )
                    assertTrue(built.containsKey("youtube"))
                    assertTrue(built.containsKey("stream"))
                    assertTrue(built.containsKey("library"))
                    assertFalse("Must never emit social.sk from Android", built.containsKey("social"))
                    assertFalse("Must never emit spotify.spDc from Android", built.containsKey("spotify"))
                }
            }
        }

        // Acks with and without got
        val ackWithGot = vec["acks"]!!.jsonArray[0].jsonObject["payload"]!!.jsonObject
        assertEquals(listOf("connect", "youtube", "stream", "library"), DezzyProtocol.parseAckGot(ackWithGot))
        val ackLegacy = vec["acks"]!!.jsonArray[1].jsonObject["payload"]!!.jsonObject
        assertEquals(emptyList<String>(), DezzyProtocol.parseAckGot(ackLegacy))
    }

    @Test
    fun connectCryptoMatchesVectors() {
        val vec = readVector("connect-crypto.json")
        val groupKey = vec["groupKey_TEST_ONLY"]!!.jsonPrimitive.content.hexToBytes()
        val (disc, auth) = DezzyConnect.deriveKeys(groupKey)
        assertEquals(vec["discKey"]!!.jsonPrimitive.content, disc.toHex())
        assertEquals(vec["authKey"]!!.jsonPrimitive.content, auth.toHex())

        val nC = vec["nonceClient"]!!.jsonPrimitive.content
        val nS = vec["nonceServer"]!!.jsonPrimitive.content
        assertEquals(vec["srvMac"]!!.jsonPrimitive.content, DezzyConnect.hmac(auth, "srv|$nC|$nS").toHex())
        assertEquals(vec["cliMac"]!!.jsonPrimitive.content, DezzyConnect.hmac(auth, "cli|$nC|$nS").toHex())
        val sessKey = DezzyConnect.hmac(auth, "sess|$nC|$nS")
        assertEquals(vec["sessionKey"]!!.jsonPrimitive.content, sessKey.toHex())

        // DZC1 notice decrypt
        val noticeObj = vec["dzc1Notice"]!!.jsonObject
        val packet = noticeObj["packetHex"]!!.jsonPrimitive.content.hexToBytes()
        val opened = DezzyConnect.openNotice(disc, packet)
        assertNotNull(opened)
        assertEquals("dezzy-desktop", opened!!["app"]!!.jsonPrimitive.content)

        // TCP frame AES-256-GCM decrypt (dir=0, ctr=0)
        val frameObj = vec["tcpFrameDir0Ctr0"]!!.jsonObject
        val iv = DezzyConnect.ivFor(frameObj["dir"]!!.jsonPrimitive.int, frameObj["counter"]!!.jsonPrimitive.int.toLong())
        assertEquals(frameObj["iv"]!!.jsonPrimitive.content, iv.toHex())
        val cipherBytes = frameObj["ciphertextWithTagHex"]!!.jsonPrimitive.content.hexToBytes()
        val plain = DezzyConnect.gcmDecrypt(sessKey, iv, cipherBytes)
        assertNotNull(plain)
        assertEquals(frameObj["plaintext"]!!.jsonPrimitive.content, plain!!.decodeToString())
    }

    @Test
    fun connectMessagesAndUnknownsMatchVectors() {
        val vec = readVector("connect-messages.json")

        for (raw in vec["items"]!!.jsonArray) {
            val c = raw.jsonObject
            val valid = c["valid"]!!.jsonPrimitive.boolean
            val parsed = DezzyProtocol.parseConnectItem(c["payload"]!!.jsonObject)
            if (valid) {
                assertNotNull("Expected valid item ${c["name"]}", parsed)
            } else {
                assertNull("Expected silently ignored item ${c["name"]}", parsed)
            }
        }

        for (raw in vec["messages"]!!.jsonArray) {
            val c = raw.jsonObject
            val name = c["name"]!!.jsonPrimitive.content
            val payload = c["payload"]!!.jsonObject
            when (name) {
                "resume_too_many_items" -> {
                    val items = DezzyProtocol.parseResumeMessage(payload)
                    assertTrue(items.size <= DezzyProtocol.MAX_RESUME_ITEMS)
                }
                "resume_valid" -> {
                    val items = DezzyProtocol.parseResumeMessage(payload)
                    assertEquals(1, items.size)
                    assertEquals("video", items[0].kind)
                }
                "handoff_with_item" -> {
                    val item = DezzyProtocol.parseConnectItem(payload["item"])
                    assertNotNull(item)
                    assertEquals("podcast", item!!.kind)
                }
                "sync_library" -> {
                    val lib = DezzyProtocol.parseSyncMessage(payload)
                    assertNotNull(lib)
                    assertEquals(1, lib!!.podcasts.size)
                    assertEquals(1, lib.stream.size)
                }
                "unknown_future_type_ignored" -> {
                    assertFalse(DezzyProtocol.isForwardedConnectType(payload["t"]?.jsonPrimitive?.contentOrNull))
                }
                "sync_listens" -> {
                    // No es la biblioteca: un teléfono que lo reciba no debe tocar la suya.
                    assertEquals(null, DezzyProtocol.parseSyncMessage(payload))
                    val song = DezzyProtocol.ListenSong(
                        id = "AAAAAAAAAAA", title = "Demo", artists = "Artista, Otro", album = "Disco",
                        thumb = "https://example.org/a.jpg", dur = 210, plays = 42, secs = 8000,
                        last = 1760000000000, liked = true,
                    )
                    val other = DezzyProtocol.ListenSong(
                        id = "BBBBBBBBBBB", title = "Demo 2", artists = "Artista", album = null,
                        thumb = null, dur = 0, plays = 1, secs = 90, last = 1760000300000, liked = false,
                    )
                    val built = DezzyProtocol.buildListensMessage(
                        listOf(song to listOf(longArrayOf(1760000000000, 200)), other to listOf(longArrayOf(1760000300000, 90))),
                    )
                    assertEquals(payload, built)
                }
                "stream_exts_req", "stream_home_req", "stream_search_req", "stream_load_req", "stream_links_req", "stream_links_res" -> {
                    assertTrue(DezzyProtocol.isForwardedConnectType(payload["t"]?.jsonPrimitive?.contentOrNull))
                }
            }
        }
    }
}
