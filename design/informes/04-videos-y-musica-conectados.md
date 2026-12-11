# Informe: Encargo 04 — Videos y Música conectados

## Reglas y entorno
- **Sin cambios de esquema** en ninguna base de datos (ni en Dezzy ni en `dezzy_video.db`).
- **Memoria de Gradle**: durante la compilación de la Parte 1 el daemon con `-Xmx6144M` quedó detenido en `:app:compileArm64FossDebugKotlin`; se actualizó `gradle.properties:17` a `-Xmx7168M`, tras lo cual todas las compilaciones posteriores terminaron sin problemas.

---

## Parte 1 — Me gusta compartido
- **Estado**: Hecha y compilada (`BUILD SUCCESSFUL in 12m 3s`).
- **Funcionamiento**:
  - **Videos → Dezzy**: en `VideoEngagementUseCase` (`like`, `dislike`, `removeLike`), cuando un video es musical (`video.isMusic || video.category.equals("Music", ignoreCase = true)`), `SharedLikeBridge` actualiza `MusicDatabase` (marca `liked = true` si ya existe o inserta el `SongEntity` con `addedByLike = true`; al quitar el me gusta o dar dislike, actualiza `liked = false` si estaba marcado).
  - **Dezzy → Videos**: en `MusicService.toggleLike`, `SongMenu`, `YouTubeSongMenu` y `SelectionSongsMenu`, `SharedLikeBridge.syncFromMusic` sincroniza el estado con `LikedVideosRepository`.
  - **Prevención de bucles**: cada lado comprueba si el destino ya tiene ese mismo estado (`existing?.liked == true` o `getLikeState(...) == "LIKED"`) y escribe directo al repositorio opuesto sin volver a disparar el flujo de origen.
- **Archivos**:
  - `app/src/main/kotlin/com/mochyy/mochymusic/video/data/engagement/SharedLikeBridge.kt:23`
  - `app/src/main/kotlin/com/mochyy/mochymusic/video/data/engagement/VideoEngagementUseCase.kt:43`
  - `app/src/main/kotlin/com/mochyy/mochymusic/playback/MusicService.kt:3258`
  - `app/src/main/kotlin/com/mochyy/mochymusic/ui/menu/SongMenu.kt:268`
  - `app/src/main/kotlin/com/mochyy/mochymusic/ui/menu/YouTubeSongMenu.kt:202`
  - `app/src/main/kotlin/com/mochyy/mochymusic/ui/menu/SelectionSongsMenu.kt:431`
- **Qué probar en el teléfono**:
  1. Dar me gusta a un video musical en Videos y verificar que aparece en Canciones que te gustan de Dezzy (y quitarlo lo quita).
  2. Dar me gusta a una canción en Dezzy y verificar que aparece en Me gusta de Videos (y quitarlo lo quita).
  3. Dar me gusta a un video no musical en Videos y comprobar que **no** aparece en Música.

---

## Parte 2 — Artista conectado
- **Estado**: Hecha y compilada (`BUILD SUCCESSFUL in 13m 57s`).
- **Cómo se obtiene el ID en cada dirección**:
  - **Artista → Canal**: YouTube Music devuelve `page?.artist?.channelId` (`UC...`), o bien el propio `viewModel.artistId` si empieza por `"UC"`. Para artistas locales (`LA...`) no existe canal, así que el botón "Ver canal" / "View channel" no se muestra.
  - **Canal → Artista**: cuando `header.id` empieza por `"UC"`, `ChannelHeaderSection` consulta `YouTube.artist(header.id)` en `Dispatchers.IO`; solo muestra el botón "Ver en Música" / "Open in Music" si el canal tiene página de artista válida en YouTube Music (`page.sections.isNotEmpty() && !page.artist.title.isNullOrBlank()`).
- **Archivos**:
  - `app/src/main/kotlin/com/mochyy/mochymusic/ui/screens/artist/ArtistScreen.kt:406`
  - `app/src/main/kotlin/com/mochyy/mochymusic/ui/screens/artist/ArtistDesign.kt:393`
  - `app/src/main/kotlin/com/mochyy/mochymusic/video/ui/components/channel/ChannelHeaderSection.kt:115`
  - `app/src/main/kotlin/com/mochyy/mochymusic/ui/screens/video/VideoLaunchBridge.kt:15`
  - `app/src/main/kotlin/com/mochyy/mochymusic/ui/screens/video/VideosScreen.kt:60`
  - `app/src/main/kotlin/com/mochyy/mochymusic/ui/screens/NavigationBuilder.kt:393`
  - `app/src/main/res/values/video_strings.xml:23` y `app/src/main/res/values-es/video_strings.xml:23`
- **Qué probar en el teléfono**:
  1. Abrir un artista en Música y pulsar **Ver canal** → debe abrir su canal en Videos.
  2. Abrir un canal de música en Videos y pulsar **Ver en Música** → debe abrir `artist/{id}` en Dezzy.
  3. Abrir un canal que no sea artista musical → no debe mostrar el botón.

---

## Parte 3 — Buscar una vez
- **Estado**: Hecha y compilada (`BUILD SUCCESSFUL in 13m 51s`).
- **Funcionamiento**:
  - `OnlineSearchViewModel` ejecuta `flowYouTubeRepository.searchVideos(query).first.take(5)` para el filtro general ("Todo").
  - `OnlineSearchResult` agrega la sección **Videos** con el mismo `SearchSectionHeader`, filas (`VideoSearchResultRow` con `SearchArtwork` y espaciado de `ResultRow`), y la fila **Ver más en Videos** que abre el buscador de la pestaña Videos con esa consulta.
- **Archivos**:
  - `app/src/main/kotlin/com/mochyy/mochymusic/viewmodels/OnlineSearchViewModel.kt:31`
  - `app/src/main/kotlin/com/mochyy/mochymusic/ui/screens/search/OnlineSearchResult.kt:315` y `:782`
  - `app/src/main/kotlin/com/mochyy/mochymusic/ui/screens/video/VideoLaunchBridge.kt:19`
  - `app/src/main/kotlin/com/mochyy/mochymusic/ui/screens/video/VideosScreen.kt:121`
  - `app/src/main/res/values/video_strings.xml:25` y `app/src/main/res/values-es/video_strings.xml:25`
- **Qué probar en el teléfono**:
  1. Buscar cualquier término en Dezzy (pestaña Todo) y bajar hasta la sección **Videos**.
  2. Tocar un video de la lista → abre el reproductor de Videos.
  3. Tocar **Ver más en Videos** → abre los resultados completos en la pestaña Videos.

---

## Parte 4 — Descargas juntas
- **Estado**: Hecha y compilada (`BUILD SUCCESSFUL in 12m 59s`).
- **Funcionamiento**:
  - `LibraryHomeViewModel` observa `DownloadDao.getVideoDownloads()` de `dezzy_video.db` filtrando por `DownloadItemStatus.COMPLETED`.
  - `LibraryHomeScreen` muestra una tarjeta `LibraryWideCard` **"Videos descargados"** / **"Downloaded videos"** con el conteo y carátulas, sin copiar archivos ni mezclarlos con descargas de música.
  - Al tocarla se abre `LibraryDownloadedVideosScreen` (`library/downloaded_videos`) con el mismo diseño de colección (`GeneratedPlaylistPage` + `PlaylistTrackRow`). Tocar cualquier video lo abre en el reproductor de la pestaña Videos.
- **Archivos**:
  - `app/src/main/kotlin/com/mochyy/mochymusic/viewmodels/LibraryHomeViewModel.kt:61`
  - `app/src/main/kotlin/com/mochyy/mochymusic/ui/screens/library/LibraryHomeScreen.kt:85` y `:400`
  - `app/src/main/kotlin/com/mochyy/mochymusic/ui/screens/library/LibraryDownloadedVideosScreen.kt:1`
  - `app/src/main/kotlin/com/mochyy/mochymusic/ui/screens/NavigationBuilder.kt:317`
  - `app/src/main/res/values/video_strings.xml:26` y `app/src/main/res/values-es/video_strings.xml:26`
- **Qué probar en el teléfono**:
  1. Descargar al menos un video en Videos.
  2. Ir a Biblioteca en Dezzy → debe aparecer **Videos descargados** con su conteo.
  3. Entrar y tocar un video → debe abrirse y reproducirse en la pestaña Videos.

---

## Parte 5 — Tu cuenta ("Traer de mi cuenta de YouTube")
- **Estado**: Hecha y compilada (`BUILD SUCCESSFUL in 10m 28s`).
- **Hallazgos previos**:
  - **Perfiles de Flow (`ProfileWebView.kt`)**: Flow **no** tiene inicio de sesión de cuenta de YouTube; sus "perfiles" son únicamente perfiles locales (carpetas separadas de `DataStore` y `WebView` para aislar la identidad de visitante BotGuard).
  - **Cookie de Dezzy (`InnerTubeCookieKey`)**: la cookie obtenida al iniciar sesión en YouTube Music dentro de Dezzy pertenece a la cuenta de Google y contiene `SAPISID` / `__Secure-3PAPISID`, por lo que sirve para firmar peticiones `SAPISIDHASH` de solo lectura contra `https://www.youtube.com/youtubei/v1/browse` con cliente `WEB`.
- **Funcionamiento**:
  - En `Ajustes de Videos → Copia y restauración → Importar`, se añadió la sección **Cuenta de YouTube** → **Traer de mi cuenta de YouTube**.
  - Muestra un diálogo con 5 casillas (Suscripciones, Playlists de videos, Videos que te gustan, Ver más tarde marcadas por defecto; **Historial de YouTube desmarcado por defecto**).
  - Cada categoría consulta en solo lectura (`FEchannels`, `FEplaylist_aggregation` + `VL...`, `VLLL`, `VLWL`, `FEhistory`) y guarda en `dezzy_video.db` usando los repositorios/DAOs existentes de Flow sin duplicar elementos ya guardados ni sobrescribir progreso de reproducción (`WatchHistoryDao.insertAll` usa `IGNORE`; `PlaylistDao.appendPlaylistVideos` y `LikedVideosRepository.importLikes` deduplican).
  - Nunca se guarda la cookie en otro lugar ni se escribe en logs, y si alguna lista falla las demás se importan igual y se informa el resumen.
- **Archivos**:
  - `app/src/main/kotlin/com/mochyy/mochymusic/video/data/backup/YouTubeAccountImportUseCase.kt:1`
  - `app/src/main/kotlin/com/mochyy/mochymusic/video/ui/screens/settings/index/BackupIndex.kt:55`
  - `app/src/main/kotlin/com/mochyy/mochymusic/video/ui/screens/settings/backup/BackupPages.kt:47`
  - `app/src/main/kotlin/com/mochyy/mochymusic/video/ui/screens/settings/backup/BackupViewModel.kt:30`
  - `app/src/main/kotlin/com/mochyy/mochymusic/video/ui/screens/settings/backup/BackupScreen.kt:73` y `:110`
  - `app/src/main/res/values/video_strings.xml:28` y `app/src/main/res/values-es/video_strings.xml:28`
- **Qué probar en el teléfono**:
  1. Sin sesión iniciada en Dezzy: abrir Ajustes de Videos → Copia y restauración → Importar → **Traer de mi cuenta de YouTube** debe pedir iniciar sesión primero.
  2. Con sesión iniciada en Dezzy: elegir las listas deseadas y pulsar **Traer**; verificar que aparecen suscripciones, playlists, me gusta y ver más tarde en Videos, y que volver a pulsar no duplica entradas.
