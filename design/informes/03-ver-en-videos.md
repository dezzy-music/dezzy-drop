# Informe: Encargo 03 — Ver en Videos

## Resumen
Se renombró la opción de modo horizontal del reproductor de música de "Full video" a "Switch to landscape" / "Cambiar pantalla a horizontal", y se añadió la opción **"Watch in Videos"** / **"Ver en Videos"** en el menú de acciones del reproductor (`PlayerActionMenu.kt`) para abrir el video oficial de la canción actual directamente en la pestaña Videos, pausando la música.

## Cambios realizados
- **Renombre de "Full video"**:
  - `app/src/main/res/values/mochy_strings.xml`: `video_mode` → `Switch to landscape`.
  - `app/src/main/res/values-es/mochy_strings.xml`: se añadió `video_mode` → `Cambiar pantalla a horizontal`.
  - `app/src/main/res/values/player_sheets_strings.xml` y `app/src/main/res/values-es/player_sheets_strings.xml`: `ps_action_full_video` → `Switch to landscape` / `Cambiar pantalla a horizontal`.
  - `app/src/main/kotlin/com/mochyy/mochymusic/ui/player/studio/PlayerMenuActions.kt`: etiqueta base de `FULL_VIDEO` actualizada a `Switch to landscape`.
- **Opción "Watch in Videos" / "Ver en Videos"**:
  - `app/src/main/res/values/video_strings.xml` y `app/src/main/res/values-es/video_strings.xml`: se añadieron `watch_in_videos` y `watch_in_videos_not_found`.
  - `app/src/main/kotlin/com/mochyy/mochymusic/ui/player/menu/PlayerActionMenu.kt`: nueva fila justo debajo de `onFullVideo` que resuelve el `videoId` (desde `YouTubeVideoSessions.showing`, `metadata.id` si `isVideoSong`, `YouTubeVideoUrlCache`, o `findOfficialMusicVideoId(...)`). Si lo encuentra, pausa `playerConnection.player`, envía la solicitud a `VideoLaunchBridge`, cierra el menú y navega a `Screens.Videos.route` (colapsando el mini reproductor de música). Si no encuentra video, muestra un aviso breve (`Toast`).
  - `app/src/main/kotlin/com/mochyy/mochymusic/ui/screens/video/VideoLaunchBridge.kt`: puente reactivo (`StateFlow<PendingVideoLaunch?>`) entre Música y la pestaña Videos.
  - `app/src/main/kotlin/com/mochyy/mochymusic/video/ui/LinkPlaybackNavigation.kt`: `linkedVideo(videoId)` pasó a `fun` pública para reutilizarse desde `VideosScreen`.
  - `app/src/main/kotlin/com/mochyy/mochymusic/ui/screens/video/VideosScreen.kt`: observa `VideoLaunchBridge.pending`, reproduce el video en `playerViewModel.playVideo(...)` con la posición actual de la canción y expande `playerSheetState`.

## Verificación
- Comando ejecutado: `.\gradlew.bat :app:compileArm64FossDebugKotlin --console=plain --max-workers=1`
- Resultado: `BUILD SUCCESSFUL in 19m 1s` (sin errores).
