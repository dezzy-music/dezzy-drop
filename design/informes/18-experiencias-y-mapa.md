# Informe 18: pestaña Experiencias y Mapa musical

## Qué se hizo

1. **Quinta pestaña "Experiencias" (`Screens.Experiences`):**
   - La quinta pestaña de la barra inferior dejó de ser Audiolibros y pasó a ser **Experiencias**, con el icono de destellos (`R.drawable.sparks`) y la ruta `experiences`.
   - Audiolibros sigue funcionando igual como ruta normal (`audiobooks?tab=...`) y se abre desde el mosaico; las rutas de detalle y lectura (`audiobook/{bookId}` y `audiobook_reader/{bookId}`) y el toque en el mini reproductor para abrir el lector no se tocaron y siguen igual.
   - La cabecera muestra el título y la fecha con el número real de experiencias, **sin avatar ni foto de perfil**.
   - **La baraja:** muestra la tarjeta destacada al frente (elegida por la fecha para que cambie cada día y sea siempre la misma ese día) y dos tarjetas asomando detrás. Al deslizar hacia arriba, sube la siguiente con resorte amortiguado y vibración ligera. La tarjeta del Mapa gira despacio el globo y muestra `EN VIVO` con el número real de países cargados y tres portadas de n.º 1.
   - **Sigues en · Audiolibro:** solo aparece si hay un audiolibro a medias en `AudiobookRepository`, con su portada (`BookCover`), capítulo, minutos restantes y un botón de reproducir con anillo de avance que se llena al entrar.
   - **Mosaico "Todo":** las 8 experiencias numeradas (`01` a `08`) con fondo `#0E0E10`, degradado, línea de luz arriba, grano fino (~7 %) y entrada escalonada (`launchRise`): Mapa musical, Máquina del tiempo, ADN de la canción, Audiolibros, Podcasts (con etiqueta "Pronto"), Tu semana (con tiempo real escuchado en los últimos 7 días), Ruleta y DJ Dezzy.

2. **Mapa musical (globo y mapa de puntos):**
   - Se trajeron y adaptaron `MusicMapCharts.kt`, `MusicMapGenres.kt` y `MusicMapRepository.kt` desde OpenTune al cliente innertube de Dezzy, conservando sus cabeceras GPL-3.0.
   - Los tops de hasta 40 países se piden directo a YouTube Music desde el teléfono (máximo 4 a la vez) y se guardan 24 horas en archivos JSON propios dentro de `filesDir/music_map/countries/`, junto con una foto diaria (hasta 7 días) para calcular subidas/bajadas y gráficas semanales sin usar Room.
   - **Puntos del mundo:** se generó `app/src/main/res/raw/world_dots.bin` con `tools/world-dots/generate_world_dots.py` a partir de **Natural Earth 110m land** (dominio público), con rejilla de 2° compensada por latitud: **2,747 puntos** en **10.73 KB**.
   - **Globo y mapa plano en un mismo `Canvas`:** se gira con el dedo con inercia, muestra estrellas, retícula cada 30°, borde de luz, arcos de tu país (tomado de la región de contenido o del teléfono, **sin GPS**) hacia los países donde suenan tus canciones de los últimos 7 días, y tarjetas deslizables abajo. Al pellizcar, los mismos puntos se desenrollan suavemente al mapa plano equirectangular.
   - **Hoja del país:** se tiñe con el color de la portada del n.º 1, muestra código, nombre, antigüedad del top, lista con odómetro, flechas ▲/▼/– (solo si hay historia real guardada), mini línea de 7 días (solo si hay al menos 2 días guardados), botón "Ver todo", reproducción al tocar y botón de Radio.

3. **Dónde suena una canción:**
   - Se añadió la opción **Dónde suena** (icono `globe`) en `SongMenu.kt`, `YouTubeSongMenu.kt` y `PlayerActionMenu.kt`.
   - Muestra portada desenfocada con grano, tres cifras con odómetro (países hoy, mejor puesto y días seguidos), tarjeta **En el mapa** con anillo que late en el país elegido y tarjeta **Esta semana** con línea animada de 700 ms y selector de país. Si no está en ningún top, muestra el estado vacío y siempre deja la nota aclaratoria abajo.

4. **Ruleta:**
   - Se trajo la lógica de `HomeMusicRoulette.kt` sin repetir las últimas canciones y se armó su pantalla propia (`ExperiencesRouletteScreen`) con tira de portadas, dado que salta, vibración en cada portada y botones "Reproducir" y "Girar otra vez". No va en Inicio.

## En qué me aparté del boceto y por qué

- **Cifra total en la cabecera y "Todo":** el encargo lista 8 experiencias en el mosaico ("Mapa musical" a "DJ Dezzy"), mientras que el texto de ejemplo del boceto decía "9". Se muestra la cifra real de la lista (`8`) para no inventar elementos.
- **Idioma del sistema:** los textos nuevos están en `experiences_strings.xml` en inglés (`values/`) y español (`values-es/`), respetando el resto de carpetas `values-*` sin tocarlas.
- **Animaciones continuas:** tanto el giro lento del globo en Experiencias como el pulso del halo y la luz de los arcos se pausan cuando la pantalla no está visible (`ON_PAUSE`) y se desactivan si está activo "reducir movimiento" en el sistema.

## Qué falta probar en el teléfono

- Probar en dispositivo real el gesto de pellizco para desenrollar el globo al mapa plano y el giro con inercia.
- Verificar en red real la descarga de los 40 tops de YouTube Music y que los arcos de "Tu música" aparezcan con el historial real de 7 días.
- Probar la hoja del país (tinte de portada, "Ver todo", reproducción y Radio) y la pantalla "Dónde suena" desde los tres menús (canción local, YouTube y reproductor).
- Comprobar la animación de la Ruleta y que al tocar el mini reproductor de un audiolibro siga abriendo `audiobook_reader/{bookId}`.

## Pruebas ejecutadas

- `.\gradlew.bat :app:compileArm64FossDebugKotlin` → **BUILD SUCCESSFUL** (sin armar el APK).
- `.\gradlew.bat :app:testArm64FossDebugUnitTest --tests "com.mochyy.mochymusic.musicmap.ExperiencesAndMapTest"` → **BUILD SUCCESSFUL** (5 pruebas unitarias nuevas pasando: proyecciones globo/plano ida y vuelta, cruce con tops, movimiento y días seguidos, destacada del día y ruleta sin repetir).

## Archivos tocados y creados

- **Creados:**
  - `tools/world-dots/generate_world_dots.py` y `tools/world-dots/README.md`
  - `app/src/main/res/raw/world_dots.bin`
  - `app/src/main/res/values/experiences_strings.xml` y `app/src/main/res/values-es/experiences_strings.xml`
  - `app/src/main/kotlin/com/mochyy/mochymusic/musicmap/MusicMapCountries.kt`
  - `app/src/main/kotlin/com/mochyy/mochymusic/musicmap/MusicMapProjection.kt`
  - `app/src/main/kotlin/com/mochyy/mochymusic/musicmap/MusicMapAnalytics.kt`
  - `app/src/main/kotlin/com/mochyy/mochymusic/musicmap/MusicMapCharts.kt`
  - `app/src/main/kotlin/com/mochyy/mochymusic/musicmap/MusicMapGenres.kt`
  - `app/src/main/kotlin/com/mochyy/mochymusic/musicmap/MusicMapRepository.kt`
  - `app/src/main/kotlin/com/mochyy/mochymusic/ui/screens/experiences/ExperiencesVisuals.kt`
  - `app/src/main/kotlin/com/mochyy/mochymusic/ui/screens/experiences/ExperiencesRoulette.kt`
  - `app/src/main/kotlin/com/mochyy/mochymusic/ui/screens/experiences/ExperiencesScreen.kt`
  - `app/src/main/kotlin/com/mochyy/mochymusic/ui/screens/musicmap/MusicMapSheet.kt`
  - `app/src/main/kotlin/com/mochyy/mochymusic/ui/screens/musicmap/MusicMapScreen.kt`
  - `app/src/main/kotlin/com/mochyy/mochymusic/ui/screens/musicmap/WhereSongPlaysScreen.kt`
  - `app/src/test/kotlin/com/mochyy/mochymusic/musicmap/ExperiencesAndMapTest.kt`
- **Modificados:**
  - `app/src/main/kotlin/com/mochyy/mochymusic/ui/screens/Screens.kt`
  - `app/src/main/kotlin/com/mochyy/mochymusic/ui/component/AppNavigation.kt`
  - `app/src/main/kotlin/com/mochyy/mochymusic/ui/component/NavCollapse.kt`
  - `app/src/main/kotlin/com/mochyy/mochymusic/ui/screens/NavigationBuilder.kt`
  - `app/src/main/kotlin/com/mochyy/mochymusic/ui/screens/audiobook/AudiobooksHubScreen.kt`
  - `app/src/main/kotlin/com/mochyy/mochymusic/ui/menu/SongMenu.kt`
  - `app/src/main/kotlin/com/mochyy/mochymusic/ui/menu/YouTubeSongMenu.kt`
  - `app/src/main/kotlin/com/mochyy/mochymusic/ui/player/menu/PlayerActionMenu.kt`
