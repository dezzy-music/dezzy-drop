# Informe 20: el Mapa musical con datos reales (Apple Music + kworb)

## Qué fuente se usa para qué

1. **Ranking por país — Apple Music (`AppleMusicCharts.kt`):**
   - Feed oficial público en JSON (`rss.marketingtools.apple.com/api/v2/{cc}/music/most-played/50/songs.json`), solo de canciones (nada de videos virales ni tendencias).
   - Aporta puesto, título, artista, portada en alta (`600x600bb`) y géneros reales (quitando el genérico "Música" / "Music"; si una canción no tiene otro género, solo aparece en "Mundo").
2. **Cifras reales — kworb.net (`KworbCharts.kt`):**
   - Lee con Jsoup (ya incluido en el proyecto, sin dependencias nuevas) los tops diarios de Spotify por país (`country/{cc}_daily.html`) y el historial diario por canción (`track/{id}.html`).
   - Se respeta a kworb: `User-Agent` normal, máximo 2 peticiones a la vez y pausa de 180 ms entre peticiones, con caché local de 24 horas en `filesDir/music_map/kworb/`.
   - Sus cifras (reproducciones del día, cambio respecto a ayer, días seguidos y puestos diarios reales) se unen al top de Apple Music normalizando artista y título en `ChartSongMatcher.kt` (sin acentos, en minúsculas, sin `(feat. …)`, `(w/ …)`, `- Remix`, etc.).
3. **Respaldo — YouTube Music (`MusicMapCharts.kt`):**
   - Solo se consulta si un país no tiene feed en Apple Music.
   - Únicamente usa listas de **"top songs"** (`chooseYouTubeTopSongsPlaylist`). Se eliminó por completo "trending" y "top music videos".
4. **Reproducción (`ChartSongMatcher.kt`):**
   - Al tocar una canción de Apple o kworb en la hoja del país, busca `"{artista} {título}"` en YouTube Music con `YouTube.search(..., FILTER_SONG)`, elige la primera canción (nunca video) y guarda el `videoId` en `filesDir/music_map/matched_videos.json` para no buscarla de nuevo.

## Qué pasa si una fuente falla

- **Si kworb falla o cambia su HTML:** el mapa y las hojas de país siguen funcionando con Apple Music (o el respaldo de YouTube Music) y simplemente no muestran cifras de reproducciones ni se cae la app.
- **Si Apple Music no tiene feed para un país:** entra el respaldo de YouTube Music ("top songs"). Si tampoco hay lista de canciones, el país queda sin top (gris en el mapa) y no entra en la cuenta de `EN VIVO · N países`.
- **En "Dónde suena una canción":** primero busca la canción en kworb (para abrir `track/{id}.html` con días seguidos, reproducciones de hoy sumadas y puestos reales por día); si no está en kworb, usa los tops guardados de Apple/YouTube; si no está en ninguno, muestra el estado vacío y siempre la nota aclaratoria abajo.

## Cuántos países tiene cada fuente

- **Mapa de puntos (`MusicMapCountries.ALL`):** 40 países con coordenadas en el globo y mapa plano.
- **Apple Music:** cubre la mayoría de esos 40 países (los que no tienen feed, como Corea del Sur `kr`, pasan al respaldo de YouTube Music).
- **kworb.net:** tiene **77** entradas en su índice (`global` + 76 países) verificadas directamente en `https://kworb.net/spotify/`. Los países con datos de kworb brillan con un punto verde más intenso en el mapa.
- **YouTube Music ("top songs"):** solo cubre los países faltantes de Apple que tengan lista oficial de canciones.

## Qué falta probar en el teléfono

- Verificar en red real la carga de los 40 países desde Apple Music + kworb y la velocidad de apertura de la hoja de país.
- Probar la reproducción al tocar una canción de Apple/kworb (resolución de `videoId` vía `ChartSongMatcher`) y el botón de Radio.
- Probar el buscador del Mapa (lupa) buscando primero en los tops cargados y luego en YouTube Music, y comprobar que abre "Dónde suena" con la canción elegida.
- Verificar "Dónde suena" con una canción real que esté en `kworb.net/spotify/track/{id}.html` para confirmar la suma de reproducciones y la gráfica semanal real.

## Archivos tocados y creados

- **Creados:**
  - `app/src/main/kotlin/com/mochyy/mochymusic/musicmap/AppleMusicCharts.kt`
  - `app/src/main/kotlin/com/mochyy/mochymusic/musicmap/KworbCharts.kt`
  - `app/src/main/kotlin/com/mochyy/mochymusic/musicmap/ChartSongMatcher.kt`
  - `app/src/test/resources/apple_mx_sample.json`
  - `app/src/test/resources/kworb_mx_daily_sample.html`
  - `app/src/test/resources/kworb_track_sample.html`
  - `app/src/test/kotlin/com/mochyy/mochymusic/musicmap/RealMapDataTest.kt`
- **Modificados:**
  - `app/src/main/kotlin/com/mochyy/mochymusic/musicmap/MusicMapCharts.kt`
  - `app/src/main/kotlin/com/mochyy/mochymusic/musicmap/MusicMapAnalytics.kt`
  - `app/src/main/kotlin/com/mochyy/mochymusic/musicmap/MusicMapRepository.kt`
  - `app/src/main/kotlin/com/mochyy/mochymusic/ui/screens/experiences/ExperiencesScreen.kt`
  - `app/src/main/kotlin/com/mochyy/mochymusic/ui/screens/musicmap/MusicMapScreen.kt`
  - `app/src/main/kotlin/com/mochyy/mochymusic/ui/screens/musicmap/MusicMapSheet.kt`
  - `app/src/main/kotlin/com/mochyy/mochymusic/ui/screens/musicmap/WhereSongPlaysScreen.kt`
  - `app/src/main/kotlin/com/mochyy/mochymusic/ui/screens/NavigationBuilder.kt`
  - `app/src/main/res/values/experiences_strings.xml`
  - `app/src/main/res/values-es/experiences_strings.xml`
