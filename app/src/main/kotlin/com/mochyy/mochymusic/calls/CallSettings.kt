// CallSettings.kt: what the person chose for calls (Settings > Social > Calls).
// The three switches live in the normal settings store. The TURN servers live in their own small file in the no-backup
// folder, and each password is sealed with SecretVault: it is never written in plain text and never logged.

package com.mochyy.mochymusic.calls

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.mochyy.mochymusic.utils.SecretVault
import com.mochyy.mochymusic.utils.dataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import timber.log.Timber
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/** A TURN server the person added. [password] is only ever in memory and in the sealed file. */
data class TurnServer(val url: String, val username: String, val password: String) {
    // a data class would print the password in toString: it must never reach a log
    override fun toString(): String = "TurnServer($url)"
}

/** Everything WebRTC needs to know about servers and privacy for one call. */
data class IceSetup(val stun: List<String>, val turn: List<TurnServer>, val relayOnly: Boolean)

val CallReceiveKey = booleanPreferencesKey("callsReceive")
val CallWhoKey = stringPreferencesKey("callsWho")
val CallHideIpKey = booleanPreferencesKey("callsHideIp")

@Singleton
class CallSettings @Inject constructor(@ApplicationContext private val context: Context) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Mutex()
    private val file: File get() = File(context.noBackupFilesDir, FILE_NAME)

    private val _turn = MutableStateFlow<List<TurnServer>>(emptyList())
    private val _loaded = MutableStateFlow(false)

    /** The TURN servers, in the order they were added. */
    val turn: StateFlow<List<TurnServer>> = _turn.asStateFlow()

    /** Off by default: with it on, a quiet notification keeps the phone able to ring while Dezzy is closed. */
    val receive: Flow<Boolean> = context.dataStore.data.map { it[CallReceiveKey] ?: false }.distinctUntilChanged()

    val who: Flow<WhoCanCall> = context.dataStore.data.map { prefs ->
        if (prefs[CallWhoKey] == WhoCanCall.NOBODY.name) WhoCanCall.NOBODY else WhoCanCall.FRIENDS
    }.distinctUntilChanged()

    /** What the person asked for. It only takes effect with a TURN server (see [CallRules.hideIpEffective]). */
    val hideIp: Flow<Boolean> = context.dataStore.data.map { it[CallHideIpKey] ?: false }.distinctUntilChanged()

    init {
        scope.launch {
            val servers = withContext(Dispatchers.IO) { readFile() }
            _turn.value = servers
            _loaded.value = true
        }
    }

    suspend fun receiveNow(): Boolean = context.dataStore.data.first()[CallReceiveKey] ?: false

    suspend fun setReceive(on: Boolean) {
        context.dataStore.edit { it[CallReceiveKey] = on }
    }

    suspend fun setWho(value: WhoCanCall) {
        context.dataStore.edit { it[CallWhoKey] = value.name }
    }

    /** False (and nothing changes) when turning it on without a TURN server. */
    suspend fun setHideIp(on: Boolean): Boolean {
        _loaded.first { it }
        if (on && !CallRules.canHideIp(_turn.value.size)) return false
        context.dataStore.edit { it[CallHideIpKey] = on }
        return true
    }

    /** False when the address does not look like a TURN one or there are already too many. */
    suspend fun addTurn(url: String, username: String, password: String): Boolean {
        val clean = url.trim()
        if (!validTurnUrl(clean) || username.length > FIELD_MAX || password.length > FIELD_MAX) return false
        _loaded.first { it }
        val added = lock.withLock {
            val now = _turn.value
            if (now.size >= TURN_MAX || now.any { it.url == clean && it.username == username }) return@withLock false
            val next = now + TurnServer(clean, username.trim(), password)
            _turn.value = next
            withContext(Dispatchers.IO) { writeFile(next) }
            true
        }
        return added
    }

    suspend fun removeTurn(index: Int) {
        _loaded.first { it }
        val left = lock.withLock {
            val now = _turn.value
            if (index !in now.indices) return@withLock now.size
            val next = now.filterIndexed { i, _ -> i != index }
            _turn.value = next
            withContext(Dispatchers.IO) { writeFile(next) }
            next.size
        }
        // without a TURN server "hide my IP" cannot work: it goes off by itself
        if (left == 0) context.dataStore.edit { it[CallHideIpKey] = false }
    }

    /** The servers and privacy to use for the call that starts now. */
    suspend fun setup(): IceSetup {
        _loaded.first { it }
        val turnList = _turn.value
        val wantsHide = context.dataStore.data.first()[CallHideIpKey] ?: false
        return IceSetup(DEFAULT_STUN, turnList, CallRules.hideIpEffective(wantsHide, turnList.size))
    }

    // ───────────────────────────── File ─────────────────────────────

    private fun readFile(): List<TurnServer> = runCatching {
        val text = file.takeIf { it.isFile }?.readText()?.takeIf { it.isNotBlank() } ?: return emptyList()
        Json.parseToJsonElement(text).jsonArray.mapNotNull { element ->
            val o = element.jsonObject
            val url = o["url"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            val sealed = o["pass"]?.jsonPrimitive?.contentOrNull.orEmpty()
            // a password that cannot be opened (new key store) is dropped with its server: better than a wrong one
            val password = if (sealed.isEmpty()) "" else SecretVault.open(sealed, DOMAIN) ?: return@mapNotNull null
            if (!validTurnUrl(url)) return@mapNotNull null
            TurnServer(url, o["user"]?.jsonPrimitive?.contentOrNull.orEmpty(), password)
        }
    }.getOrElse {
        Timber.tag("Calls").w("Could not read the TURN list: ${it.javaClass.simpleName}")
        emptyList()
    }

    private fun writeFile(servers: List<TurnServer>) {
        runCatching {
            val array = JsonArray(
                servers.map { s ->
                    val sealed = if (s.password.isEmpty()) "" else SecretVault.seal(s.password, DOMAIN)
                    // never write a password that the vault could not seal
                    if (s.password.isNotEmpty() && !SecretVault.isSealed(sealed)) {
                        throw IllegalStateException("no encryption key")
                    }
                    buildJsonObject {
                        put("url", s.url)
                        put("user", s.username)
                        put("pass", sealed)
                    }
                },
            )
            val target = file
            target.parentFile?.mkdirs()
            val temp = File(target.parentFile, "$FILE_NAME.tmp")
            temp.writeText(array.toString())
            if (!temp.renameTo(target)) {
                temp.copyTo(target, overwrite = true)
                temp.delete()
            }
        }.onFailure { Timber.tag("Calls").w("Could not save the TURN list: ${it.javaClass.simpleName}") }
    }

    companion object {
        private const val FILE_NAME = "calls_turn.json"
        private const val DOMAIN = "calls_turn"
        private const val FIELD_MAX = 200
        const val TURN_MAX = 5

        /** The public STUN servers every call uses (they only say what address the phone is seen at). */
        val DEFAULT_STUN = listOf("stun:stun.l.google.com:19302", "stun:stun.cloudflare.com:3478")

        private val turnUrl = Regex("(turn|turns):[A-Za-z0-9.\\-\\[\\]:]{1,150}(\\?transport=(udp|tcp))?")

        fun validTurnUrl(url: String): Boolean = url.length <= FIELD_MAX && turnUrl.matches(url)
    }
}
