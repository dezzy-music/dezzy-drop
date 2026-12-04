// VoiceCrypto.kt: encrypts a voice note on the phone before it is uploaded (AES-256-GCM, a new random key and nonce each time),
// as NIP-17 asks for files. The server only ever sees the encrypted bytes. Plain Java crypto, so it is unit tested.

package com.mochyy.mochymusic.social

import com.mochyy.mochymusic.p2p.crypto.CryptoUtils
import com.mochyy.mochymusic.p2p.crypto.hexToBytes
import com.mochyy.mochymusic.p2p.crypto.toHex
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

internal object VoiceCrypto {
    private const val KEY_BYTES = 32
    private const val NONCE_BYTES = 12
    private const val TAG_BITS = 128

    /** The encrypted file with the key and nonce (hex) that open it, and the sha256 (hex) of the encrypted file. */
    class Sealed(val cipher: ByteArray, val key: String, val nonce: String, val hash: String)

    fun seal(plain: ByteArray): Sealed {
        val key = CryptoUtils.randomBytes(KEY_BYTES)
        val nonce = CryptoUtils.randomBytes(NONCE_BYTES)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(TAG_BITS, nonce))
        val sealed = cipher.doFinal(plain)
        return Sealed(sealed, key.toHex(), nonce.toHex(), CryptoUtils.sha256(sealed).toHex())
    }

    /** The audio, or null when the hash does not match, the key is wrong or the file was changed. */
    fun open(cipherBytes: ByteArray, key: String, nonce: String, hash: String): ByteArray? = runCatching {
        if (CryptoUtils.sha256(cipherBytes).toHex() != hash) return null
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key.hexToBytes(), "AES"), GCMParameterSpec(TAG_BITS, nonce.hexToBytes()))
        cipher.doFinal(cipherBytes)
    }.getOrNull()
}
