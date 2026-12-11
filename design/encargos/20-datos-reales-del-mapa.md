# Encargo 20: el Mapa musical con datos reales (Apple Music + kworb)

**Hazlo después del encargo 19.** Antes de nada, lee `AGENTS.md` completo y cúmplelo.

K = `app/src/main/kotlin/com/mochyy/mochymusic`. Lo que se toca está en `K/musicmap/` y en `K/ui/screens/musicmap/` (lo hizo el encargo 18).

## El problema
- Hoy el top de cada país sale de YouTube Music.
- En `MusicMapCharts.kt` (~l.276-282), la app elige primero "daily top music videos" y, si no lo encuentra, **"trending"**.
- Tendencias mete cualquier video viral que no es música. Por ejemplo, salió "Atrapado en los Backrooms" como n.º 1 de México.
- Además no hay cifras reales: solo puestos.

## La solución (aprobada por el usuario, 2026-12-09)
Tres fuentes gratis, sin cuenta y sin clave. Ya las probé y responden:

1. **Ranking por país: Apple Music, top de canciones.** Es oficial, JSON, y trae solo canciones.
   - Dirección: `https://rss.marketingtools.apple.com/api/v2/{cc}/music/most-played/{50|100}/songs.json`. `{cc}` es el código del país en minúsculas.
   - Cada resultado trae `name`, `artistName`, `artworkUrl100` (cambia `100x100bb` por `600x600bb`), `genres` y `releaseDate`.
   - Algunos países no tienen feed y la respuesta llega vacía (por ejemplo `kr`). Ahí entra el respaldo del punto 3.
2. **Cifras reales: kworb.net.** Copia los tops diarios de Spotify, con reproducciones. Se lee su página HTML, sin cuenta ni Spotify.
   - **Top diario por país:** `https://kworb.net/spotify/country/{cc}_daily.html` (unos 77 países; el mundial es `global_daily.html`).
     - La tabla tiene las columnas `Pos, P+, Artist and Title, Days, Pk, (x?), Streams, Streams+, 7Day, 7Day+, Total`.
     - El artista y el título están en `<td class="text mp">`, con enlaces `../artist/…` y `../track/{id}.html`.
     - La lista de países se saca de los enlaces `country/{cc}_daily.html` de `https://kworb.net/spotify/`.
   - **Historial de una canción:** `https://kworb.net/spotify/track/{id}.html`. Tiene su puesto y sus reproducciones por país y por día. Mira el HTML real antes de escribir el lector.
3. **Respaldo: YouTube Music.**
   - Solo si un país no está en Apple. Usa solo la lista de **top de canciones** ("top songs") de ese país.
   - **Nunca uses "trending" ni "top music videos".** Si no hay top de canciones, el país queda sin top (gris en el mapa).

**Para reproducir:**
- Al tocar una canción de Apple o de kworb, búscala en YouTube Music con `"{artista} {título}"`, con el cliente innertube que ya usa la app (Grep).
- Elige el primer resultado que sea **canción**, no video.
- Guarda en la caché la relación entre la canción y su `videoId`, para no buscarla otra vez.

## Reglas
- **Sin git.**
- **Compila solo el código, no el APK.** Usa `./gradlew :app:compileArm64FossDebugKotlin` hasta ver `BUILD SUCCESSFUL`. Antes, mira que haya 8 GB libres en `C:`.
- **Sin dependencias nuevas.**
  - Para leer el HTML de kworb, usa lo que ya haya en el proyecto (búscalo con Grep: Jsoup, Ksoup o similar). Si no hay nada, usa expresiones regulares sencillas y bien probadas.
  - Para las peticiones, usa el cliente HTTP que ya usa la app.
- **Sin servidor propio, sin claves, sin Spotify:** nada de iniciar sesión en Spotify ni el aviso "Conectar Spotify".
- **Trata bien a kworb.** No tiene API oficial.
  - Un `User-Agent` normal de la app, máximo 2 peticiones a la vez y una pausa corta entre ellas.
  - Cada página se guarda un día en la caché (`filesDir/music_map/`).
  - Si kworb falla o cambia su diseño, el mapa sigue funcionando con Apple y simplemente no muestra cifras. Nunca se cae la app.
- **Nada inventado.**
  - Si un número no viene de una fuente, no se muestra.
  - Nada de estimar "personas" a partir de reproducciones. Se dice "reproducciones" (son de Spotify), y Apple da el puesto.
- **No cambies:** el esquema de Room, la versión, la firma, el app ID, el CI, los `values-*` que ya existen, `docs/` ni `vercel.json`.
  - Los textos nuevos van en `experiences_strings.xml` (`values/` y `values-es/`).
- **Antes de usar cualquier función, búscala con Grep.**
- **Animaciones:** usa las que ya tiene la app (`OdometerText` para las cifras).
- **En `design/` solo escribes el informe.**

## Qué hacer
1. **Fuentes.** Crea en `K/musicmap/` estos archivos:
   - `AppleMusicCharts.kt`: lee el feed de Apple.
   - `KworbCharts.kt`: lee el top por país de kworb y el historial de una canción.
   - `ChartSongMatcher.kt`: busca en YouTube Music y guarda el `videoId`.
   
   Cada uno con su caché de un día y sus pruebas.
2. **`MusicMapCharts.kt`.**
   - Ahora el ranking de cada país sale de Apple, con YouTube "top songs" como respaldo. Quita "trending" y "top music videos".
   - El top de kworb se carga aparte y se **une** al ranking por artista y título normalizados: sin acentos, en minúsculas, sin "(feat. …)", "(w/ …)", "- Remix" ni similares.
   - Si una canción está en las dos fuentes, muestra sus reproducciones del día y su cambio (`Streams` y `Streams+`).
3. **Hoja del país.** Cada fila lleva:
   - el puesto de Apple;
   - el movimiento (▲▼), sacado de los días guardados;
   - y, si hay dato de kworb, una línea pequeña en gris: "1,6 M reproducciones hoy · +125 mil".
   
   Debajo del título pon la fuente: "Top de Apple Music · reproducciones de Spotify vía kworb".
4. **"Dónde suena una canción".**
   - Con el artista y el título, busca la canción en los tops de kworb de todos sus países. Si está, abre su página de historial (`track/{id}.html`).
   - Muestra datos reales:
     - en cuántos países está hoy;
     - su mejor puesto y dónde;
     - días seguidos en el top (la columna `Days`);
     - **reproducciones de hoy sumadas entre países**;
     - la línea de la semana con el puesto real por día, sacada del historial de kworb (y no solo de los días que la app tenga guardados).
   - Si no está en kworb, usa los tops de Apple de hoy (solo los puestos).
   - Si no está en ninguno, el estado vacío de siempre.
   - Cambia la nota de abajo a: "Puestos de Apple Music y reproducciones de Spotify (kworb). Se actualiza una vez al día."
5. **Buscar una canción dentro del Mapa.**
   - Añade una lupa en la cabecera del Mapa. Abre un buscador que mira primero en los tops cargados y luego en YouTube Music.
   - Al elegir una canción, abre "Dónde suena" con ella.
6. **Géneros** (los chips del mapa):
   - usa el campo `genres` de Apple cuando exista;
   - quita el género genérico "Música" / "Music";
   - si no hay género, la canción solo aparece en "Mundo".
7. **Países.**
   - El mapa tiñe los países que tengan top de Apple, de YouTube o de kworb.
   - Los que tienen cifras de kworb llevan un punto más brillante.
   - "EN VIVO · N países" cuenta los que cargaron de verdad.

## Pruebas unitarias
- Leer un JSON de Apple de ejemplo (guárdalo en `src/test/resources`).
- Leer un HTML de kworb de ejemplo, tanto del top del país como del historial de una canción.
- Normalizar y unir títulos: "Olimpo (w/ Fuerza Regida)" contra "Olimpo".
- Que nunca se elija "trending".
- Que, si kworb falla, el mapa siga con Apple.

## Al terminar
- El código compila con `compileArm64FossDebugKotlin` (`BUILD SUCCESSFUL`). No armes el APK.
- Escribe el informe en `design/informes/20-datos-reales-del-mapa.md`, en español sencillo. Debe decir:
  - qué fuente se usa para qué;
  - qué pasa si una falla;
  - cuántos países tiene cada fuente;
  - qué falta probar en el teléfono;
  - qué archivos tocaste.
