# Informe 25: Búsqueda nueva (Radio + géneros)

## Qué se hizo
- **Sin parpadeo**: las tarjetas de género ya no dibujan las imágenes viejas (`genre_*.webp`). Mientras carga, forma vacía con brillo (shimmer); la carga inicial son 6 tarjetas vacías del tamaño real, en vez de los puntitos.
- **Radio**: cuadrícula 3x2 con degradado radial y estrella Medianoche blanca, "Tus mixes" (tarjetas grandes) y filas extra, todo de `FEmusic_mixed_for_you` (`YouTube.browse`). Tocar = reproducir el mix. Sin sesión o sin datos, la sección no aparece (sin errores).
- **Géneros**: tarjeta con color de la paleta, borde 1.5 dp del color del género, radio 12 dp, título en negrita arriba a la izquierda (centrado a la izquierda en las bajitas), forma rellena + 5 líneas de eco, foto en duotono. Forma fija por género (según su nombre): nubes, Z, lóbulos, rampa, arco, estrella, vinilo, hexágono.
- **Recorte MediaPipe** (`GenreCutout.kt`): recorta a la persona de la portada del género, una foto a la vez, guarda el PNG en `cacheDir/genre_cutouts`. Hasta que esté (o si falla) la foto va dentro de la forma. La persona va encima de la forma.
- Créditos de MediaPipe en README y en Acerca de. Textos nuevos `search_radio` y `search_your_mixes` en `values` y `values-es`.

## Archivos
- `ui/screens/search/GenreArt.kt` (tarjeta y dibujo), `GenreCutout.kt` (nuevo), `RadioSection.kt` (nuevo), `SearchScreen.kt`
- `viewmodels/MoodAndGenresViewModel.kt` (mixes, recortes; ahora recibe el contexto de la app)
- `app/build.gradle.kts`, `gradle/libs.versions.toml` (MediaPipe tasks-vision 0.10.26; `tflite` sin comprimir), `app/proguard-rules.pro` (reglas -keep de MediaPipe)
- `app/src/main/assets/selfie_multiclass_256x256.tflite` (modelo, unos 16 MB, descargado de storage.googleapis.com/mediapipe-models)
- `README.md`, `ui/screens/update/AboutSheet.kt`, `res/values/strings.xml`, `res/values-es/strings.xml`

## Diferencias y lo que no se verificó
- El vinilo es un círculo dibujado con su centro, **no usa `DiscCover`** (ese necesita estilo de portada, rotación, etc.; demasiado para una tarjeta).
- El **grano fino** del duotono no se hizo (Compose no tiene un filtro simple para eso). El duotono es una matriz de color: sombras negras, luces del color del género.
- Las imágenes `genre_*.webp` **no se borraron** porque `GenreScreen.kt` (la pantalla del género) todavía las usa en su cabecera.
- No se probó en teléfono: no sé cómo responde de verdad `FEmusic_mixed_for_you` con `YouTube.browse` (asumo secciones con listas de reproducción: la 1.ª = Radio, la 2.ª = "Tus mixes", el resto = filas por ánimo). Tampoco se vio el recorte funcionando ni su calidad.
- Las portadas de género de YouTube Music suelen ser carátulas, no siempre fotos de persona; si el modelo no halla persona, se queda la foto dentro de la forma.
- `SearchScreen.kt` ya tenía cambios sin commit de antes (p. ej. la entrada de Clips quitada); no los toqué.
