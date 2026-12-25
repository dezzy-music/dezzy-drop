// RokuProtocol.kt
// Borrador puro Kotlin (sin dependencias de Android) del protocolo Dezzy Roku v1.

package com.mochyy.mochymusic.cast

import java.security.MessageDigest
import java.security.SecureRandom
import kotlin.math.min

object RokuProtocol {
    const val PROTOCOL_VERSION = 1
    const val ROKU_ECP_PORT = 8060
    const val ROKU_UDP_PORT = 47835 // 47830 y 47831 los usa Dezzy Connect
    const val MAX_UDP_BYTES = 1024
    const val MAX_DEVICE_INFO_BYTES = 256 * 1024
    const val MAX_STATE_BYTES = 8 * 1024
    const val MAX_NEXT_BYTES = 128 * 1024
    const val LONG_POLL_MS = 25_000L
    const val DISCONNECT_TIMEOUT_MS = 120_000L
    const val MAX_LYRICS_LINES = 800
    const val MAX_SUBTITLES = 6
    const val MAX_TEXT_CHARS = 300
    const val MAX_URL_CHARS = 2048

    private val tokenRandom = SecureRandom()

    data class DeviceInfo(
        val name: String,
        val model: String,
        val modelNumber: String,
        val osVersion: String,
        val uiResolution: String,
        val udn: String,
    )

    data class Capabilities(
        val name: String = "",
        val model: String = "",
        val os: String = "",
        val uiWidth: Int = 1280,
        val uiHeight: Int = 720,
        val h264Main31: Boolean = true,
        val h264High41: Boolean = false,
        val hevcMain40: Boolean = false,
        val vp9: Boolean = false,
        val aac: Boolean = true,
        val mp3: Boolean = true,
        val ac3: Boolean = false,
        val eac3: Boolean = false,
        val flac: Boolean = false,
    )

    data class LyricLine(
        val startMs: Long,
        val endMs: Long,
        val text: String,
    )

    data class SubtitleTrack(
        val url: String,
        val language: String,
        val name: String,
    )

    sealed interface Command {
        val seq: Long

        data class Load(
            override val seq: Long,
            val loadId: Long,
            val url: String,
            val streamFormat: String,
            val mimeType: String,
            val kind: String,
            val live: Boolean,
            val autoplay: Boolean,
            val startMs: Long,
            val durationMs: Long,
            val title: String,
            val artist: String,
            val coverUrl: String?,
            val tinyCoverUrl: String?,
            val colors: List<String>,
            val style: Int,
            val sub: Boolean,
            val subtitles: List<SubtitleTrack>,
            val lyrics: List<LyricLine>,
            val beatMapUrl: String? = null,
            val markUrl: String? = null,
            val lyricBlurBase: String? = null,
        ) : Command

        data class Play(override val seq: Long, val loadId: Long) : Command
        data class Pause(override val seq: Long, val loadId: Long) : Command
        data class Seek(override val seq: Long, val loadId: Long, val positionMs: Long) : Command
        data class Stop(override val seq: Long, val loadId: Long, val idle: Boolean = true) : Command
        data class Lyrics(
            override val seq: Long,
            val loadId: Long,
            val artist: String? = null,
            val lyrics: List<LyricLine> = emptyList(),
        ) : Command
        data class Style(override val seq: Long, val style: Int?, val sub: Boolean?) : Command
        data class Mark(override val seq: Long, val url: String) : Command
        data class LyricBlur(override val seq: Long, val url: String) : Command
        data class Bye(override val seq: Long) : Command
    }

    data class StateError(
        val code: Int,
        val message: String,
        val detail: String,
    )

    data class StateReport(
        val version: Int,
        val hola: Boolean,
        val loadId: Long,
        val state: String,
        val positionMs: Long,
        val durationMs: Long,
        val finished: Boolean,
        val error: StateError?,
        val remoteAction: String?,
        val device: Capabilities?,
    )

    data class Beacon(
        val name: String,
        val model: String,
        val os: String,
        val resolution: String,
        val id: String,
    )

    fun generateToken(): String =
        ByteArray(16).also(tokenRandom::nextBytes).joinToString("") { "%02x".format(it) }

    fun isValidToken(token: String?): Boolean {
        if (token == null || token.length != 32) return false
        return token.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }
    }

    fun constantTimeEquals(a: String, b: String): Boolean {
        val ba = a.toByteArray(Charsets.UTF_8)
        val bb = b.toByteArray(Charsets.UTF_8)
        return MessageDigest.isEqual(ba, bb)
    }

    fun isPrivateIpv4(host: String?): Boolean {
        if (host.isNullOrBlank()) return false
        val parts = host.trim().split('.')
        if (parts.size != 4) return false
        val octets = IntArray(4)
        for (i in 0 until 4) {
            val p = parts[i]
            if (p.isEmpty() || p.length > 3 || p.any { it !in '0'..'9' }) return false
            val v = p.toIntOrNull() ?: return false
            if (v !in 0..255) return false
            octets[i] = v
        }
        val b0 = octets[0]
        val b1 = octets[1]
        return b0 == 10 || (b0 == 172 && b1 in 16..31) || (b0 == 192 && b1 == 168)
    }

    fun isSafeLanHttpUrl(url: String?, expectedHost: String? = null): Boolean {
        if (url.isNullOrBlank() || url.length > MAX_URL_CHARS) return false
        if (!url.startsWith("http://", ignoreCase = true)) return false
        val rest = url.substring(7)
        val authority = rest.substringBefore('/')
        if ('@' in authority) return false
        val hostPart = authority.substringBefore(':')
        val portPart = if (':' in authority) authority.substringAfter(':') else null
        if (portPart != null) {
            val port = portPart.toIntOrNull() ?: return false
            if (port !in 1..65535) return false
        }
        if (!isPrivateIpv4(hostPart)) return false
        if (expectedHost != null && hostPart != expectedHost) return false
        return true
    }

    fun parseDeviceInfoXml(xml: String): DeviceInfo? {
        if (xml.isBlank() || xml.toByteArray(Charsets.UTF_8).size > MAX_DEVICE_INFO_BYTES) return null
        if (!xml.contains("<device-info", ignoreCase = true)) return null
        fun tag(name: String): String {
            val regex = Regex("<$name(?:\\s[^>]*)?>([^<]*)</$name>", RegexOption.IGNORE_CASE)
            return regex.find(xml)?.groupValues?.get(1)?.let(::unescapeXml)?.trim().orEmpty()
        }
        val friendly = tag("friendly-device-name").ifBlank { tag("user-device-name") }
        val modelName = tag("model-name")
        val modelNumber = tag("model-number")
        val osVersion = tag("software-version")
        val uiRes = tag("ui-resolution")
        val udn = tag("udn").ifBlank { tag("serial-number") }
        val resolvedName = friendly.ifBlank { modelName.ifBlank { "Roku" } }
        return DeviceInfo(
            name = resolvedName.take(MAX_TEXT_CHARS),
            model = modelNumber.ifBlank { modelName }.take(80),
            modelNumber = modelNumber.take(80),
            osVersion = osVersion.take(40),
            uiResolution = uiRes.take(32),
            udn = udn.take(128),
        )
    }

    fun encodeConnectUdp(host: String, port: Int, token: String): ByteArray {
        require(isPrivateIpv4(host)) { "Solo direcciones IPv4 privadas" }
        require(port in 1..65535) { "Puerto inválido" }
        require(isValidToken(token)) { "Token inválido" }
        val json = buildString {
            append("{\"v\":").append(PROTOCOL_VERSION)
            append(",\"tipo\":\"conecta\"")
            append(",\"host\":").append(quoteJson(host))
            append(",\"port\":").append(port)
            append(",\"token\":").append(quoteJson(token.lowercase()))
            append('}')
        }
        return json.toByteArray(Charsets.UTF_8)
    }

    fun encodeSearchUdp(): ByteArray =
        "{\"v\":$PROTOCOL_VERSION,\"tipo\":\"roku-busca\"}".toByteArray(Charsets.UTF_8)

    fun decodeBeaconUdp(bytes: ByteArray, length: Int = bytes.size): Beacon? {
        if (length <= 0 || length > MAX_UDP_BYTES || length > bytes.size) return null
        val text = String(bytes, 0, length, Charsets.UTF_8)
        val obj = JsonMini.parseObject(text) ?: return null
        if (obj.int("v") != PROTOCOL_VERSION) return null
        if (obj.string("tipo") != "roku-aqui") return null
        val name = obj.string("nombre")?.trim().orEmpty().ifBlank { "Roku" }
        val model = obj.string("modelo")?.trim().orEmpty()
        val os = obj.string("os")?.trim().orEmpty()
        val res = obj.string("res")?.trim().orEmpty()
        val id = obj.string("id")?.trim().orEmpty()
        return Beacon(name.take(MAX_TEXT_CHARS), model.take(80), os.take(40), res.take(32), id.take(64))
    }

    fun encodeNextResponse(seq: Long, commands: List<Command>, maxBytes: Int = MAX_NEXT_BYTES): String {
        val full = writeNextResponse(seq, commands, includeLyrics = true)
        if (full.toByteArray(Charsets.UTF_8).size <= maxBytes) return full
        val withoutLyrics = writeNextResponse(seq, commands, includeLyrics = false)
        if (withoutLyrics.toByteArray(Charsets.UTF_8).size <= maxBytes) return withoutLyrics
        return "{\"v\":$PROTOCOL_VERSION,\"seq\":$seq,\"commands\":[]}"
    }

    private fun writeNextResponse(seq: Long, commands: List<Command>, includeLyrics: Boolean): String = buildString {
        append("{\"v\":").append(PROTOCOL_VERSION)
        append(",\"seq\":").append(seq)
        append(",\"commands\":[")
        commands.forEachIndexed { idx, cmd ->
            if (idx > 0) append(',')
            appendCommand(this, cmd, includeLyrics)
        }
        append("]}")
    }

    private fun appendCommand(sb: StringBuilder, cmd: Command, includeLyrics: Boolean) {
        when (cmd) {
            is Command.Load -> {
                sb.append("{\"seq\":").append(cmd.seq)
                sb.append(",\"type\":\"load\"")
                sb.append(",\"loadId\":").append(cmd.loadId)
                sb.append(",\"url\":").append(quoteJson(cmd.url))
                sb.append(",\"streamFormat\":").append(quoteJson(cmd.streamFormat))
                sb.append(",\"mimeType\":").append(quoteJson(cmd.mimeType))
                sb.append(",\"kind\":").append(quoteJson(cmd.kind))
                sb.append(",\"live\":").append(cmd.live)
                sb.append(",\"autoplay\":").append(cmd.autoplay)
                sb.append(",\"startMs\":").append(cmd.startMs.coerceAtLeast(0L))
                sb.append(",\"durationMs\":").append(cmd.durationMs.coerceAtLeast(0L))
                sb.append(",\"title\":").append(quoteJson(cmd.title.take(MAX_TEXT_CHARS)))
                sb.append(",\"artist\":").append(quoteJson(cmd.artist.take(MAX_TEXT_CHARS)))
                sb.append(",\"coverUrl\":").append(cmd.coverUrl?.let(::quoteJson) ?: "null")
                sb.append(",\"tinyCoverUrl\":").append(cmd.tinyCoverUrl?.let(::quoteJson) ?: "null")
                sb.append(",\"beatMapUrl\":").append(cmd.beatMapUrl?.let(::quoteJson) ?: "null")
                sb.append(",\"markUrl\":").append(cmd.markUrl?.let(::quoteJson) ?: "null")
                sb.append(",\"lyricBlurBase\":").append(cmd.lyricBlurBase?.let(::quoteJson) ?: "null")
                sb.append(",\"colors\":[").append(cmd.colors.take(4).joinToString(",") { quoteJson(it) }).append(']')
                sb.append(",\"style\":").append(cmd.style)
                sb.append(",\"sub\":").append(cmd.sub)
                sb.append(",\"subtitles\":[")
                cmd.subtitles.take(MAX_SUBTITLES).forEachIndexed { i, sub ->
                    if (i > 0) sb.append(',')
                    sb.append("{\"url\":").append(quoteJson(sub.url))
                    sb.append(",\"language\":").append(quoteJson(sub.language.take(12)))
                    sb.append(",\"name\":").append(quoteJson(sub.name.take(60))).append('}')
                }
                sb.append(']')
                sb.append(",\"lyrics\":[")
                if (includeLyrics) {
                    cmd.lyrics.take(MAX_LYRICS_LINES).forEachIndexed { i, line ->
                        if (i > 0) sb.append(',')
                        sb.append("{\"i\":").append(line.startMs)
                        sb.append(",\"f\":").append(line.endMs)
                        sb.append(",\"t\":").append(quoteJson(line.text.take(MAX_TEXT_CHARS))).append('}')
                    }
                }
                sb.append("]}")
            }
            is Command.Play -> sb.append("{\"seq\":").append(cmd.seq).append(",\"type\":\"play\",\"loadId\":").append(cmd.loadId).append('}')
            is Command.Pause -> sb.append("{\"seq\":").append(cmd.seq).append(",\"type\":\"pause\",\"loadId\":").append(cmd.loadId).append('}')
            is Command.Seek -> sb.append("{\"seq\":").append(cmd.seq).append(",\"type\":\"seek\",\"loadId\":").append(cmd.loadId).append(",\"positionMs\":").append(cmd.positionMs.coerceAtLeast(0L)).append('}')
            is Command.Stop -> sb.append("{\"seq\":").append(cmd.seq).append(",\"type\":\"stop\",\"loadId\":").append(cmd.loadId).append(",\"idle\":").append(cmd.idle).append('}')
            is Command.Lyrics -> {
                sb.append("{\"seq\":").append(cmd.seq).append(",\"type\":\"lyrics\",\"loadId\":").append(cmd.loadId)
                cmd.artist?.let { sb.append(",\"artist\":").append(quoteJson(it.take(MAX_TEXT_CHARS))) }
                sb.append(",\"lyrics\":[")
                if (includeLyrics) {
                    cmd.lyrics.take(MAX_LYRICS_LINES).forEachIndexed { i, line ->
                        if (i > 0) sb.append(',')
                        sb.append("{\"i\":").append(line.startMs)
                        sb.append(",\"f\":").append(line.endMs)
                        sb.append(",\"t\":").append(quoteJson(line.text.take(MAX_TEXT_CHARS))).append('}')
                    }
                }
                sb.append("]}")
            }
            is Command.Style -> {
                sb.append("{\"seq\":").append(cmd.seq).append(",\"type\":\"style\"")
                cmd.style?.let { sb.append(",\"style\":").append(it) }
                cmd.sub?.let { sb.append(",\"sub\":").append(it) }
                sb.append('}')
            }
            is Command.Mark -> sb.append("{\"seq\":").append(cmd.seq).append(",\"type\":\"mark\",\"url\":").append(quoteJson(cmd.url)).append('}')
            is Command.LyricBlur -> sb.append("{\"seq\":").append(cmd.seq).append(",\"type\":\"lyric_blur\",\"url\":").append(quoteJson(cmd.url)).append('}')
            is Command.Bye -> sb.append("{\"seq\":").append(cmd.seq).append(",\"type\":\"bye\"}")
        }
    }

    fun parseStateReport(json: String, maxBytes: Int = MAX_STATE_BYTES): StateReport? {
        if (json.isBlank() || json.toByteArray(Charsets.UTF_8).size > maxBytes) return null
        val obj = JsonMini.parseObject(json) ?: return null
        val version = obj.int("v") ?: return null
        if (version != PROTOCOL_VERSION) return null
        val state = obj.string("state")?.trim()?.lowercase().orEmpty()
        if (state !in setOf("idle", "buffering", "playing", "paused", "stopped", "finished", "error")) return null

        val loadId = obj.long("loadId")?.takeIf { it >= 0L } ?: return null
        val posMs = obj.long("positionMs")?.takeIf { it >= 0L } ?: return null
        val durMs = obj.long("durationMs")?.takeIf { it >= 0L } ?: return null
        val hola = obj.bool("hola") == true
        val finished = obj.bool("finished") == true
        val remoteAction = obj.string("remoteAction")?.take(32)

        val errObj = obj.obj("error")?.let { e ->
            StateError(
                code = e.int("code") ?: 0,
                message = e.string("message")?.take(MAX_TEXT_CHARS).orEmpty(),
                detail = e.string("detail")?.take(MAX_TEXT_CHARS).orEmpty(),
            )
        }

        val devObj = obj.obj("device")?.let { d ->
            val uiRes = d.obj("uiRes") ?: return null
            val vid = d.obj("video") ?: return null
            val aud = d.obj("audio") ?: return null
            Capabilities(
                name = d.string("name")?.take(MAX_TEXT_CHARS).orEmpty(),
                model = d.string("model")?.take(80).orEmpty(),
                os = d.string("os")?.take(40).orEmpty(),
                uiWidth = uiRes.int("width") ?: 1280,
                uiHeight = uiRes.int("height") ?: 720,
                h264Main31 = vid.bool("h264Main31") ?: return null,
                h264High41 = vid.bool("h264High41") ?: return null,
                hevcMain40 = vid.bool("hevcMain40") ?: return null,
                vp9 = vid.bool("vp9") ?: false,
                aac = aud.bool("aac") ?: true,
                mp3 = aud.bool("mp3") ?: true,
                ac3 = aud.bool("ac3") ?: false,
                eac3 = aud.bool("eac3") ?: false,
                flac = aud.bool("flac") ?: false,
            )
        }

        return StateReport(
            version = version,
            hola = hola,
            loadId = loadId,
            state = state,
            positionMs = posMs,
            durationMs = durMs,
            finished = finished,
            error = errObj,
            remoteAction = remoteAction,
            device = devObj,
        )
    }

    fun quoteJson(text: String): String = buildString(text.length + 2) {
        append('"')
        for (c in text) {
            when {
                c == '"' -> append("\\\"")
                c == '\\' -> append("\\\\")
                c == '\n' -> append("\\n")
                c == '\r' -> append("\\r")
                c == '\t' -> append("\\t")
                c < ' ' || c == '\u2028' || c == '\u2029' -> append("\\u%04x".format(c.code))
                else -> append(c)
            }
        }
        append('"')
    }

    private fun unescapeXml(s: String): String =
        s.replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&apos;", "'")
            .replace("&amp;", "&")
}

/**
 * Rastrea la sesión activa del lado del teléfono: ignora reportes de `loadId` viejos,
 * deduce `confirmed` cuando el Roku avanza de verdad y deduplica órdenes salientes.
 */
class RokuSessionTracker {
    private var currentLoadId = 0L
    private var startPosMs = 0L
    private var confirmed = false
    private var nextSeq = 1L

    @Synchronized
    fun nextSeq(): Long = nextSeq++

    @Synchronized
    fun beginLoad(loadId: Long, positionMs: Long) {
        currentLoadId = loadId
        startPosMs = positionMs.coerceAtLeast(0L)
        confirmed = false
    }

    @Synchronized
    fun acceptReport(report: RokuProtocol.StateReport): Boolean {
        if (currentLoadId == 0L) return report.loadId == 0L
        if (report.loadId != currentLoadId) return false
        if (report.state == "playing" && !confirmed) {
            val required = if (report.durationMs > 0L) {
                min(2_000L, (report.durationMs - startPosMs - 250L).coerceAtLeast(0L))
            } else {
                2_000L
            }
            if (report.positionMs >= startPosMs && report.positionMs - startPosMs >= required) {
                confirmed = true
            }
        }
        return true
    }

    @Synchronized
    fun isConfirmed(): Boolean = confirmed

    @Synchronized
    fun currentLoadId(): Long = currentLoadId
}

/**
 * Lector JSON mínimo en Kotlin puro (solo para pruebas JVM sin depender de org.json Android).
 */
internal object JsonMini {
    class Obj(private val map: Map<String, Any?>) {
        fun string(key: String): String? = map[key] as? String
        fun int(key: String): Int? = (map[key] as? Number)?.toInt()
        fun long(key: String): Long? = (map[key] as? Number)?.toLong()
        fun bool(key: String): Boolean? = map[key] as? Boolean
        @Suppress("UNCHECKED_CAST")
        fun obj(key: String): Obj? = (map[key] as? Map<String, Any?>)?.let(::Obj)
    }

    fun parseObject(text: String): Obj? = runCatching {
        val parser = Parser(text)
        val value = parser.readValue()
        parser.skipWs()
        if (!parser.eof()) return null
        @Suppress("UNCHECKED_CAST")
        (value as? Map<String, Any?>)?.let(::Obj)
    }.getOrNull()

    private class Parser(private val s: String) {
        private var i = 0
        fun eof(): Boolean = i >= s.length
        fun skipWs() {
            while (i < s.length && s[i] in charArrayOf(' ', '\t', '\r', '\n')) i++
        }
        fun readValue(): Any? {
            skipWs()
            if (i >= s.length) error("eof")
            return when (val c = s[i]) {
                '{' -> readObj()
                '[' -> readArr()
                '"' -> readStr()
                't' -> { expect("true"); true }
                'f' -> { expect("false"); false }
                'n' -> { expect("null"); null }
                '-', in '0'..'9' -> readNum()
                else -> error("unexpected $c")
            }
        }
        private fun readObj(): Map<String, Any?> {
            i++ // '{'
            skipWs()
            val out = LinkedHashMap<String, Any?>()
            if (i < s.length && s[i] == '}') { i++; return out }
            while (true) {
                skipWs()
                if (i >= s.length || s[i] != '"') error("key")
                val key = readStr()
                skipWs()
                if (i >= s.length || s[i] != ':') error("colon")
                i++
                out[key] = readValue()
                skipWs()
                if (i >= s.length) error("eof")
                when (s[i++]) {
                    ',' -> continue
                    '}' -> return out
                    else -> error("obj end")
                }
            }
        }
        private fun readArr(): List<Any?> {
            i++ // '['
            skipWs()
            val out = ArrayList<Any?>()
            if (i < s.length && s[i] == ']') { i++; return out }
            while (true) {
                out.add(readValue())
                skipWs()
                if (i >= s.length) error("eof")
                when (s[i++]) {
                    ',' -> continue
                    ']' -> return out
                    else -> error("arr end")
                }
            }
        }
        private fun readStr(): String {
            i++ // '"'
            val sb = StringBuilder()
            while (i < s.length) {
                val c = s[i++]
                when (c) {
                    '"' -> return sb.toString()
                    '\\' -> {
                        if (i >= s.length) error("esc")
                        when (val e = s[i++]) {
                            '"', '\\', '/' -> sb.append(e)
                            'b' -> sb.append('\b')
                            'f' -> sb.append('\u000C')
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            'u' -> {
                                if (i + 4 > s.length) error("u4")
                                sb.append(s.substring(i, i + 4).toInt(16).toChar())
                                i += 4
                            }
                            else -> error("bad esc")
                        }
                    }
                    else -> sb.append(c)
                }
            }
            error("unterminated str")
        }
        private fun readNum(): Number {
            val start = i
            if (s[i] == '-') i++
            while (i < s.length && s[i] in '0'..'9') i++
            var isFloat = false
            if (i < s.length && s[i] == '.') {
                isFloat = true; i++
                while (i < s.length && s[i] in '0'..'9') i++
            }
            if (i < s.length && (s[i] == 'e' || s[i] == 'E')) {
                isFloat = true; i++
                if (i < s.length && (s[i] == '+' || s[i] == '-')) i++
                while (i < s.length && s[i] in '0'..'9') i++
            }
            val raw = s.substring(start, i)
            return if (isFloat) raw.toDouble() else raw.toLong()
        }
        private fun expect(lit: String) {
            if (!s.startsWith(lit, i)) error("lit")
            i += lit.length
        }
    }
}
