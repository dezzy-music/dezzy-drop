// SocialIdentity.kt: the key of the social network. Made from 12 words (NIP-06), kept sealed by the Android Keystore (SecretVault), never logged

package com.mochyy.mochymusic.social

import android.content.Context
import com.mochyy.mochymusic.p2p.crypto.Bech32
import com.mochyy.mochymusic.p2p.crypto.Bip39
import com.mochyy.mochymusic.p2p.crypto.hexToBytes
import com.mochyy.mochymusic.p2p.crypto.isHex64
import com.mochyy.mochymusic.p2p.crypto.toHex
import com.mochyy.mochymusic.p2p.nostr.NostrKeys
import com.mochyy.mochymusic.utils.SecretVault
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json

import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/** What [SocialIdentity.restore] made of what the person typed. */
enum class RestoreResult { OK, INVALID, FAILED }

/**
 * One key per phone. The words and the key sit in one sealed file in the no-backup folder, so a cloud
 * backup cannot carry them to another phone (which could not open them anyway). Nothing here logs a secret.
 */
@Singleton
class SocialIdentity @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val file: File get() = File(context.noBackupFilesDir, FILE_NAME)

    private val _keys = MutableStateFlow<NostrKeys?>(null)

    /** The key in use, or null when this phone has no social account (see [loaded]). */
    val keys: StateFlow<NostrKeys?> = _keys.asStateFlow()

    private val _loaded = MutableStateFlow(false)

    /** False until the saved key has been read, so a screen does not flash "no account". */
    val loaded: StateFlow<Boolean> = _loaded.asStateFlow()

    @Volatile private var words: List<String>? = null
    @Volatile private var backedUp = false

    init {
        scope.launch { load() }
    }

    val publicKey: String? get() = _keys.value?.publicKey

    private suspend fun load() = withContext(Dispatchers.IO) {
        runCatching {
            val stored = file.takeIf { it.isFile }?.readText()?.trim().orEmpty()
            val plain = if (stored.isEmpty()) null else SecretVault.open(stored, DOMAIN)
            val o = plain?.let { Json.parseToJsonElement(it).jsonObject }
            val hex = o?.get("k")?.jsonPrimitive?.contentOrNull
            if (hex != null && hex.isHex64()) {
                words = o["w"]?.jsonPrimitive?.contentOrNull?.let { Bip39.normalize(it) }
                backedUp = o["b"]?.jsonPrimitive?.booleanOrNull ?: false
                _keys.value = NostrKeys(hex.hexToBytes())
            }
        }
        _loaded.value = true
    }

    /** Waits until the saved key has been read. */
    suspend fun awaitLoaded() {
        _loaded.first { it }
    }

    /** Makes a new key and returns its 12 words. Throws if the phone cannot seal it safely (nothing is saved then). */
    suspend fun create(): List<String> = withContext(Dispatchers.Default) {
        val fresh = Bip39.generate(context)
        save(fresh, Bip39.nostrPrivateKey(fresh), backedUp = false)
        fresh
    }

    /** The words typed or pasted by someone coming back, or an `nsec1…` key. */
    suspend fun restore(input: String): RestoreResult = withContext(Dispatchers.Default) {
        runCatching {
            val clean = input.trim()
            Bech32.parsePrivateKey(clean)?.let { key ->
                save(null, key, backedUp = true)
                return@runCatching RestoreResult.OK
            }
            val list = Bip39.normalize(clean)
            if (!Bip39.isValid(context, list)) return@runCatching RestoreResult.INVALID
            save(list, Bip39.nostrPrivateKey(list), backedUp = true)
            RestoreResult.OK
        }.getOrDefault(RestoreResult.FAILED)
    }

    /** The BIP-39 list, to check words while typing. */
    suspend fun wordList(): List<String> = withContext(Dispatchers.IO) { Bip39.wordList(context) }

    private fun save(newWords: List<String>?, privateKey: ByteArray, backedUp: Boolean) {
        val plain = buildJsonObject {
            put("k", privateKey.toHex())
            newWords?.let { put("w", it.joinToString(" ")) }
            put("b", backedUp)
        }.toString()
        writeSealed(plain)
        words = newWords
        this.backedUp = backedUp
        _keys.value = NostrKeys(privateKey)
        _loaded.value = true
    }

    private fun writeSealed(plain: String) {
        val sealed = SecretVault.seal(plain, DOMAIN)
        // SecretVault hands the text back unsealed when the Keystore is unavailable: never write that
        check(SecretVault.isSealed(sealed)) { "The Keystore is not available" }
        val dir = context.noBackupFilesDir.apply { mkdirs() }
        val temp = File(dir, "$FILE_NAME.tmp")
        temp.writeText(sealed)
        if (!temp.renameTo(file)) {
            temp.copyTo(file, overwrite = true)
            temp.delete()
        }
    }

    /** The 12 words, or null when the account came from an `nsec` key. */
    fun backupWords(): List<String>? = words

    fun isBackedUp(): Boolean = backedUp

    fun markBackedUp() {
        val k = _keys.value ?: return
        if (backedUp) return
        runCatching {
            writeSealed(
                buildJsonObject {
                    put("k", k.privateKey.toHex())
                    words?.let { put("w", it.joinToString(" ")) }
                    put("b", true)
                }.toString(),
            )
            backedUp = true
        }
    }

    fun npub(): String? = _keys.value?.let { Bech32.npub(it.publicKey) }

    /** The private key as `nsec1…`. Only for a screen that blocks screenshots. */
    fun nsec(): String? = _keys.value?.let { Bech32.nsec(it.privateKey) }

    /** Deletes the key from this phone. Without the 12 words (or the nsec) the account cannot be recovered. */
    suspend fun signOut() = withContext(Dispatchers.IO) {
        runCatching { file.delete() }
        File(context.noBackupFilesDir, "$FILE_NAME.tmp").delete()
        words = null
        backedUp = false
        _keys.value = null
    }

    private companion object {
        const val FILE_NAME = "social_identity.bin"
        const val DOMAIN = "social_identity"
    }
}
