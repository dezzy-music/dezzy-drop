// ClipKeyStore.kt: the friends-only clips that reached this phone by private message (NIP-17), with their keys. One file in
// noBackupFilesDir, sealed with SecretVault because it holds the keys that open the videos. The private inbox fills it
// (even when the app is closed), the Clips screen reads it. Only the clips are kept, never the videos.

package com.mochyy.mochymusic.clips

import android.content.Context
import com.mochyy.mochymusic.p2p.nostr.NostrEvent
import com.mochyy.mochymusic.utils.SecretVault
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import timber.log.Timber
import java.io.File

class ClipKeyStore private constructor(context: Context) {
    private val file = File(context.noBackupFilesDir, "clips_private.json")
    private val lock = Mutex()
    private var owner: String? = null

    private val _events = MutableStateFlow<List<NostrEvent>>(emptyList())

    /** the signed clip events (newest first) of the account that is signed in */
    val events: StateFlow<List<NostrEvent>> = _events.asStateFlow()

    /** loads the clips of [account]; what belongs to another account is dropped */
    suspend fun open(account: String) = lock.withLock {
        if (owner == account) return@withLock
        owner = account
        _events.value = withContext(Dispatchers.IO) { readFile(account) }
    }

    /** keeps a clip event; false when it was already there */
    suspend fun add(account: String, event: NostrEvent): Boolean {
        open(account)
        return lock.withLock {
            if (_events.value.any { it.id == event.id }) return@withLock false
            val next = (listOf(event) + _events.value).sortedByDescending { it.createdAt }.take(MaxClips)
            _events.value = next
            withContext(Dispatchers.IO) { writeFile(account, next) }
            true
        }
    }

    suspend fun clear() = lock.withLock {
        owner = null
        _events.value = emptyList()
        withContext(Dispatchers.IO) { runCatching { file.delete() } }
        Unit
    }

    private fun readFile(account: String): List<NostrEvent> = runCatching {
        if (!file.isFile) return emptyList()
        val plain = SecretVault.open(file.readText(), Domain) ?: return emptyList()
        val root = JSONObject(plain)
        if (root.optString("owner") != account) return emptyList()
        val list = root.optJSONArray("events") ?: return emptyList()
        (0 until list.length()).mapNotNull { NostrEvent.fromJson(list.getString(it)) }
    }.getOrDefault(emptyList())

    private fun writeFile(account: String, events: List<NostrEvent>) {
        runCatching {
            val plain = JSONObject().put("owner", account).put("events", JSONArray(events.map { it.toJson() })).toString()
            val sealed = SecretVault.seal(plain, Domain)
            if (!SecretVault.isSealed(sealed)) {
                // the phone's key store is not answering: the keys are never left readable on disk
                Timber.tag("Clips").w("Friends clips not saved: no encryption key available")
                return
            }
            val temp = File(file.path + ".tmp")
            temp.writeText(sealed)
            if (!temp.renameTo(file)) {
                temp.copyTo(file, overwrite = true)
                temp.delete()
            }
        }.onFailure { Timber.tag("Clips").w("Could not save friends clips: ${it.javaClass.simpleName}") }
    }

    companion object {
        private const val Domain = "clips_private"
        private const val MaxClips = 100

        @Volatile private var instance: ClipKeyStore? = null

        fun of(context: Context): ClipKeyStore =
            instance ?: synchronized(this) { instance ?: ClipKeyStore(context.applicationContext).also { instance = it } }
    }
}
