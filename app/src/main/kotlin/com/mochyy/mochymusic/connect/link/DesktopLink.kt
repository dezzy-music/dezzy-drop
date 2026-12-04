/*
 * Dezzy Project Original (2026), brought into Mochy from OpenTune (Dezzy Music).
 * Dezzy (github.com/dezzy-music)
 * Licensed Under GPL-3.0 | see git history for contributors
 */

package com.mochyy.mochymusic.connect.link

import android.content.Context
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.connect.DezzyConnect
import com.mochyy.mochymusic.link.LinkIdentity
import com.mochyy.mochymusic.p2p.crypto.CryptoUtils
import com.mochyy.mochymusic.p2p.crypto.Nip44
import com.mochyy.mochymusic.p2p.crypto.hexToBytes
import com.mochyy.mochymusic.p2p.crypto.isHex64
import com.mochyy.mochymusic.p2p.crypto.toHex
import com.mochyy.mochymusic.p2p.nostr.NostrEvent
import com.mochyy.mochymusic.p2p.nostr.NostrFilter
import com.mochyy.mochymusic.p2p.nostr.NostrKeys
import com.mochyy.mochymusic.p2p.nostr.RelayPool
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import java.security.SecureRandom

/**
 * Pasa la clave de grupo de Dezzy Connect entre dispositivos (protocolo «dezzy-link-v1»; la otra
 * mitad del ordenador vive en Dezzy Desktop, `src/main/link.ts`, y las dos deben cambiar a la vez).
 *
 * Aquí sólo viaja `connect:{key}` y `device`. Nunca cookies, sesiones de YouTube o Spotify ni
 * claves sociales: ese código no se trajo de OpenTune y lo que llegue de más se ignora.
 *
 * 1. Quien hace de «escritorio» muestra un código de 8 caracteres (base32 de Crockford) y un QR con
 *    `dezzy://link?c=CODIGO`. PBKDF2-HMAC-SHA512 (sal «dezzy-link-v1», 100 000 iteraciones,
 *    64 bytes) da `lookup` = hex de los bytes 0..15 y `auth` = bytes 32..63.
 * 2. Cada lado usa una clave Nostr efímera al azar: quien grabe el tráfico no puede descifrar nada.
 * 3. Eventos de tipo 21337 (efímero):
 *    - hola (quien envía): ["t", lookup], contenido vacío.
 *    - oferta («escritorio» → quien envía): ["p", pkEnvía], NIP-44 de {v:1, type:"offer",
 *      mac: HMAC-SHA256(auth, "offer|pkEscritorio|pkEnvía")}.
 *    - clave (quien envía → «escritorio»): ["p", pkEscritorio], NIP-44 de {v:1, type:"sessions",
 *      mac: HMAC-SHA256(auth, "sessions|pkEnvía|pkEscritorio"), device, connect:{key}}.
 *    - acuse («escritorio» → quien envía): ["p", pkEnvía], NIP-44 de {v:1, type:"ack", ok, message?}.
 *
 * [send] es lo que hace este móvil con un ordenador (o con otro móvil que muestra su código);
 * [receive] es el papel contrario: este móvil muestra un código y espera a otro.
 */
object DesktopLink {
    private const val KIND = 21337
    private const val SALT = "dezzy-link-v1"
    private const val ITERATIONS = 100_000
    private const val SEND_TIMEOUT_MS = 40_000L
    /** Un código mostrado por [receive] caduca a los 10 minutos o al primer envío correcto. */
    private const val CODE_TTL_MS = 10 * 60_000L
    private const val MAX_PEERS = 8
    private const val MAX_CONTENT = 96 * 1024
    private const val ALPHABET = "0123456789ABCDEFGHJKMNPQRSTVWXYZ"

    private val json = Json { ignoreUnknownKeys = true }
    private val random = SecureRandom()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var receiveJob: Job? = null

    /** Qué hace la vinculación ahora mismo, para la pantalla. */
    sealed interface LinkState {
        data object Idle : LinkState

        /** [receive] espera a otro dispositivo: se muestra [code] (con guion) y [uri] para el QR. */
        data class Waiting(val code: String, val uri: String, val expiresAt: Long) : LinkState

        data object Connecting : LinkState

        /** Hecho. [device] es el nombre del otro dispositivo, si lo mandó. */
        data class Done(val device: String?) : LinkState

        data class Failed(val message: String) : LinkState
    }

    private val _state = MutableStateFlow<LinkState>(LinkState.Idle)
    val state: StateFlow<LinkState> = _state.asStateFlow()

    private val _pendingCode = MutableStateFlow<String?>(null)

    /** Código que llegó por `dezzy://link?c=CODIGO`. La pantalla lo rellena; no vincula nada sola. */
    val pendingCode: StateFlow<String?> = _pendingCode.asStateFlow()

    /** MainActivity lo llama con el enlace recibido: sólo guarda el código si es válido. */
    fun offerCode(raw: String) {
        parseCode(raw)?.let { _pendingCode.value = it }
    }

    fun consumePendingCode() {
        _pendingCode.value = null
    }

    /** Hay dispositivos vinculados con la clave actual: recibir una clave nueva los pierde. */
    fun hasLinked(context: Context): Boolean = DezzyConnect.hasLinked(context)

    /** Vuelve a «inactivo» tras un resultado (Hecho o Error) que la pantalla ya mostró. */
    fun reset() {
        if (_state.value is LinkState.Done || _state.value is LinkState.Failed) _state.value = LinkState.Idle
    }

    /**
     * Acepta el código tal cual lo escriba la persona (minúsculas, guion, O por 0, I o L por 1)
     * o el contenido entero del QR. Devuelve null si no es un código válido.
     */
    fun parseCode(input: String): String? {
        val raw = Regex("""[?&]c=([^&\s]+)""").find(input)?.groupValues?.get(1) ?: input
        val code = raw.uppercase()
            .replace(Regex("""[\s-]"""), "")
            .replace('O', '0')
            .replace('I', '1')
            .replace('L', '1')
        return code.takeIf { it.length == 8 && it.all { c -> c in ALPHABET } }
    }

    private fun newCode(): String = buildString { repeat(8) { append(ALPHABET[random.nextInt(ALPHABET.length)]) } }

    internal class Secrets(val lookup: String, val auth: ByteArray)

    internal fun derive(code: String): Secrets {
        val seed = CryptoUtils.pbkdf2Sha512(code.toByteArray(Charsets.UTF_8), SALT.toByteArray(Charsets.UTF_8), ITERATIONS, 64)
        val secrets = Secrets(seed.copyOfRange(0, 16).toHex(), seed.copyOfRange(32, 64))
        seed.fill(0)
        return secrets
    }

    private fun mac(auth: ByteArray, label: String, a: String, b: String): String =
        CryptoUtils.hmacSha256(auth, "$label|$a|$b".toByteArray(Charsets.UTF_8)).toHex()

    private fun sameMac(received: String?, expected: String): Boolean {
        if (received == null || received.length != expected.length) return false
        val bytes = runCatching { received.hexToBytes() }.getOrNull() ?: return false
        return CryptoUtils.constantTimeEquals(bytes, expected.hexToBytes())
    }

    private fun seal(keys: NostrKeys, peer: String, payload: JsonObject): NostrEvent {
        val key = Nip44.conversationKey(keys.privateKey, peer.hexToBytes())
        return NostrEvent.sign(keys, KIND, listOf(listOf("p", peer)), Nip44.encrypt(payload.toString(), key))
    }

    private fun open(keys: NostrKeys, event: NostrEvent): JsonObject? {
        if (event.content.isEmpty() || event.content.length > MAX_CONTENT || !event.pubkey.isHex64()) return null
        return runCatching {
            val key = Nip44.conversationKey(keys.privateKey, event.pubkey.hexToBytes())
            json.parseToJsonElement(Nip44.decrypt(event.content, key)).jsonObject
        }.getOrNull()
    }

    private fun JsonObject.str(name: String): String? = this[name]?.jsonPrimitive?.contentOrNull

    /**
     * Manda la clave de grupo de este móvil (y su nombre real) a quien muestra [code]. Cambia
     * [state]: Conectando, y luego Hecho o Error. Devuelve ese último estado.
     */
    suspend fun send(context: Context, code: String): LinkState {
        val app = context.applicationContext
        _state.value = LinkState.Connecting
        val result = withContext(Dispatchers.Default) {
            val key = runCatching { DezzyConnect.groupKey(app) }.getOrNull()
            if (key == null) {
                LinkState.Failed(app.getString(R.string.connect_link_no_key))
            } else {
                RelayPool.warmUp()
                val secrets = derive(code)
                val keys = NostrKeys.generate()
                try {
                    withTimeoutOrNull(SEND_TIMEOUT_MS) { exchange(app, keys, secrets, key) }
                        ?: LinkState.Failed(app.getString(R.string.connect_link_no_answer))
                } finally {
                    secrets.auth.fill(0)
                    keys.privateKey.fill(0)
                    RelayPool.closeIdle()
                }
            }
        }
        _state.value = result
        return result
    }

    private suspend fun exchange(app: Context, keys: NostrKeys, secrets: Secrets, groupKey: String): LinkState =
        coroutineScope {
            val incoming = Channel<NostrEvent>(Channel.UNLIMITED)
            val filter = NostrFilter(
                kinds = listOf(KIND),
                tags = mapOf("#p" to listOf(keys.publicKey)),
                since = NostrEvent.now() - 30,
            )
            val listener = launch { RelayPool.stream(listOf(filter)).collect { incoming.send(it) } }
            // Da tiempo a que los relés registren la suscripción antes de saludar.
            delay(700)
            launch { RelayPool.publish(NostrEvent.sign(keys, KIND, listOf(listOf("t", secrets.lookup)), "")) }

            var other: String? = null
            var outcome: LinkState? = null
            for (event in incoming) {
                val data = open(keys, event) ?: continue
                when (data.str("type")) {
                    "offer" -> {
                        if (other != null || !sameMac(data.str("mac"), mac(secrets.auth, "offer", event.pubkey, keys.publicKey))) continue
                        other = event.pubkey
                        val payload = buildJsonObject {
                            put("v", 1)
                            put("type", "sessions")
                            put("mac", mac(secrets.auth, "sessions", keys.publicKey, event.pubkey))
                            put("device", LinkIdentity.name(app))
                            putJsonObject("connect") { put("key", groupKey) }
                        }
                        launch { RelayPool.publish(seal(keys, event.pubkey, payload)) }
                    }
                    "ack" -> {
                        if (event.pubkey != other) continue
                        outcome = if (data["ok"]?.jsonPrimitive?.booleanOrNull == true) {
                            LinkState.Done(null)
                        } else {
                            LinkState.Failed(data.str("message") ?: app.getString(R.string.connect_link_refused))
                        }
                        break
                    }
                }
            }
            listener.cancel()
            incoming.close()
            coroutineContext.cancelChildren()
            outcome ?: LinkState.Failed(app.getString(R.string.connect_link_cut))
        }

    /**
     * Este móvil hace el papel del escritorio: muestra un código ([LinkState.Waiting]) y espera a
     * que otro dispositivo le mande su clave de grupo. Una clave válida (64 hex, mac correcta) se
     * adopta con [DezzyConnect.adoptKey], que reinicia las conexiones; lo demás que llegue se
     * ignora. El código es de un solo uso y caduca a los 10 minutos ([LinkState.Failed]).
     */
    fun receive(context: Context) {
        val app = context.applicationContext
        receiveJob?.cancel()
        receiveJob = scope.launch {
            val code = newCode()
            val secrets = withContext(Dispatchers.Default) { derive(code) }
            val keys = NostrKeys.generate()
            val expiresAt = System.currentTimeMillis() + CODE_TTL_MS
            val waiting = LinkState.Waiting("${code.take(4)}-${code.drop(4)}", "dezzy://link?c=$code", expiresAt)
            _state.value = waiting
            try {
                RelayPool.warmUp()
                val result = withTimeoutOrNull(CODE_TTL_MS) { serve(app, keys, secrets, waiting) }
                    ?: LinkState.Failed(app.getString(R.string.connect_link_expired))
                _state.value = result
            } finally {
                secrets.auth.fill(0)
                keys.privateKey.fill(0)
                RelayPool.closeIdle()
            }
        }
    }

    /** Deja de mostrar el código y de esperar. */
    fun cancel() {
        receiveJob?.cancel()
        receiveJob = null
        if (_state.value is LinkState.Waiting || _state.value is LinkState.Connecting) _state.value = LinkState.Idle
    }

    private suspend fun serve(app: Context, keys: NostrKeys, secrets: Secrets, waiting: LinkState.Waiting): LinkState = coroutineScope {
        val since = NostrEvent.now() - 30
        val filters = listOf(
            NostrFilter(kinds = listOf(KIND), tags = mapOf("#t" to listOf(secrets.lookup)), since = since),
            NostrFilter(kinds = listOf(KIND), tags = mapOf("#p" to listOf(keys.publicKey)), since = since),
        )
        val peers = HashSet<String>()
        var busy = false
        RelayPool.stream(filters).mapNotNull { event ->
            if (event.pubkey == keys.publicKey) return@mapNotNull null
            if (event.tag("t") == secrets.lookup && event.content.isEmpty()) {
                // hola: se contesta con la oferta, que prueba que se conoce el código
                if (event.pubkey !in peers && peers.size < MAX_PEERS) {
                    peers += event.pubkey
                    if (_state.value is LinkState.Waiting) _state.value = LinkState.Connecting
                    val offer = buildJsonObject {
                        put("v", 1)
                        put("type", "offer")
                        put("mac", mac(secrets.auth, "offer", keys.publicKey, event.pubkey))
                    }
                    launch { runCatching { RelayPool.publish(seal(keys, event.pubkey, offer)) } }
                }
                return@mapNotNull null
            }
            if (busy || event.pubkey !in peers) return@mapNotNull null
            val data = open(keys, event) ?: return@mapNotNull null
            if (data.str("type") != "sessions") return@mapNotNull null
            if (!sameMac(data.str("mac"), mac(secrets.auth, "sessions", event.pubkey, keys.publicKey))) return@mapNotNull null
            busy = true
            // sólo se mira `connect.key`; cualquier otra sesión que venga en el mensaje se descarta sin leerla
            val key = (data["connect"] as? JsonObject)?.str("key")?.lowercase()
            val device = data.str("device")?.trim()?.take(80)?.ifBlank { null }
            val adopted = key != null && key.isHex64() && DezzyConnect.adoptKey(app, key)
            val ack = buildJsonObject {
                put("v", 1)
                put("type", "ack")
                put("ok", adopted)
                if (!adopted) put("message", app.getString(R.string.connect_link_bad_key))
            }
            runCatching { RelayPool.publish(seal(keys, event.pubkey, ack)) }
            if (adopted) {
                LinkState.Done(device)
            } else {
                // el mismo código sirve para reintentar; quien envía ya recibió el motivo en el acuse
                busy = false
                peers -= event.pubkey
                if (_state.value is LinkState.Connecting) _state.value = waiting
                null
            }
        }.first()
    }
}
