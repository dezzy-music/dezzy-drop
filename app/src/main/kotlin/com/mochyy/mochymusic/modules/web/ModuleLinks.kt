// reading a pasted link as the exact json file it points to, whatever the file is called, and telling what kind of json it turned out to be

package com.mochyy.mochymusic.modules.web

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

internal object ModuleLinks {

    /** what a json file said it was */
    sealed interface Kind {
        /** a module that says what it brings: resources, a look, audio, a service address or code */
        data class Module(val manifest: WebModuleManifest) : Kind
        /** a website's own manifest, made for installing it to a home screen */
        data object Website : Kind
        /** a list of links to modules, to be added together */
        data class Links(val links: List<String>) : Kind
        /** valid json that doesn't say what it does */
        data object Unknown : Kind
        /** not json at all, a web page for one */
        data object NotJson : Kind
    }

    // strict on purpose: a web page must never read as json
    private val json = Json

    private val BlobLink = Regex("^(?:https?://)?(?:www\\.)?github\\.com/([^/?#]+)/([^/?#]+)/(?:blob|raw)/([^#]+)", RegexOption.IGNORE_CASE)
    private val GistLink = Regex("^(?:https?://)?gist\\.github\\.com/([^/?#]+)/([0-9a-f]+)(?:[/?#].*)?$", RegexOption.IGNORE_CASE)
    private const val GistRawHost = "gist.githubusercontent.com"
    private const val MaxLinks = 20

    /**
     * the link the way the web serves the file itself: a github page for a file becomes its raw address, a gist becomes its raw file.
     * a query like ?raw=1 or ?dl=1 stays; anything else is left exactly as it was
     */
    fun normalize(link: String): String {
        val text = link.trim()
        BlobLink.find(text)?.destructured?.let { (owner, repo, rest) -> return "https://raw.githubusercontent.com/$owner/$repo/$rest".substringBefore('#') }
        // a gist link that already names its raw file is fine as it is
        if (text.contains("gist.github.com", ignoreCase = true) && !text.substringBefore('?').contains("/raw", ignoreCase = true)) {
            GistLink.find(text)?.destructured?.let { (user, id) -> return "https://$GistRawHost/$user/$id/raw" }
        }
        return text
    }

    /**
     * the exact file a (normalized) link names, or null when it names a folder or a site: a path ending in .json, or a gist's raw file.
     * [base] is what [WebModuleManifest.baseOf] made of it, so a link typed without https:// gets the same one
     */
    fun exactFile(address: String, base: String): String? {
        var text = address.trim().substringBefore('#')
        if (text.isEmpty()) return null
        if (!text.contains("://")) text = base.substringBefore("://") + "://" + text
        val path = text.substringAfter("://").substringBefore('?')
        val host = path.substringBefore('/').lowercase()
        val isFile = path.endsWith(".json", ignoreCase = true) || (host == GistRawHost && path.trimEnd('/').endsWith("/raw"))
        return text.takeIf { isFile && path.contains('/') }
    }

    fun classify(text: String): Kind {
        val root = runCatching { json.parseToJsonElement(text) }.getOrNull() ?: return Kind.NotJson
        if (root is JsonArray) return linksIn(root)?.let { Kind.Links(it) } ?: Kind.Unknown
        if (root !is JsonObject) return Kind.Unknown
        if (WebModuleManifest.isWebsite(text)) return Kind.Website
        val manifest = WebModuleManifest.parse(text)
        if (manifest != null && (manifest.resourceNames.isNotEmpty() || manifest.changesLook || manifest.bringsAudio || manifest.url != null || manifest.code != null)) {
            return Kind.Module(manifest)
        }
        for (key in listOf("sources", "modules", "links")) {
            (root[key] as? JsonArray)?.let { array -> linksIn(array)?.let { return Kind.Links(it) } }
        }
        return Kind.Unknown
    }

    // each entry is a link, or an object with its link in "manifest", "url" or "link", or a github project in "repo"
    private fun linksIn(array: JsonArray): List<String>? = array.mapNotNull(::linkOf).distinct().take(MaxLinks).takeIf { it.isNotEmpty() }

    private fun linkOf(element: JsonElement): String? {
        fun text(value: JsonElement?) = (value as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() && it.length <= 2048 }
        text(element)?.let { return it.takeIf(::isWebLink) }
        val item = element as? JsonObject ?: return null
        listOf("manifest", "url", "link").firstNotNullOfOrNull { text(item[it]) }?.let { return it.takeIf(::isWebLink) }
        return text(item["repo"])?.takeIf { Regex("[\\w.-]+/[\\w.-]+").matches(it) }?.let { "https://github.com/$it" }
    }

    private fun isWebLink(text: String) = text.startsWith("https://", ignoreCase = true) || text.startsWith("http://", ignoreCase = true)
}
