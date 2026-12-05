# Informe 02: Pestaña Videos e inventario de Flow

- **Fecha:** 2026-12-05
- **Encargo:** `design/encargos/02-videos-pestana-e-inventario.md`
- **Origen de Flow:** `C:\Users\dezzy\antigravity\Flow` (commit `d588d288c26e86a5e98de159b185aa8056ec3260`)
- **Último bloque compilado:** Bloque F (Créditos) — Bloques A, B, C, D, E y F completados y compilados con `:app:compileArm64FossDebugKotlin`.

---

## 1. Archivos y líneas copiadas por bloque

Total actual en `app/src/main/kotlin/com/mochyy/mochymusic/video/`: **1,855 archivos (`.kt`/`.java`), 261,372 líneas**.

- **Bloque A (Pestaña e ícono):**
  - `app/src/main/res/raw/videos.svg`, `app/src/main/res/raw/videos_filled.svg`
  - `app/src/main/res/values/video_strings.xml`, `app/src/main/res/values-es/video_strings.xml`
  - `app/src/main/kotlin/com/mochyy/mochymusic/ui/screens/video/VideosScreen.kt` (placeholder en A, implementado en E)
- **Bloque B (Inventario y base):**
  - `design/videos-inventario.md`
  - `app/src/main/res/values/vid_strings.xml`, `app/src/main/res/values-es/vid_strings.xml`
  - 93 drawables en `app/src/main/res/drawable/vid_*`
  - 403 archivos Kotlin (55,243 líneas) para `di/`, `network/`, `innertube/`, `extensions/`, `util/`, `utils/`, `platform/`, `data/model`, `data/innertube`, `data/local`, `data/repository`, `data/paging`, `data/images`, `data/migration`.
- **Bloque C (Datos de video):**
  - 314 archivos Kotlin (49,830 líneas) para `data/video`, `data/search`, `data/feed`, `data/subscriptions`, `data/shorts`, `data/comments`, `data/community`, `data/engagement`, `data/contentfilter`, `data/recommendation`, `data/download`, `data/playlist`, `data/stats`, `data/profile`, `data/backup`, `data/transcript`, `data/translation`, `data/notes`, `data/wellbeing`, `data/audio`, `data/localmedia`.
  - `app/src/main/java/org/tartarus/snowball/` (12 archivos Java, licencia BSD original preservada).
  - `app/src/main/resources/neuro/` (41 archivos `.txt`).
- **Bloque D (Reproductor, servicio y notificaciones):**
  - 297 archivos (42,172 líneas) para `player/`, `notification/` y `service/` (`VideoPlayerService.kt`, `ForegroundStartFailureListener.kt`, `TaskRemovalPolicy.kt`, `MediaButtonStart.kt`, `PlaybackServiceEntryPoint.kt`).
- **Bloque E (Interfaz de usuario y navegación):**
  - 1,070+ archivos (156,761+ líneas) para `ui/components/`, `ui/utils/`, `ui/theme/` (solo 10 archivos de tokens puros + `VideoThemeBridge.kt`), `ui/*.kt` de navegación de video, y `ui/screens/` (`categories`, `channel`, `history`, `home`, `library`, `notes`, `notifications`, `player`, `playlists`, `post`, `recap`, `search`, `shorts`, `subscriptions`, `settings` sin las pantallas excluidas).
  - `app/src/main/res/layout/vid_video_player_view.xml`, `vid_video_player_view_spherical.xml`, `vid_video_player_view_surface.xml`.
- **Bloque F (Créditos):**
  - Verificación de cabecera `// Adapted from Flow by A-EDev (https://github.com/Flow-Tube/Flow), GPL-3.0` en todos los archivos de `video/`: **0 archivos sin cabecera**.
  - Actualización de `NOTICE`, `README.md`, `AboutSheet.kt` y `video_strings.xml` (`en` / `es`).

---

## 2. Archivos propios de Dezzy modificados

- `app/src/main/kotlin/com/mochyy/mochymusic/ui/screens/Screens.kt`: agregado `object Videos` a `MainScreens` (`Home, Search, Library, Videos`).
- `app/src/main/kotlin/com/mochyy/mochymusic/ui/navigation/NavigationBuilder.kt`: agregada ruta `composable(Screens.Videos.route)` apuntando a `VideosScreen()`.
- `app/src/main/kotlin/com/mochyy/mochymusic/ui/screens/video/VideosScreen.kt`: creado y conectado con `NavHost`, `flowAppGraph`, `VideoPlayerHost`, `MediaNavigator` y `MaterialTheme` de Dezzy.
- `app/src/main/kotlin/com/mochyy/mochymusic/App.kt`: agregado `com.mochyy.mochymusic.video.VideoInit.start(this)`.
- `app/src/main/kotlin/com/mochyy/mochymusic/playback/MusicService.kt`: agregada pausa mutua (`activeInstance`, `pauseFromVideo()` y pausa de video cuando música reproduce).
- `app/src/main/AndroidManifest.xml`: permisos `READ_MEDIA_VIDEO`, `READ_MEDIA_VISUAL_USER_SELECTED`, `RUN_USER_INITIATED_JOBS`, `DOWNLOAD_WITHOUT_NOTIFICATION` y registro de `.video.service.VideoPlayerService`.
- `gradle/libs.versions.toml` y `app/build.gradle.kts`: dependencias de Flow, `buildConfigField("boolean", "UPDATER_ENABLED", "false")`, y opt-ins de Material3 en `freeCompilerArgs`.
- `app/src/main/kotlin/com/mochyy/mochymusic/ui/screens/update/AboutSheet.kt`, `NOTICE`, `README.md` (fuera de los marcadores `mochy-credit`), `app/src/main/res/values/video_strings.xml`, `app/src/main/res/values-es/video_strings.xml`: créditos de Flow.

---

## 3. Dependencias agregadas y tamaño aproximado

- `quackjs` (`0.1.4`) — ~2.5 MB (motor JS para PoToken/extractores)
- `androidx.paging:paging-runtime-ktx` y `paging-compose` (`3.3.6`) — ~350 KB
- `com.google.code.gson:gson` (`2.11.0`) — ~280 KB
- `io.coil-kt.coil3:coil-gif` y `coil-video` (`3.3.0`) — ~250 KB
- `androidx.tracing:tracing` (`1.3.0`) — ~60 KB
- `androidx.media3:media3-muxer` (`1.7.1`) — ~200 KB
- `org.brotli:dec` (`0.1.2`) — ~100 KB
- `androidx.compose.material3.adaptive` (`adaptive`, `adaptive-layout`, `adaptive-navigation` `1.3.0-alpha09`, ya declaradas en `libs.versions.toml`) — ~400 KB
- `androidx.window:window` y `window-core` (`1.5.0`) — ~300 KB
- `ktor-client-encoding` — ya estaba en `libs.versions.toml`

Impacto estimado en APK: **~4.5 MB** antes de R8/shrinking.

---

## 4. Qué se quitó y qué se adaptó de Flow

- **Excluidos permanentemente:** reproductor de música, letras, reconocimiento de canciones, ecualizador (`data/audio/eq/`, `player/audio/eq/`, `ui/components/equalizer/`), Cast/DLNA de música (`FlowCastOptionsProvider`, `DlnaMusicDriver`), `sync2` y `ui/screens/playon/`, `update/` (`UpdateCheckWorker`, `NewVersionChannel`, `UpdateScreen`), `widgets/`, `onboarding/`, `lockscreen/`, `scrobbling/`, `security/` (applock), `donation/`, `ui/tv/`, `ui/startup/`, `DiscordSection` / Discord RPC, y tema/fuentes/ícono propios de Flow (`Theme.kt`, `Color.kt`, `Type.kt`, `CustomTheme*`, `AppFont*`, `AppUiMode*`, `AppIcon*`).
- **Aislamiento Hilt/Room/Storage:**
  - `VideoQualifiers.kt` (`@VideoScope`) para `OkHttpClient`, `DatabaseProvider` y descarga en carpeta `"video_downloads"`.
  - `AppDatabase.kt` de video usa `DEFAULT_NAME = "dezzy_video.db"` (`version = 1`, `exportSchema = false`), separado de la base de datos de Dezzy.
- **Compatibilidad Media3 1.7.1 vs Flow 1.11.0:** adaptado `MetadataRetriever`, `Mp4Muxer`, `MediaButtonConnection` (`onConnect`), `VideoSessionButtons` (`onConnect`), `SessionArtworkBitmapLoader`, `InactiveSlotLoadControl`, `VideoPlaybackResolver` (`DefaultHlsPlaylistTracker`), `PlayerBuffers`, `VideoDecoderSupport`, `CustomRenderersFactory`, `SingleEndOfStreamAudioProcessor`, `EnhancedPlayerManager` (`volume = 0f/1f` en lugar de `mute()`/`unmute()`), y `MediaButtonStart` (reflexión segura para constantes de Media3 1.8+).
- **Compatibilidad Material3 `1.5.0-alpha18` vs Flow `1.5.0-rc01`:** `ToggleButtonDefaults.toggleButtonColors`, `SegmentedListItem(onClick = {}, ...)`, `DropdownMenu` en `FlowTabOverflowMenu`, `TonalToggleButton` en `QuickActionsSheet`, `Slider(value = ...)` en `SettingsControlRows` y `MediaSeekBar`.

---

## 5. Rellenos restantes y archivos cuyo contenido difiere del original de Flow

- **Rellenos temporales (`Block*Stubs.kt`) o archivos inventados restantes:** **0**. Todos los stubs temporales de los bloques B/C/D/E fueron eliminados al copiar los archivos reales de Flow.
- **Archivos en `video/` modificados respecto al original de Flow (además del renombre de paquete `io.github.aedev.flow` -> `com.mochyy.mochymusic.video`, prefijo `vid_` en recursos y cabecera de crédito):**
  - `service/MediaButtonStart.kt`: restaurado completo desde Flow (`declinesMediaButtonStart`, `shouldDeclineMediaButtonStart`, `isPlayKey`, `mediaButtonKeyCode`); las constantes `CONNECTION_HINT_KEY_CONTROLLER_INFO_TYPE` y `CONNECTION_HINT_KEY_INTENT_EXTRAS` (no disponibles en Media3 1.7.1) se resuelven mediante reflexión segura con `runCatching` en lugar de devolver `false` fijo.
  - `ui/screens/settings/downloads/DownloadCacheViewModel.kt`: restaurado idéntico al original de Flow (`usage`, `measure()`, `clear()`, `setLimit()`).
  - `data/repository/MediaCacheRepository.kt`: copiado de Flow para respaldar a `DownloadCacheViewModel`; se quitó `@MusicCache musicCache` (`songs = 0L`) y `LyricsCacheManager` (`other` mide solo caché HTTP de `@VideoScope okHttpClient`).
  - `data/model/MediaItemMappers.kt`: contiene únicamente `VideoHistoryEntry.toVideo()` y `LikedVideoInfo.toVideo()` (sin `toMusicTrack()`).
  - `ui/theme/VideoThemeBridge.kt`: reemplaza `Theme.kt`/`Color.kt`/`Type.kt` de Flow exponiendo `MaterialTheme.extendedColors`, `Typography.cardTitle`, `Typography.cardTitleSmall`, `DescriptionLinkBlue`, `YouTubeRed` y `newBadgeColor` sobre el `MaterialTheme` activo de Dezzy.
  - `di/NetworkModule.kt`, `di/DatabaseModule.kt`, `di/DownloadModule.kt`, `di/AppModule.kt`, `di/RepositoryModule.kt`: calificador `@VideoScope` y eliminación de DAOs/dependencias de música/sync/updater.
  - `data/local/AppDatabase.kt`, `dao/CacheDao.kt`, `PlayerPreferences.kt`, `LocalDataManager.kt`, `data/model/ArtistPage.kt`: eliminadas entidades/campos de música, temas propios y applock.
  - `data/backup/AiListEnvelope.kt`: verificación Ed25519 adaptada a BouncyCastle (`Ed25519Signer`).
  - `data/video/Mp4ProjectionCopier.kt`, `data/download/DownloadTagReader.kt`, `data/localmedia/LocalCovers.kt`, `data/video/Mp4Remuxer.kt`: adaptados a Media3 `1.7.1`.
  - `data/stats/RecapAggregates.kt`, `RecapReadiness.kt`, `RecapImageResolver.kt`, `RecapBackup.kt`, `data/engagement/LikedMediaUseCase.kt`, `data/video/downloader/collection/DownloadedCollections.kt`, `data/contentfilter/aislist/AiListMatcher.kt`, `data/playlist/PlaylistDownloadFollower.kt`, `data/backup/BackupCoordinator.kt`, `BackupRepository.kt`, `data/profile/*`, `data/localmedia/LocalMediaItem.kt`, `data/video/DownloadRequests.kt`, `BackgroundDownloadQueuer.kt`, `data/transcript/DownloadLyrics.kt`: eliminadas ramas de música/letras/sync.
  - `notification/NotificationHelper.kt`, `BackgroundCheckScheduler.kt`, `DailyLimitGuard.kt`: eliminadas comprobaciones de actualizaciones y referencias a `EnhancedMusicPlayerManager`/`MusicServiceState`.
  - `player/EnhancedPlayerManager.kt`, `CoilArtworkBitmapLoader.kt`, `PlaybackShutdown.kt`, `PictureInPictureHelper.kt`, `VideoRepeat.kt` (incluye `enum class RepeatMode`), `MediaButtonConnection.kt`, `VideoSessionButtons.kt`, `SessionArtworkBitmapLoader.kt`, `audio/AudioFeaturesManager.kt`, `audio/AudioSessionRegistry.kt`, `audio/SingleEndOfStreamAudioProcessor.kt`, `shorts/ShortsPlayerFactory.kt`, `shorts/ShortsPlayerPool.kt`, `shorts/ShortsPoolAudioEffects.kt`, `shorts/InactiveSlotLoadControl.kt`, `factory/PlayerBuffers.kt`, `quality/VideoDecoderSupport.kt`, `renderer/CustomRenderersFactory.kt`, `resolver/VideoPlaybackResolver.kt`, `preview/FeedPreviewConditions.kt`: adaptaciones a Media3 1.7.1, eliminación de EQ/música y pausa mutua en `VideoPlayerService.kt`.
  - `ui/FlowNavigation.kt`, `FlowStatusBarStyle.kt`, `DownloadsRoutes.kt`, `LocalMediaRoutes.kt`, `RouteKeys.kt`, `FlowNavTransitions.kt`, `LinkDestination.kt`, `LinkPlaybackNavigation.kt`, `NavigationDestinations.kt`: eliminadas rutas de música, onboarding, equalizer, update y donations.
  - `ui/components/` (`ContinueWatchingShelf.kt`, `HomePreviewSurface.kt`, `FlowFloatingNavigationBar.kt`, `FlowTabOverflowMenu.kt`, `FlowPlayerView.kt`, `FlowSearchField.kt`, `DownloadChoiceTile.kt`, `DownloadDropdownRow.kt`, `DownloadSheetFrame.kt`, `FlowConnectedToggleGroup.kt`, `FlowSubscribeButton.kt`, `MediaArtistToggleRow.kt`, `MediaChannelSubscribeRow.kt`, `MediaSeekBar.kt`, `VideoThumbnailImage.kt`, `ShortsReelEffects.kt`, `StatCard.kt`, `VideoActionRow.kt`, `VideoPlayerTopBar.kt`, `PlayerSettingsMainPage.kt`, `PlayerSettingsSheet.kt`, `QuickActionMessage.kt`, `QuickActionsSheet.kt`, `QuickActionsViewModel.kt`, `MediaDetails.kt`, `DownloadRows.kt`, `DownloadsLists.kt`, `HistoryComponents.kt`, `LibraryMediaItem.kt`, `LibraryMediaListRow.kt`, `LibraryShelf.kt`, `LikedVideoRows.kt`, `PlaylistLibraryCards.kt`, `SettingsControlRows.kt`, `SettingsRows.kt`): adaptaciones Material3 `1.5.0-alpha18`, Coil `3.3.0`, `vid_video_player_view*`, pausa mutua a `MusicService` y eliminación de filas/acciones de música y EQ.
  - `ui/screens/` (`HistoryScreen.kt`, `DownloadsFiltering.kt`, `DownloadsScreen.kt`, `DownloadsViewModel.kt`, `LibraryScreen.kt`, `LibraryShelfRoutes.kt`, `LibraryViewModel.kt`, `LocalMediaScreen.kt`, `PlaybackPresenceController.kt`, `PlaybackRequestController.kt`, `LinkedPlaylistViewModel.kt`, `PlaylistDetailViewModel.kt`, `PlaylistsGrid.kt`, `PlaylistsScreen.kt`, `RecapViewModel.kt`, `SettingsDetail.kt`, `settings/index/PlaybackIndex.kt`, `SettingsIndex.kt`, `AppearanceScreen.kt`, `AppearanceViewModel.kt`, `DownloadCacheSection.kt`, `DownloadSettingsScreen.kt`, `SettingsHomeScreen.kt`, `SettingsHomeViewModel.kt`, `IntegrationsDialogs.kt`, `IntegrationsScreen.kt`, `IntegrationsViewModel.kt`, `PlaybackDialogs.kt`, `PlaybackSections.kt`, `PlaybackSettingsViewModel.kt`, `ProfilesViewModel.kt`, `HiddenContentScreen.kt`, `TasteComponents.kt`, `TasteScreen.kt`, `TasteViewModel.kt`, `WellbeingViewModel.kt`): eliminadas referencias a música, temas/fuentes propios, Discord, updater y sync2, más compatibilidad Material3 `1.5.0-alpha18`.

---

## 6. Salida de compilación por bloque (`:app:compileArm64FossDebugKotlin`)

- **Bloque A:** `BUILD SUCCESSFUL in 4m 21s` (199 actionable tasks: 8 executed, 191 up-to-date)
- **Bloque B:** `BUILD SUCCESSFUL in 18m 58s` (199 actionable tasks: 1 executed, 198 up-to-date)
- **Bloque C:** `BUILD SUCCESSFUL in 15m 29s` (199 actionable tasks: 1 executed, 198 up-to-date)
- **Bloque D:** `BUILD SUCCESSFUL in 21m 48s` (199 actionable tasks: 2 executed, 197 up-to-date)
- **Bloque E:** `BUILD SUCCESSFUL in 15m 44s` (199 actionable tasks: 1 executed, 198 up-to-date)
- **Bloque F:** `BUILD SUCCESSFUL in 18m 54s` (199 actionable tasks: 8 executed, 191 up-to-date)

---

## 7. Dudas y lo que NO se verificó

- **No se probó en un teléfono físico ni emulador:** solo se verificó la compilación de Kotlin (`:app:compileArm64FossDebugKotlin`).
- **No se ejecutaron pruebas unitarias ni de UI (`testDebugUnitTest`)**, ni el ensamblado completo de APK (`assembleArm64FossDebug`).
- **Faltan verificar en ejecución real:** navegación dentro de `VideosScreen`, reproducción de video/Shorts/PiP en dispositivo, descargas en `"video_downloads"`, y pausa mutua en vivo entre `MusicService` y `VideoPlayerService`.
