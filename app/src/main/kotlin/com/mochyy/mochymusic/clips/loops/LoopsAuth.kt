// LoopsAuth.kt: signing in to Loops. Browser sign-in with OAuth (code + PKCE): Dezzy never sees the password.
// The app registers itself on the chosen server (POST /api/v1/apps), the person signs in on the Loops page,
// and the answer comes back as dezzy://loops-callback. Everything secret (app secret, tokens) lives in one
// file in noBackupFilesDir sealed by SecretVault, and is never written to a log.

package com.mochyy.mochymusic.clips.loops

import android.content.Context
import android.net.Uri
import com.mochyy.mochymusic.modules.security.SecretGuard
import com.mochyy.mochymusic.utils.Pkce
import com.mochyy.mochymusic.utils.SecretVault
import com.mochyy.mochymusic.utils.await
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import timber.log.Timber
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton

/** the address the browser sends back to Dezzy; the login screen picks it up */
object LoopsCallback {
    private val _pending = MutableStateFlow<Uri?>(null)
    val pending: StateFlow<Uri?> = _pending.asStateFlow()

    fun offer(uri: Uri) {
        _pending.value = uri
    }

    fun consume() {
        _pending.value = null
    }
}

enum class LoopsLoginResult { Ok, Denied, Expired, Offline, Failed }

@Singleton
class LoopsAuth @Inject constructor(@ApplicationContext private val context: Context) {
    data class Session(val server: String, val access: String, val refresh: String?, val expiresAtMs: Long)

    private val file = File(context.noBackupFilesDir, FileName)
    private val lock = Mutex()
    private var loaded = false
    private var root = JSONObject()

    private val _server = MutableStateFlow(LoopsRules.DefaultServer)
    val server: StateFlow<String> = _server.asStateFlow()
    private val _session = MutableStateFlow<Session?>(null)
    val session: StateFlow<Session?> = _session.asStateFlow()

    suspend fun load() {
        if (loaded) return
        withContext(Dispatchers.IO) { lock.withLock { loadLocked() } }
    }

    private fun loadLocked() {
        if (loaded) return
        loaded = true
        root = runCatching {
            if (!file.exists()) return@runCatching JSONObject()
            val opened = SecretVault.open(file.readText().trim(), VaultDomain) ?: return@runCatching JSONObject()
            JSONObject(opened)
        }.getOrElse {
            Timber.tag(Tag).w("Couldn't read the Loops session")
            JSONObject()
        }
        publish()
    }

    private fun publish() {
        _server.value = root.optString("server", "").ifBlank { LoopsRules.DefaultServer }
        val s = root.optJSONObject("session")
        val session = s?.let {
            Session(it.optString("server"), it.optString("access"), it.optString("refresh").ifBlank { null }, it.optLong("exp", 0L))
        }?.takeIf { it.access.isNotBlank() && it.server == _server.value }
        _session.value = session
        if (session == null) SecretGuard.clear(GuardSlot) else SecretGuard.register(GuardSlot, session.access, session.refresh)
    }

    private fun persist() {
        val sealed = SecretVault.seal(root.toString(), VaultDomain)
        val temp = File(file.path + ".tmp")
        temp.writeText(sealed)
        if (!temp.renameTo(file)) {
            temp.copyTo(file, overwrite = true)
            temp.delete()
        }
        publish()
    }

    private fun appFor(server: String): Pair<String, String>? =
        root.optJSONObject("apps")?.optJSONObject(server)?.let { it.optString("id").ifBlank { null }?.to(it.optString("secret")) }

    /** the server's own page, after a check that it really is a Loops server. Changing server signs out of the old one. */
    suspend fun setServer(input: String, api: LoopsApi): Result<String> {
        val normalized = LoopsRules.normalizeServer(input) ?: return Result.failure(IllegalArgumentException("address"))
        if (!api.checkServer(normalized)) return Result.failure(IOException("not loops"))
        load()
        if (normalized != _server.value) logout()
        withContext(Dispatchers.IO) {
            lock.withLock {
                root.put("server", normalized)
                persist()
            }
        }
        return Result.success(normalized)
    }

    /** the Loops page to open in the browser; the check value and verifier go to disk first, in case android closes Dezzy meanwhile */
    suspend fun beginLogin(): Result<String> = withContext(Dispatchers.IO) {
        lock.withLock {
            try {
                loadLocked()
                val server = _server.value
                val app = appFor(server) ?: register(server)
                val state = Pkce.randomCode(24)
                val verifier = Pkce.randomCode(64)
                root.put(
                    "pending",
                    JSONObject().put("server", server).put("state", state).put("verifier", verifier).put("createdAt", System.currentTimeMillis()),
                )
                persist()
                Result.success(LoopsRules.authorizeUrl(server, app.first, state, Pkce.challengeOf(verifier)))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Timber.tag(Tag).w("Loops sign-in couldn't start: ${e.javaClass.simpleName}")
                Result.failure(e)
            }
        }
    }

    private suspend fun register(server: String): Pair<String, String> {
        val body = JSONObject()
            .put("client_name", "Dezzy")
            .put("redirect_uris", org.json.JSONArray().put(LoopsRules.RedirectUri))
            .toString().toRequestBody(LoopsHttp.JsonType)
        val request = Request.Builder().url("$server/api/v1/apps").post(body).header("Accept", "application/json").build()
        val answer = LoopsHttp.client.newCall(request).await().use { r ->
            if (!r.isSuccessful) throw IOException("register ${r.code}")
            JSONObject(r.body?.string().orEmpty())
        }
        val id = answer.optString("client_id").ifBlank { throw IOException("register: no id") }
        val secret = if (answer.isNull("client_secret")) "" else answer.optString("client_secret")
        val apps = root.optJSONObject("apps") ?: JSONObject().also { root.put("apps", it) }
        apps.put(server, JSONObject().put("id", id).put("secret", secret))
        return id to secret
    }

    /** back from the browser: checks the answer is for the sign-in that was started, then trades the code for a token */
    suspend fun finish(redirect: Uri): LoopsLoginResult = withContext(Dispatchers.IO) {
        lock.withLock {
            try {
                loadLocked()
                val pending = root.optJSONObject("pending")
                val expectedState = pending?.optString("state").orEmpty()
                val verifier = pending?.optString("verifier").orEmpty()
                val server = pending?.optString("server").orEmpty()
                val createdAt = pending?.optLong("createdAt", 0L) ?: 0L
                val givenState = redirect.getQueryParameter("state")
                val expired = createdAt > 0L && System.currentTimeMillis() - createdAt > StateTtlMs
                if (pending == null || expectedState.isEmpty() || verifier.isEmpty() || server.isEmpty() || givenState == null || expired ||
                    !MessageDigest.isEqual(expectedState.toByteArray(Charsets.UTF_8), givenState.toByteArray(Charsets.UTF_8))
                ) {
                    return@withLock LoopsLoginResult.Expired
                }
                root.remove("pending")
                persist()
                val code = redirect.getQueryParameter("code")
                    ?: return@withLock if (redirect.getQueryParameter("error") == "access_denied") LoopsLoginResult.Denied else LoopsLoginResult.Failed
                val app = appFor(server) ?: return@withLock LoopsLoginResult.Failed
                val form = FormBody.Builder()
                    .add("grant_type", "authorization_code")
                    .add("code", code)
                    .add("redirect_uri", LoopsRules.RedirectUri)
                    .add("client_id", app.first)
                    .add("code_verifier", verifier)
                    .apply { if (app.second.isNotBlank()) add("client_secret", app.second) }
                    .build()
                val answer = tokenCall(server, form) ?: return@withLock LoopsLoginResult.Failed
                saveToken(server, answer)
                LoopsLoginResult.Ok
            } catch (e: CancellationException) {
                throw e
            } catch (e: IOException) {
                LoopsLoginResult.Offline
            } catch (e: Exception) {
                Timber.tag(Tag).w("Loops sign-in didn't finish: ${e.javaClass.simpleName}")
                LoopsLoginResult.Failed
            }
        }
    }

    private suspend fun tokenCall(server: String, form: FormBody): JSONObject? {
        val request = Request.Builder().url("$server/oauth/token").post(form).header("Accept", "application/json").build()
        return LoopsHttp.client.newCall(request).await().use { r ->
            if (!r.isSuccessful) null else runCatching { JSONObject(r.body?.string().orEmpty()) }.getOrNull()
        }?.takeIf { it.optString("access_token").isNotBlank() }
    }

    private fun saveToken(server: String, answer: JSONObject) {
        val expiresIn = answer.optLong("expires_in", 0L)
        val old = root.optJSONObject("session")?.optString("refresh").orEmpty()
        root.put(
            "session",
            JSONObject()
                .put("server", server)
                .put("access", answer.optString("access_token"))
                .put("refresh", answer.optString("refresh_token").ifBlank { old })
                .put("exp", if (expiresIn > 0) System.currentTimeMillis() + expiresIn * 1000 else 0L),
        )
        persist()
    }

    /** the token to send, renewed first when it is about to run out; null without a session */
    suspend fun accessToken(): String? = withContext(Dispatchers.IO) {
        lock.withLock {
            loadLocked()
            val s = _session.value ?: return@withLock null
            if (s.expiresAtMs == 0L || s.expiresAtMs - RenewEarlyMs > System.currentTimeMillis() || s.refresh == null) return@withLock s.access
            renewLocked(s) ?: s.access
        }
    }

    /** a 401 with [used]: renews once; null when it can't, and then the session is dropped so the person signs in again */
    suspend fun refreshAfter401(used: String): String? = withContext(Dispatchers.IO) {
        lock.withLock {
            loadLocked()
            val s = _session.value ?: return@withLock null
            // another call already renewed it
            if (s.access != used) return@withLock s.access
            val renewed = if (s.refresh != null) renewLocked(s) else null
            if (renewed == null) {
                root.remove("session")
                persist()
            }
            renewed
        }
    }

    private suspend fun renewLocked(s: Session): String? = try {
        val app = appFor(s.server)
        val form = FormBody.Builder()
            .add("grant_type", "refresh_token")
            .add("refresh_token", s.refresh.orEmpty())
            .add("client_id", app?.first.orEmpty())
            .apply { if (!app?.second.isNullOrBlank()) add("client_secret", app!!.second) }
            .build()
        tokenCall(s.server, form)?.also { saveToken(s.server, it) }?.optString("access_token")
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    }

    /** signs out: tells the server to forget the token (best effort) and deletes it here */
    suspend fun logout() {
        load()
        val s = _session.value
        if (s != null) {
            runCatching {
                val app = appFor(s.server)
                val form = FormBody.Builder()
                    .add("token", s.access)
                    .add("client_id", app?.first.orEmpty())
                    .apply { if (!app?.second.isNullOrBlank()) add("client_secret", app!!.second) }
                    .build()
                val request = Request.Builder().url("${s.server}/oauth/revoke").post(form).build()
                LoopsHttp.client.newCall(request).await().close()
            }
        }
        withContext(Dispatchers.IO) {
            lock.withLock {
                root.remove("session")
                root.remove("pending")
                persist()
            }
        }
    }

    private companion object {
        const val Tag = "Clips"
        const val FileName = "loops_session.bin"
        const val GuardSlot = "loops"
        const val VaultDomain = "loops"
        const val StateTtlMs = 15 * 60_000L
        const val RenewEarlyMs = 60_000L
    }
}
