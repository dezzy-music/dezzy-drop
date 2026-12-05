# Encargo 03: botón "Ver en Videos" en el menú de la canción

**Lánzalo solo cuando el encargo 02 haya terminado** (necesita el reproductor y las pantallas de Flow
de los bloques D y E). Antes de nada lee `AGENTS.md` completo y cúmplelo.
K = `app/src/main/kotlin/com/mochyy/mochymusic`.

## Qué quiere el usuario
En la hoja que se abre desde el reproductor (portada arriba; tarjetas Iniciar radio, Añadir a lista,
Descargar, Compartir; debajo la fila "Full video"):
1. Una fila nueva **"Ver en Videos"** justo **encima** de la fila "Full video".
   Al pulsarla se cierra la hoja, se cambia a la pestaña **Videos** y se abre ahí el video de esa
   canción en el reproductor de Flow, igual que cuando a Flow le llega un enlace de YouTube.
   No se abre en el reproductor de música de Dezzy.
2. La fila "Full video" pasa a llamarse **"Cambiar pantalla a horizontal"**. Hace lo mismo que hoy.
3. No se toca nada más: ni Compartir, ni "Ver video", ni los Shorts (los Shorts son los de Flow, ya traídos tal cual).

## Dónde está
- La hoja: `K/ui/player/menu/PlayerActionMenu.kt`. La fila "Full video" está en el bloque
  `if (onFullVideo != null) { ... MenuRow(icon = R.drawable.fullscreen, title = ...R.string.video_mode ...) }`
  (cerca de la línea 348). La fila nueva va antes de ese bloque, con el mismo `MenuRow`, el mismo
  espaciado (`Spacer(Modifier.height(SectionGap))`, y 8.dp entre filas seguidas, como ya hace
  `videoRowsShown`) y el ícono `R.raw.videos` de la pestaña (o un drawable equivalente si `MenuRow`
  solo acepta drawables; compruébalo).
- Solo se muestra si hay canción (`currentMetadata != null`) y no es local (`id` empieza por `LOCAL_`).

## Qué video se abre
1. Si Dezzy ya encontró el video de la canción, usa ese: `lookUpVideo(mediaId, title, artist, isVideoSong)`
   en `K/ui/player/YouTubeVideoLookup.kt` devuelve `OfficialMusicVideo.videoId` (respeta el video que el
   usuario eligió a mano en "¿video equivocado?", porque esa función ya lo hace).
2. Si no hay video encontrado, usa el `id` de la canción (es un id de YouTube de 11 caracteres).

## Cómo se abre en Videos
- **No inventes un camino nuevo.** Busca en el código de Flow ya copiado (`K/video/`, y el
  `MainActivity` / navegación original en `C:\Users\dezzy\antigravity\Flow`) cómo Flow abre un video
  cuando recibe un enlace (`K/video/utils/YouTubeLink.kt` → `YouTubeLink.Video`) y llama a esa misma
  función o ruta con el id.
- Para cambiar de pestaña usa la navegación que ya existe hacia `Screens.Videos.route`
  (`K/ui/screens/Screens.kt`, `NavigationBuilder.kt`). La hoja ya recibe `onOpenRoute: ((String) -> Unit)?`;
  si sirve, úsalo; si no, añade un parámetro `onOpenInVideos: ((String) -> Unit)?` y pásalo desde
  `BottomSheetPlayer.kt` (las dos llamadas que hoy pasan `onFullVideo`).
- La música de Dezzy se pausa sola al empezar el video (`MusicService.pauseFromVideo()`, del encargo 02); compruébalo.
- El reproductor de música se colapsa al cambiar de pestaña, como cuando se abre cualquier otra ruta desde la hoja.

## Textos
- Nuevo `ps_action_open_in_videos`: `values/` "Watch in Videos", `values-es/` "Ver en Videos".
- `video_mode`: `values/` "Switch to landscape"; añade a `values-es/mochy_strings.xml` "Cambiar pantalla a horizontal"
  (hoy no existe en español, por eso el teléfono muestra "Full video" en inglés).
- `ps_action_full_video` (el mismo botón en el editor de botones del reproductor): mismo cambio en `values/` y `values-es/`.
- No toques los otros idiomas (`values-ko`, `values-pt-rBR`, etc.).

## Al terminar
- Compila: `./gradlew :app:compileArm64FossDebugKotlin`. Si falla, deshaz este encargo y explica el error.
- Sin git (ni commit ni ramas).
- Informe en `design/informes/03-ver-en-videos.md`: archivos tocados, qué función de Flow usaste para abrir el video
  (archivo:línea), y qué pasa si la pestaña Videos aún no estaba abierta.
