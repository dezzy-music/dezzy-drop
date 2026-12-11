# Informe 17: Audiolibros con la hoja que se lee sola

## Archivos nuevos y cambiados

### Nuevos
- `app/src/main/kotlin/com/mochyy/mochymusic/audiobook/AudiobookModels.kt` — modelos de libro, capítulo, frase, palabra, avance, modo de luz de lectura y temporizador.
- `app/src/main/kotlin/com/mochyy/mochymusic/audiobook/AudiobookSyncEngine.kt` — búsqueda de frase/palabra activa, reparto aproximado por letras y reajuste con *"La voz va aquí"*.
- `app/src/main/kotlin/com/mochyy/mochymusic/audiobook/EpubSmilParser.kt` — lector de EPUB 3 con `java.util.zip` y `XmlPullParser` (sin dependencias nuevas) para archivos `.smil` y extracción de audio/portada.
- `app/src/main/kotlin/com/mochyy/mochymusic/audiobook/LibriVoxAndGutenbergClient.kt` — búsqueda por idioma en Internet Archive (`advancedsearch.php`), detalles/capítulos en LibriVox (`extended=1` con respaldo de `archive.org/metadata`), portadas en `archive.org/services/img/{id}`, descarga directa de Gutenberg desde `url_text_source` o coincidencia estricta por título + autor + idioma en Gutendex, y limpieza de encabezados `*** START` / `*** END`.
- `app/src/main/kotlin/com/mochyy/mochymusic/audiobook/AudiobookRepository.kt` — estante, caché de catálogo por 24 h en JSON, guardado de avance por segundo en `filesDir/audiobooks/` (sin tocar Room) e importación de `.epub`, `.m4b` y `.mp3` (uno o varios).
- `app/src/main/kotlin/com/mochyy/mochymusic/audiobook/AudiobookPlaybackHelper.kt` — arma la cola de capítulos en `PlayerConnection` y apaga DJ/aleatorio.
- `app/src/main/kotlin/com/mochyy/mochymusic/ui/screens/audiobook/BookCover.kt` — portadas 2:3 con lomo, sombra, rayita blanca de avance y portada tipográfica determinista por título cuando falta imagen.
- `app/src/main/kotlin/com/mochyy/mochymusic/ui/screens/audiobook/AudiobooksHubScreen.kt` — quinta pestaña (*Podcasts* en *"Muy pronto"* y *Audiolibros* con *"Sigues en"*, *"Tu estante"*, *"Gratis en LibriVox"* y fila *"En inglés"*).
- `app/src/main/kotlin/com/mochyy/mochymusic/ui/screens/audiobook/AudiobookDetailScreen.kt` — ficha del libro con portada difuminada fija, estadísticas (páginas solo si hay texto), botón *"Escuchar y leer"* / *"Escuchar"*, descargas y lista de capítulos.
- `app/src/main/kotlin/com/mochyy/mochymusic/ui/screens/audiobook/AudiobookReaderScreen.kt` — hoja de lectura en pantalla completa (papel `#F6EFE1 → #E4D6BC`, rayitas de hoja, cinta roja que baja con el capítulo, serif, capitular roja, resaltado ámbar, subrayado rojo solo en sincronía exacta, bandeja de controles a los 3 s, modo noche `#F4EEE2` con foco ovalado en `drawWithContent` + `animateOffsetAsState`, temporizador con bajada gradual de volumen y TalkBack por párrafo).
- `app/src/main/res/drawable/ic_audiobooks_outline.xml` y `ic_audiobooks_filled.xml` — icono de audífonos (`AUD_O` / `AUD_F`).
- `app/src/main/res/values/audiobook_strings.xml` y `values-es/audiobook_strings.xml`.
- `app/src/test/kotlin/com/mochyy/mochymusic/audiobook/AudiobookTest.kt` — 5 pruebas unitarias (SMIL, reparto/reajuste, selección de frase, persistencia de avance, extracción de ID y limpieza de Gutenberg).

### Cambiados
- `ui/screens/Screens.kt`, `ui/component/AppNavigation.kt`, `ui/screens/NavigationBuilder.kt` — quinta pestaña y rutas `audiobook/{bookId}` y `audiobook_reader/{bookId}`.
- `playback/MusicService.kt` y `playback/DownloadUtil.kt` — reproducción/descarga de capítulos `AB_`, guardado de avance al pausar/cerrar y bloqueo de CrossMix y autoplay durante audiolibros.
- `ui/component/BottomSheet.kt`, `ui/player/BottomSheetPlayer.kt`, `ui/player/MorphingCover.kt` — mini reproductor con portada de libro, botón `+30 s` y apertura directa a la hoja al tocarlo.

## En qué se aparta del boceto
- En la hoja de lectura se usa `TextLayoutResult` por párrafo dentro de `LazyColumn` para que TalkBack lea párrafo por párrafo y el foco nocturno siga el centro de la frase activa; el deslizamiento de página se hace con desplazamiento vertical suave al párrafo activo (o salto directo con *reducir movimiento*).
- La pestaña *Podcasts* muestra únicamente el aviso *"Muy pronto"*, tal como pidió el encargo.

## Qué tipo de sincronía funciona de verdad
- **Exacta (EPUB 3 con `.smil`)**: lee los tiempos reales de cada frase (y por palabra cuando el SMIL trae entradas por palabra) y subraya la palabra activa en rojo.
- **Aproximada (LibriVox + Project Gutenberg)**: reparte la duración del capítulo según la longitud en letras de cada frase; no subraya palabra individual y ofrece el aviso único *"Sincronía aproximada"* más el botón *"La voz va aquí"* para reajustar en vivo.
- **Solo audio (`.m4b` / `.mp3` o sin coincidencia segura en Gutenberg)**: muestra la hoja de papel con portada grande y capítulos clicables.

## Qué no pudiste verificar
- Pruebas en un teléfono físico (audio en vivo con LibriVox, descarga de capítulos con `DownloadManager`, TalkBack real y gestos táctiles en pantalla).
- Se ejecutaron y pasaron las 5 pruebas unitarias en `AudiobookTest` (`testArm64FossDebugUnitTest`) y se lanzó la compilación `:app:assembleArm64FossRelease`.
