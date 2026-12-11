# Encargo 23: descargador universal y videos del teléfono

Antes de nada, lee `AGENTS.md` completo y cúmplelo. K = `app/src/main/kotlin/com/mochyy/mochymusic`.

**Haz este encargo después del 22 y del 21, no a la vez:** los tres tocan Biblioteca y el reproductor.

## La idea
Tres cosas que juntas convierten a Dezzy también en reproductor de videos:
1. **Descargador universal** (como SnapTube): copias o compartes el enlace de un video o publicación de casi cualquier sitio y Dezzy lo descarga en la calidad que elijas.
2. **Importar videos del teléfono, igual que ya se importa la música local:** misma lógica, mismos pasos, mismo lugar.
3. **Todo lo descargado o importado se ve dentro de Dezzy**, en el reproductor de videos que ya tiene la app.

**Diseño:** copia `design/descargador-boceto.png` (6 pantallas con notas debajo de cada una). Las medidas están en `design/descargador-hacer.py`.

**Cómo se ven y se reproducen los videos:** copia también `design/videos-locales-boceto.png` (con su script `design/videos-locales-hacer.py`). Tiene 6 pantallas:
1. La pastilla "Listo · Ver" abre el video recién bajado directo en el reproductor.
2. Chip "Tus videos" en la pestaña Videos: Descargados más las carpetas del teléfono, con una barrita de lo ya visto. Es la vista inicial cuando no hay internet.
3. Una carpeta abierta: orden por Recientes, Más largos o Nombre. Mantener presionado elige varios. Al tocar un video, los demás de la carpeta quedan en "A continuación".
4. Reproductor: **el mismo de la pestaña Videos**, con los mismos controles, temporizador y pantalla completa.
   - La calidad muestra la del archivo, no "SD".
   - Debajo, en vez de canal y "Suscribirse", van Solo audio, Compartir, Renombrar y Borrar, más "A continuación".
5. Solo audio: el video sigue sonando con la pantalla apagada, en el mini reproductor de siempre, como el modo MP3 de SnapTube.
6. Menú ⋮: Reproducir solo audio, Compartir, Renombrar, Guardar como canción, Ocultar y Borrar del teléfono (este último con la confirmación de Android).

**Tiene que funcionar como SnapTube:** descargas, lo ves al instante sin salir de la app y sin internet.

## Lo que ya existe (búscalo y úsalo; no lo dupliques)
- **Importar música local:**
  - `K/importer/DeviceMusicScanner.kt` y `K/importer/LocalAudioImport.kt`;
  - `K/ui/screens/library/LibraryLocalImport.kt` (las acciones `importFromPhone`, `scanPhone`, `pickFolder` y `rescan`);
  - `K/viewmodels/LibraryImportViewModel.kt`.
  - **Este es el modelo a seguir para los videos.**
- **Videos locales**, del módulo de Videos (migrado de Flow):
  - `K/video/data/localmedia/` (`LocalMediaRepository`, `LocalMediaStore`; ya lee `MediaStore.Video` y escucha cambios);
  - `K/video/ui/screens/library/LocalMediaScreen.kt` y `LocalMediaViewModel.kt`.
  - Comprueba con Grep si esa pantalla se puede abrir desde algún lado. Si no, conéctala; no hagas otra.
- **Reproductor de videos:** el de `K/video/player/`. Los videos locales y descargados se abren ahí. **Nada de crear otro reproductor**, ni otro vinilo o carátula (regla de la casa).
- **Compartir:** el `AndroidManifest.xml` ya tiene un filtro `SEND` con `text/plain`. Busca quién lo maneja y añade ahí lo de los enlaces de video; no pongas un segundo filtro igual.
- **Descargas:** `K/video/data/download/` y `K/playback/DownloadUtil.kt` son de canciones y videos de YouTube. Mira si sirven para la cola y la notificación.

## Parte 1: videos del teléfono
- **Mismo esquema que la música:**
  - el mismo botón de importar en Biblioteca, que ahora pregunta "Música" o "Videos";
  - los mismos permisos (en Android 13+, `READ_MEDIA_VIDEO`, que se pide solo cuando la persona toca "Videos");
  - el mismo escaneo con "volver a buscar", elegir carpeta o elegir archivos sueltos.
- **Dónde se ven:** en Biblioteca, sección Videos, y en la pestaña Videos, en "Tus videos". Con miniatura, duración y carpeta.
- **Al reproducir:**
  - se recuerda por dónde ibas (`WatchProgressStore`, si sirve);
  - pantalla completa, gestos y "solo audio" del reproductor que ya existe.
- **Sin cambios en la base de datos:** si `LocalMediaStore` ya guarda lo necesario, úsalo. Si hiciera falta una tabla o columna nueva, **para y explícalo en el informe**; no cambies el esquema.

## Parte 2: el descargador (pantallas 1 a 6 del boceto)
1. **Detectar el enlace:**
   - Al volver a Dezzy (Android solo deja leer el portapapeles con la app abierta), si lo copiado es un enlace de video o publicación que no se había ofrecido antes, sube la tarjeta de la pantalla 1.
   - También funciona con **Compartir → Dezzy** desde cualquier app.
   - "Ahora no" no vuelve a ofrecer ese enlace.
   - Un interruptor en Ajustes › Descargas apaga la detección.
2. **Herramienta:**
   - `yt-dlp` mediante la biblioteca de código abierto **youtubedl-android** (`io.github.junkfood02.youtubedl-android`, la que usa la app Seal), con su módulo **ffmpeg**, que hace falta para unir video y audio en 720p o más.
   - **Es una dependencia nueva y la persona ya dio el sí.**
   - Escribe en el informe cuánto sube el tamaño del APK arm64.
   - La primera vez que se abra el descargador, yt-dlp se actualiza solo en segundo plano (la biblioteca lo trae). Si falla, se usa la versión incluida.
3. **Calidades (pantallas 2 y 3):**
   - Solo las que de verdad ofrece ese video, con el peso real antes de descargar.
   - "Mejor" va marcada; con datos móviles, se marca 720p.
   - "Recordar mi elección".
   - Pestaña "Solo audio" con MP3 320, M4A original y Opus.
   - **"Guardar como canción"** usa el mismo camino que `LocalAudioImport`, para que el audio quede como canción de Dezzy con portada y título.
4. **Publicaciones con varias cosas (pantalla 4):** se elige cuáles guardar, en el orden en que se tocan, y "Elegir todas".
5. **Mientras descarga (pantalla 5):**
   - una pastilla encima del mini reproductor, con anillo de avance, MB y velocidad;
   - notificación con avance y "Cancelar";
   - se pausa sin internet y sigue sola al volver;
   - varias descargas a la vez dicen "3 descargas · 41 %".
   - Usa WorkManager (ya está en la app) para que siga con la app cerrada.
6. **Tus descargas (pantalla 6):**
   - Biblioteca › Descargas, con filtros Todo, Videos, Audio y Fotos, y "Pegar un enlace".
   - Dónde se guarda cada cosa:
     - videos en `Movies/Dezzy`;
     - fotos en `Pictures/Dezzy` (MediaStore, sin pedir permisos de almacenamiento en Android 10+);
     - audio como canción de Dezzy.
   - **Lo descargado aparece solo en "Tus videos"**, porque es un video local más. Se abre en el reproductor de la app.
7. **Errores en español sencillo:** "Este enlace es privado", "Este sitio no está soportado", "Sin conexión, se reanuda sola", "No hay espacio". Nada de códigos.

## Reglas
- **Sin git.** No toques la versión, la firma, el app ID, el CI ni los `values-*` que ya existen.
- **Textos nuevos** en `res/values/downloader_strings.xml` y `values-es/`.
- **Sin cuentas ni contraseñas:** las publicaciones privadas no se descargan.
- **Nada de pagos ni "premium"** (regla 2 de AGENTS.md).
- **Créditos:** añade yt-dlp, youtubedl-android y FFmpeg a la lista de créditos del README y a la pantalla Acerca de, como se hizo con los demás. No toques los créditos que ya hay.
- **Animaciones:** usa las de la app (la hoja que sube, `launchRise`, los resortes de `StatsRuler.kt`). Si añades nuevas, que sean suaves y naturales.
- **Busca con Grep antes de usar cualquier función.**
- **Al final, compila solo el código** con `./gradlew :app:compileArm64FossDebugKotlin` hasta `BUILD SUCCESSFUL`. Sin armar el APK. Antes, mira que haya 8 GB libres en `C:`.
  - **Ojo:** esa comprobación no ve los errores de Hilt. Si añades clases con `@Inject` o `@HiltViewModel`, revisa a mano que sus módulos estén bien.
- **Informe** en `design/informes/23-descargador-y-videos-locales.md`, en español sencillo:
  - qué reutilizaste y qué es nuevo;
  - cuánto pesa de más el APK;
  - qué sitios probaste (en pruebas unitarias o a mano);
  - qué falta probar en el teléfono;
  - los archivos que tocaste.

## Añadido: enlaces de YouTube con el descargador de Flow

El módulo de Videos (migrado de Flow) **ya descarga videos de YouTube**: `video/data/video/downloader/work/`
(`DownloadController`, `DownloadQueue`, `DownloadRunner`). Úsalo:
- Si el enlace pegado o compartido es de YouTube (youtube.com, youtu.be, music.youtube.com, shorts), sácale el
  id del video y mándalo a la cola de descargas de Flow, con sus calidades y su progreso. Así queda en Descargas de
  Videos y se ve en su reproductor, igual que cualquier descarga de Flow.
- Cualquier otro sitio va por yt-dlp como dice arriba.
- Si el descargador de Flow falla con un video, intenta con yt-dlp antes de mostrar error.
No dupliques pantallas: la hoja de "pegar enlace" es la misma para los dos caminos.

## Añadido: imágenes de Pinterest (y galerías)

Los videos de Pinterest los baja yt-dlp. Las **imágenes** no: para eso va gallery-dl (libre, ~300 sitios de imágenes).
- Camino simple primero: de un enlace de pin (pinterest.com/pin/…, pin.it/…) lee la página y toma la imagen
  original (`og:image`, y si la URL trae `/236x/` o `/736x/`, cámbiala por `/originals/`). Sin motor extra.
- Tableros completos y otros sitios de imágenes: gallery-dl corriendo en el mismo Python que ya trae youtubedl-android
  (`--get-urls` y bajar cada URL). Si no se puede integrar limpio, detente y explícalo en el informe; no metas otra
  copia de Python.
- Las imágenes se guardan en Imágenes/Dezzy y la hoja de descarga ofrece "Usar como fondo de pantalla".
- Créditos: gallery-dl.

## Añadido: TikTok sin marca de agua
En TikTok elige el formato sin marca de agua (yt-dlp marca con "watermarked" el que la lleva; descártalo con `-f "best[format_note!*=watermark]/best"` o equivalente). Si solo existe con marca, bájalo igual.
Regla general: **nunca** bajar con marca de agua, en ninguna red (TikTok, Instagram, Facebook, etc.). Siempre el formato limpio; descarta cualquier formato marcado como watermark.
