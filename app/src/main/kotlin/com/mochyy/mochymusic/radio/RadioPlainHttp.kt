package com.mochyy.mochymusic.radio

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSourceInputStream
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.TransferListener
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URI

// Some stations only have http:// streams, and the app blocks plain http for everything else. Radio opens those with its own
// socket (the block only applies to the normal http clients), and only for radio items, so the rule stays on for the rest of the app.

private val ExplicitHttpPort = Regex("^http://([^/:?#]+):80(?=[/?#]|$)", RegexOption.IGNORE_CASE)

/** The same address over https, or null when it is not an http:// address. */
internal fun radioHttpsCandidate(url: String): String? {
    if (!url.startsWith("http://", ignoreCase = true)) return null
    val plain = ExplicitHttpPort.replace(url, "http://$1")
    return "https://" + plain.substring("http://".length)
}

internal data class RadioHttpHead(val status: Int, val message: String, val headers: Map<String, List<String>>) {
    fun header(name: String): String? = headers[name.lowercase()]?.firstOrNull()
}

/** Reads a response head such as "HTTP/1.1 200 OK" or "ICY 200 OK" followed by header lines. Header names come out lowercase. */
internal fun parseRadioHttpHead(text: String): RadioHttpHead? {
    val lines = text.split("\r\n", "\n").filter { it.isNotEmpty() }
    val first = lines.firstOrNull()?.trim() ?: return null
    val parts = first.split(' ', limit = 3)
    if (parts.size < 2 || !(parts[0].startsWith("HTTP/", true) || parts[0].equals("ICY", true))) return null
    val status = parts[1].toIntOrNull() ?: return null
    val headers = linkedMapOf<String, MutableList<String>>()
    for (line in lines.drop(1)) {
        val colon = line.indexOf(':')
        if (colon <= 0) continue
        headers.getOrPut(line.substring(0, colon).trim().lowercase()) { mutableListOf() }.add(line.substring(colon + 1).trim())
    }
    return RadioHttpHead(status, parts.getOrElse(2) { "" }, headers)
}

/** Where a redirect points, or null when the Location can't be read. */
internal fun resolveRadioRedirect(base: String, location: String): String? = try {
    URI(base).resolve(location.trim()).toString()
} catch (_: Exception) {
    null
}

private class RadioRedirect(val target: String) : IOException("Redirect")

@UnstableApi
private class PlainHttpDataSource(private val userAgent: String) : BaseDataSource(true) {
    private var socket: Socket? = null
    private var input: InputStream? = null
    private var uri: Uri? = null
    private var headers: Map<String, List<String>> = emptyMap()
    private var remaining = C.LENGTH_UNSET.toLong()
    private var started = false

    override fun open(dataSpec: DataSpec): Long {
        uri = dataSpec.uri
        transferInitializing(dataSpec)
        try {
            val target = URI(dataSpec.uri.toString())
            val host = target.host ?: throw IOException("No host")
            val port = if (target.port > 0) target.port else 80
            val opened = Socket()
            socket = opened
            opened.connect(InetSocketAddress(host, port), ConnectTimeoutMs)
            opened.soTimeout = ReadTimeoutMs
            val path = (target.rawPath?.ifEmpty { "/" } ?: "/") + (target.rawQuery?.let { "?$it" } ?: "")
            val sent = linkedMapOf(
                "host" to (if (target.port > 0) "$host:$port" else host),
                "user-agent" to userAgent,
                "icy-metadata" to "1",
                "accept" to "*/*",
                "connection" to "close",
            )
            dataSpec.httpRequestHeaders.forEach { (name, value) -> sent[name.lowercase()] = value }
            if (dataSpec.position > 0) sent["range"] = "bytes=${dataSpec.position}-"
            val request = StringBuilder("GET $path HTTP/1.0\r\n")
            sent.forEach { (name, value) -> request.append(name).append(": ").append(value).append("\r\n") }
            request.append("\r\n")
            opened.getOutputStream().apply { write(request.toString().toByteArray(Charsets.ISO_8859_1)); flush() }

            val stream = BufferedInputStream(opened.getInputStream(), 16 * 1024)
            input = stream
            val head = parseRadioHttpHead(readHead(stream)) ?: throw IOException("Not an http answer")
            headers = head.headers
            if (head.status in 300..399) {
                val next = head.header("location")?.let { resolveRadioRedirect(dataSpec.uri.toString(), it) }
                    ?: throw IOException("Redirect without a place to go")
                throw RadioRedirect(next)
            }
            if (head.status !in 200..299) {
                throw HttpDataSource.InvalidResponseCodeException(
                    head.status, head.message, null, head.headers, dataSpec, ByteArray(0),
                )
            }
            if (head.status == 200 && dataSpec.position > 0) {
                var toSkip = dataSpec.position
                while (toSkip > 0) {
                    val skipped = stream.skip(toSkip)
                    if (skipped <= 0) break
                    toSkip -= skipped
                }
            }
            remaining = head.header("content-length")?.toLongOrNull() ?: C.LENGTH_UNSET.toLong()
            started = true
            transferStarted(dataSpec)
            return remaining
        } catch (e: RadioRedirect) {
            closeSocket()
            throw e
        } catch (e: HttpDataSource.HttpDataSourceException) {
            closeSocket()
            throw e
        } catch (e: IOException) {
            closeSocket()
            throw HttpDataSource.HttpDataSourceException.createForIOException(e, dataSpec, HttpDataSource.HttpDataSourceException.TYPE_OPEN)
        }
    }

    private fun readHead(stream: InputStream): String {
        val out = ByteArrayOutputStream()
        var tail = 0
        while (out.size() < MaxHeadBytes) {
            val b = stream.read()
            if (b == -1) throw EOFException("Closed before the answer")
            out.write(b)
            // blank line ends the head, whether the server uses \r\n or just \n
            tail = if (b == '\n'.code) tail + 1 else if (b == '\r'.code) tail else 0
            if (tail == 2) return out.toString(Charsets.ISO_8859_1.name())
        }
        throw IOException("Answer head too long")
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (remaining == 0L) return C.RESULT_END_OF_INPUT
        val wanted = if (remaining == C.LENGTH_UNSET.toLong()) length else minOf(length.toLong(), remaining).toInt()
        val count = try {
            input?.read(buffer, offset, wanted) ?: throw IOException("Not open")
        } catch (e: IOException) {
            throw HttpDataSource.HttpDataSourceException.createForIOException(
                e, DataSpec(uri ?: Uri.EMPTY), HttpDataSource.HttpDataSourceException.TYPE_READ,
            )
        }
        if (count == -1) {
            if (remaining != C.LENGTH_UNSET.toLong()) throw EOFException()
            return C.RESULT_END_OF_INPUT
        }
        if (remaining != C.LENGTH_UNSET.toLong()) remaining -= count
        bytesTransferred(count)
        return count
    }

    override fun getUri(): Uri? = uri

    override fun getResponseHeaders(): Map<String, List<String>> = headers

    override fun close() {
        closeSocket()
        if (started) {
            started = false
            transferEnded()
        }
    }

    private fun closeSocket() {
        try {
            socket?.close()
        } catch (_: IOException) {
        }
        socket = null
        input = null
    }

    private companion object {
        const val ConnectTimeoutMs = 8_000
        const val ReadTimeoutMs = 15_000
        const val MaxHeadBytes = 32 * 1024
    }
}

/**
 * Opens radio addresses: https goes to the normal client, http goes through a plain socket. Each redirect (up to 5) picks again,
 * so an http address that sends you to https, or the other way round, still plays.
 */
@UnstableApi
internal class RadioDataSource(
    private val web: DataSource,
    userAgent: String,
) : DataSource {
    private val plain = PlainHttpDataSource(userAgent)
    private var active: DataSource? = null

    override fun addTransferListener(transferListener: TransferListener) {
        web.addTransferListener(transferListener)
        plain.addTransferListener(transferListener)
    }

    override fun open(dataSpec: DataSpec): Long {
        var spec = dataSpec
        repeat(MaxRedirects + 1) {
            val source = if (spec.uri.scheme.equals("http", ignoreCase = true)) plain else web
            try {
                return source.open(spec).also { active = source }
            } catch (redirect: RadioRedirect) {
                spec = spec.withUri(Uri.parse(redirect.target))
            } catch (e: HttpDataSource.InvalidResponseCodeException) {
                // the normal client does not follow an https page that sends you to http, so it is followed here
                val next = e.headerFields.entries.firstOrNull { it.key.equals("location", ignoreCase = true) }
                    ?.value?.firstOrNull()?.let { resolveRadioRedirect(spec.uri.toString(), it) }
                if (e.responseCode !in 300..399 || next == null) throw e
                web.close()
                spec = spec.withUri(Uri.parse(next))
            }
        }
        throw HttpDataSource.HttpDataSourceException(
            IOException("Too many redirects"), dataSpec,
            androidx.media3.common.PlaybackException.ERROR_CODE_IO_UNSPECIFIED, HttpDataSource.HttpDataSourceException.TYPE_OPEN,
        )
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int =
        active?.read(buffer, offset, length) ?: throw IOException("Not open")

    override fun getUri(): Uri? = active?.uri

    override fun getResponseHeaders(): Map<String, List<String>> = active?.responseHeaders ?: emptyMap()

    override fun close() {
        try {
            active?.close()
        } finally {
            active = null
            plain.close()
            web.close()
        }
    }

    class Factory(
        private val web: DataSource.Factory,
        private val userAgent: String,
    ) : DataSource.Factory {
        override fun createDataSource(): DataSource = RadioDataSource(web.createDataSource(), userAgent)
    }

    private companion object {
        const val MaxRedirects = 5
    }
}

/** Reads the start of a small playlist file (.m3u, .pls) over http or https, returns where it really came from and its text. */
@UnstableApi
internal fun readRadioPlaylist(source: RadioDataSource, url: String): Pair<String, String> {
    val stream = DataSourceInputStream(source, DataSpec(Uri.parse(url)))
    try {
        val out = ByteArrayOutputStream()
        val chunk = ByteArray(8 * 1024)
        while (out.size() < 64 * 1024) {
            val count = stream.read(chunk)
            if (count == -1) break
            out.write(chunk, 0, count)
        }
        return (source.uri?.toString() ?: url) to out.toString(Charsets.UTF_8.name())
    } finally {
        stream.close()
    }
}
