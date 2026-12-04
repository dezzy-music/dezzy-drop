// ChatStore.kt: chats kept on the phone, one encrypted JSON file per person in filesDir/social/chats/ (no Room).
// Everything on disk runs on IO. Writes are grouped (a burst of messages is one write) and the files are sealed with SecretVault.

package com.mochyy.mochymusic.social

import android.content.Context
import com.mochyy.mochymusic.utils.SecretVault
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import timber.log.Timber
import java.io.File
import java.util.concurrent.ConcurrentHashMap

internal class ChatStore(private val context: Context, private val scope: CoroutineScope) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val dir: File get() = File(context.filesDir, "social/chats")
    private val saveLock = Mutex()
    private val dirty = ConcurrentHashMap.newKeySet<String>()
    private var flushJob: Job? = null
    @Volatile private var owner: String? = null

    private val _threads = MutableStateFlow<Map<String, ChatThread>>(emptyMap())

    /** Every conversation by the other person's key. */
    val threads: StateFlow<Map<String, ChatThread>> = _threads.asStateFlow()

    /** Loads the conversations of [owner]. Files of another key are deleted. A message left "sending" by a closed app is now "not sent". */
    suspend fun open(owner: String) {
        close()
        val loaded = withContext(Dispatchers.IO) {
            val found = HashMap<String, ChatThread>()
            dir.listFiles()?.forEach { file ->
                val thread = runCatching { read(file) }.getOrNull()
                if (thread == null || thread.owner != owner || file.name != "${thread.peer}.json") {
                    // another account, or a file that cannot be opened: it is of no use here
                    if (thread != null) file.delete()
                    return@forEach
                }
                found[thread.peer] = thread.copy(
                    messages = thread.messages.map { if (it.status == SendStatus.SENDING) it.copy(status = SendStatus.FAILED) else it },
                )
            }
            found
        }
        this.owner = owner
        _threads.value = loaded
    }

    fun close() {
        owner = null
        dirty.clear()
        flushJob?.cancel()
        flushJob = null
        _threads.value = emptyMap()
    }

    fun stateOf(peer: String): ChatState? = _threads.value[peer]?.state

    fun requestCount(): Int = _threads.value.values.count { it.state == ChatState.REQUEST }

    /**
     * Adds messages to a conversation (it is created when new) and puts it in [state]. A conversation that did not exist
     * starts with everything up to [readUpToIfNew] already read. Returns the messages that were really new.
     */
    fun add(peer: String, messages: List<ChatMessage>, state: ChatState, readUpToIfNew: Long): List<ChatMessage> {
        val me = owner ?: return emptyList()
        var fresh: List<ChatMessage> = emptyList()
        var changed = false
        _threads.update { all ->
            changed = false
            val current = all[peer]
            val known = current?.messages?.mapTo(HashSet()) { it.id }.orEmpty()
            fresh = messages.filter { it.id !in known }.distinctBy { it.id }
            if (fresh.isEmpty() && current != null && current.state == state) return@update all
            changed = true
            val base = current ?: ChatThread(me, peer, state, readUpTo = readUpToIfNew)
            all + (peer to base.copy(state = state, messages = ChatRules.merge(base.messages, fresh)))
        }
        if (changed) markDirty(peer)
        return fresh
    }

    fun setStatus(peer: String, id: String, status: SendStatus) {
        var changed = false
        _threads.update { all ->
            changed = false
            val thread = all[peer] ?: return@update all
            if (thread.messages.none { it.id == id && it.status != status }) return@update all
            changed = true
            all + (peer to thread.copy(messages = thread.messages.map { if (it.id == id) it.copy(status = status) else it }))
        }
        if (changed) markDirty(peer)
    }

    /** Swaps a message for another (a voice note gets its real id once it is uploaded). */
    fun replace(peer: String, oldId: String, message: ChatMessage) {
        var changed = false
        _threads.update { all ->
            changed = false
            val thread = all[peer] ?: return@update all
            if (thread.messages.none { it.id == oldId }) return@update all
            changed = true
            val others = thread.messages.filter { it.id != oldId }
            all + (peer to thread.copy(messages = ChatRules.merge(others, listOf(message))))
        }
        if (changed) markDirty(peer)
    }

    /** Everything that arrived so far counts as read. */
    fun markRead(peer: String) {
        var changed = false
        _threads.update { all ->
            changed = false
            val thread = all[peer] ?: return@update all
            val newest = thread.messages.maxOfOrNull { it.createdAt } ?: return@update all
            if (newest <= thread.readUpTo) return@update all
            changed = true
            all + (peer to thread.copy(readUpTo = newest))
        }
        if (changed) markDirty(peer)
    }

    /** Changes where a conversation shows up. A deleted request ([ChatState.HIDDEN]) also drops its messages. */
    fun setState(peer: String, state: ChatState) {
        var changed = false
        _threads.update { all ->
            changed = false
            val thread = all[peer] ?: return@update all
            if (thread.state == state) return@update all
            changed = true
            all + (peer to thread.copy(state = state, messages = if (state == ChatState.HIDDEN) emptyList() else thread.messages))
        }
        if (changed) markDirty(peer)
    }

    // ───────────────────────────── Disk ─────────────────────────────

    private fun markDirty(peer: String) {
        dirty.add(peer)
        if (flushJob?.isActive == true) return
        flushJob = scope.launch {
            delay(FLUSH_DELAY_MS)
            flush()
        }
    }

    /** Writes what changed. Call it when a sync ends or the app may be stopped right after. */
    suspend fun flush() {
        val me = owner ?: return
        saveLock.withLock {
            withContext(Dispatchers.IO) {
                val peers = dirty.toList()
                dirty.removeAll(peers.toSet())
                peers.forEach { peer ->
                    val thread = _threads.value[peer]
                    runCatching {
                        val file = File(dir, "$peer.json")
                        if (thread == null || thread.owner != me) {
                            file.delete()
                        } else {
                            write(file, thread)
                        }
                    }.onFailure { Timber.tag("Social").w("Could not save a chat: ${it.javaClass.simpleName}") }
                }
            }
        }
    }

    private fun write(file: File, thread: ChatThread) {
        val sealed = SecretVault.seal(json.encodeToString(ChatThread.serializer(), thread), DOMAIN)
        if (!SecretVault.isSealed(sealed)) {
            // the phone's key store is not answering: never leave a conversation readable on disk
            Timber.tag("Social").w("Chat not saved: no encryption key available")
            return
        }
        file.parentFile?.mkdirs()
        val temp = File(file.parentFile, "${file.name}.tmp")
        temp.writeText(sealed)
        if (!temp.renameTo(file)) {
            temp.copyTo(file, overwrite = true)
            temp.delete()
        }
    }

    private fun read(file: File): ChatThread? {
        if (!file.isFile || !file.name.endsWith(".json")) return null
        val plain = SecretVault.open(file.readText(), DOMAIN) ?: return null
        return json.decodeFromString(ChatThread.serializer(), plain)
    }

    private companion object {
        const val DOMAIN = "social_chats"
        const val FLUSH_DELAY_MS = 500L
    }
}
