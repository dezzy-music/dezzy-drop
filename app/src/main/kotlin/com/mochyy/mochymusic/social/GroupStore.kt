// GroupStore.kt: the groups kept on the phone, one encrypted JSON file (filesDir/social/groups.json, no Room). Their messages live in ChatStore,
// under the group id, like a chat with one person. Everything on disk runs on IO, and the file is sealed with SecretVault like the chats.

package com.mochyy.mochymusic.social

import android.content.Context
import com.mochyy.mochymusic.utils.SecretVault
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import timber.log.Timber
import java.io.File

@Serializable
internal data class GroupFile(val owner: String, val groups: List<ChatGroup> = emptyList())

internal class GroupStore(private val context: Context, private val scope: CoroutineScope) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val file: File get() = File(context.filesDir, "social/groups.json")
    private val saveLock = Mutex()
    @Volatile private var owner: String? = null

    private val _groups = MutableStateFlow<Map<String, ChatGroup>>(emptyMap())

    /** Every group by its id (the ones I left are in too, so their messages are not brought back). */
    val groups: StateFlow<Map<String, ChatGroup>> = _groups.asStateFlow()

    suspend fun open(owner: String) {
        val loaded = withContext(Dispatchers.IO) {
            runCatching {
                val plain = file.takeIf { it.isFile }?.readText()?.let { SecretVault.open(it, DOMAIN) } ?: return@runCatching null
                json.decodeFromString(GroupFile.serializer(), plain).takeIf { it.owner == owner }
            }.getOrNull()
        }
        this.owner = owner
        _groups.value = loaded?.groups?.associateBy { it.id }.orEmpty()
    }

    fun close() {
        owner = null
        _groups.value = emptyMap()
    }

    fun get(id: String): ChatGroup? = _groups.value[id]

    /** Adds a group or replaces the one with the same id, and saves. */
    fun put(group: ChatGroup) {
        if (owner == null) return
        _groups.update { it + (group.id to group) }
        save()
    }

    fun update(id: String, edit: (ChatGroup) -> ChatGroup) {
        val current = get(id) ?: return
        put(edit(current))
    }

    private fun save() {
        val me = owner ?: return
        scope.launch {
            saveLock.withLock {
                withContext(Dispatchers.IO) {
                    runCatching {
                        // the newest state at the moment of writing, so a burst of changes is not written out of order
                        val sealed = SecretVault.seal(json.encodeToString(GroupFile.serializer(), GroupFile(me, _groups.value.values.toList())), DOMAIN)
                        if (!SecretVault.isSealed(sealed)) {
                            Timber.tag("Social").w("Groups not saved: no encryption key available")
                            return@runCatching
                        }
                        file.parentFile?.mkdirs()
                        val temp = File(file.parentFile, "groups.json.tmp")
                        temp.writeText(sealed)
                        if (!temp.renameTo(file)) {
                            temp.copyTo(file, overwrite = true)
                            temp.delete()
                        }
                    }.onFailure { Timber.tag("Social").w("Could not save the groups: ${it.javaClass.simpleName}") }
                }
            }
        }
    }

    private companion object {
        const val DOMAIN = "social_groups"
    }
}
