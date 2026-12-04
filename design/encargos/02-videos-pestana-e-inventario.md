# Encargo 02: pestaña de Videos + migración grande de Flow

Eres el programador de este encargo. Antes de nada lee `AGENTS.md` completo y cúmplelo, y luego
`design/videos-plan.md`. Este encargo es **grande a propósito**: el usuario quiere que migres de
Flow todo lo que puedas en una sola pasada, por bloques, compilando al final de cada bloque.
K = `app/src/main/kotlin/com/mochyy/mochymusic`. FLOW = `C:\Users\dezzy\antigravity\Flow`.

## Reglas de este encargo
- **NO uses git en el repo de Dezzy** (ni commit, ni ramas, ni stash, ni checkout): hay cambios sin guardar de otra tarea que no debes tocar.
- Clona Flow **fuera** del repo: `git clone --depth 1 https://github.com/Flow-Tube/Flow C:\Users\dezzy\antigravity\Flow`.
  Ese clon es solo para leer y copiar: no ejecutes sus scripts (`run_gradle.bat`, `scripts/`), ni lo compiles, ni corras graphify ahí.
- Lee `FLOW\AGENTS.md` como referencia de cómo está hecho Flow; las reglas que mandan aquí son las de Dezzy.
- **Copia, no reescribas.** Las pantallas, funciones y comportamiento quedan *tal cual* Flow. Solo cambias lo necesario para que compile dentro de Dezzy (paquete, `R`, nombres de recursos, conflictos).
- Paquete nuevo: `io.github.aedev.flow` → `com.mochyy.mochymusic.video` (carpeta `K/video/`), conservando la estructura de subcarpetas de Flow. Haz el cambio de paquete e imports con un script (PowerShell o Python), no a mano archivo por archivo.
- Recursos de Flow (`drawable`, `values/strings.xml`, etc.): cópialos con el prefijo `vid_` en el nombre (p. ej. `R.string.vid_home`) y reescribe las referencias con el mismo script, para que nunca choquen con los de Dezzy. Textos: solo `values/` y `values-es/` (archivos nuevos `vid_strings.xml`); no toques otros idiomas.
- **No subas `minSdk`** (Dezzy es 24, Flow 26): donde Flow use algo de API 26+, protégelo con `Build.VERSION.SDK_INT`.
- **No toques el esquema de Room de Dezzy.** La base de datos de Flow (`data/local/AppDatabase`) se queda como una base **aparte** (`dezzy_video.db`) con su propia carpeta de esquemas.
- Versiones: Flow usa Kotlin 2.4.10 y Media3 1.11.0; Dezzy usa Kotlin 2.3.10 y Media3 1.7.1. Primero intenta compilar **sin** subirlas, adaptando el código de Flow. Solo si es imposible, sube Media3 a 1.11.0 (y nada más), anótalo en el informe y comprueba que la música de Dezzy sigue compilando. No subas Kotlin, AGP ni el BOM de Compose.
- Sin dependencias nuevas salvo las que Flow necesite de verdad para lo que copias; anota cada una con su peso aproximado. Hilt y Room ya están en Dezzy.
- Sin tocar versión de la app, firma, app ID ni CI.
- Comprueba con búsqueda cada clase o función que uses; no inventes APIs.

## Qué NO se copia
Su reproductor de música (`data/music`, `data/newmusic`, `ui/screens/music`), letras (`data/lyrics`), reconocimiento (`data/recognition`, `ui/screens/recognition`), scrobble, TV (`TvActivity`, `ui/tv`), `sync/`, `sync2/`, `ui/screens/sync`, `discord/`, `applock/`, `widget/`, `ui/screens/widgets`, `ui/screens/lockscreen`, actualizador (`data/update`, `ui/screens/update`), ecualizador (`ui/screens/equalizer`), `ui/screens/crash`, `ui/screens/onboarding`, y sus 11 temas (la pestaña usa el `MaterialTheme` de Dezzy). Si algún archivo que sí copias depende de esto, quita esa dependencia (deja la función sin esa parte) y anótalo.

## Bloque A: la pestaña y el ícono
1. `app/src/main/res/raw/videos.svg` (contorno), exactamente:
   ```xml
   <svg width="57" height="51" viewBox="0 0 57 51" fill="none" xmlns="http://www.w3.org/2000/svg">
   <path d="M43 4H14C9.58172 4 6 7.58172 6 12V39C6 43.4183 9.58172 47 14 47H43C47.4183 47 51 43.4183 51 39V12C51 7.58172 47.4183 4 43 4Z" stroke="white" stroke-width="5"/>
   <path d="M24 17.5V33.5L37 25.5Z" fill="white" stroke="white" stroke-width="3" stroke-linejoin="round"/>
   </svg>
   ```
   `app/src/main/res/raw/videos_filled.svg` (relleno, el triángulo queda hueco):
   ```xml
   <svg width="57" height="51" viewBox="0 0 57 51" fill="none" xmlns="http://www.w3.org/2000/svg">
   <path fill-rule="evenodd" clip-rule="evenodd" d="M13.5 0.5H43.5C50.1274 0.5 55.5 5.87258 55.5 12.5V38.5C55.5 45.1274 50.1274 50.5 43.5 50.5H13.5C6.87258 50.5 1.5 45.1274 1.5 38.5V12.5C1.5 5.87258 6.87258 0.5 13.5 0.5ZM23 16V35L38 25.5Z" fill="white"/>
   </svg>
   ```
   Antes, mira cómo se cargan `lib.svg` / `lib_fill.svg` y comprueba que el lector de SVG de Dezzy acepta `fill-rule="evenodd"`. Si no, usa dos capas (rectángulo blanco + triángulo del color de la barra) y anótalo.
2. `K/ui/screens/Screens.kt`: nuevo `object Videos` (`titleId = R.string.videos_tab`, `iconIdInactive = R.raw.videos`,
   `iconIdActive = R.raw.videos_filled`, `route = "videos"`). `MainScreens = listOf(Home, Search, Library, Videos)`.
   **No borres** `object Settings` ni su ruta.
3. Revisa todos los usos de `MainScreens`, `Screens.Settings` y `"settings"` (al menos `MainActivity.kt`,
   `NavControllerUtils.kt`, `NavigationBuilder.kt`, `AppNavigation.kt`, `NavCollapse.kt`) para que Ajustes se siga
   abriendo desde el menú del perfil, el botón atrás funcione igual, y la barra inteligente y la delgada (`SlimNavBarKey`) sigan bien.
4. `K/ui/screens/video/VideosScreen.kt`, registrada con `composable(Screens.Videos.route)` en `NavigationBuilder.kt`.
   Mientras no exista la interfaz de Flow, muestra "Muy pronto"; en el bloque E pasa a ser la entrada a Flow.
5. Textos `videos_tab` y `videos_coming_soon` en `res/values/video_strings.xml` ("Videos", "Coming soon") y `res/values-es/video_strings.xml` ("Videos", "Muy pronto").
6. Compila (comando de abajo). Si falla, arréglalo antes de seguir.

## Bloque B: inventario y base (~45.000 líneas)
1. Escribe `design/videos-inventario.md`: commit de Flow clonado, cada carpeta de `FLOW/app/src/main/java/io/github/aedev/flow/` con a qué bloque va (o "no se copia"), dependencias que hacen falta y en qué versión, y qué choca con Dezzy.
2. Copia: `di/`, `network/`, `innertube/`, `extensions/`, `util/`, `utils/`, `platform/`, `data/model`, `data/innertube`, `data/local`, `data/repository`, `data/paging`, `data/images`, `data/migration`.
3. Hilt: los módulos de Flow no pueden dar los mismos tipos que ya da Dezzy (por ejemplo `OkHttpClient`, `DataStore`, la base de datos). Ponles un `@Qualifier` propio (`@VideoScope`, `@Named("video")` o similar).
4. Lo que hace `FlowApplication.kt` / `StartupWarmups.kt` al arrancar va a una función `VideoInit.start(context)` que Dezzy llama desde `App.kt`, sin bloquear el arranque (en segundo plano).
5. Compila.

## Bloque C: datos de video (~45.000 líneas)
Copia: `data/video`, `data/search`, `data/feed`, `data/subscriptions`, `data/shorts`, `data/comments`, `data/community`,
`data/engagement`, `data/contentfilter`, `data/recommendation` (FlowNeuro), `data/download`, `data/playlist`,
`data/stats`, `data/profile`, `data/backup`, `data/transcript`, `data/translation`, `data/notes`, `data/wellbeing`,
`data/audio`, `data/localmedia`, más los recursos de `FLOW/app/src/main/resources/neuro/` (cópialos dentro de `app/src/main/resources/neuro/` o donde los lea el código). Compila.

## Bloque D: reproductor de video (~45.000 líneas)
1. Copia `player/`, `service/` y `notification/` (solo lo de video).
2. El servicio de Flow queda como un servicio **aparte** del de música de Dezzy, con su propio `MediaSession`
   y su propia notificación. Regístralo en `AndroidManifest.xml` (permisos que falten, PiP en la actividad).
3. Al empezar un video, pausa la música de Dezzy; al poner música, pausa el video. Busca cómo pausa Dezzy su reproductor; no lo inventes.
4. Compila.

## Bloque E: interfaz (lo más grande, ~100.000 líneas)
1. Copia `ui/components/` y estas pantallas de `ui/screens/`: `home`, `search`, `channel`, `player`, `shorts`,
   `subscriptions`, `library`, `history`, `playlists`, `categories`, `notifications`, `post`, `recap`, `notes`, `playon`
   y de `settings` solo los ajustes de video (calidad, SponsorBlock, DeArrow, Return YouTube Dislike, descargas,
   subtítulos, gestos, recomendaciones), que se abren desde un engrane dentro de la pestaña Videos.
2. `VideosScreen` aloja la navegación de Flow con su **propio** `NavHost` dentro de la pestaña, para no mezclar sus rutas con las de Dezzy.
3. Envuelve todo en el `MaterialTheme` de Dezzy.
4. Compila.

## Bloque F: créditos (obligatorio, AGENTS.md regla 1)
- Arriba de cada archivo copiado, conserva su aviso de copyright y añade
  `// Adapted from Flow by A-EDev (https://github.com/Flow-Tube/Flow), GPL-3.0` (con el script).
- `NOTICE`: sección nueva para Flow (A-EDev, GPL-3.0, enlace) y lo que Flow acredita: NewPipe, NewPipeExtractor, PipePipe, LibreTube, MetroList. Cualquier carpeta de terceros (como `org/tartarus/snowball/`) conserva su licencia.
- README: añade Flow a la lista de créditos. **No toques** el bloque entre los marcadores `mochy-credit`.
- Pantalla Acerca de: una línea nueva (`res/values/` y `values-es/`) "Videos basados en Flow, de A-EDev".

## Si un bloque no sale
Si después de intentarlo en serio un bloque no compila, **borra solo los archivos nuevos de ese bloque**,
deshaz sus cambios en archivos existentes, vuelve a compilar para confirmar que todo queda como estaba
al terminar el bloque anterior, y detente ahí. Mejor 3 bloques que compilan que 5 rotos.

## Verificación (obligatoria, tú la corres al final de cada bloque)
```
./gradlew :app:compileArm64FossDebugKotlin --console=plain
```
Si falla, corrígelo y vuelve a correrlo. Anota la línea `BUILD ...` de cada bloque.

## Informe (lo último que haces)
Escribe `design/informes/02-videos-pestana-e-inventario.md` con: hasta qué bloque llegaste, cuántos archivos y líneas
copiaste por bloque, archivos de Dezzy que cambiaste, dependencias o versiones que subiste, lo que quitaste de Flow
para que compilara, el resultado exacto de cada compilación, dudas, y lo no verificado (no lo probaste en el teléfono).
Escríbelo solo al terminar; otro proceso espera ese archivo.
