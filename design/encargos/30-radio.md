# Encargo 30: Radio (contenido de RadioDroid, cara de Dezzy)

Antes de nada lee `AGENTS.md` completo y cúmplelo. **Boceto APROBADO:** `design/radio-boceto.png` (6 pantallas; medidas y textos en `design/radio-hacer.py`).
K = `app/src/main/kotlin/com/mochyy/mochymusic`. Rama `dezzy-novedades`. Commit al final, **sin push**. Informe en `design/informes/30-radio.md`, en español sencillo.

## La idea
RadioDroid (GPL-3, github.com/segler-alex/RadioDroid) solo pone **el contenido**: el catálogo de radio-browser.info y cómo se toca cada estación. **Nada de su interfaz.** Todo se dibuja en Compose con las piezas de Dezzy.

## Reglas
- No metas la app de RadioDroid (es Java y vieja). Lee su código para saber cómo habla con radio-browser (`git clone` en `C:\Users\dezzy\antigravity\RadioDroid`, fuera del repo) y escribe un cliente Kotlin pequeño en `K/radio/`. Si copias algo, con su cabecera GPL y crédito a RadioDroid.
- Crédito: añade RadioDroid y radio-browser.info **al final** de la lista de créditos del README. No toques los créditos que ya están.
- radio-browser: pide la lista de servidores (`https://all.api.radio-browser.info/json/servers`), usa uno al azar y si falla prueba otro. Manda un User-Agent propio (`Dezzy/<versión>`). Al tocar una estación llama `/json/url/{stationuuid}` (es lo que pide radio-browser para contar clics). Solo estaciones con `lastcheckok=1`.
- **Sin cambios de base de datos** (ni versión ni tablas). Favoritas, recientes y "Lo que ha sonado" van en un archivo JSON en `filesDir/radio/` (o DataStore).
- **Suena por el reproductor de Dezzy**: igual que `K/audiobook/AudiobookPlaybackHelper.kt`, arma un `MediaItem` (mediaId con prefijo `radio:`) y tócalo con `PlayerConnection`. Que el mini reproductor, la notificación y el Bluetooth funcionen como con la música. Media3 ya lee el título que manda la radio (metadatos ICY, `IcyInfo`): úsalo para "canción · artista". Acepta MP3, AAC y HLS (`.m3u8`); los enlaces `.pls`/`.m3u` resuélvelos antes.
- Una radio en vivo no tiene barra de tiempo, ni "siguiente canción", ni crossfade ni cosas de la cola de música: escóndelas cuando suena una radio.
- Textos nuevos en `res/values/` y `res/values-es/`. No toques otras traducciones.

## Qué hacer (pantallas del boceto)
1. **Entrada**: en Experiencias (`K/ui/screens/experiences/ExperiencesScreen.kt`) añade la tarjeta **Radio** junto a Audiolibros y Podcasts. Ruta nueva `radio` en `NavigationBuilder`.
2. **Inicio de Radio** (pantallas 1-4): "Sonando ahora" con el vinilo, píldoras de géneros (son `tags` de radio-browser), "Tus favoritas" (redondas) y "Populares en {tu país}" (`/json/stations/search?countrycode=XX&order=clickcount&reverse=true`). País según el teléfono, cambiable con la píldora de arriba.
3. **Vinilo**: usa `DiscCover` (`K/ui/player/customize/DiscCover.kt`), **nunca uno nuevo**, con el logo de la estación (`favicon`) como etiqueta. Si no hay logo, un círculo con la inicial y colores sacados del nombre.
4. **Los 4 estilos** siguen los ajustes que ya tiene Dezzy, sin ajuste nuevo:
   - negro (negro puro), claro (tema claro), **estilo Dezzy** = el logo de la estación difuminado y fundido en negro, como el fondo de detalle de álbum (mira `K/ui/component/detail/DetailCoverBackground.kt`, `CoverTint.kt`, `AlbumGradient.kt` y reúsalos), y **fondo con imagen** = `CustomBackgroundStore` con tarjetas de vidrio.
   - Los colores del reproductor salen **de la paleta del logo** (Palette, como ya hace `DetailCoverBackground`).
5. **Estación sonando** (pantalla 5): vinilo girando, "EN VIVO", canción y artista del ICY, botones Favorita, Dormir (usa el `SleepTimer` que ya existe), Grabar y Compartir. "Buscar la canción en Dezzy" abre la búsqueda de Dezzy con "canción artista". "Lo que ha sonado": las últimas 30 canciones ICY de esa estación con "+ Guardar" (busca y la agrega a Me gusta).
   - **Grabar**: guarda lo que suena en un archivo `.mp3`/`.aac` en `Music/Dezzy/Radio` (copia los bytes del stream mientras graba). Si te complica, déjalo fuera y dilo en el informe; no lo dejes a medias.
6. **Buscar radio** (pantalla 6): por nombre, ciudad o tag; píldoras de país; tarjetas con `votes`/clics; abajo "Más de 50 mil estaciones de radio-browser.info".
7. Estados: cargando (esqueletos), sin internet, estación caída (mensaje y probar otra), lista vacía.

## Lo que no se toca
Versión, firma, ID de la app, CI, base de datos, traducciones viejas. Nada de pagos. Nada de secretos (radio-browser no pide clave).

## Cómo comprobar
- **No compiles** (el usuario compila todo junto al final de los encargos 29-32). Revisa tu código con cuidado a mano: imports, nombres reales (búscalos con grep) y llaves.
- Revisa a mano: Hilt (si inyectas algo nuevo), proguard (si usas reflexión o kotlinx-serialization) y que el mini reproductor no muestre barra en radio.
- Commit en `dezzy-novedades` sin push y escribe el informe: qué hiciste, qué quedó fuera y qué probar en el teléfono.
