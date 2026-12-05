# Encargo 04: que Videos y Música se sientan una sola app

**Lánzalo solo cuando el 02 y el 03 compilen y estén probados en el teléfono.** Antes de nada lee
`AGENTS.md` completo y cúmplelo. K = `app/src/main/kotlin/com/mochyy/mochymusic`.
V = `K/video` (lo traído de Flow). FLOW = `C:\Users\dezzy\antigravity\Flow` (solo lectura).

## Reglas
- Sin git en el repo de Dezzy.
- **No cambies el esquema de ninguna base de datos**, ni la de Dezzy ni `dezzy_video.db` (nada de columnas,
  tablas ni migraciones nuevas). Todo se conecta leyendo y llamando a funciones que ya existen. Si algo
  de verdad necesita un cambio de esquema, para, explícalo en el informe y no lo hagas.
- No reescribas pantallas de Flow ni de Dezzy: añade el puente en el punto justo, con el menor código posible.
- Comprueba con búsqueda cada clase o función antes de usarla; las de abajo son las que encontré, verifícalas.
- Cinco partes. **Compila después de cada una** (`./gradlew :app:compileArm64FossDebugKotlin`). Si una no
  compila, deshaz solo esa parte, anótala y sigue con la siguiente.
- Textos nuevos solo en `values/` y `values-es/`.

## Parte 1: me gusta compartido
- Dar me gusta a un video **musical** en Videos lo marca también como canción favorita en Dezzy, y quitarlo lo quita.
  Y al revés: dar me gusta a una canción en Dezzy lo marca como video que te gusta en Videos.
- Dezzy: `SongEntity.toggleLike()` (`K/db/entities/SongEntity.kt:69`) y cómo lo llama el reproductor.
- Videos: `LikedVideosRepository.likeVideo` (`V/data/local/LikedVideosRepository.kt:50`),
  `LocalDataManager.toggleLike` (`V/data/local/LocalDataManager.kt:267`) y `V/data/engagement/LikedMediaUseCase.kt`.
  Es justo el sitio donde Flow sincronizaba con su propia biblioteca de música (lo quitó el encargo 02): pon
  ahí el puente hacia Dezzy.
- Solo videos musicales (`isMusic`), para no llenar tus favoritas de videos que no son canciones.
- Evita el bucle: un cambio que viene del otro lado no debe rebotar.

## Parte 2: artista conectado
- En la página de un artista de Dezzy (ruta `artist/{artistId}`, `K/ui/screens/NavigationBuilder.kt:949`), una fila
  o botón "Ver canal" que abre su canal en la pestaña Videos con `navigateToYoutubeChannel(...)` (`V/ui/ChannelNavigation.kt:6`).
  Usa el estilo de las filas que ya tiene esa pantalla.
- En el canal de Flow, si el canal es de un artista de música, un botón "Ver en Música" que abre `artist/{id}` en Dezzy.
- Explica en el informe cómo sacas el id del canal desde el artista y al revés. Si no hay forma fiable, no muestres el botón.

## Parte 3: buscar una vez
- En los resultados en línea del buscador de Dezzy (`K/ui/screens/search/OnlineSearchResult.kt`,
  `OnlineSearchScreen.kt`) añade una sección **Videos** con los primeros resultados de video, usando la búsqueda
  de Flow (busca en V cómo hace su búsqueda), y un "Ver más" que abre la búsqueda en la pestaña Videos.
- Usa las tarjetas y el espaciado del buscador de Dezzy, no inventes un diseño. Si no cabe sin rehacer la pantalla,
  pon solo la fila "Ver más en Videos" y anótalo.

## Parte 4: descargas juntas
- Los videos descargados (de `DownloadDao` en `dezzy_video.db`) aparecen en la Biblioteca de Dezzy
  (`K/ui/screens/library/`), como una colección más, con el mismo estilo que las otras colecciones de la Biblioteca.
- Al tocar uno se abre en la pestaña Videos, en su reproductor. No se copian archivos ni se mezclan con las descargas de música.

## Parte 5: tu cuenta
- Primero averigua y escribe en el informe si Flow tiene inicio de sesión de YouTube (mira `V/data/profile/ProfileWebView.kt`
  y FLOW). Los "perfiles" de Flow pueden ser solo perfiles locales: no lo des por hecho.
- Dezzy ya inicia sesión con YouTube y guarda la cookie en `InnerTubeCookieKey` (`K/constants/PreferenceKeys.kt:1083`).
  Si hay sesión, añade en Videos (en los ajustes de importar, junto a Takeout, NewPipe y LibreTube)
  una opción "Traer de mi cuenta de YouTube" que lea de la cuenta y guarde en `dezzy_video.db`, usando las
  funciones de guardar de Flow de siempre:
  1. **Suscripciones** → suscripciones de Flow (`V/data/engagement/VideoEngagementUseCase.kt`).
  2. **Playlists de videos** de la cuenta → playlists de Flow (`PlaylistDao`), con sus videos.
  3. **Videos que te gustan** → Me gusta de Flow (`LikedVideosRepository`).
  4. **Ver más tarde** → la lista Ver más tarde de Flow.
  5. **Historial de YouTube** → historial de Flow (`WatchHistoryDao`). Opcional, con su propio interruptor apagado por defecto.
  Cada cosa con su casilla para elegir qué traer. Se puede volver a pulsar para actualizar: no duplica lo que ya está.
- Comprueba primero si la cookie de YouTube Music de Dezzy sirve para leer esas listas de youtube.com (es la misma
  cuenta de Google, pero no lo des por hecho). Si una lista no se puede leer, trae las demás y dilo en el informe.
- Es una copia de la cuenta hacia la app, en un solo sentido. No va a la inversa en este encargo.
- Solo se lee la cuenta. No subas ni cambies nada en YouTube. Nunca guardes la cookie en otro sitio ni la escribas en logs.
- Si no hay forma segura, no lo hagas y explícalo.

## Al terminar
- Informe en `design/informes/04-videos-y-musica-conectados.md`: por cada parte, hecha o no, archivos tocados
  (archivo:línea) y qué probar en el teléfono.
