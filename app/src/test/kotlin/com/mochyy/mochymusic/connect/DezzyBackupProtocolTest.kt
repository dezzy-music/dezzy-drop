package com.mochyy.mochymusic.connect

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Troceo, reanudación y lista cerrada de la copia del celular (`sync` / `backup`). */
class DezzyBackupProtocolTest {
    private fun song(i: Int) = buildJsonObject {
        put("id", "s$i")
        put("title", "Song $i")
        put("artists", "Artist")
    }

    @Test
    fun chunksRespectBothLimitsAndKeepEveryItemInOrder() {
        val items = (0 until 1000).map(::song)
        val chunks = DezzyBackupProtocol.planChunks("songs", items, maxBytes = 2000, maxItems = 50)
        assertTrue(chunks.size > 1)
        assertTrue(chunks.all { it.items.size <= 50 })
        assertTrue(chunks.all { c -> c.items.sumOf { it.toString().length + 1 } <= 2000 })
        val ids = chunks.flatMap { it.items }.map { it["id"]!!.jsonPrimitive.content }
        assertEquals(items.map { it["id"]!!.jsonPrimitive.content }, ids)
    }

    @Test
    fun deletionsGoInTheirOwnChunks() {
        val chunks = DezzyBackupProtocol.planChunks("songs", listOf(song(1)), del = listOf("a", "b", "a"))
        assertEquals(1, chunks.first().items.size)
        assertEquals(listOf("a", "b"), chunks.last().del)
        assertTrue(chunks.last().items.isEmpty())
    }

    @Test
    fun chunkMessageCarriesSeqTotalAndKind() {
        val chunk = DezzyBackupProtocol.Chunk("songs", listOf(song(1)))
        val msg = DezzyBackupProtocol.buildChunk("abc", 3, 7, chunk)
        assertEquals("sync", msg["t"]!!.jsonPrimitive.content)
        assertEquals("backup", msg["part"]!!.jsonPrimitive.content)
        assertEquals(3, msg["seq"]!!.jsonPrimitive.int)
        assertEquals(7, msg["total"]!!.jsonPrimitive.int)
        assertEquals("songs", msg["kind"]!!.jsonPrimitive.content)
        assertEquals(1, msg["items"]!!.jsonArray.size)
    }

    @Test
    fun resumeOnlyResendsWhatTheComputerDoesNotHave() {
        assertEquals(listOf(2, 4, 5), DezzyBackupProtocol.missing(5, setOf(1, 3)))
        assertTrue(DezzyBackupProtocol.missing(3, setOf(1, 2, 3)).isEmpty())
        assertEquals(listOf(1, 2, 3), DezzyBackupProtocol.missing(3, emptySet()))
    }

    @Test
    fun parsesAckAndIgnoresOtherParts() {
        val ack = buildJsonObject {
            put("t", "sync")
            put("part", "backup.ack")
            put("id", "abc")
            put("seq", 0)
            put("have", JsonArray(listOf(JsonPrimitive(1), JsonPrimitive(2))))
            put("hist", 99)
        }
        val parsed = DezzyBackupProtocol.parseAck(ack)!!
        assertEquals("abc", parsed.id)
        assertEquals(setOf(1, 2), parsed.have)
        assertEquals(99L, parsed.hist)
        assertNull(DezzyBackupProtocol.parseAck(buildJsonObject { put("part", "listens"); put("id", "x"); put("seq", 1) }))
    }

    @Test
    fun closedListDropsSecretsAndUnknownFields() {
        val dirty = buildJsonObject {
            put("id", "dj")
            put("name", "Dezzy")
            put("taste", "rock")
            put("djGeminiKey", "AIza-secret")
            put("djTtsApiKey", "secret")
            put("social.sk", "nsec1abc")
            put("spotify.spDc", "cookie")
            put("cookie", "SAPISID=1")
            put("password", "x")
            put("token", "t")
            put("path", "/data/user/0/app/files/x")
        }
        val clean = DezzyBackupProtocol.sanitize("dj", dirty)!!
        assertEquals(setOf("id", "name", "taste"), clean.keys)
        val text = clean.toString()
        assertFalse(text.contains("secret"))
        assertFalse(text.contains("nsec1"))
        assertFalse(text.contains("SAPISID"))
    }

    @Test
    fun everyAllowedFieldIsFreeOfSecretNames() {
        val bad = Regex("(?i)(key|token|cookie|password|secret|sk|spdc|path|uri)")
        for ((kind, fields) in DezzyBackupProtocol.ALLOWED) {
            for (f in fields) assertFalse("$kind.$f", bad.containsMatchIn(f) && f != "pid")
        }
    }

    @Test
    fun localPathsAndPlainHttpAreDropped() {
        val item = buildJsonObject {
            put("id", "s1")
            put("title", "/storage/emulated/0/Music/a.mp3")
            put("artists", "Someone")
            put("thumb", "http://insecure.example/a.jpg")
        }
        val clean = DezzyBackupProtocol.sanitize("songs", item)!!
        assertNull(clean["title"])
        assertNull(clean["thumb"])
        assertEquals("Someone", clean["artists"]!!.jsonPrimitive.content)
        val ok = DezzyBackupProtocol.sanitize("songs", buildJsonObject { put("id", "s2"); put("thumb", "https://x.example/a.jpg") })!!
        assertNotNull(ok["thumb"])
    }

    @Test
    fun itemsWithoutIdAndUnknownKindsAreRejected() {
        assertNull(DezzyBackupProtocol.sanitize("songs", buildJsonObject { put("title", "x") }))
        assertNull(DezzyBackupProtocol.sanitize("secrets", song(1)))
    }

    @Test
    fun playlistSongsKeepOnlyTheClosedRefFields() {
        val part = buildJsonObject {
            put("id", "LPabc#0")
            put("pid", "LPabc")
            put("part", 0)
            put(
                "songs",
                JsonArray(
                    listOf(
                        buildJsonObject {
                            put("id", "aaaaaaaaaaa")
                            put("title", "T")
                            put("localUri", "content://media/1")
                            put("libraryAddToken", "tok")
                        },
                    ),
                ),
            )
        }
        val clean = DezzyBackupProtocol.sanitize("playlist_songs", part)!!
        val first = clean["songs"]!!.jsonArray[0].jsonObject
        assertEquals(setOf("id", "title"), first.keys)
        assertEquals("T", first["title"]!!.jsonPrimitive.contentOrNull)
    }
}
