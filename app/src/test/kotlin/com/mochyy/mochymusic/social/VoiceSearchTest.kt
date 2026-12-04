// VoiceSearchTest.kt: voice notes (AES-GCM, NIP-17 kind 15 tags) and the Chats search (accents, capital letters)

package com.mochyy.mochymusic.social

import com.mochyy.mochymusic.p2p.crypto.CryptoUtils
import com.mochyy.mochymusic.p2p.crypto.toHex
import com.mochyy.mochymusic.p2p.nostr.GiftWrap
import com.mochyy.mochymusic.p2p.nostr.Kinds
import com.mochyy.mochymusic.p2p.nostr.NostrKeys
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceSearchTest {
    private val alice = NostrKeys.generate()
    private val bob = NostrKeys.generate()
    private val audio = ByteArray(5000) { (it * 31).toByte() }

    private fun voiceFor(sealed: VoiceCrypto.Sealed, url: String = "https://blossom.example/abc") =
        ChatVoice(url, sealed.key, sealed.nonce, sealed.hash, 12)

    @Test
    fun audio_encrypts_and_decrypts() {
        val sealed = VoiceCrypto.seal(audio)
        assertFalse(sealed.cipher.contentEquals(audio))
        assertArrayEquals(audio, VoiceCrypto.open(sealed.cipher, sealed.key, sealed.nonce, sealed.hash))
    }

    @Test
    fun another_key_or_a_changed_file_fails() {
        val sealed = VoiceCrypto.seal(audio)
        val other = VoiceCrypto.seal(audio)
        assertNull(VoiceCrypto.open(sealed.cipher, other.key, sealed.nonce, sealed.hash))
        assertNull(VoiceCrypto.open(sealed.cipher, sealed.key, other.nonce, sealed.hash))
        val changed = sealed.cipher.copyOf().also { it[10] = (it[10] + 1).toByte() }
        // the hash no longer matches
        assertNull(VoiceCrypto.open(changed, sealed.key, sealed.nonce, sealed.hash))
        // even with a matching hash, GCM notices the change
        val hashOfChanged = CryptoUtils.sha256(changed).toHex()
        assertNull(VoiceCrypto.open(changed, sealed.key, sealed.nonce, hashOfChanged))
    }

    @Test
    fun every_note_gets_a_new_key_and_nonce() {
        val a = VoiceCrypto.seal(audio)
        val b = VoiceCrypto.seal(audio)
        assertNotEquals(a.key, b.key)
        assertNotEquals(a.nonce, b.nonce)
        assertEquals(64, a.key.length)
        assertEquals(24, a.nonce.length)
    }

    @Test
    fun kind15_has_its_tags_and_survives_the_trip() {
        val voice = voiceFor(VoiceCrypto.seal(audio))
        val (rumor, sent) = ChatCodec.composeVoice(alice.publicKey, bob.publicKey, voice, 1_700_000_000)
        assertEquals(Kinds.FILE_MESSAGE, rumor.kind)
        assertEquals(voice.url, rumor.content)
        assertEquals("audio/mp4", rumor.tag("file-type"))
        assertEquals("aes-gcm", rumor.tag("encryption-algorithm"))
        assertEquals(voice.key, rumor.tag("decryption-key"))
        assertEquals(voice.nonce, rumor.tag("decryption-nonce"))
        assertEquals(voice.hash, rumor.tag("x"))
        assertEquals("12", rumor.tag(ChatCodec.VOICE_SECONDS_TAG))
        assertEquals(SendStatus.SENDING, sent.status)

        val opened = GiftWrap.unwrap(GiftWrap.wrap(rumor, alice, bob.publicKey), bob)
        assertNotNull(opened)
        val read = ChatCodec.parse(opened!!, bob.publicKey)
        assertNotNull(read)
        assertEquals(sent.id, read!!.id)
        assertEquals(alice.publicKey, read.peer)
        assertFalse(read.fromMe)
        assertEquals(voice, read.voice)
        assertEquals("0:12", read.voice!!.clock)
        // my own copy
        val mine = ChatCodec.parse(GiftWrap.unwrap(GiftWrap.wrap(rumor, alice, alice.publicKey), alice)!!, alice.publicKey)!!
        assertTrue(mine.fromMe)
        assertEquals(bob.publicKey, mine.peer)
    }

    @Test
    fun retry_rebuilds_the_same_rumor() {
        val (rumor, sent) = ChatCodec.composeVoice(alice.publicKey, bob.publicKey, voiceFor(VoiceCrypto.seal(audio)), 1_700_000_000)
        assertEquals(rumor.id, ChatCodec.rumorOf(alice.publicKey, sent).id)
    }

    @Test
    fun a_bad_voice_note_is_ignored() {
        val sealed = VoiceCrypto.seal(audio)
        fun read(voice: ChatVoice) = ChatCodec.parse(ChatCodec.composeVoice(alice.publicKey, bob.publicKey, voice, 1_700_000_000).first, bob.publicKey)
        assertNotNull(read(voiceFor(sealed)))
        assertNull(read(voiceFor(sealed, url = "http://insecure.example/a")))
        assertNull(read(voiceFor(sealed).copy(key = "abcd")))
        assertNull(read(voiceFor(sealed).copy(nonce = "00")))
        assertNull(read(voiceFor(sealed).copy(seconds = 600)))
        assertNull(read(voiceFor(sealed).copy(seconds = 0)))
    }

    // ───────────────────────────── Search ─────────────────────────────

    private fun thread(peer: String, vararg texts: String) = ChatThread(
        owner = "me",
        peer = peer,
        messages = texts.mapIndexed { i, t -> ChatMessage("$peer-$i", peer, false, 100L + i, text = t) },
    )

    private val names = mapOf("a".repeat(64) to "José Álvarez", "b".repeat(64) to "María", "c".repeat(64) to "Zoe")

    private fun find(query: String, vararg threads: ChatThread, friends: List<String> = emptyList()) =
        ChatSearch.search(query, threads.toList(), friends) { names[it] ?: it.take(6) }

    @Test
    fun accents_and_capitals_do_not_matter() {
        assertEquals("cancion", ChatSearch.normalize("CANCIÓN"))
        val chat = thread("a".repeat(64), "Escucha esta CANCIÓN")
        assertEquals(1, find("cancion", chat).hits.size)
        assertEquals(1, find("canción", chat).hits.size)
        assertEquals(1, find("JOSE", chat).people.size)
        assertEquals(1, find("alvarez", chat).people.size)
    }

    @Test
    fun message_hits_have_a_snippet_and_newest_comes_first() {
        val long = "x".repeat(60) + " hola mundo " + "y".repeat(80)
        val result = find("hola", thread("a".repeat(64), long), thread("b".repeat(64), "hola"))
        assertEquals(2, result.hits.size)
        assertTrue(result.hits[0].message.createdAt >= result.hits[1].message.createdAt)
        val snippet = result.hits.first { it.peer == "a".repeat(64) }.snippet
        assertTrue(snippet.contains("hola"))
        assertTrue(snippet.startsWith("…") && snippet.endsWith("…"))
    }

    @Test
    fun friends_without_a_chat_appear_and_empty_query_finds_nothing() {
        val withChat = thread("a".repeat(64), "hi")
        val result = find("zo", withChat, friends = listOf("c".repeat(64), "a".repeat(64)))
        assertEquals(listOf("c".repeat(64)), result.people.map { it.peer })
        assertNull(result.people.single().last)
        assertTrue(find("  ", withChat).people.isEmpty())
        assertTrue(find("", withChat).hits.isEmpty())
    }
}
