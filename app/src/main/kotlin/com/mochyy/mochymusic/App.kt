// App.kt — Dezzy (started life as a fork of Mochy Music: https://github.com/realidkroo/mochy-music)

package com.mochyy.mochymusic

import com.mochyy.mochymusic.social.SocialFeatures

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import androidx.datastore.preferences.core.edit
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.disk.DiskCache
import coil3.disk.directory
import coil3.memory.MemoryCache
import coil3.svg.SvgDecoder
import coil3.request.CachePolicy
import coil3.request.allowHardware
import coil3.request.crossfade
import com.mochyy.mochymusic.backend.CatalogBackend
import com.mochyy.mochymusic.module.catalog.CatalogLocale
import com.mochyy.mochymusic.module.catalog.IpVersion
import com.mochyy.mochymusic.module.catalog.extractBrandPageId
import com.mochyy.mochymusic.module.catalog.normalizeDataSyncId
import com.mochyy.mochymusic.constants.*
import com.mochyy.mochymusic.di.ApplicationScope
import com.mochyy.mochymusic.i18n.AppLanguage
import com.mochyy.mochymusic.i18n.contentLanguageFor
import com.mochyy.mochymusic.extensions.toEnum
import com.mochyy.mochymusic.ui.theme.AppFonts
import com.mochyy.mochymusic.utils.CrashHandler
import com.mochyy.mochymusic.utils.PreferencesCache
import com.mochyy.mochymusic.utils.dataStore
import com.mochyy.mochymusic.utils.AppProxy
import com.mochyy.mochymusic.utils.isMainProcess
import com.mochyy.mochymusic.utils.reportException
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collectIndexed
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import timber.log.Timber
import javax.inject.Inject
import com.mochyy.mochymusic.link.isLowRamDevice
import com.mochyy.mochymusic.link.isTelevision

// one character from each system fallback font titles commonly reach for: japanese, chinese, korean, emoji
private const val FallbackFontWarmup = "あ漢한😀"

@HiltAndroidApp
class App : Application(), SingletonImageLoader.Factory {

    @Inject
    @ApplicationScope
    lateinit var applicationScope: CoroutineScope

    @Inject
    lateinit var musicDatabase: com.mochyy.mochymusic.db.MusicDatabase

    @Inject
    lateinit var videoMembersOnlyFilter: com.mochyy.mochymusic.video.data.contentfilter.MembersOnlyFilter

    // only built once a tv is paired, it pulls in the downloads
    @Inject
    lateinit var phoneLink: dagger.Lazy<com.mochyy.mochymusic.link.phone.PhoneLinkHost>

    // voice calls: listens for calls while the app is open (and in the background when "Receive calls" is on)
    @Inject
    lateinit var calls: dagger.Lazy<com.mochyy.mochymusic.calls.CallManager>

    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(base)
        // a profile switch moves the data folders, so it happens before any content provider or preference opens a file
        com.mochyy.mochymusic.profiles.ProfileSwap.applyPending(this)
    }

    override fun onCreate() {
        // the pack sandbox is a locked process with no files, so none of mochy's start-up can run in it
        if (com.mochyy.mochymusic.modules.pack.sandbox.PackSandbox.isSandboxProcess()) return
        // init random-key vault first so transfer restore and settings can use it right away
        com.mochyy.mochymusic.utils.SecretVault.init(this)
        com.mochyy.mochymusic.importer.transfer.TransferRestore.applyPending(this)
        // the folders a move to another drive left behind, cleared once nothing has them open
        com.mochyy.mochymusic.playback.StoragePlaces.cleanUpLeftovers(this)
        super.onCreate()
        com.lagradost.cloudstream3.CloudStreamApp.initFromHost(this)
        com.mochyy.mochymusic.movies.installStreamSkin()
        com.mochyy.mochymusic.movies.MoviesPlayback.initialize()

        AppLanguage.initialize(this)
        CrashHandler.install(this)

        com.mochyy.mochymusic.video.VideoInit.start(this)
        com.mochyy.mochymusic.video.data.recommendation.FlowNeuroEngine.getInstance(this)
            .hidesMembersOnly = videoMembersOnlyFilter::current

        if (BuildConfig.DEBUG || BuildConfig.BUILD_TYPE == "fast") {
            Timber.plant(Timber.DebugTree())
        } else {
            // the app people install keeps only the tv's log, with no links or names in it, so a fault there can be read from the phone
            Timber.plant(object : Timber.Tree() {
                override fun isLoggable(tag: String?, priority: Int) = tag == "DezzyCast"
                override fun log(priority: Int, tag: String?, message: String, t: Throwable?) {
                    android.util.Log.w("DezzyCast", message)
                }
            })
        }

        PreferencesCache.start(this, applicationScope)
        com.mochyy.mochymusic.profiles.ProfileIdentity.start(this, applicationScope)
        // the extensions that come with Dezzy for movies and series, each added once (nothing happens while the list is empty)
        applicationScope.launch(kotlinx.coroutines.Dispatchers.IO) { runCatching { com.mochyy.mochymusic.movies.IncludedExtensions.seedOnce(this@App) } }
        if (!isTelevision() && isMainProcess(this)) AppFonts.start(this, applicationScope)
        if (isMainProcess(this)) {
            if (!SocialFeatures.Enabled) {
                runCatching { com.mochyy.mochymusic.social.ChatSyncWorker.cancel(this) }
            } else if (!isTelevision()) {
                applicationScope.launch(Dispatchers.Default) { calls.get().start() }
            }
        }
        // tokens saved before the vault existed are sealed on the first start after the update
        applicationScope.launch(kotlinx.coroutines.Dispatchers.IO) { (dataStore as? com.mochyy.mochymusic.utils.SecretPreferences)?.sealLeftovers() }
        if (isMainProcess(this)) {
            applicationScope.launch(Dispatchers.IO) {
                com.mochyy.mochymusic.cast.clearOldLocalVideoPieces(this@App)
                runCatching {
                    dagger.hilt.android.EntryPointAccessors
                        .fromApplication(this@App, com.mochyy.mochymusic.di.CloudBackupEntryPoint::class.java)
                        .cloudBackupManager()
                        .checkPendingDownloadsRestoreAfterStartup {
                            com.mochyy.mochymusic.backup.CloudBackupSchedule.enqueueRestoreDownloads(this@App)
                        }
                }
            }
        }
        if (isMainProcess(this) && !isTelevision()) {
            applicationScope.launch(Dispatchers.IO) {
                // the recognizer's own fingerprints of the downloaded songs, made little by little, and the sounds still waiting to be searched
                runCatching {
                    com.mochyy.mochymusic.recognition.SongPrintsWorker.schedule(this@App, delayMinutes = 2)
                    com.mochyy.mochymusic.recognition.WaitingSounds.files(this@App)
                }
            }
        }
        com.mochyy.mochymusic.utils.NotRecommended.init(this)
        com.mochyy.mochymusic.playback.smart.SmartShuffleStore.init(this)
        com.mochyy.mochymusic.utils.AiMusicFilter.init(this)

        applicationScope.launch(Dispatchers.IO) {
            try {
                musicDatabase.query { purgeTimestampArtists() }
            } catch (e: Exception) {
                reportException(e)
            }
        }

        applicationScope.launch(Dispatchers.IO) {
            // the plain 5 s crossfade used to be the default and onboarding's pick, and it never mixed a thing: anyone left on it moves to crossmix once
            try {
                if (dataStore.data.first()[CrossmixDefaultMovedKey] != true) {
                    dataStore.edit { prefs ->
                        if (prefs[CrossmixModeKey] == CrossmixMode.AUTO_CROSSFADE.name) prefs[CrossmixModeKey] = CrossmixMode.CROSSMIX.name
                        prefs[CrossmixDefaultMovedKey] = true
                    }
                }
            } catch (e: Exception) {
                reportException(e)
            }
        }

        applicationScope.launch(Dispatchers.IO) {
            // lyrics saved by older versions are cleared once the first time 7.1.0 runs so every song fetches them fresh, only the lyrics table is touched and lyrics someone typed in or edited by hand are kept
            try {
                if ((dataStore.data.first()[LyricsCacheWipeKey] ?: 0) < LyricsCacheWipeGeneration) {
                    musicDatabase.clearFetchedLyrics(
                        keepProviders = listOf(
                            com.mochyy.mochymusic.viewmodels.LyricsMenuViewModel.USER_EDITED,
                            "Manual",
                        ),
                    )
                    dataStore.edit { it[LyricsCacheWipeKey] = LyricsCacheWipeGeneration }
                }
            } catch (e: Exception) {
                reportException(e)
            }
        }

        applicationScope.launch {
            initializeSettings()
            observeSettingsChanges()
            observeLanguage()
        }

        // potoken webview and innertubex both boot on demand when a song actually needs them, keeping ~80 mb of chromium and quackjs out of startup and background ram

        applicationScope.launch(Dispatchers.IO) {
            // only boot the background link service at process start when the user opted in and a paired tv needs it, otherwise the main activity brings the link up while on screen and tears it down wehn closed
            if (isTelevision() || !com.mochyy.mochymusic.link.phone.PhoneLinkHost.shouldStartInBackground(this@App)) return@launch
            com.mochyy.mochymusic.ui.launch.LaunchGate.awaitIntro()
            phoneLink.get().refresh()
            com.mochyy.mochymusic.link.phone.PhoneLinkService.start(this@App)
        }

        applicationScope.launch(Dispatchers.IO) {
            // local songs whose cover file was cleared away get it back from the song's own file, after the intro so it doesn't share the disk with the first frames
            com.mochyy.mochymusic.ui.launch.LaunchGate.awaitIntro()
            runCatching { com.mochyy.mochymusic.importer.LocalArtwork.repair(this@App, musicDatabase) }
                .onFailure { Timber.w(it, "Repairing local covers failed") }
            // once: the cover every song of an album saved for itself becomes one shared file, and huge ones shrink
            runCatching { com.mochyy.mochymusic.importer.LocalArtwork.compact(this@App) }
                .onFailure { Timber.w(it, "Sharing out local covers failed") }
        }

        applicationScope.launch(Dispatchers.Default) {
            // the first japanese, korean or emoji title loaded its system font inside a scroll frame (6 ms on the avd); here it loads once, off the main thread
            com.mochyy.mochymusic.ui.launch.LaunchGate.awaitIntro()
            runCatching { android.graphics.Paint().measureText(FallbackFontWarmup) }
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        AppLanguage.refreshApplicationResources(this)
        registerUpdateChannel()
    }

    private fun registerUpdateChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                "updates",
                getString(R.string.update_channel_name),
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = getString(R.string.update_channel_desc)
            }
            getSystemService(NotificationManager::class.java)?.createNotificationChannel(channel)
        }
    }

    // the country is the phone's, the language the one the app is shown in, unless the person chose either apart
    private fun contentLocale(country: String?, language: String?, uiTag: String) = CatalogLocale(
        gl = country?.takeIf { it != SYSTEM_DEFAULT }
            ?: AppLanguage.systemLocale(this).country.takeIf { it in CountryCodeToName }
            ?: "US",
        hl = language?.takeIf { it != SYSTEM_DEFAULT }
            ?: contentLanguageFor(java.util.Locale.forLanguageTag(uiTag), LanguageCodeToName.keys),
    )

    // titles from youtube come in the language on screen, so a change of language asks for them again
    private fun observeLanguage() {
        applicationScope.launch(Dispatchers.IO) {
            combine(
                AppLanguage.current,
                dataStore.data.map { it[ContentCountryKey] to it[ContentLanguageKey] }.distinctUntilChanged(),
            ) { tag, (country, language) -> contentLocale(country, language, tag) }
                .distinctUntilChanged()
                .collect { if (CatalogBackend.locale != it || CatalogBackend.contentLanguage.value == null) CatalogBackend.locale = it }
        }
        applicationScope.launch(Dispatchers.IO) {
            val videoPrefs = com.mochyy.mochymusic.video.data.local.PlayerPreferences(this@App)
            combine(AppLanguage.current, videoPrefs.contentLanguage) { tag, language ->
                val phone = AppLanguage.systemLocale(this@App)
                com.mochyy.mochymusic.video.utils.contentYouTubeLocale(tag, language, phone.country, phone)
            }.distinctUntilChanged().collect(com.mochyy.mochymusic.video.VideoInit::applyLocale)
        }
    }

    private suspend fun initializeSettings() {
        val settings = dataStore.data.first()
        com.mochyy.mochymusic.utils.OfflineMode.set(settings[OfflineModeKey] ?: false)
        com.mochyy.mochymusic.utils.DataSaver.attach(this)
        CatalogBackend.locale = contentLocale(settings[ContentCountryKey], settings[ContentLanguageKey], AppLanguage.current.value)

        AppProxy.apply(AppProxy.configFrom(settings))
        // share mochy's pooled okhttp client so last.fm scrobbling doesn't spin a second connection pool and dispatcher
        com.music.lastfm.Audioscrobbler.httpClient = AppProxy.sharedClient

        CatalogBackend.useLoginForBrowse = settings[UseLoginForBrowse] ?: true
        CatalogBackend.ipVersion = settings[IpVersionKey]?.toEnum(defaultValue = IpVersion.AUTO) ?: IpVersion.AUTO
        val savedEngine = settings[StreamBackendKey]?.toEnum(defaultValue = StreamBackend.INNERTUBEX) ?: StreamBackend.INNERTUBEX
        CatalogBackend.streamEngine = if (savedEngine == StreamBackend.CLASSIC) "legacy" else "innertubex"
        CatalogBackend.accountIsPremium = settings[YtAccountIsPremiumKey]
        CatalogBackend.onPremiumDetected = { isPremium ->
            applicationScope.launch(Dispatchers.IO) {
                runCatching { dataStore.edit { it[YtAccountIsPremiumKey] = isPremium } }
            }
        }

        registerUpdateChannel()
    }

    // one shared datastore collector replaces nine separate background coroutines watching the same preferences flow
    private fun observeSettingsChanges() {
        applicationScope.launch(Dispatchers.IO) {
            val videoPrefs = com.mochyy.mochymusic.video.data.local.PlayerPreferences(this@App)
            var initializedToggle = false
            var lastUseAccount = true
            videoPrefs.useYouTubeAccount.collect { enabled ->
                if (!initializedToggle || enabled != lastUseAccount) {
                    initializedToggle = true
                    lastUseAccount = enabled
                    com.mochyy.mochymusic.video.innertube.VideoAccountSession.setEnabled(enabled)
                    com.mochyy.mochymusic.video.player.stream.InnerTubeVideoStreamExtractor.clearAccountSession()
                }
            }
        }
        applicationScope.launch(Dispatchers.IO) {
            var initialized = false
            var lastOffline: Boolean? = null
            var lastVisitor: String? = null
            var lastDataSyncId: String? = null
            var lastAuthUser: String? = null
            var lastPageId: String? = null
            var lastUseLoginForBrowse: Boolean? = null
            var lastCookie: String? = null
            var lastAccountSnapshot: Triple<String?, String?, Triple<String?, String?, String?>>? = null
            var lastPremium: Boolean? = null
            var lastProxy: Any? = null
            var lastIpVersion: String? = null
            var lastStreamBackend: StreamBackend? = null

            dataStore.data.collect { prefs ->
                val offline = prefs[OfflineModeKey] ?: false
                if (!initialized || offline != lastOffline) {
                    lastOffline = offline
                    com.mochyy.mochymusic.utils.OfflineMode.set(offline)
                }

                val visitorData = prefs[VisitorDataKey]
                if (!initialized || visitorData != lastVisitor) {
                    lastVisitor = visitorData
                    val cleaned = visitorData?.takeIf { it != "null" && it.isNotBlank() }
                    CatalogBackend.visitorData = cleaned
                        ?: CatalogBackend.refreshVisitorData().getOrNull()?.also { newVisitorData ->
                            dataStore.edit { settings -> settings[VisitorDataKey] = newVisitorData }
                        }
                }

                val dataSyncId = prefs[DataSyncIdKey]
                val rawPageId = prefs[PageIdKey]
                if (!initialized || dataSyncId != lastDataSyncId || rawPageId != lastPageId) {
                    lastDataSyncId = dataSyncId
                    lastPageId = rawPageId
                    val resolvedPageId = extractBrandPageId(rawPageId, dataSyncId)
                    CatalogBackend.pageId = resolvedPageId
                    CatalogBackend.dataSyncId = resolvedPageId ?: normalizeDataSyncId(dataSyncId)
                }

                val authUser = prefs[AuthUserKey]
                if (!initialized || authUser != lastAuthUser) {
                    lastAuthUser = authUser
                    CatalogBackend.authUser = authUser?.trim()?.takeIf { it.isNotEmpty() && it.all(Char::isDigit) }
                }

                val useLoginForBrowse = prefs[UseLoginForBrowse] ?: true
                if (!initialized || useLoginForBrowse != lastUseLoginForBrowse) {
                    lastUseLoginForBrowse = useLoginForBrowse
                    CatalogBackend.useLoginForBrowse = useLoginForBrowse
                }

                val cookie = prefs[InnerTubeCookieKey]
                if (!initialized || cookie != lastCookie) {
                    lastCookie = cookie
                    try {
                        CatalogBackend.cookie = cookie?.takeIf { it.isNotBlank() }
                    } catch (e: Exception) {
                        Timber.e(e, "Could not parse cookie. Clearing existing cookie.")
                        forgetAccount(this@App)
                    }
                }

                val cleanedCookie = cookie?.takeIf { it.isNotBlank() }
                val resolvedPageIdForVideo = extractBrandPageId(rawPageId, dataSyncId)
                val normalizedSyncForVideo = resolvedPageIdForVideo ?: normalizeDataSyncId(dataSyncId)
                val normalizedAuthUserForVideo = authUser?.trim()?.takeIf { it.isNotEmpty() && it.all(Char::isDigit) }
                val cleanedVisitorForVideo = visitorData?.takeIf { it != "null" && it.isNotBlank() }
                val accountSnapshot =
                    Triple(
                        cleanedCookie,
                        cleanedVisitorForVideo,
                        Triple(normalizedSyncForVideo, resolvedPageIdForVideo, normalizedAuthUserForVideo),
                    )
                if (!initialized || accountSnapshot != lastAccountSnapshot) {
                    lastAccountSnapshot = accountSnapshot
                    com.mochyy.mochymusic.video.innertube.VideoAccountSession.updateCredentials(
                        cookie = cleanedCookie,
                        visitorData = cleanedVisitorForVideo,
                        dataSyncId = normalizedSyncForVideo,
                        pageId = resolvedPageIdForVideo,
                        authUser = normalizedAuthUserForVideo,
                    )
                    com.mochyy.mochymusic.video.player.stream.InnerTubeVideoStreamExtractor.clearAccountSession()
                }

                val isPremium = prefs[YtAccountIsPremiumKey]
                if (!initialized || isPremium != lastPremium) {
                    lastPremium = isPremium
                    CatalogBackend.accountIsPremium = isPremium
                }

                val proxyConfig = AppProxy.configFrom(prefs)
                if (!initialized || proxyConfig != lastProxy) {
                    lastProxy = proxyConfig
                    if (AppProxy.apply(proxyConfig) && CatalogBackend.cookie == null) CatalogBackend.clearGuestSession()
                }

                val ipVersion = prefs[IpVersionKey]
                if (!initialized || ipVersion != lastIpVersion) {
                    lastIpVersion = ipVersion
                    CatalogBackend.ipVersion = ipVersion?.toEnum(defaultValue = IpVersion.AUTO) ?: IpVersion.AUTO
                }

                val backend = prefs[StreamBackendKey]?.toEnum(defaultValue = StreamBackend.INNERTUBEX) ?: StreamBackend.INNERTUBEX
                if (!initialized || backend != lastStreamBackend) {
                    lastStreamBackend = backend
                    CatalogBackend.streamEngine = if (backend == StreamBackend.CLASSIC) "legacy" else "innertubex"
                }

                initialized = true
            }
        }
    }

    // frees ui-only caches, webviews, kuromoji and sqlite pages when hidden or short on ram while leaving playback and dac untouched
    @Suppress("DEPRECATION")
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        @Suppress("DEPRECATION")
        if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_MODERATE) {
            com.mochyy.mochymusic.video.innertube.YouTube.trimMemory()
        }
        com.mochyy.mochymusic.utils.AppMemory.onTrimMemory(this, level, applicationScope)
    }

    override fun newImageLoader(context: PlatformContext): ImageLoader {
        // read from the already-warmed preferences cache so the first image never blocks the main thread
        val tv = isTelevision()
        val lowRam = tv || isLowRamDevice()
        val defaultDiskCacheMb = if (tv) 128 else 512
        val cacheSize = com.mochyy.mochymusic.utils.PreferencesCache.current(dataStore)[MaxImageCacheSizeKey] ?: defaultDiskCacheMb
        return ImageLoader.Builder(this).apply {
            components {
                add(coil3.network.okhttp.OkHttpNetworkFetcherFactory(callFactory = { AppProxy.sharedClient }))
                add(com.mochyy.mochymusic.modules.web.SectionArtworkFetcher.Factory())
                add(SvgDecoder.Factory())
                add(com.mochyy.mochymusic.utils.ImageRetry)
                // Videos (Flow): its YouTube thumbnails pick their size here, and local video files get a frame as cover
                add(com.mochyy.mochymusic.video.data.images.DrawnSizeImageInterceptor())
                add(com.mochyy.mochymusic.video.data.localmedia.MediaRetrieverDecoderFactory(coil3.video.VideoFrameDecoder.Factory()))
                add(com.mochyy.mochymusic.video.data.localmedia.MediaStoreThumbnailFetcher.Factory(this@App))
            }
            // covers ease in as they arrive; coil skips the fade for ones already in memory, so scrolling back never flickers
            crossfade(300)
            allowHardware(Build.VERSION.SDK_INT >= Build.VERSION_CODES.P)

            memoryCache {
                // scale coil's bitmap pool by device ram tier so tv boxes, low-ram and mid-tier phones stay well below ram caps
                val am = getSystemService(android.app.ActivityManager::class.java)
                val percent = when {
                    lowRam -> 0.08
                    (am?.memoryClass ?: 256) <= 256 -> 0.10
                    else -> 0.12
                }
                MemoryCache.Builder()
                    .maxSizePercent(context, percent)
                    .build()
            }
            if (cacheSize == 0) {
                diskCachePolicy(CachePolicy.DISABLED)
            } else {
                // kept out of cache: some phones (tecno, infinix) empty the cache folder when the app closes, so every cover went grey offline; no_backup so backups and phone transfers skip it
                val coverDir = noBackupFilesDir.resolve("coil")
                // covers saved before this move along with it, a rename on the same disk is instant
                cacheDir.resolve("coil").let { old -> if (old.exists() && !coverDir.exists()) old.renameTo(coverDir) }
                diskCache(
                    DiskCache.Builder()
                        .directory(coverDir)
                        .maxSizeBytes(cacheSize * 1024 * 1024L)
                        .build()
                )
            }
        }.build()
    }

    companion object {
        suspend fun forgetAccount(context: Context) {
            Timber.d("forgetAccount: Starting logout process")

            Timber.d("forgetAccount: Clearing DataStore preferences")
            context.dataStore.edit { settings ->
                settings.remove(InnerTubeCookieKey)
                settings.remove(VisitorDataKey)
                settings.remove(DataSyncIdKey)
                settings.remove(AuthUserKey)
                settings.remove(PageIdKey)
                settings.remove(AccountNameKey)
                settings.remove(AccountEmailKey)
                settings.remove(AccountChannelHandleKey)
                settings.remove(YtAccountIsPremiumKey)
                settings.remove(LastFullSyncKey)
                settings.remove(YtSyncHoldKey)
                settings.remove(SelectedYtmPlaylistsKey)
                settings.remove(YtSyncSourcesTaggedKey)
                settings.remove(YtHistoryLastSeenKey)
            }
            Timber.d("forgetAccount: DataStore preferences cleared")

            Timber.d("forgetAccount: Clearing YouTube object auth state")
            com.mochyy.mochymusic.video.innertube.VideoAccountSession.clear()
            com.mochyy.mochymusic.video.player.stream.InnerTubeVideoStreamExtractor.clearAccountSession()
            CatalogBackend.cookie = null
            CatalogBackend.visitorData = null
            CatalogBackend.dataSyncId = null
            CatalogBackend.authUser = null
            CatalogBackend.pageId = null
            CatalogBackend.accountIsPremium = null
            com.mochyy.mochymusic.importer.YouTubeLikesMemory.clear(context)
            com.mochyy.mochymusic.importer.PendingYouTubeLikes.clear(context)
            com.mochyy.mochymusic.importer.PendingYouTubePlaylists.clear(context)
            com.mochyy.mochymusic.importer.PlaylistAddedHere.clearAll(context)
            com.mochyy.mochymusic.importer.SyncUndo.clear(context)
            com.mochyy.mochymusic.playback.YouTubePlayReporter.clearSentPlays()

            Timber.d("forgetAccount: Clearing only YouTube/Google WebView session (preserving Spotify/Apple/Tidal)")
            withContext(Dispatchers.Main) {
                com.mochyy.mochymusic.ui.screens.settings.importsync.clearWebSession(
                    listOf(
                        "https://music.youtube.com",
                        "https://www.youtube.com",
                        "https://youtube.com",
                        "https://accounts.google.com",
                        "https://google.com",
                    ),
                )
            }
            Timber.d("forgetAccount: Logout process complete")
        }
    }
}
