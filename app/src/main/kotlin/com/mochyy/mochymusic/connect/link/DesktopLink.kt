/*
 * Dezzy Project Original (2026), brought into Mochy from OpenTune (Dezzy Music).
 * Dezzy (github.com/dezzy-music)
 * Licensed Under GPL-3.0 | see git history for contributors
 */

package com.mochyy.mochymusic.connect.link

import android.content.Context
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.connect.DezzyBackup
import com.mochyy.mochymusic.connect.DezzyConnect
import com.mochyy.mochymusic.connect.DezzyConnectStore
import com.mochyy.mochymusic.connect.DezzyProtocol
import com.mochyy.mochymusic.constants.AccountChannelHandleKey
import com.mochyy.mochymusic.constants.AccountNameKey
import com.mochyy.mochymusic.constants.InnerTubeCookieKey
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
import com.mochyy.mochymusic.utils.dataStore
import kotlinx.coroutines.CompletableDeferred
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
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import java.security.SecureRandom

/**
 * Pasa la clave de grupo de Dezzy Connect (y, solo si la oferta trae `kind:"desktop"` y el usuario
 * lo acepta en pantalla, la cuenta de YouTube, los repositorios públicos de Dezzy Stream y las
 * referencias de biblioteca) entre dispositivos (protocolo «dezzy-link-v1»; ver
 * `design/protocolo/PROTOCOLO-DEZZY.md`).
 *
 * `social.sk` y `spotify.spDc` nunca se envían desde Android. Las ofertas sin `kind` (PC vieja) o
 * con `kind:"phone"` reciben únicamente `connect.key` y `device`, igual que antes.
 *
 * 1. Quien hace de «escritorio» muestra un código de 8 caracteres (base32 de Crockford) y un QR con
 *    `dezzy://link?c=CODIGO`. PBKDF2-HMAC-SHA512 (sal «dezzy-link-v1», 100 000 iteraciones,
 *    64 bytes) da `lookup` = hex de los bytes 0..15 y `auth` = bytes 32..63.
 * 2. Cada lado usa una clave Nostr efímera al azar: quien grabe el tráfico no puede descifrar nada.
 * 3. Eventos de tipo 21337 (efímero):
 *    - hola (quien envía): ["t", lookup], contenido vacío.
 *    - oferta («escritorio» → quien envía): ["p", pkEnvía], NIP-44 de {v:1, type:"offer",
 *      mac: HMAC-SHA256(auth, "offer|pkEscritorio|pkEnvía"), kind?, name?, app?, caps?}.
 *    - clave (quien envía → «escritorio»): ["p", pkEscritorio], NIP-44 de {v:1, type:"sessions",
 *      mac: HMAC-SHA256(auth, "sessions|pkEnvía|pkEscritorio"), device, connect:{key}, youtube?,
 *      stream?, library?}.
 *    - acuse («escritorio» → quien envía): ["p", pkEnvía], NIP-44 de {v:1, type:"ack", ok,
 *      message?, got?}.
 *
 * [send] es lo que hace este móvil con un ordenador (o con otro móvil que muestra su código);
 * [receive] es el papel contrario: este móvil muestra un código y espera a otro.
 */
object DesktopLink {
    private const val KIND = 21337
    private const val SALT = "dezzy-link-v1"
    private const val ITERATIONS = 100_000
    internal const val OFFER_TIMEOUT_MS = 40_000L
    internal const val CONSENT_TIMEOUT_MS = 120_000L
    internal const val ACK_TIMEOUT_MS = 40_000L
    /** Un código mostrado por [receive] caduca a los 10 minutos o al primer envío correcto. */
    private const val CODE_TTL_MS = 10 * 60_000L
    private const val HELLO_EVERY_MS = 5_000L
    private const val MAX_PEERS = 8
    private const val MAX_CONTENT = 96 * 1024
    private const val ALPHABET = "0123456789ABCDEFGHJKMNPQRSTVWXYZ"

    private val json = Json { ignoreUnknownKeys = true }
    private val random = SecureRandom()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var receiveJob: Job? = null
    @Volatile private var consentWaiter: CompletableDeferred<LinkOptions?>? = null

    /** Opciones de consentimiento explícito cuando la oferta trae `kind:"desktop"`. */
    data class LinkOptions(
        val shareYoutube: Boolean = false,
        val shareStream: Boolean = false,
        val shareLibrary: Boolean = false,
        /** «Copia de todo mi celular»: la copia automática en la computadora (DezzyBackup). */
        val shareBackup: Boolean = false,
    )

    /** Qué hace la vinculación ahora mismo, para la pantalla. */
    sealed interface LinkState {
        data object Idle : LinkState

        /** [receive] espera a otro dispositivo: se muestra [code] (con guion) y [uri] para el QR. */
        data class Waiting(val code: String, val uri: String, val expiresAt: Long) : LinkState

        data object Connecting : LinkState

        /** Oferta de una PC (`kind:"desktop"`): esperar a que el usuario elija qué compartir. */
        data class Consent(
            val deviceName: String?,
            val hasYoutube: Boolean,
            val repoCount: Int,
            val libraryCount: Int,
        ) : LinkState

        /** Hecho. [device] es el nombre del otro dispositivo, y [got] lo que aceptó la PC. */
        data class Done(val device: String?, val got: List<String> = emptyList()) : LinkState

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

    /** Envía la decisión del usuario cuando [state] está en [LinkState.Consent]. */
    fun confirmConsent(options: LinkOptions) {
        consentWaiter?.complete(options)
    }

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
     * Manda la clave de grupo de este móvil (y su nombre real) a quien muestra [code]. Si la oferta
     * llega con `kind:"desktop"`, pregunta antes al usuario con [LinkState.Consent] antes de enviar
     * cualquier cuenta, repositorio o lista. Cambia [state]: Conectando → (Consentimiento) → Hecho/Error.
     */
    suspend fun send(context: Context, code: String): LinkState {
        val app = context.applicationContext
        consentWaiter?.complete(null)
        consentWaiter = null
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
                    exchange(app, keys, secrets, key)
                } finally {
                    consentWaiter?.complete(null)
                    consentWaiter = null
                    secrets.auth.fill(0)
                    keys.privateKey.fill(0)
                    RelayPool.closeIdle()
                }
            }
        }
        _state.value = result
        return result
    }

    private suspend fun readYoutubeSession(context: Context): DezzyProtocol.LinkYoutube? {
        val prefs = runCatching { context.dataStore.data.first() }.getOrNull() ?: return null
        val cookie = prefs[InnerTubeCookieKey] ?: return null
        if (!DezzyProtocol.isValidYoutubeCookie(cookie)) return null
        return DezzyProtocol.LinkYoutube(
            cookie = cookie,
            name = prefs[AccountNameKey],
            handle = prefs[AccountChannelHandleKey],
        )
    }

    internal suspend fun <O, C, A> runExchangePhases(
        offerTimeoutMs: Long = OFFER_TIMEOUT_MS,
        consentTimeoutMs: Long = CONSENT_TIMEOUT_MS,
        ackTimeoutMs: Long = ACK_TIMEOUT_MS,
        awaitOffer: suspend () -> O?,
        needsConsent: (O) -> Boolean,
        awaitConsent: suspend (O) -> C?,
        sendSessions: suspend (O, C?) -> Unit,
        awaitAck: suspend (O) -> A?,
        onAck: (O, A) -> LinkState,
        onNoOffer: () -> LinkState,
        onConsentTimeout: () -> LinkState,
        onNoAck: () -> LinkState,
    ): LinkState {
        val offer = withTimeoutOrNull(offerTimeoutMs) { awaitOffer() } ?: return onNoOffer()
        val consent = if (needsConsent(offer)) {
            withTimeoutOrNull(consentTimeoutMs) { awaitConsent(offer) } ?: return onConsentTimeout()
        } else {
            null
        }
        sendSessions(offer, consent)
        val ack = withTimeoutOrNull(ackTimeoutMs) { awaitAck(offer) } ?: return onNoAck()
        return onAck(offer, ack)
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
            try {
                // Da tiempo a que los relés registren la suscripción antes de saludar.
                delay(700)
                // Los relés no guardan estos eventos: si el otro lado se estaba reconectando, el saludo se
                // pierde. Se repite hasta que llegue la oferta.
                val hello = launch {
                    while (true) {
                        launch { RelayPool.publish(NostrEvent.sign(keys, KIND, listOf(listOf("t", secrets.lookup)), "")) }
                        delay(HELLO_EVERY_MS)
                    }
                }

                data class ValidOffer(val pubkey: String, val offer: DezzyProtocol.LinkOffer)
                data class PreparedConsent(
                    val options: LinkOptions,
                    val yt: DezzyProtocol.LinkYoutube?,
                    val repos: List<String>,
                    val lib: DezzyProtocol.LinkLibrary,
                )

                runExchangePhases(
                    offerTimeoutMs = OFFER_TIMEOUT_MS,
                    consentTimeoutMs = CONSENT_TIMEOUT_MS,
                    ackTimeoutMs = ACK_TIMEOUT_MS,
                    awaitOffer = {
                        for (event in incoming) {
                            val data = open(keys, event) ?: continue
                            if (data.str("type") != "offer") continue
                            val offer = DezzyProtocol.parseOffer(data) ?: continue
                            if (!sameMac(offer.mac, mac(secrets.auth, "offer", event.pubkey, keys.publicKey))) continue
                            hello.cancel()
                            return@runExchangePhases ValidOffer(event.pubkey, offer)
                        }
                        null
                    },
                    needsConsent = { it.offer.allowAccountTransfer },
                    awaitConsent = { valid ->
                        val yt = readYoutubeSession(app)
                        val repos = DezzyConnectStore.exportStreamRepos()
                        val lib = DezzyConnectStore.exportLibrary(app)
                        val waiter = CompletableDeferred<LinkOptions?>()
                        consentWaiter = waiter
                        _state.value = LinkState.Consent(
                            deviceName = valid.offer.name,
                            hasYoutube = yt != null,
                            repoCount = repos.size,
                            libraryCount = lib.totalCount,
                        )
                        try {
                            val chosen = waiter.await() ?: return@runExchangePhases null
                            _state.value = LinkState.Connecting
                            DezzyBackup.setEnabled(app, chosen.shareBackup)
                            PreparedConsent(chosen, yt, repos, lib)
                        } finally {
                            consentWaiter = null
                        }
                    },
                    sendSessions = { valid, prepared ->
                        val chosen = prepared?.options ?: LinkOptions()
                        val payload = DezzyProtocol.buildSessionsPayload(
                            mac = mac(secrets.auth, "sessions", keys.publicKey, valid.pubkey),
                            device = LinkIdentity.name(app),
                            connectKey = groupKey,
                            allowExtras = valid.offer.allowAccountTransfer,
                            youtube = if (chosen.shareYoutube) prepared?.yt else null,
                            streamRepos = if (chosen.shareStream) prepared?.repos else null,
                            library = if (chosen.shareLibrary) prepared?.lib else null,
                        )
                        launch { RelayPool.publish(seal(keys, valid.pubkey, payload)) }
                    },
                    awaitAck = { valid ->
                        for (event in incoming) {
                            if (event.pubkey != valid.pubkey) continue
                            val data = open(keys, event) ?: continue
                            if (data.str("type") != "ack") continue
                            return@runExchangePhases data
                        }
                        null
                    },
                    onAck = { valid, data ->
                        if (data["ok"]?.jsonPrimitive?.booleanOrNull == true) {
                            LinkState.Done(valid.offer.name, DezzyProtocol.parseAckGot(data))
                        } else {
                            LinkState.Failed(data.str("message") ?: app.getString(R.string.connect_link_refused))
                        }
                    },
                    onNoOffer = { LinkState.Failed(app.getString(R.string.connect_link_no_answer)) },
                    onConsentTimeout = { LinkState.Failed(app.getString(R.string.connect_link_cut)) },
                    onNoAck = { LinkState.Failed(app.getString(R.string.connect_link_no_answer)) },
                )
            } finally {
                listener.cancel()
                incoming.close()
                coroutineContext.cancelChildren()
            }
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
        consentWaiter?.complete(null)
        consentWaiter = null
        receiveJob?.cancel()
        receiveJob = null
        if (_state.value is LinkState.Waiting || _state.value is LinkState.Connecting || _state.value is LinkState.Consent) {
            _state.value = LinkState.Idle
        }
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
                // quien envía repite el saludo hasta tener respuesta, así que se contesta cada vez
                if (event.pubkey in peers || peers.size < MAX_PEERS) {
                    peers += event.pubkey
                    if (_state.value is LinkState.Waiting) _state.value = LinkState.Connecting
                    val offer = buildJsonObject {
                        put("v", 1)
                        put("type", "offer")
                        put("mac", mac(secrets.auth, "offer", keys.publicKey, event.pubkey))
                        put("kind", "phone")
                        put("name", LinkIdentity.name(app).take(60))
                        put("app", DezzyProtocol.APP_ANDROID)
                        putJsonArray("caps") { DezzyProtocol.PHONE_CAPS.forEach { add(JsonPrimitive(it)) } }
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
                if (adopted) putJsonArray("got") { add(JsonPrimitive("connect")) }
                else put("message", app.getString(R.string.connect_link_bad_key))
            }
            runCatching { RelayPool.publish(seal(keys, event.pubkey, ack)) }
            if (adopted) {
                LinkState.Done(device, listOf("connect"))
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
