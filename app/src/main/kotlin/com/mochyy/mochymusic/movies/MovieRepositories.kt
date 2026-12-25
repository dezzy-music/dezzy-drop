package com.mochyy.mochymusic.movies

import com.lagradost.cloudstream3.plugins.RepositoryManager
import com.lagradost.cloudstream3.ui.settings.extensions.RepositoryData
import com.mochyy.mochymusic.modules.security.ModuleUrlGuard
import com.mochyy.mochymusic.modules.web.sectionMedia
import com.mochyy.mochymusic.modules.web.sectionMediaHttp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

internal fun movieRepositoryAddress(raw: String): String? {
    val candidate = raw.trim().let {
        if (!it.startsWith("cloudstreamrepo://", ignoreCase = true)) it
        else it.substringAfter("://").let { rest -> if (rest.startsWith("https://")) rest else "https://$rest" }
    }
    return sectionMedia(candidate)
}

internal suspend fun readMovieRepository(raw: String): RepositoryData? = withContext(Dispatchers.IO) {
    val url = movieRepositoryAddress(raw) ?: return@withContext null
    val manifest = runCatching {
        ModuleUrlGuard.fetchCappedText(sectionMediaHttp, url, 256 * 1024)?.let(::JSONObject)
    }.getOrNull() ?: return@withContext null
    val lists = manifest.optJSONArray("pluginLists") ?: return@withContext null
    if (manifest.optInt("manifestVersion") < 1 || lists.length() !in 1..50) return@withContext null
    if ((0 until lists.length()).any { sectionMedia(lists.optString(it)) == null }) return@withContext null
    val name = manifest.optString("name").trim().take(100).takeIf { it.isNotBlank() } ?: return@withContext null
    RepositoryData(sectionMedia(manifest.optString("iconUrl")), name, url, manifest.optString("description").take(450))
}

private val PastedAddress = Regex("""(?:https?|cloudstreamrepo)://\S+""", RegexOption.IGNORE_CASE)
private val ShortCode = Regex("^!?[A-Za-z0-9_-]{2,40}$")
private val GithubPage = Regex("""^(?:https?://)?(?:www\.)?github\.com/([^/\s]+)/([^/\s?#]+)(?:/(?:blob|raw)/([^\s?#]+))?.*$""", RegexOption.IGNORE_CASE)

/**
 * Finds the repository behind whatever a person copied from the wiki: the install link, the plain link, a short code
 * or the GitHub page of the catalogue (its file is then looked for in the places those catalogues normally keep it).
 */
internal suspend fun findMovieRepository(raw: String): RepositoryData? = withContext(Dispatchers.IO) {
    val text = raw.trim()
    if (text.isEmpty()) return@withContext null
    val github = GithubPage.find(text)
    if (github != null) {
        val (owner, repo, file) = github.destructured
        val base = "https://raw.githubusercontent.com/$owner/${repo.removeSuffix(".git")}/"
        val places = if (file.isNotEmpty()) listOf(file) else listOf("builds/repo.json", "master/repo.json", "main/repo.json", "repo/repo.json", "builds/CS.json", "builds/${repo.removeSuffix(".git")}.json")
        return@withContext places.firstNotNullOfOrNull { readMovieRepository(base + it) }
    }
    val link = when {
        ShortCode.matches(text) -> runCatching { RepositoryManager.parseRepoUrl(text) }.getOrNull()
        text.startsWith("https://cs.repo/", ignoreCase = true) -> runCatching { RepositoryManager.parseRepoUrl(text) }.getOrNull()
        else -> PastedAddress.find(text)?.value ?: "https://$text"
    } ?: return@withContext null
    readMovieRepository(link)
}

internal suspend fun installMovieRepository(repository: RepositoryData) {
    withContext(Dispatchers.IO) {
        RepositoryManager.addRepository(repository)
    }
}

/** Read-only list of valid `https://` repository URLs currently installed in Dezzy Stream. */
internal fun installedMovieRepositories(): List<String> =
    runCatching { RepositoryManager.getRepositories() }
        .getOrDefault(emptyArray())
        .mapNotNull { movieRepositoryAddress(it.url) }
        .distinct()
