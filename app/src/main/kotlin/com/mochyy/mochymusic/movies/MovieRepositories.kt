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

internal suspend fun installMovieRepository(repository: RepositoryData) {
    withContext(Dispatchers.IO) {
        RepositoryManager.addRepository(repository)
    }
}
