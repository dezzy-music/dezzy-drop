/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Basado en AntennaPod (parser/feed), by the AntennaPod contributors.
 * https://github.com/AntennaPod/AntennaPod
 */
package com.mochyy.mochymusic.podcast

import kotlinx.serialization.Serializable
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.jsoup.Jsoup
import org.w3c.dom.Element
import org.xml.sax.InputSource
import org.xml.sax.SAXException
import java.io.StringReader
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.time.Instant
import java.time.OffsetDateTime
import java.util.Locale
import javax.xml.parsers.DocumentBuilderFactory

@Serializable
internal data class PodcastShow(
    val id: String,
    val feed: String,
    val title: String,
    val author: String = "",
    val description: String = "",
    val image: String? = null,
    val category: String = "",
    val speed: Float = 1f,
    val autoDownload: Boolean = false,
    val introSeconds: Int = 0,
)

@Serializable
internal data class PodcastEpisode(
    val id: String,
    val showId: String,
    val title: String,
    val audio: String,
    val image: String? = null,
    val description: String = "",
    val durationMs: Long = 0,
    val published: Long = 0,
    val chapterUrl: String? = null,
    val chapters: List<PodcastChapter> = emptyList(),
    val transcripts: List<PodcastTranscriptLink> = emptyList(),
)

@Serializable
internal data class PodcastChapter(val timeMs: Long, val title: String, val image: String? = null)

@Serializable
internal data class PodcastTranscriptLink(val url: String, val type: String, val language: String = "")

internal data class PodcastFeed(val show: PodcastShow, val episodes: List<PodcastEpisode>)

internal fun podcastId(value: String): String = MessageDigest.getInstance("SHA-256")
    .digest(value.encodeToByteArray()).take(16).joinToString("") { "%02x".format(it.toInt() and 0xff) }

internal fun podcastLink(value: String): String? {
    val raw = value.trim()
    val url = when {
        raw.startsWith("feed:", true) -> raw.substringAfter(':').let {
            if (it.startsWith("//")) "https:$it" else it
        }
        raw.startsWith("podcast:", true) -> raw.substringAfter(':').let {
            if (it.startsWith("//")) "https:$it" else it
        }
        raw.startsWith("pcast:", true) -> raw.substringAfter(':').let {
            if (it.startsWith("//")) "https:$it" else it
        }
        else -> raw
    }
    return url.toHttpUrlOrNull()?.let {
        it.newBuilder().scheme("https").fragment(null).build().toString()
    }
}

internal fun podcastRemoteUrl(base: String, value: String): String? =
    value.trim().takeIf(String::isNotEmpty)?.let { base.toHttpUrlOrNull()?.resolve(it) }
        ?.let { podcastLink(it.toString()) }

internal fun podcastText(source: String): String = Jsoup.parse(source).text()

internal fun podcastTime(value: String): Long? {
    val fields = value.trim().replace(',', '.').split(':')
    if (fields.size !in 1..3) return null
    val seconds = fields.fold(0.0) { total, field ->
        val number = field.toDoubleOrNull()?.takeIf { it.isFinite() && it >= 0 } ?: return null
        total * 60 + number
    }
    return (seconds * 1000).toLong()
}

internal object PodcastFeedReader {
    fun read(xml: String, subscriptionUrl: String, responseUrl: String = subscriptionUrl): PodcastFeed {
        val root = podcastXml(xml)
        val atom = root.localName == "feed"
        val channel = when (root.localName) {
            "rss" -> requireNotNull(root.child("channel"))
            "feed" -> root
            "RDF" -> requireNotNull(root.child("channel"))
            else -> throw IllegalArgumentException("Unsupported feed")
        }
        val title = podcastText(channel.text("title")).ifBlank { throw IllegalArgumentException("Feed without title") }
        val id = podcastId(subscriptionUrl)
        val show = PodcastShow(
            id = id,
            feed = subscriptionUrl,
            title = title,
            author = author(channel),
            description = description(channel),
            image = image(channel, responseUrl),
            category = channel.child("category", "itunes")?.attr("text")
                ?: channel.child("category")?.let { it.attr("term").ifBlank { it.textContent.trim() } }.orEmpty(),
        )
        val items = if (root.localName == "RDF") root else channel
        val episodes = items.elements().filter { it.localName == if (atom) "entry" else "item" }
            .mapNotNull { readEpisode(it, show, responseUrl) }
            .distinctBy { it.id }.sortedByDescending { it.published }.toList()
        return PodcastFeed(show, episodes)
    }

    private fun readEpisode(item: Element, show: PodcastShow, responseUrl: String): PodcastEpisode? {
        val enclosure = item.elements().firstOrNull {
            (it.localName == "enclosure" || it.localName == "link" && it.attr("rel") == "enclosure") &&
                !it.attr("type").startsWith("video/") && !it.attr("type").startsWith("image/")
        } ?: item.elements().firstOrNull { it.localName == "content" && it.matches("media") &&
            (it.attr("medium") == "audio" || it.attr("type").startsWith("audio/")) } ?: return null
        val audio = url(enclosure, responseUrl, enclosure.attr("url").ifBlank { enclosure.attr("href") }) ?: return null
        val guid = item.text("guid").ifBlank { item.text("id") }.ifBlank { audio }
        val title = podcastText(item.text("title")).ifBlank { return null }
        val inline = item.child("chapters", "podlove")?.elements()?.mapNotNull {
            val start = podcastTime(it.attr("start")) ?: return@mapNotNull null
            PodcastChapter(start, it.attr("title"), url(it, responseUrl, it.attr("image")))
        }.orEmpty().distinctBy { it.timeMs }.sortedBy { it.timeMs }.toList()
        val transcripts = item.elements().filter { it.localName == "transcript" && it.matches("podcast") }
            .mapNotNull {
                val link = url(it, responseUrl, it.attr("url")) ?: return@mapNotNull null
                PodcastTranscriptLink(link, it.attr("type"), it.attr("language"))
            }.distinctBy { it.url }.toList()
        return PodcastEpisode(
            id = podcastId("${show.id}|$guid"),
            showId = show.id,
            title = title,
            audio = audio,
            image = image(item, responseUrl) ?: show.image,
            description = description(item),
            durationMs = podcastTime(item.text("duration", "itunes").ifBlank {
                enclosure.attr("duration")
            }) ?: 0,
            published = date(item.text("pubDate").ifBlank { item.text("published") }
                .ifBlank { item.text("updated") }.ifBlank { item.text("date") }),
            chapterUrl = item.child("chapters", "podcast")?.let { url(it, responseUrl, it.attr("url")) },
            chapters = inline,
            transcripts = transcripts,
        )
    }

    private fun author(element: Element): String = podcastText(element.text("author", "itunes")
        .ifBlank { element.child("author")?.text("name").orEmpty() }
        .ifBlank { element.text("author") }.ifBlank { element.text("creator") })

    private fun description(element: Element): String = podcastText(element.text("description")
        .ifBlank { element.text("subtitle") }.ifBlank { element.text("summary") }
        .ifBlank { element.text("encoded") }.ifBlank { element.text("content") })

    private fun image(element: Element, base: String): String? =
        element.child("image", "itunes")?.let { url(it, base, it.attr("href")) }
            ?: element.child("thumbnail", "media")?.let { url(it, base, it.attr("url")) }
            ?: element.child("image")?.child("url")?.let { url(it, base, it.textContent) }
            ?: element.child("logo")?.let { url(it, base, it.textContent) }
            ?: element.child("icon")?.let { url(it, base, it.textContent) }

    private fun date(value: String): Long {
        if (value.isBlank()) return 0
        runCatching { return Instant.parse(value).toEpochMilli() }
        runCatching { return OffsetDateTime.parse(value).toInstant().toEpochMilli() }
        val formats = listOf("EEE, dd MMM yyyy HH:mm:ss Z", "dd MMM yyyy HH:mm:ss Z", "EEE, dd MMM yyyy HH:mm Z")
        return formats.firstNotNullOfOrNull { format ->
            runCatching { SimpleDateFormat(format, Locale.US).parse(value)?.time }.getOrNull()
        } ?: 0
    }

    private fun url(element: Element, base: String, value: String): String? {
        val lineage = generateSequence(element) { it.parentNode as? Element }.toList().asReversed()
        val resolvedBase = lineage.fold(base) { current, node ->
            podcastRemoteUrl(current, node.getAttributeNS("http://www.w3.org/XML/1998/namespace", "base")) ?: current
        }
        return podcastRemoteUrl(resolvedBase, value)
    }

    private fun Element.matches(namespace: String): Boolean {
        val uri = namespaceURI.orEmpty().lowercase(Locale.ROOT)
        return when (namespace) {
            "itunes" -> "/dtds/podcast-1.0.dtd" in uri && "itunes.com" in uri
            "podcast" -> "podcastindex.org/namespace" in uri || "podcastnamespace.org" in uri ||
                "github.com/podcastindex-org/podcast-namespace/" in uri
            "podlove" -> "podlove.org/simple-chapters" in uri
            "media" -> "search.yahoo.com/mrss" in uri
            else -> false
        }
    }

    private fun Element.child(name: String, namespace: String? = null): Element? =
        elements().firstOrNull { it.localName == name && (namespace == null || it.matches(namespace)) }

    private fun Element.text(name: String, namespace: String? = null): String =
        child(name, namespace)?.textContent?.trim().orEmpty()
}

internal fun Element.elements(): Sequence<Element> = sequence {
    var child = firstChild
    while (child != null) {
        if (child is Element) yield(child)
        child = child.nextSibling
    }
}

internal fun Element.attr(name: String): String = getAttribute(name).trim()

internal fun podcastXml(xml: String): Element {
    require(!xml.contains("<!DOCTYPE", ignoreCase = true)) { "DTD is unsupported" }
    val factory = DocumentBuilderFactory.newInstance().apply {
        isNamespaceAware = true
        isExpandEntityReferences = false
    }
    val parser = factory.newDocumentBuilder().apply {
        setEntityResolver { _, _ -> throw SAXException("External entity is unsupported") }
    }
    return parser.parse(InputSource(StringReader(xml.removePrefix("\uFEFF")))).documentElement
}
