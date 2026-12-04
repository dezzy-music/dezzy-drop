// SocialKeysTest.kt: npub/nsec encoding, the NIP-06 words-to-key vector and the encrypted mute list

package com.mochyy.mochymusic.social

import com.mochyy.mochymusic.p2p.crypto.Bech32
import com.mochyy.mochymusic.p2p.crypto.Bip39
import com.mochyy.mochymusic.p2p.crypto.hexToBytes
import com.mochyy.mochymusic.p2p.crypto.toHex
import com.mochyy.mochymusic.p2p.nostr.Kinds
import com.mochyy.mochymusic.p2p.nostr.NostrKeys
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class SocialKeysTest {

    private val words = "leader monkey parrot ring guide accident before fence cannon height naive bean"
    private val vectorHex = "7f7ff03d123792d6ac594bfa67bf6d0c0ab55b6b1fdb6249303fe861f1ccba9a"

    private fun wordList(): List<String> = File("src/main/assets/bip39_english.txt").readLines().map { it.trim() }.filter { it.isNotEmpty() }

    @Test
    fun bech32_nsec_round_trip() {
        val secret = vectorHex.hexToBytes()
        val nsec = Bech32.nsec(secret)
        assertTrue(nsec.startsWith("nsec1"))
        assertArrayEquals(secret, Bech32.parsePrivateKey(nsec))
    }

    @Test
    fun bech32_npub_round_trip() {
        val pub = NostrKeys(vectorHex.hexToBytes()).publicKey
        val npub = Bech32.npub(pub)
        assertTrue(npub.startsWith("npub1"))
        assertEquals(pub, Bech32.parsePublicKey(npub))
                val broken = npub.dropLast(1) + (if (npub.last() == 'q') 'p' else 'q')
        assertNull(Bech32.parsePublicKey(broken))
    }

    @Test
    fun bip39_nip06_vector() {
        val mnemonic = Bip39.normalize(words)
        assertEquals(12, mnemonic.size)
        assertTrue(Bip39.isValid(wordList(), mnemonic))
        assertEquals(vectorHex, Bip39.nostrPrivateKey(mnemonic).toHex())
    }

    @Test
    fun bip39_rejects_unknown_word() {
        val mnemonic = Bip39.normalize(words).toMutableList()
        mnemonic[11] = "notaword"
        assertFalse(Bip39.isValid(wordList(), mnemonic))
    }

    @Test
    fun bip39_entropy_gives_twelve_valid_words() {
        val list = Bip39.fromEntropy(wordList(), ByteArray(16) { it.toByte() })
        assertEquals(12, list.size)
        assertTrue(Bip39.isValid(wordList(), list))
    }

    @Test
    fun mute_list_is_encrypted_signed_and_round_trips() {
        val keys = NostrKeys(vectorHex.hexToBytes())
        val a = "a".repeat(64)
        val b = "b".repeat(64)
        val c = "c".repeat(64)
        val event = MuteList.build(keys, MuteList.Entries(muted = setOf(a, b), blocked = setOf(b, c)))

        assertEquals(Kinds.MUTE_LIST, event.kind)
        assertTrue(event.tags.isEmpty())
        assertTrue(event.verify())
        assertFalse(event.content.contains(a))
        assertFalse(event.content.contains(c))

        val back = MuteList.parse(event, keys)
        assertNotNull(back)
        back!!
        assertEquals(setOf(a), back.muted)
        assertEquals(setOf(b, c), back.blocked)
    }

    @Test
    fun mute_list_cannot_be_opened_by_someone_else() {
        val keys = NostrKeys(vectorHex.hexToBytes())
        val other = NostrKeys("1".repeat(64).hexToBytes())
        val event = MuteList.build(keys, MuteList.Entries(muted = setOf("a".repeat(64))))
        assertNull(MuteList.parse(event, other))
    }
}
