package com.lagradost.cloudstream3.utils

import com.lagradost.api.Log
import com.lagradost.cloudstream3.ErrorLoadingException
import com.lagradost.cloudstream3.app
import dev.whyoleg.cryptography.CryptographyProvider
import dev.whyoleg.cryptography.DelicateCryptographyApi
import dev.whyoleg.cryptography.algorithms.AES
import dev.whyoleg.cryptography.algorithms.SHA256
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

/** backwards api surface */
class M3u8Helper {
    companion object {
        suspend fun generateM3u8(
            source: String,
            streamUrl: String,
            referer: String,
            quality: Int? = null,
            headers: Map<String, String> = mapOf(),
            name: String = source
        ): List<ExtractorLink> {
            return M3u8Helper2.generateM3u8(source, streamUrl, referer, quality, headers, name)
        }
    }


    data class M3u8Stream(
        val streamUrl: String,
        val quality: Int? = null,
        val headers: Map<String, String> = mapOf()
    )

    suspend fun m3u8Generation(m3u8: M3u8Stream, returnThis: Boolean? = true): List<M3u8Stream> {
        return M3u8Helper2.m3u8Generation(m3u8, returnThis ?: true)
    }
}


class UnsupportedHlsEncryptionException(message: String) : Exception(message)

object M3u8Helper2 {
    private val TAG = "M3u8Helper"

    private val aesCbc = CryptographyProvider.Default.get(AES.CBC)
    private val sha256 = CryptographyProvider.Default.get(SHA256)

    data class SegmentKey(
        val keyBytes: ByteArray,
        val iv: ByteArray? = null,
    ) {
        override fun toString(): String = "SegmentKey(hasIv=${iv != null})"
        override fun equals(other: Any?): Boolean =
            this === other || (other is SegmentKey && keyBytes.contentEquals(other.keyBytes) &&
                ((iv == null && other.iv == null) || (iv != null && other.iv != null && iv.contentEquals(other.iv))))
        override fun hashCode(): Int = 31 * keyBytes.contentHashCode() + (iv?.contentHashCode() ?: 0)
    }

    data class HlsResumeInfo(val writtenSegments: Int, val fingerprint: String?)

    fun encodeResumeExtra(writtenSegments: Int, fingerprint: String?): String =
        if (fingerprint.isNullOrBlank()) writtenSegments.toString() else "$writtenSegments|$fingerprint"

    fun parseResumeExtra(extraInfo: String?): HlsResumeInfo? {
        val raw = extraInfo?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val pipe = raw.indexOf('|')
        if (pipe < 0) {
            val idx = raw.toIntOrNull() ?: return null
            return HlsResumeInfo(idx, null)
        }
        val idx = raw.substring(0, pipe).toIntOrNull() ?: return null
        val fp = raw.substring(pipe + 1).takeIf { it.isNotBlank() }
        return HlsResumeInfo(idx, fp)
    }

    private fun bytesToHex(bytes: ByteArray): String = buildString(bytes.size * 2) {
        for (b in bytes) {
            val v = b.toInt() and 0xFF
            append("0123456789abcdef"[v ushr 4])
            append("0123456789abcdef"[v and 0x0F])
        }
    }

    internal fun parseHexIv(raw: String): ByteArray {
        val cleaned = raw.trim().let {
            when {
                it.startsWith("0x", ignoreCase = true) -> it.substring(2)
                else -> it
            }
        }
        if (cleaned.isEmpty() || cleaned.length > 32 || !cleaned.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) {
            throw ErrorLoadingException("Invalid HLS encryption IV")
        }
        val padded = cleaned.padStart(32, '0')
        return ByteArray(16) { i ->
            padded.substring(i * 2, i * 2 + 2).toInt(16).toByte()
        }
    }

    internal fun parseHlsAttributes(attrText: String): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        var i = 0
        val n = attrText.length
        while (i < n) {
            while (i < n && (attrText[i] == ',' || attrText[i].isWhitespace())) i++
            if (i >= n) break
            val eq = attrText.indexOf('=', i)
            if (eq < 0) break
            val key = attrText.substring(i, eq).trim().uppercase()
            var j = eq + 1
            val value: String
            if (j < n && attrText[j] == '"') {
                j++
                val close = attrText.indexOf('"', j)
                if (close < 0) {
                    value = attrText.substring(j)
                    j = n
                } else {
                    value = attrText.substring(j, close)
                    j = close + 1
                }
            } else {
                val comma = attrText.indexOf(',', j)
                if (comma < 0) {
                    value = attrText.substring(j).trim()
                    j = n
                } else {
                    value = attrText.substring(j, comma).trim()
                    j = comma + 1
                }
            }
            if (key.isNotEmpty()) out[key] = value
            i = j
        }
        return out
    }

    suspend fun generateM3u8(
        source: String,
        streamUrl: String,
        referer: String,
        quality: Int? = null,
        headers: Map<String, String> = mapOf(),
        name: String = source
    ): List<ExtractorLink> {
        return m3u8Generation(
            M3u8Helper.M3u8Stream(
                streamUrl = streamUrl,
                quality = quality,
                headers = headers,
            ), true
        )
            .map { stream ->
                newExtractorLink(
                    source,
                    name = name,
                    stream.streamUrl,
                    type = ExtractorLinkType.M3U8
                ) {
                    this.referer = referer
                    this.quality = stream.quality ?: Qualities.Unknown.value
                    this.headers = stream.headers
                }
            }
    }

    private val ENCRYPTION_DETECTION_REGEX = Regex("#EXT-X-KEY:METHOD=([^,]+),")
    private val ENCRYPTION_URL_IV_REGEX =
        Regex("#EXT-X-KEY:METHOD=([^,]+),URI=\"([^\"]+)\"(?:,IV=(.*))?")
    private val QUALITY_REGEX =
        Regex("""#EXT-X-STREAM-INF:(?:(?:.*?(?:RESOLUTION=\d+x(\d+)).*?\s+(.*))|(?:.*?\s+(.*)))""")
    private val TS_EXTENSION_REGEX =
        Regex("""#EXTINF:(([0-9]*[.])?[0-9]+|).*\n(.+?\n)""") // fuck it we ball, who cares about the type anyways

    private fun absoluteExtensionDetermination(url: String): String? {
        val split = url.split("/")
        val gg: String = split[split.size - 1].split("?")[0]
        return if (gg.contains(".")) {
            gg.split(".").ifEmpty { null }?.last()
        } else null
    }

    private fun toBytes16Big(n: Long): ByteArray {
        val out = ByteArray(16)
        var v = n
        for (i in 15 downTo 8) {
            out[i] = (v and 0xFFL).toByte()
            v = v ushr 8
        }
        return out
    }

    private fun defaultIv(sequenceNumber: Long): ByteArray {
        return toBytes16Big(sequenceNumber)
    }

    @OptIn(DelicateCryptographyApi::class)
    fun getDecrypted(
        secretKey: ByteArray,
        data: ByteArray,
        iv: ByteArray = byteArrayOf(),
        index: Int,
    ): ByteArray = getDecrypted(secretKey, data, iv, index.toLong())

    @OptIn(DelicateCryptographyApi::class)
    fun getDecrypted(
        secretKey: ByteArray,
        data: ByteArray,
        iv: ByteArray = byteArrayOf(),
        sequenceNumber: Long,
    ): ByteArray {
        val ivKey = if (iv.isEmpty()) defaultIv(sequenceNumber) else iv
        val aesKey = aesCbc.keyDecoder().decodeFromByteArrayBlocking(AES.Key.Format.RAW, secretKey)
        return aesKey.cipher(padding = true).decryptWithIvBlocking(ivKey, data)
    }

    private fun getParentLink(url: String): String {
        val split = url.split("/").toMutableList()
        split.removeAt(split.lastIndex)
        return split.joinToString("/")
    }

    private fun isNotCompleteUrl(url: String): Boolean {
        return !url.startsWith("https://") && !url.startsWith("http://")
    }

    /** Resolves a playlist entry against the playlist url, as done for variants in [HlsPlaylistParser] */
    private fun resolveUrl(playlistUrl: String, url: String): String {
        return if (isNotCompleteUrl(url)) {
            HlsPlaylistParser.UrlUtil.resolveToUrl(playlistUrl, url).toString()
        } else {
            url
        }
    }

    @Throws
    suspend fun m3u8Generation(
        m3u8: M3u8Helper.M3u8Stream,
        returnThis: Boolean = true
    ): List<M3u8Helper.M3u8Stream> {
        val list = mutableListOf<M3u8Helper.M3u8Stream>()
        val response = app.get(m3u8.streamUrl, headers = m3u8.headers, verify = false).text
        val parsed = HlsPlaylistParser.parse(m3u8.streamUrl, response)

        var anyFound = false
        // Dezzy: when the audio lives in its own playlist (#EXT-X-MEDIA TYPE=AUDIO, e.g. Voe),
        // splitting the master into video variants drops the audio and the movie plays silent.
        // Keep the master whole so the player joins video and audio (quality becomes automatic).
        val hasSeparateAudio = parsed?.audios?.any { it.url != null } == true
        if (parsed != null && !hasSeparateAudio) {
            for (video in parsed.variants) {
                // The m3u8 should not be split it that causes a loss of audio, however this can not be done reliably
                // Therefore that should be figured out on the extension level, so only "trick play" is checked for
                if (video.isTrickPlay()) {
                    //println("Denied m3u8Generation, isTrickPlay = ${video.isTrickPlay()} containsAudio = ${video.containsAudio()}, codec = ${video.format.codecs}, url = ${video.url}")
                    continue
                }

                anyFound = true
                val quality = video.format.height
                list.add(
                    M3u8Helper.M3u8Stream(
                        streamUrl = video.url.toString(),
                        quality = if (quality > 0) quality else null,
                        headers = m3u8.headers
                    )
                )
            }
        }

        // If it is not a "Master Playlist", or if it does not contain any playable "Media Playlist" or if it should return itself
        if (parsed == null || !anyFound || returnThis) {
            // Only include it if is a "Media Playlist" (any TS files are found), or if it is a "Master Playlist" (parsing is non null)
            if (parsed != null || TS_EXTENSION_REGEX.containsMatchIn(response)) {
                list += m3u8
            } else {
                Log.i(TAG, "M3u8 Playlist is not a \"Master Playlist\" nor a \"Media Playlist\". Removing this link as it is invalid and will not open in player: ${m3u8.streamUrl}")
            }
        }

        return list
    }

    data class TsLink(
        val url: String,
        val time: Double?,
        val range: LongRange? = null,
        val sequenceNumber: Long = 0L,
        val key: SegmentKey? = null,
    )

    internal fun computePlaylistFingerprint(
        mediaSequence: Long,
        initialization: TsLink?,
        parts: List<TsLink>,
    ): String {
        val canonical = buildString {
            append("v1|seq=").append(mediaSequence)
            append("|n=").append(parts.size)
            append("|init=").append(initialization != null)
            initialization?.range?.let { append(':').append(it.first).append('-').append(it.last) }
            append("|d=")
            for (part in parts) {
                val ms = part.time?.let { (it * 1000.0).toLong() } ?: -1L
                append(ms).append(',')
            }
        }
        val digest = sha256.hasher().hashBlocking(canonical.encodeToByteArray())
        return bytesToHex(digest).take(24)
    }

    data class LazyHlsDownloadData(
        private val encryptionData: ByteArray,
        private val encryptionIv: ByteArray,
        val isEncrypted: Boolean,
        val allTsLinks: List<TsLink>,
        val relativeUrl: String,
        val headers: Map<String, String>,
        val initialization: TsLink? = null,
        val initKey: SegmentKey? = null,
        val mediaSequence: Long = 0L,
        val fingerprint: String = computePlaylistFingerprint(mediaSequence, initialization, allTsLinks),
    ) {

        val size get() = allTsLinks.size

        suspend fun resolveInitialization(): ByteArray? = initialization?.let {
            val raw = readPart(it)
            val decrypted = if (initKey != null) {
                val explicitIv = initKey.iv
                    ?: throw ErrorLoadingException("Encrypted HLS initialization segment requires explicit IV")
                getDecrypted(initKey.keyBytes, raw, explicitIv, 0L)
            } else {
                raw
            }
            decrypted.also { bytes ->
                require(bytes.size in 8..(4 * 1024 * 1024)) { "Invalid HLS initialization segment" }
            }
        }

        private suspend fun readPart(part: TsLink): ByteArray {
            val range = part.range
            val baseHeaders = if (headers.keys.any { it.equals("Accept-Encoding", ignoreCase = true) }) {
                headers
            } else {
                headers + ("Accept-Encoding" to "identity")
            }
            val partHeaders = if (range == null) baseHeaders else baseHeaders + ("Range" to "bytes=${range.first}-${range.last}")
            val response = app.get(part.url, headers = partHeaders, verify = false)
            val body = response.body
            return try {
                if (response.code !in 200..299 || (range != null && response.code != 206)) {
                    throw ErrorLoadingException("HLS part unavailable")
                }
                val encoding = response.headers["Content-Encoding"]?.trim()
                val uncompressed = encoding.isNullOrEmpty() || encoding.equals("identity", ignoreCase = true)
                val expectedLength = if (range != null) {
                    range.last - range.first + 1L
                } else if (uncompressed) {
                    body.contentLength().takeIf { it > 0L }
                        ?: response.headers["Content-Length"]?.trim()?.toLongOrNull()?.takeIf { it > 0L }
                        ?: -1L
                } else {
                    -1L
                }
                body.bytes().also { bytes ->
                    if (range != null && bytes.size.toLong() != range.last - range.first + 1L) {
                        throw ErrorLoadingException("Incomplete HLS byte range")
                    }
                    if (expectedLength > 0L && bytes.size.toLong() != expectedLength) {
                        throw ErrorLoadingException("Truncated HLS segment (${bytes.size}/$expectedLength)")
                    }
                }
            } finally {
                body.close()
            }
        }

        suspend fun resolveLinkWhileSafe(
            index: Int,
            tries: Int = 3,
            failDelay: Long = 3000,
            condition: (() -> Boolean)
        ): ByteArray? {
            for (i in 0 until tries) {
                if (!condition()) return null

                try {
                    val out = resolveLink(index)
                    return if (condition()) out else null
                } catch (e: UnsupportedHlsEncryptionException) {
                    throw e
                } catch (e: IllegalArgumentException) {
                    return null
                } catch (e: CancellationException) {
                    return null
                } catch (t: Throwable) {
                    delay(failDelay)
                }
            }
            return null
        }

        suspend fun resolveLinkSafe(
            index: Int,
            tries: Int = 3,
            failDelay: Long = 3000
        ): ByteArray? {
            for (i in 0 until tries) {
                try {
                    return resolveLink(index)
                } catch (e: UnsupportedHlsEncryptionException) {
                    throw e
                } catch (e: IllegalArgumentException) {
                    return null
                } catch (e: CancellationException) {
                    return null
                } catch (t: Throwable) {
                    delay(failDelay)
                }
            }
            return null
        }

        @Throws
        suspend fun resolveLink(index: Int): ByteArray {
            if (index < 0 || index >= size) throw IllegalArgumentException("index must be in the bounds of the ts")
            val ts = allTsLinks[index]

            val tsData = readPart(ts)
            if (tsData.isEmpty()) throw ErrorLoadingException("no data")

            // Some servers return a short text error with HTTP 200.
            if (tsData.size < 128 && tsData.all { it >= 0 }) {
                throw ErrorLoadingException("ASCII found instead of data")
            }

            // A few sources prepend an image to hide TS media. Strip only a verified TS prefix,
            // after decrypting, and leave fMP4 and already aligned TS byte for byte unchanged.
            val data = when {
                ts.key != null -> getDecrypted(ts.key.keyBytes, tsData, ts.key.iv ?: byteArrayOf(), ts.sequenceNumber)
                isEncrypted && allTsLinks.all { it.key == null } -> getDecrypted(encryptionData, tsData, encryptionIv, index.toLong())
                else -> tsData
            }
            return if (initialization == null) stripTsPrefix(data) else data
        }
    }

    @Throws
    suspend fun hslLazy(
        playlistStream: M3u8Helper.M3u8Stream,
        selectBest: Boolean = true,
        requireAudio: Boolean,
        depth: Int = 3,
    ): LazyHlsDownloadData {
        // Allow nesting, but not too much:
        // Master Playlist (different videos)
        // -> Media Playlist (different qualities of the same video)
        // -> Media Segments (ts files of a single video)
        if (depth < 0) {
            throw IllegalArgumentException()
        }

        val playlistResponse =
            app.get(
                playlistStream.streamUrl,
                headers = playlistStream.headers,
                verify = false
            ).text

        val parsed = HlsPlaylistParser.parse(playlistStream.streamUrl, playlistResponse)
        if (parsed != null) {
            // find first with no audio group if audio is required, as otherwise muxing is required
            // as m3u8 files can include separate tracks for dubs/subs
            val variants = if (requireAudio) {
                parsed.variants.filter { it.isPlayableStandalone(parsed) }
            } else {
                parsed.variants.filter { !it.isTrickPlay() }
            }

            if (variants.isEmpty()) {
                throw IllegalStateException(
                    if (requireAudio) "M3u8 contains no video with audio"
                    else "M3u8 contains no video"
                )
            }

            // M3u8 can also include different camera angles (parsed.videos) for the same quality
            // but here the default is used
            val bestVideo = if (selectBest) {
                // Sort by pixels, while this normally is a bad idea if one is -1,
                // in the m3u8 parsing must contains both or neither, so NO_VALUE => 1
                // Tie break on averageBitrate
                variants.maxBy { (it.format.width * it.format.height).toLong() * 1000L + it.format.averageBitrate.toLong() }
            } else {
                variants.minBy { (it.format.width * it.format.height).toLong() * 1000L + it.format.averageBitrate.toLong() }
            }

            val quality = bestVideo.format.height
            return hslLazy(
                playlistStream = M3u8Helper.M3u8Stream(
                    bestVideo.url.toString(),
                    if (quality > 0) quality else null,
                    playlistStream.headers
                ),
                selectBest = selectBest,
                requireAudio = requireAudio,
                depth = depth - 1
            )
        }

        // This is already a "Media Segments" file
        val keyCache = HashMap<String, ByteArray>()
        suspend fun loadKey(rawKeyUri: String, ivRaw: String?): SegmentKey {
            val resolved = resolveUrl(playlistStream.streamUrl, rawKeyUri)
            val keyBytes = keyCache[resolved] ?: run {
                val resp = app.get(resolved, headers = playlistStream.headers, verify = false)
                val body = resp.body
                val bytes = try {
                    if (resp.code !in 200..299) {
                        throw ErrorLoadingException("Failed to fetch HLS decryption key")
                    }
                    body.bytes()
                } finally {
                    body.close()
                }
                if (bytes.size != 16) {
                    throw ErrorLoadingException("Invalid HLS AES-128 key length (${bytes.size})")
                }
                keyCache[resolved] = bytes
                bytes
            }
            val iv = ivRaw?.takeIf { it.isNotBlank() }?.let(::parseHexIv)
            return SegmentKey(keyBytes, iv)
        }

        val parsedParts = parseMediaPlaylist(playlistStream.streamUrl, playlistResponse) { attrs ->
            val method = attrs["METHOD"]?.uppercase() ?: throw UnsupportedHlsEncryptionException("Missing HLS key METHOD")
            when (method) {
                "NONE" -> null
                "AES-128" -> {
                    val uri = attrs["URI"]?.takeIf { it.isNotBlank() }
                        ?: throw ErrorLoadingException("Missing HLS key URI")
                    loadKey(uri, attrs["IV"])
                }
                else -> throw UnsupportedHlsEncryptionException("Unsupported HLS encryption method: $method")
            }
        }

        if (parsedParts.segments.isEmpty()) throw IllegalStateException("M3u8 must contain media pieces")

        val firstKey = parsedParts.segments.firstOrNull { it.key != null }?.key ?: parsedParts.initKey
        val anyEncrypted = parsedParts.initKey != null || parsedParts.segments.any { it.key != null }
        val relativeUrl = getParentLink(playlistStream.streamUrl)

        return LazyHlsDownloadData(
            encryptionData = firstKey?.keyBytes ?: byteArrayOf(),
            encryptionIv = firstKey?.iv ?: byteArrayOf(),
            isEncrypted = anyEncrypted,
            allTsLinks = parsedParts.segments,
            relativeUrl = relativeUrl,
            headers = playlistStream.headers,
            initialization = parsedParts.initialization,
            initKey = parsedParts.initKey,
            mediaSequence = parsedParts.mediaSequence,
            fingerprint = computePlaylistFingerprint(parsedParts.mediaSequence, parsedParts.initialization, parsedParts.segments),
        )
    }

    internal data class ParsedMediaPlaylist(
        val mediaSequence: Long,
        val initialization: TsLink?,
        val initKey: SegmentKey?,
        val segments: List<TsLink>,
    )

    internal suspend fun parseMediaPlaylist(
        base: String,
        text: String,
        resolveKey: suspend (Map<String, String>) -> SegmentKey?,
    ): ParsedMediaPlaylist {
        val parts = mutableListOf<TsLink>()
        var mediaSequence = 0L
        var initialization: TsLink? = null
        var initKey: SegmentKey? = null
        var currentKey: SegmentKey? = null
        var duration: Double? = null
        var mediaPending = false
        var nextRange: String? = null
        fun rangeOf(value: String, previous: LongRange?): LongRange {
            val length = value.substringBefore('@').toLong()
            val offset = value.substringAfter('@', "").toLongOrNull() ?: previous?.let { it.last + 1 } ?: 0L
            require(length > 0 && offset >= 0 && length <= Long.MAX_VALUE - offset)
            return offset until offset + length
        }
        for (rawLine in text.lineSequence()) {
            val line = rawLine.trim()
            when {
                line.startsWith("#EXT-X-MEDIA-SEQUENCE:") -> {
                    mediaSequence = line.substringAfter(':').trim().toLongOrNull() ?: 0L
                }
                line.startsWith("#EXT-X-KEY:") -> {
                    val attrs = parseHlsAttributes(line.substringAfter(':'))
                    currentKey = resolveKey(attrs)
                }
                line.startsWith("#EXT-X-SESSION-KEY:") -> {
                    val attrs = parseHlsAttributes(line.substringAfter(':'))
                    val method = attrs["METHOD"]?.uppercase()
                    if (method != null && method != "NONE" && method != "AES-128") {
                        throw UnsupportedHlsEncryptionException("Unsupported HLS encryption method: $method")
                    }
                }
                line.startsWith("#EXT-X-MAP:") -> {
                    val uri = mapUri.find(line)?.groupValues?.get(1) ?: error("Missing HLS init URI")
                    val range = mapRange.find(line)?.groupValues?.get(1)?.let { rangeOf(it, null) }
                    val fresh = TsLink(resolveUrl(base, uri), null, range)
                    require(initialization == null || initialization == fresh) { "Changing HLS init segments cannot be joined" }
                    initialization = fresh
                    initKey = currentKey
                }
                line.startsWith("#EXTINF:") -> {
                    duration = line.substringAfter(':').substringBefore(',').toDoubleOrNull()
                    mediaPending = true
                }
                line.startsWith("#EXT-X-BYTERANGE:") -> nextRange = line.substringAfter(':')
                line.isNotEmpty() && !line.startsWith('#') && mediaPending -> {
                    val url = resolveUrl(base, line)
                    val previous = parts.lastOrNull()?.takeIf { it.url == url }?.range
                    val seq = mediaSequence + parts.size
                    parts.add(TsLink(url, duration, nextRange?.let { rangeOf(it, previous) }, seq, currentKey))
                    mediaPending = false
                    nextRange = null
                }
            }
        }
        return ParsedMediaPlaylist(mediaSequence, initialization, initKey, parts)
    }

    private val mapUri = Regex("\\bURI=\"([^\"]+)\"")
    private val mapRange = Regex("\\bBYTERANGE=\"([^\"]+)\"")

    internal fun downloadParts(base: String, text: String): Pair<List<TsLink>, TsLink?> {
        val parts = mutableListOf<TsLink>()
        var initialization: TsLink? = null
        var mediaSequence = 0L
        var duration: Double? = null
        var mediaPending = false
        var nextRange: String? = null
        fun rangeOf(value: String, previous: LongRange?): LongRange {
            val length = value.substringBefore('@').toLong()
            val offset = value.substringAfter('@', "").toLongOrNull() ?: previous?.let { it.last + 1 } ?: 0L
            require(length > 0 && offset >= 0 && length <= Long.MAX_VALUE - offset)
            return offset until offset + length
        }
        for (rawLine in text.lineSequence()) {
            val line = rawLine.trim()
            when {
                line.startsWith("#EXT-X-MEDIA-SEQUENCE:") -> {
                    mediaSequence = line.substringAfter(':').trim().toLongOrNull() ?: 0L
                }
                line.startsWith("#EXT-X-MAP:") -> {
                    val uri = mapUri.find(line)?.groupValues?.get(1) ?: error("Missing HLS init URI")
                    val range = mapRange.find(line)?.groupValues?.get(1)?.let { rangeOf(it, null) }
                    val fresh = TsLink(resolveUrl(base, uri), null, range)
                    require(initialization == null || initialization == fresh) { "Changing HLS init segments cannot be joined" }
                    initialization = fresh
                }
                line.startsWith("#EXTINF:") -> {
                    duration = line.substringAfter(':').substringBefore(',').toDoubleOrNull()
                    mediaPending = true
                }
                line.startsWith("#EXT-X-BYTERANGE:") -> nextRange = line.substringAfter(':')
                line.isNotEmpty() && !line.startsWith('#') && mediaPending -> {
                    val url = resolveUrl(base, line)
                    val previous = parts.lastOrNull()?.takeIf { it.url == url }?.range
                    parts.add(TsLink(url, duration, nextRange?.let { rangeOf(it, previous) }, mediaSequence + parts.size))
                    mediaPending = false
                    nextRange = null
                }
            }
        }
        return parts to initialization
    }

    internal fun stripTsPrefix(bytes: ByteArray): ByteArray {
        val packet = 188
        val through = minOf(64 * 1024, bytes.size - 5 * packet)
        for (start in 0..through) {
            if (bytes[start].toInt() != 0x47) continue
            val aligned = (0..4).all { index ->
                val at = start + index * packet
                val control = (bytes[at + 3].toInt() shr 4) and 3
                bytes[at].toInt() == 0x47 && control != 0 &&
                    (control == 1 || (bytes[at + 4].toInt() and 255) <= 183)
            }
            if (aligned) return if (start == 0) bytes else bytes.copyOfRange(start, bytes.size)
        }
        return bytes
    }
}
