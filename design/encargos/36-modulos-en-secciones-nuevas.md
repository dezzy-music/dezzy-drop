# Encargo 36: módulos en las secciones nuevas

Lee `AGENTS.md`. K = `app/src/main/kotlin/com/mochyy/mochymusic`. CS = `modules/cloudstream/`. No compiles hasta el final del encargo, no git add/commit. Código mínimo: reutiliza el formato de módulo que ya existe (`WebModuleManifest`, `ModuleRegistry`, `ModuleLinks` del encargo 34, `ModuleSandbox`, `ModuleUrlGuard`). Sin cambios de BD, versión, firma, ID ni CI. Textos nuevos en `res/values/` y `res/values-es/`. Gratis siempre (AGENTS.md regla 2).

## Hoy
Los módulos solo se enchufan a Música (slots de `modules/graph/Slot.kt`: search, stream, lyrics, home…). Radio (`K/radio/RadioBrowser.kt`), Podcasts (`K/podcast/PodcastDirectory.kt`), Audiolibros (`K/audiobook/InternetArchiveAudiobooks.kt`) y Dezzy Stream (repositorios propios de CS) no los usan. Audio Lab sí les llega por `MusicService`.

## 1. Tres recursos nuevos en el manifiesto
En `resources` de un módulo, además de los de hoy:
- `"radio"`: el módulo responde búsqueda y listas de estaciones (nombre, url del stream, logo, país, género). Las estaciones salen en Radio junto a radio-browser, con una etiqueta del módulo.
- `"podcasts"`: búsqueda de podcasts que devuelve feeds RSS. Se suma como un directorio más en la búsqueda de Podcasts (como Apple/fyyd/gpodder). El RSS se lee con el lector que ya existe.
- `"audiobooks"`: búsqueda y detalle de libros con lista de capítulos (título, url de audio, duración, portada). Se muestra como otra fuente en Audiolibros, con el mismo reproductor y progreso.
Define el formato JSON de cada uno con el mismo estilo de los recursos actuales (mismas rutas relativas al `url` del módulo, mismos parámetros de búsqueda) y documéntalo en `docs/` o donde ya esté documentado el formato de módulos (búscalo). Respeta `ModuleUrlGuard`, límites de tamaño y `ModuleSandbox`; un módulo que falla no rompe la sección, solo no aparece.

## 2. Nuevas categorías y slots
- En `ModuleCategory.kt` / `ModuleFeature` agrega lo necesario para que la tienda los muestre en su categoría (Radio, Podcasts, Audiolibros), con alias razonables ("radio", "stations", "podcast", "audiobook", "books").
- En cada sección, un ajuste "Fuentes" para encender/apagar y ordenar las fuentes (la de siempre + los módulos instalados), reutilizando el patrón de slots/orden que ya usa Música.

## 3. Extensiones de películas en la tienda
- La tienda de módulos de Dezzy muestra también los **repositorios de Dezzy Stream** (los de CS) en una categoría "Películas y series": listar los que trae el catálogo (`catalog-repo/` y `K/modules/browser/CatalogFeed.kt`, entradas con `kind` "cloudstream"/"stream_repo") y, al tocar Instalar, añadir el repo con el mecanismo que ya tiene CS (búscalo en CS: RepositoryManager / añadir repositorio por URL). No reescribir el sistema de extensiones de CS.
- Un enlace `cloudstreamrepo://` o una URL de repo pegada en "Añadir módulo" debe ir a ese mismo flujo.

## 4. Looks en las pantallas nuevas
Que el tema/look de un módulo (colores, fondo, fuente, vidrio) se aplique también a Experiencias, Radio, Podcasts, Audiolibros y Videos, leyendo los mismos valores que ya usa Música (busca cómo Música lee el look activo). Sin crear claves nuevas de look salvo que haga falta.

## 5. Fuera de este encargo
- DJ (pendiente).
- Fuentes de video para la pestaña Videos (otro encargo).

## Pruebas (escribirlas)
Tests de lectura de los tres formatos nuevos con JSON de ejemplo en `app/src/test/resources/modules/` (radio, podcasts, audiobooks) y del filtro de seguridad (url ajena, tamaño grande). Un módulo de ejemplo de cada tipo en `catalog-repo/examples/` para que la comunidad copie.

## Informe
`design/informes/36-modulos-en-secciones-nuevas.md` en español sencillo: qué se puede hacer ahora con módulos en cada sección, el formato de cada recurso, qué falta.
