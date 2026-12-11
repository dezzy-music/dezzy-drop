# Encargo 32: Audiolibros nuevos (solo Internet Archive)

Antes de nada lee `AGENTS.md` completo y cúmplelo. **Boceto APROBADO:** `design/audiolibros2-boceto.png` (7 pantallas; medidas y textos en `design/audiolibros2-hacer.py`). **Reemplaza** al encargo 17 y a la pantalla de audiolibros de ahora (al usuario no le gusta).
K = `app/src/main/kotlin/com/mochyy/mochymusic`. Rama `dezzy-novedades`. Va **después del 31** (reúsa sus descargas, capítulos y estilos). Commit al final, **sin push**. Informe en `design/informes/32-audiolibros.md`.

## Decisiones del usuario
- **Solo audiolibros.** Nada de libros para leer: quita el lector de texto (`K/ui/screens/audiobook/AudiobookReaderScreen.kt`, `K/audiobook/EpubSmilParser.kt`) y el texto de Gutenberg.
- **Un solo catálogo: Internet Archive.** Incluye todo LibriVox. Quita las llamadas a la API de LibriVox y a gutendex (`K/audiobook/LibriVoxAndGutenbergClient.kt`).

## Catálogo (Internet Archive, sin claves)
- Buscar: `https://archive.org/advancedsearch.php?q=collection:audio_bookspoetry AND mediatype:audio AND (<texto>)&fl[]=identifier,title,creator,language,downloads,runtime&sort[]=downloads desc&rows=30&page=N&output=json`. Siempre con `mediatype:audio` (así no salen colecciones ni imágenes).
- Idioma: Español = `language:(spa OR Spanish OR español)`, English = `language:(eng OR English)`. Español primero por defecto.
- Géneros: `subject:` (novela/fiction, cuentos/short stories, poesía/poetry, infantil/children, historia/history, misterio/mystery).
- Detalle y capítulos: `https://archive.org/metadata/{id}`. Capítulos = archivos de audio ordenados por nombre; de cada capítulo usa una sola versión (prefiere "64Kbps MP3", si no "VBR MP3", si no el primer mp3/ogg). Duración de `length`. Portada: `https://archive.org/services/img/{id}`.
- Descripción: `metadata.description` sin HTML.
- Guarda en caché las respuestas un día para que abra rápido.

## Reglas
- **Sin cambios de base de datos.** Lo que hoy guarda `AudiobookRepository` (estante y progreso) **no se pierde**: los libros guardados que vengan de archive.org siguen; los que no se puedan pasar, avisa en el informe.
- Suena por el reproductor de Dezzy con `AudiobookPlaybackHelper` (ya existe; ajústalo). Guarda capítulo y minuto exacto, aunque el usuario cambie a música.
- Descargas: reúsa lo de Podcasts (encargo 31).
- Textos nuevos en `res/values/` y `res/values-es/`.

## Qué hacer (pantallas del boceto)
1. **Inicio** (1-2): píldoras de idioma, "Sigue escuchando" (capítulo, cuánto falta, Continuar, velocidad, dormir), géneros y "Lo más escuchado en español".
2. **Portada como libro** con lomo (mira `K/ui/screens/audiobook/BookCover.kt` y reúsalo si sirve).
3. **Un audiolibro** (3): colores de su carátula de fondo, duración, capítulos, idioma, Escuchar / Descargar / Favorito, descripción y lista de capítulos.
4. **Escuchando** (4): barra del capítulo y % del libro, velocidad, −30/+30 s, "dormir al acabar el capítulo" (con `SleepTimer`), Capítulos, Marcador, Descargado.
5. **Capítulos y marcadores** (5): hoja de vidrio. Marcadores con nombre, capítulo y minuto, guardados en JSON en `filesDir/audiobooks/`.
6. **Buscar** (6): título, autor o tema; filtros idioma, duración (menos de 1 h, 1-5 h, más de 5 h, con `runtime`) y orden (más escuchados, A-Z).
7. **Tus audiolibros** (7): En curso, Terminados, Descargados, Favoritos.
8. **Los 4 estilos** (negro, claro, estilo Dezzy, fondo con imagen) como en 30 y 31.
9. La tarjeta Audiolibros de Experiencias sigue abriendo esto (rutas `audiobooks` y `audiobook/{id}`).
10. Estados: cargando, sin internet (lo descargado suena), archive.org lento (mensaje y reintentar), sin resultados.

## Lo que no se toca
Versión, firma, ID de la app, CI, base de datos, traducciones viejas. Nada de pagos ni secretos.

## Cómo comprobar
- **No compiles** (el usuario compila todo junto al final de los encargos 29-32). Revisa tu código con cuidado a mano: imports, nombres reales (búscalos con grep) y llaves.
- Prueba unitaria del lector de `metadata/{id}` con un JSON de ejemplo en `app/src/test/resources/` (elige la versión 64 kbps y ordena bien los capítulos).
- Busca que no quede nada usando lo que borraste (`grep` de Gutendex, EpubSmil, ReaderScreen).
- Commit en `dezzy-novedades` sin push e informe.
