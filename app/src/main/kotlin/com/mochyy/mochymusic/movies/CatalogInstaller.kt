package com.mochyy.mochymusic.movies

import android.app.Activity
import com.lagradost.cloudstream3.MainActivity as CloudStreamActivity
import com.lagradost.cloudstream3.APIHolder
import com.lagradost.cloudstream3.PROVIDER_STATUS_DOWN
import com.lagradost.cloudstream3.plugins.PluginManager
import com.lagradost.cloudstream3.ui.settings.extensions.RepositoryData
import com.lagradost.cloudstream3.plugins.RepositoryManager
import com.lagradost.cloudstream3.plugins.SitePlugin
import com.lagradost.cloudstream3.utils.DataStoreHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

/** what a pasted link leads to: the catalogue and the extensions of it that can be installed */
internal class CatalogPreview(val repository: RepositoryData, val plugins: List<SitePlugin>, val adultLeftOut: Boolean) {
    val languages = plugins.mapNotNull { it.language?.trim()?.uppercase(Locale.ROOT) }.filter { it.isNotEmpty() }.distinct()
}

/** [opened] turns true once the streaming page was shown for this install, so it opens by itself only one time */
internal data class CatalogInstall(
    val link: String,
    val total: Int,
    val done: Int = 0,
    val installed: Int = 0,
    val finished: Boolean = false,
    val opened: Boolean = false,
)

/** Installs every extension of a catalogue in one go and leaves its main one as the first page of Dezzy Stream. */
internal object CatalogInstaller {
    private const val AT_ONCE = 4

    // outlives the screen: leaving it does not cut an install in half
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val current = MutableStateFlow<CatalogInstall?>(null)
    val state = current.asStateFlow()

    /** the folder of the catalogue just installed and its extensions, best first, until Stream has loaded them */
    @Volatile
    private var pendingHome: Pair<String, List<String>>? = null
    private var listening = false

    suspend fun preview(raw: String): CatalogPreview? {
        val data = findMovieRepository(raw) ?: return null
        val all = IncludedExtensions.catalog(data).distinctBy { it.internalName }.filter { it.status != PROVIDER_STATUS_DOWN }
        val (adult, rest) = all.partition { it.tvTypes?.contains("NSFW") == true }
        return CatalogPreview(data, rest, adult.isNotEmpty())
    }

    fun installedCount(context: android.content.Context, link: String): Int =
        File(File(context.filesDir, RepositoryManager.ONLINE_PLUGINS_FOLDER), PluginManager.getPluginSanitizedFileName(link))
            .listFiles { f -> f.extension == "cs3" }?.size ?: 0

    fun start(activity: Activity, catalog: CatalogPreview) {
        val repo = catalog.repository
        val running = current.value
        if (running != null && !running.finished) return
        current.value = CatalogInstall(repo.url, catalog.plugins.size)
        scope.launch {
            val ok = runCatching {
                IncludedExtensions.add(activity, repo)
                val gate = Semaphore(AT_ONCE)
                coroutineScope {
                    catalog.plugins.forEach { plugin ->
                        launch {
                            val good = gate.withPermit { install(activity, plugin, repo.url) }
                            current.update { it?.copy(done = it.done + 1, installed = it.installed + if (good) 1 else 0) }
                        }
                    }
                }
            }.isSuccess
            if (ok && (current.value?.installed ?: 0) > 0) chooseHome(activity, repo.url, ranked(activity, catalog.plugins))
            current.update { it?.copy(finished = true) }
        }
    }

    fun markOpened() = current.update { it?.copy(opened = true) }

    fun forget() = current.update { if (it?.finished == true) null else it }

    // the file is only saved here: Stream loads it when it opens, some extensions need its own page to start
    private suspend fun install(activity: Activity, plugin: SitePlugin, repositoryUrl: String): Boolean {
        if (PluginManager.getPluginPath(activity, plugin.internalName, repositoryUrl).exists()) return true
        if (movieRepositoryAddress(plugin.url) == null) return false
        return runCatching {
            PluginManager.downloadPlugin(activity, plugin.url, plugin.fileHash, plugin.internalName, repositoryUrl, false)
        }.getOrDefault(false)
    }

    /** the person's language first, then sources for several languages, then English; films and series before anything else */
    private fun ranked(context: android.content.Context, plugins: List<SitePlugin>): List<SitePlugin> {
        val mine = LiveTv.choice(context)?.language?.takeIf { it.isNotEmpty() } ?: Locale.getDefault().language
        fun language(p: SitePlugin): Int {
            val code = p.language?.lowercase(Locale.ROOT)?.substringBefore('-').orEmpty()
            return when (code) {
                mine.lowercase(Locale.ROOT) -> 0
                "", "un", "none", "all", "multi" -> 1
                "en" -> 2
                else -> 3
            }
        }
        fun kind(p: SitePlugin): Int = when {
            p.tvTypes.isNullOrEmpty() -> 1
            p.tvTypes.orEmpty().any { it.equals("Movie", true) || it.equals("TvSeries", true) } -> 0
            else -> 2
        }
        return plugins.sortedWith(compareBy({ kind(it) }, { language(it) }, { if (it.status == 1) 0 else 1 }))
    }

    private suspend fun chooseHome(context: android.content.Context, repositoryUrl: String, best: List<SitePlugin>) = withContext(Dispatchers.IO) {
        val here = best.filter { PluginManager.getPluginPath(context, it.internalName, repositoryUrl).exists() }
        val first = here.firstOrNull() ?: return@withContext
        pendingHome = PluginManager.getPluginSanitizedFileName(repositoryUrl) to here.map { PluginManager.getPluginSanitizedFileName(it.internalName) }
        // Stream loads the extension with this name before the others, so its page shows up sooner
        runCatching { DataStoreHelper.currentHomePage = first.internalName.replace("provider", "", ignoreCase = true) }
        synchronized(this@CatalogInstaller) {
            if (!listening) {
                listening = true
                CloudStreamActivity.afterPluginsLoadedEvent += ::settleHome
            }
        }
    }

    // once everything is loaded the real names are known: keep the guess if it was right, or use the best one that has a front page
    private fun settleHome(@Suppress("UNUSED_PARAMETER") force: Boolean) {
        val (folder, files) = pendingHome ?: return
        runCatching {
            val apis = APIHolder.apis.filter { it.hasMainPage && it.sourcePlugin?.contains(folder) == true }
            if (apis.isEmpty()) return
            pendingHome = null
            val best = files.firstNotNullOfOrNull { file -> apis.firstOrNull { it.sourcePlugin?.endsWith("$file.cs3") == true } } ?: apis.first()
            DataStoreHelper.currentHomePage = best.name
        }
    }
}
