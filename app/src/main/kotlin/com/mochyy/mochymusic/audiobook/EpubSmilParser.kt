package com.mochyy.mochymusic.audiobook

import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.File
import java.io.InputStream
import java.io.StringReader
import java.util.zip.ZipFile
import kotlin.math.roundToLong

data class SmilParEntry(
    val id: String?,
    val textSrc: String,
    val textFragmentId: String?,
    val audioSrc: String,
    val clipBeginMs: Long,
    val clipEndMs: Long,
)

/**
 * Parses EPUB 3 archives with Media Overlays (.smil) using only standard java.util.zip and XmlPullParser.
 */
object EpubSmilParser {

    fun parseSmilXml(input: InputStream): List<SmilParEntry> {
        val factory = runCatching {
            XmlPullParserFactory.newInstance().apply { isNamespaceAware = false }
        }.getOrNull()
        if (factory == null) {
            return parseSmilWithDomFallback(input)
        }
        val parser = runCatching { factory.newPullParser() }.getOrNull()
            ?: return parseSmilWithDomFallback(input)
        parser.setInput(input, "UTF-8")

        val entries = mutableListOf<SmilParEntry>()
        var inPar = false
        var parId: String? = null
        var textSrc: String? = null
        var audioSrc: String? = null
        var clipBeginMs = 0L
        var clipEndMs = 0L

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    val tag = localTagName(parser.name)
                    when (tag) {
                        "par" -> {
                            inPar = true
                            parId = parser.getAttributeValue(null, "id")
                            textSrc = null
                            audioSrc = null
                            clipBeginMs = 0L
                            clipEndMs = 0L
                        }
                        "text" -> if (inPar) {
                            textSrc = parser.getAttributeValue(null, "src")
                        }
                        "audio" -> if (inPar) {
                            audioSrc = parser.getAttributeValue(null, "src")
                            clipBeginMs = parseSmilClockMs(parser.getAttributeValue(null, "clipBegin"))
                            clipEndMs = parseSmilClockMs(parser.getAttributeValue(null, "clipEnd"))
                        }
                    }
                }
                XmlPullParser.END_TAG -> {
                    if (localTagName(parser.name) == "par" && inPar) {
                        val tSrc = textSrc
                        val aSrc = audioSrc
                        if (!tSrc.isNullOrBlank() && !aSrc.isNullOrBlank()) {
                            val hashIdx = tSrc.indexOf('#')
                            val filePart = if (hashIdx >= 0) tSrc.substring(0, hashIdx) else tSrc
                            val fragPart = if (hashIdx >= 0) tSrc.substring(hashIdx + 1) else null
                            entries.add(
                                SmilParEntry(
                                    id = parId,
                                    textSrc = filePart,
                                    textFragmentId = fragPart,
                                    audioSrc = aSrc,
                                    clipBeginMs = clipBeginMs,
                                    clipEndMs = clipEndMs.coerceAtLeast(clipBeginMs),
                                )
                            )
                        }
                        inPar = false
                    }
                }
            }
            event = parser.next()
        }
        return entries
    }

    private fun parseSmilWithDomFallback(input: InputStream): List<SmilParEntry> {
        val doc = javax.xml.parsers.DocumentBuilderFactory.newInstance()
            .apply { isNamespaceAware = false }
            .newDocumentBuilder()
            .parse(input)
        val parNodes = doc.getElementsByTagName("par")
        val entries = mutableListOf<SmilParEntry>()
        for (i in 0 until parNodes.length) {
            val parEl = parNodes.item(i) as? org.w3c.dom.Element ?: continue
            val parId = parEl.getAttribute("id").takeIf { it.isNotBlank() }
            val textEl = parEl.getElementsByTagName("text").item(0) as? org.w3c.dom.Element
            val audioEl = parEl.getElementsByTagName("audio").item(0) as? org.w3c.dom.Element
            val tSrc = textEl?.getAttribute("src").orEmpty()
            val aSrc = audioEl?.getAttribute("src").orEmpty()
            if (tSrc.isNotBlank() && aSrc.isNotBlank()) {
                val hashIdx = tSrc.indexOf('#')
                val filePart = if (hashIdx >= 0) tSrc.substring(0, hashIdx) else tSrc
                val fragPart = if (hashIdx >= 0) tSrc.substring(hashIdx + 1) else null
                val beginMs = parseSmilClockMs(audioEl?.getAttribute("clipBegin"))
                val endMs = parseSmilClockMs(audioEl?.getAttribute("clipEnd")).coerceAtLeast(beginMs)
                entries.add(
                    SmilParEntry(
                        id = parId,
                        textSrc = filePart,
                        textFragmentId = fragPart,
                        audioSrc = aSrc,
                        clipBeginMs = beginMs,
                        clipEndMs = endMs,
                    )
                )
            }
        }
        return entries
    }

    /**
     * Parses SMIL clock values:
     * - "123.45s", "1234ms", "0:01:23.450", "01:23.4", "45.2"
     */
    fun parseSmilClockMs(raw: String?): Long {
        if (raw.isNullOrBlank()) return 0L
        val s = raw.trim().lowercase()
        return when {
            s.endsWith("ms") -> s.removeSuffix("ms").trim().toDoubleOrNull()?.roundToLong() ?: 0L
            s.endsWith("s") -> ((s.removeSuffix("s").trim().toDoubleOrNull() ?: 0.0) * 1000.0).roundToLong()
            s.endsWith("min") -> ((s.removeSuffix("min").trim().toDoubleOrNull() ?: 0.0) * 60_000.0).roundToLong()
            s.endsWith("h") -> ((s.removeSuffix("h").trim().toDoubleOrNull() ?: 0.0) * 3_600_000.0).roundToLong()
            ':' in s -> {
                val parts = s.split(':')
                when (parts.size) {
                    3 -> {
                        val h = parts[0].toDoubleOrNull() ?: 0.0
                        val m = parts[1].toDoubleOrNull() ?: 0.0
                        val sec = parts[2].toDoubleOrNull() ?: 0.0
                        ((h * 3600.0 + m * 60.0 + sec) * 1000.0).roundToLong()
                    }
                    2 -> {
                        val m = parts[0].toDoubleOrNull() ?: 0.0
                        val sec = parts[1].toDoubleOrNull() ?: 0.0
                        ((m * 60.0 + sec) * 1000.0).roundToLong()
                    }
                    else -> 0L
                }
            }
            else -> ((s.toDoubleOrNull() ?: 0.0) * 1000.0).roundToLong()
        }
    }

    /**
     * Parses an EPUB 3 file on disk, extracts its audio & cover into [bookMediaDir],
     * and returns an [Audiobook] with [SyncType.EXACT_SMIL] if media overlays exist.
     */
    fun parseEpubFile(
        epubFile: File,
        bookId: String,
        bookMediaDir: File,
        fallbackTitle: String,
    ): Audiobook {
        bookMediaDir.mkdirs()
        ZipFile(epubFile).use { zip ->
            val containerEntry = zip.getEntry("META-INF/container.xml")
                ?: error("Invalid EPUB: missing META-INF/container.xml")
            val opfPath = zip.getInputStream(containerEntry).use { parseContainerOpfPath(it) }
                ?: error("Invalid EPUB: missing rootfile in container.xml")

            val opfDir = parentDir(opfPath)
            val opfEntry = zip.getEntry(opfPath) ?: error("Invalid EPUB: missing $opfPath")
            val opf = zip.getInputStream(opfEntry).use { parseOpf(it) }

            // Extract cover if present
            var coverFilePath: String? = null
            val coverItem = opf.coverItemId?.let { opf.manifest[it] }
                ?: opf.manifest.values.firstOrNull { it.properties?.contains("cover-image") == true }
            if (coverItem != null) {
                val resolvedCover = resolvePath(opfDir, coverItem.href)
                zip.getEntry(resolvedCover)?.let { entry ->
                    val ext = resolvedCover.substringAfterLast('.', "jpg")
                    val outCover = File(bookMediaDir, "cover.$ext")
                    zip.getInputStream(entry).use { input -> outCover.outputStream().use { input.copyTo(it) } }
                    coverFilePath = outCover.absolutePath
                }
            }

            val chapters = mutableListOf<AudiobookChapter>()
            val extractedAudioCache = mutableMapOf<String, String>()
            val xhtmlFragmentCache = mutableMapOf<String, Map<String, FragmentText>>()

            opf.spineIds.forEachIndexed { spineIdx, itemId ->
                val item = opf.manifest[itemId] ?: return@forEachIndexed
                val overlayId = item.mediaOverlay ?: return@forEachIndexed
                val overlayItem = opf.manifest[overlayId] ?: return@forEachIndexed
                val smilPath = resolvePath(opfDir, overlayItem.href)
                val smilEntry = zip.getEntry(smilPath) ?: return@forEachIndexed
                val smilDir = parentDir(smilPath)

                val parList = zip.getInputStream(smilEntry).use { parseSmilXml(it) }
                if (parList.isEmpty()) return@forEachIndexed

                val firstAudioPath = resolvePath(smilDir, parList.first().audioSrc)
                val localAudioUri = extractedAudioCache.getOrPut(firstAudioPath) {
                    val audioZipEntry = zip.getEntry(firstAudioPath) ?: return@getOrPut ""
                    val safeName = "ch_${chapters.size}_${firstAudioPath.substringAfterLast('/')}"
                    val outFile = File(bookMediaDir, safeName)
                    if (!outFile.exists()) {
                        zip.getInputStream(audioZipEntry).use { input -> outFile.outputStream().use { input.copyTo(it) } }
                    }
                    outFile.toURI().toString()
                }
                if (localAudioUri.isBlank()) return@forEachIndexed

                // Resolve XHTML fragments for each <par>
                val resolvedFragments = mutableListOf<ResolvedPar>()
                for (par in parList) {
                    val xhtmlPath = resolvePath(smilDir, par.textSrc)
                    val fragMap = xhtmlFragmentCache.getOrPut(xhtmlPath) {
                        zip.getEntry(xhtmlPath)?.let { ze ->
                            zip.getInputStream(ze).use { parseXhtmlFragments(it) }
                        } ?: emptyMap()
                    }
                    val frag = par.textFragmentId?.let { fragMap[it] }
                    val txt = frag?.text?.trim().orEmpty()
                    if (txt.isNotEmpty()) {
                        resolvedFragments.add(
                            ResolvedPar(
                                id = par.id ?: "p_${resolvedFragments.size}",
                                text = txt,
                                paragraphIndex = frag?.paragraphIndex ?: 0,
                                startMs = par.clipBeginMs,
                                endMs = par.clipEndMs,
                            )
                        )
                    }
                }

                val sentences = buildSentencesFromPars(resolvedFragments)
                val maxEndMs = parList.maxOfOrNull { it.clipEndMs } ?: 0L
                val title = resolvedFragments.firstOrNull()?.text?.take(48)
                    ?.let { if (it.length == 48) "$it…" else it }
                    ?: "Chapter ${chapters.size + 1}"
                val wordCount = sentences.sumOf { it.text.split(' ').size }
                val pages = (wordCount / 260).coerceAtLeast(if (sentences.isNotEmpty()) 1 else 0)

                chapters.add(
                    AudiobookChapter(
                        id = "${bookId}_ch_${chapters.size}",
                        index = chapters.size,
                        title = title,
                        audioUrl = localAudioUri,
                        durationMs = maxEndMs,
                        sentences = sentences,
                        pageCountEstimate = pages,
                    )
                )
            }

            val totalDuration = chapters.sumOf { it.durationMs }
            val totalPages = chapters.sumOf { it.pageCountEstimate }
            val hasSmil = chapters.any { it.sentences.isNotEmpty() }

            return Audiobook(
                id = bookId,
                title = opf.title?.takeIf { it.isNotBlank() } ?: fallbackTitle,
                author = opf.author?.takeIf { it.isNotBlank() } ?: "Unknown",
                narrator = opf.narrator?.takeIf { it.isNotBlank() } ?: "EPUB 3",
                coverUrl = coverFilePath?.let { File(it).toURI().toString() },
                description = opf.description,
                language = opf.language,
                chapters = chapters,
                syncType = if (hasSmil) SyncType.EXACT_SMIL else SyncType.AUDIO_ONLY,
                totalDurationMs = totalDuration,
                totalPages = totalPages,
                source = AudiobookSource.LOCAL_EPUB,
                localPath = epubFile.absolutePath,
            )
        }
    }

    private data class ResolvedPar(
        val id: String,
        val text: String,
        val paragraphIndex: Int,
        val startMs: Long,
        val endMs: Long,
    )

    private fun buildSentencesFromPars(pars: List<ResolvedPar>): List<AudiobookSentence> {
        if (pars.isEmpty()) return emptyList()
        // Detect if SMIL is word-level (majority of fragments have no spaces)
        val singleWordRatio = pars.count { !it.text.contains(' ') }.toFloat() / pars.size.toFloat()
        if (singleWordRatio < 0.6f) {
            return pars.mapIndexed { idx, p ->
                AudiobookSentence(
                    id = p.id.ifBlank { "s_$idx" },
                    text = p.text,
                    paragraphIndex = p.paragraphIndex,
                    startMs = p.startMs,
                    endMs = p.endMs,
                    words = emptyList(),
                )
            }
        }

        // Group word-level <par>s into sentences with word timings
        val sentences = mutableListOf<AudiobookSentence>()
        var currentWords = mutableListOf<AudiobookWord>()
        var currentPara = pars.first().paragraphIndex

        fun flushSentence() {
            if (currentWords.isEmpty()) return
            sentences.add(
                AudiobookSentence(
                    id = "s_${sentences.size}",
                    text = currentWords.joinToString(" ") { it.text },
                    paragraphIndex = currentPara,
                    startMs = currentWords.first().startMs,
                    endMs = currentWords.last().endMs,
                    words = currentWords.toList(),
                )
            )
            currentWords = mutableListOf()
        }

        for (p in pars) {
            if (currentWords.isNotEmpty() && p.paragraphIndex != currentPara) {
                flushSentence()
            }
            if (currentWords.isEmpty()) {
                currentPara = p.paragraphIndex
            }
            currentWords.add(AudiobookWord(text = p.text, startMs = p.startMs, endMs = p.endMs))
            val lastChar = p.text.lastOrNull()
            if (lastChar == '.' || lastChar == '!' || lastChar == '?' || lastChar == '…') {
                flushSentence()
            }
        }
        flushSentence()
        return sentences
    }

    private data class OpfManifestItem(
        val id: String,
        val href: String,
        val mediaType: String?,
        val mediaOverlay: String?,
        val properties: String?,
    )

    private data class OpfData(
        val title: String? = null,
        val author: String? = null,
        val narrator: String? = null,
        val language: String? = null,
        val description: String? = null,
        val coverItemId: String? = null,
        val manifest: Map<String, OpfManifestItem> = emptyMap(),
        val spineIds: List<String> = emptyList(),
    )

    private fun parseContainerOpfPath(input: InputStream): String? {
        val factory = XmlPullParserFactory.newInstance().apply { isNamespaceAware = false }
        val parser = factory.newPullParser()
        parser.setInput(input, "UTF-8")
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG && localTagName(parser.name) == "rootfile") {
                return parser.getAttributeValue(null, "full-path")
            }
            event = parser.next()
        }
        return null
    }

    private fun parseOpf(input: InputStream): OpfData {
        val factory = XmlPullParserFactory.newInstance().apply { isNamespaceAware = false }
        val parser = factory.newPullParser()
        parser.setInput(input, "UTF-8")

        var title: String? = null
        var author: String? = null
        var language: String? = null
        var description: String? = null
        var coverId: String? = null
        val manifest = linkedMapOf<String, OpfManifestItem>()
        val spine = mutableListOf<String>()

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG) {
                when (localTagName(parser.name)) {
                    "title" -> if (title == null) title = safeNextText(parser)
                    "creator" -> if (author == null) author = safeNextText(parser)
                    "language" -> if (language == null) language = safeNextText(parser)
                    "description" -> if (description == null) description = safeNextText(parser)
                    "meta" -> {
                        if (parser.getAttributeValue(null, "name") == "cover") {
                            coverId = parser.getAttributeValue(null, "content")
                        }
                    }
                    "item" -> {
                        val id = parser.getAttributeValue(null, "id")
                        val href = parser.getAttributeValue(null, "href")
                        if (!id.isNullOrBlank() && !href.isNullOrBlank()) {
                            manifest[id] = OpfManifestItem(
                                id = id,
                                href = href,
                                mediaType = parser.getAttributeValue(null, "media-type"),
                                mediaOverlay = parser.getAttributeValue(null, "media-overlay"),
                                properties = parser.getAttributeValue(null, "properties"),
                            )
                        }
                    }
                    "itemref" -> {
                        val idref = parser.getAttributeValue(null, "idref")
                        if (!idref.isNullOrBlank()) spine.add(idref)
                    }
                }
            }
            event = parser.next()
        }
        return OpfData(
            title = title,
            author = author,
            language = language,
            description = description,
            coverItemId = coverId,
            manifest = manifest,
            spineIds = spine,
        )
    }

    private data class FragmentText(val text: String, val paragraphIndex: Int)

    private fun parseXhtmlFragments(input: InputStream): Map<String, FragmentText> {
        val raw = input.bufferedReader(Charsets.UTF_8).readText()
        val result = linkedMapOf<String, FragmentText>()
        val factory = XmlPullParserFactory.newInstance().apply { isNamespaceAware = false }
        val parser = factory.newPullParser()
        runCatching {
            parser.setFeature("http://xmlpull.org/v1/doc/features.html#relaxed", true)
        }
        parser.setInput(StringReader(raw))

        val idStack = mutableListOf<Pair<String?, StringBuilder>>()
        var paragraphIndex = 0
        var inParagraph = false

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    val tag = localTagName(parser.name).lowercase()
                    if (tag == "p" || tag == "h1" || tag == "h2" || tag == "h3" || tag == "li") {
                        inParagraph = true
                    }
                    val id = parser.getAttributeValue(null, "id")
                    idStack.add(id to StringBuilder())
                }
                XmlPullParser.TEXT -> {
                    val t = parser.text ?: ""
                    if (t.isNotEmpty()) {
                        for (pair in idStack) {
                            pair.second.append(t)
                        }
                    }
                }
                XmlPullParser.END_TAG -> {
                    val tag = localTagName(parser.name).lowercase()
                    if (idStack.isNotEmpty()) {
                        val (id, sb) = idStack.removeAt(idStack.lastIndex)
                        if (!id.isNullOrBlank()) {
                            val clean = sb.toString().replace(Regex("\\s+"), " ").trim()
                            if (clean.isNotEmpty()) {
                                result[id] = FragmentText(clean, paragraphIndex)
                            }
                        }
                    }
                    if ((tag == "p" || tag == "h1" || tag == "h2" || tag == "h3" || tag == "li") && inParagraph) {
                        paragraphIndex++
                        inParagraph = false
                    }
                }
            }
            event = runCatching { parser.next() }.getOrDefault(XmlPullParser.END_DOCUMENT)
        }
        return result
    }

    private fun safeNextText(parser: XmlPullParser): String? =
        runCatching { parser.nextText()?.trim() }.getOrNull()

    private fun localTagName(name: String?): String =
        name?.substringAfter(':') ?: ""

    private fun parentDir(path: String): String {
        val idx = path.lastIndexOf('/')
        return if (idx >= 0) path.substring(0, idx) else ""
    }

    private fun resolvePath(baseDir: String, relative: String): String {
        val cleanRel = relative.removePrefix("./")
        if (baseDir.isEmpty()) return cleanRel
        val parts = (baseDir.split('/') + cleanRel.split('/')).toMutableList()
        val resolved = mutableListOf<String>()
        for (p in parts) {
            when (p) {
                "", "." -> Unit
                ".." -> if (resolved.isNotEmpty()) resolved.removeAt(resolved.lastIndex)
                else -> resolved.add(p)
            }
        }
        return resolved.joinToString("/")
    }
}
