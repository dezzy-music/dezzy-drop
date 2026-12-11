# Informe: Encargo 07 — Tema claro, copia de seguridad de Videos y reproductor encajado

## Compilación única de verificación
- Comando ejecutado: `.\gradlew.bat :app:assembleArm64FossRelease --console=plain --max-workers=1`
- Resultado: **`BUILD SUCCESSFUL in 52m 33s`** (572 tareas: Kotlin, KSP/Hilt, recursos, R8, `lintVitalAnalyzeArm64FossRelease`, empaquetado y firma del APK Release).
- Cambios previos de Claude comprobados en el APK Release (`App.kt` con `DrawnSizeImageInterceptor`/`MediaRetrieverDecoderFactory`/`MediaStoreThumbnailFetcher`, `V/di/AppModule.kt`, `@VideoScope` en `OkHttpClient` y `vid_icon_bg_expressive_segmented`): todos compilaron y empaquetaron sin errores.

---

## Parte 1 — Menú lateral y logo con el tema de la app
- **Estado**: Hecha y auditada.
- **Colores usados y origen**:
  - `LocalAppPalette.current` (`K/ui/theme/Theme.kt`): `menuSurface` (fondo del cajón), `menuRowSurface` (píldoras inactivas), `primary` (texto e íconos principales), `secondary` (subtítulo), `faint` (encabezados de sección), `divider` (separador), `tile` (fondo de avatar).
  - `MaterialTheme.colorScheme`: `onSurface` y `surface` para la píldora activa (blanca con texto negro en oscuro; negra con texto blanco en claro), y `onSurface` para el ícono D de Dezzy en la cabecera.
  - `newBadgeColor(pillBg)` de `V/ui/theme/VideoThemeBridge.kt:20` para el punto verde de canales con novedades.
- **Auditoría**: Sin `Color.White` / `Color.Black` / `Color(0xFF...)` residuales en `VideosDrawer.kt` ni en el ícono D de `HomeScreen.kt`.
- **Archivos**:
  - `app/src/main/kotlin/com/mochyy/mochymusic/ui/screens/video/VideosDrawer.kt:40-310`
  - `app/src/main/kotlin/com/mochyy/mochymusic/video/ui/screens/home/HomeScreen.kt:196`

---

## Parte 2 — La copia de seguridad de Dezzy incluye Videos
- **Estado**: Hecha y auditada (sin cambios de esquema ni de versión de manifiesto; copias antiguas siguen restaurando igual).
- **Qué entra ahora en la copia**:
  - Base de datos de Videos: `dezzy_video.db` (`AppDatabase.DEFAULT_NAME`), volcada con `PRAGMA wal_checkpoint(TRUNCATE)` y `VACUUM INTO` (si no existe, se omite sin error).
  - Ajustes y datos en DataStore de Videos (`filesDir/datastore/<nombre>.preferences_pb`, 12 stores en `TransferArchive.VideoDataStores`): `player_preferences`, `flow_preferences`, `liked_videos`, `subscriptions`, `view_history`, `search_history`, `saved_playlist_sync`, `device_preferences`, `watch_later_metadata_migration`, `local_media`, `flow_recap`, `flow_recap_images`.
  - No se incluyen ni `InnerTubeCookieKey`/`LoginKeys` ni archivos de video descargados.
- **Caminos cubiertos**:
  1. **Transfer / Nube**:
     - `app/src/main/kotlin/com/mochyy/mochymusic/importer/transfer/TransferArchive.kt:64-82` (`VideoEntry = "database/video.db"`, `VideoSettingsPrefix = "settings/video/"`, `VideoDataStores`).
     - `app/src/main/kotlin/com/mochyy/mochymusic/importer/transfer/TransferExport.kt:148-206` (snapshot de `dezzy_video.db` + `videoDataStores`, sumados a `totalBytes`).
     - `app/src/main/kotlin/com/mochyy/mochymusic/importer/transfer/TransferImport.kt:200-206` (`isWanted` acepta `VideoEntry` y `VideoSettingsPrefix*.preferences_pb`).
     - `app/src/main/kotlin/com/mochyy/mochymusic/importer/transfer/TransferRestore.kt:105-145` (`restoreVideoDataStores` y `replaceDatabase` con borrado previo de `-wal`/`-shm`/`-journal`).
  2. **Copia manual antigua**:
     - `app/src/main/kotlin/com/mochyy/mochymusic/viewmodels/BackupRestoreViewModel.kt:67-155` (incluye `dezzy_video.db` y `video_datastore/*.preferences_pb` al respaldar; al restaurar hace checkpoint, cierra `AppDatabase.device(context)`, borra `-wal`/`-shm`/`-journal` y sobrescribe).

---

## Parte 3 — Tema claro en toda la app (auditoría completa)
- **Estado**: Hecha y auditada sobre `ui/` (excluyendo `player/`, `tv/`, `theme/`, `*Share*.kt`, `*Widget*`).
- **Archivos cambiados** (pasados a `AppThemeState.palette.*` — `page`, `card`, `rowSelected`, `menuSurface`, `primary`, `secondary`, `faint`, `divider`, `pillActiveBg`, `pillActiveText`, `chip`, `tile`, `field`):
  - Buscador: `app/src/main/kotlin/com/mochyy/mochymusic/ui/screens/search/SearchDesign.kt:608,619,778,786`
  - Inicio de sesión integrado: `app/src/main/kotlin/com/mochyy/mochymusic/ui/screens/settings/importsync/BrowserSignInSheet.kt:29`
  - Social: `SocialKit.kt:76-154`, `SocialEditScreen.kt:89`, `SocialGroupKit.kt:239,260,320`, `SocialChatScreen.kt:1049,1080`, `SocialFeedScreens.kt:703`, `SocialNetworkKit.kt:238`, `SocialProfileScreen.kt:399`
  - Perfil y Perfiles: `UserProfilePage.kt:99-125,267,317`, `ProfileMorph.kt:340`, `ProfilePieces.kt:70,113,139`
  - Menús desplegables y hojas: `PlaylistDetail.kt:1359`, `ArtistDesign.kt:711`, `PathChangeSheet.kt:34-35`, `DonateParts.kt:42,96`, `DonateSheet.kt:118`
  - Mix It / Clips login / SongDNA: `MixItTheme.kt:15-19`, `LoopsLoginScreen.kt:160,240-241`, `SongDnaScreen.kt:89`
- **Archivos dejados sin cambiar a propósito (con motivo)**:
  - **Sobre imágenes / carátulas / degradados**: `HomeScreen.kt`, `LibraryImport.kt`, `LibraryImportFlow.kt`, `LibraryIndex.kt`, `OnlineSearchResult.kt` (botón sobre portada borrosa), `GenreScreen.kt` (cabecera con ilustración y texto blanco sobre sombra oscura), `DetailCollapsingTopBar.kt`, `Items.kt`, `ArtistSubpageKit.kt`, `ListenTogetherKit.kt`, `DjParts.kt`, `ConnectKit.kt`, `DiscordPreview.kt` / `DiscordSettingCards.kt` (maqueta de Discord oscura), `ProfileSheetHost.kt:171` (emparejado con la tarjeta ID física).
  - **Historias a pantalla completa / cámara / reproductor**: `TimeMachineStory.kt`, `TimeMachineTravel.kt`, `RecapStory.kt`, `RewarpStory.kt`, `ClipsScreen.kt`, `ClipsCreate.kt`, `ui/player/*`, `ui/tv/*`, widgets.

---

## Parte 4 — Reproductor de video y Shorts dentro de Dezzy
- **Estado**: Hecha y auditada.
- **Causas confirmadas y corregidas**:
  1. `VideosScreen.kt` usaba `Scaffold` con `contentWindowInsets` por defecto (sumando barra de estado y navegación) y metía `VideoPlayerHost` dentro de `padding(innerPadding)`, causando doble franja arriba y falta de `bottomPadding`. Se cambió a `WindowInsets.systemBars.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)`, `top = 0.dp` en la ruta `shorts`, y se sacó `VideoPlayerHost` fuera del `padding` de `Scaffold`.
  2. `VideosScreen.kt` no proveía `LocalFlowBottomInsets` ni pasaba `bottomPadding` a `VideoPlayerHost`. Ahora construye `FlowBottomInsets` con `WindowInsets.navigationBars` y `LocalAppBarHeight.current` y pasa `bottomPadding` (`systemBottomInset + appBarHeight` cuando el video está minimizado, `systemBottomInset` en pantalla completa).
  3. Se añadió `LocalHideMusicMiniPlayer` y `LocalAppBarHeight` en `MainActivity.kt`:
     - Cuando el video está `Expanded` o en `shorts*`, `LocalHideAppChrome` oculta la barra de navegación y el mini reproductor de música.
     - Cuando hay cualquier video activo (grande o minimizado), `LocalHideMusicMiniPlayer` oculta el mini reproductor de música para mostrar solo uno a la vez, manteniendo la barra de Dezzy visible cuando está minimizado.
     - Al salir de Videos o cerrar el video, `DisposableEffect` restablece ambas banderas.
- **Archivos**:
  - `app/src/main/kotlin/com/mochyy/mochymusic/MainActivity.kt:695,1009-1010,1221-1235,1874-1876`
  - `app/src/main/kotlin/com/mochyy/mochymusic/ui/screens/video/VideosScreen.kt:90-275`

---

## Qué probar en el teléfono
1. **Tema claro**: abrir Videos (cabecera con D visible y miniaturas reales, sin cuadros grises) y abrir el menú lateral.
2. **Tema oscuro y recorrido completo**: comprobar que en oscuro todo sigue igual; en claro recorrer Inicio, Biblioteca, Buscar, Ajustes, Social, Perfil, Recap, Máquina del tiempo, SongDNA, DJ, Clips, llamadas, Escuchar juntos y configuración inicial.
3. **Copia de seguridad nueva**: crear una copia (nube o archivo manual), borrar datos o desinstalar, restaurar y comprobar que vuelven suscripciones, me gusta de videos, historial, playlists y notas.
4. **Copia de seguridad anterior**: restaurar un zip creado antes de este cambio y comprobar que restaura sin errores.
5. **Reproductor de video y Shorts**: abrir un video (sin barra ni mini de música ni franja negra arriba), minimizarlo (queda justo encima de la barra de Dezzy, sin mini de música), abrir Shorts (pantalla completa desde arriba, sin barra), cerrar el video (vuelven barra y mini de música), y bajar hasta el final de una lista larga de Videos (el último elemento se ve entero sobre la barra).
