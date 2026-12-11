# Encargo 25: Búsqueda nueva (Radio + géneros estilo SoundCloud)

Boceto aprobado: `design/busqueda-boceto.html`. Pantalla: `ui/screens/search/` (`SearchScreen.kt`, `SearchDesign.kt`,
`GenreArt.kt`, `GenreScreen.kt`). Código mínimo; reusa lo que existe. Sin cambios de base de datos, versión ni traducciones
viejas (strings nuevos sí, en `values` y `values-es`).

## 1. Quitar el parpadeo
Hoy se dibujan primero íconos genéricos (restos de la chica gótica) y luego encima las tarjetas de YouTube Music.
Borra esos íconos/arte viejo por completo. Mientras cargan, tarjetas vacías con el mismo tamaño y un brillo suave
(shimmer) — nunca un ícono falso.

## 2. Radio (arriba, antes de los géneros)
- Fila "Radio": cuadrícula 3×2 de cuadros con degradado radial y la **estrella Medianoche blanca**
  (path de `res/drawable/ic_app_fg_star_1.xml`) y el nombre abajo. Son los mixes personalizados de YouTube Music
  (página "Mixed for you", browseId `FEmusic_mixed_for_you`, vía `providers/innertube`): Mi supermix, Descubrimiento,
  Novedades, etc., con sus nombres reales. Tocar uno = reproducir ese mix al instante.
- Debajo, "Tus mixes": tarjetas grandes horizontales (portada + nombre + artistas).
- Debajo, filas por ánimo si la misma página las trae (relajante, dormir, energético, sentirse bien).
- Sin sesión iniciada: esconder la sección (no mostrar errores).

## 3. Géneros y ánimos, igual que SoundCloud (ver boceto y captura de referencia)
- Dos columnas tipo masonry, alturas distintas: altas, medianas y bajitas (título centrado a la izquierda y arte a la derecha).
- Tarjeta `#232323`, borde 1.5 dp del color del género, radio 12 dp, título blanco bold arriba-izquierda.
- Arte: forma rellena del color del género + 5 copias de su contorno desplazadas a la derecha/abajo (líneas de eco).
- Foto del artista (la que ya da YouTube Music para ese género) en **duotono**: blanco y negro con contraste, sombras negras
  y luces en el color del género, con grano fino.
- **Recorte con MediaPipe** (Image Segmenter, `com.google.mediapipe:tasks-vision`, modelo selfie/multiclass, sin internet):
  recorta a la persona una vez y guarda el PNG recortado en caché (disco). La persona va **encima** de la forma y puede
  sobresalir por arriba, como en SoundCloud. Mientras no está recortada (o si falla), la foto va recortada dentro de la forma.
  Recortar en segundo plano, una foto a la vez.
- Formas (una fija por género, no al azar): nubes, Z, lóbulos, rampa, arco, y las de Dezzy: estrella Medianoche,
  vinilo (usa `DiscCover`, el de la app) y hexágono.
- Se ve bien en tema claro, oscuro y fondo propio (colores de tarjeta desde la paleta de la app).
- Créditos: MediaPipe (Apache 2.0) en README y Acerca de.

## Comprobar
`./gradlew :app:compileArm64FossDebugKotlin` hasta BUILD SUCCESSFUL, y después `./gradlew :app:assembleArm64FossRelease`
(R8 puede borrar clases de MediaPipe: añade reglas `-keep` en `app/proguard-rules.pro` si hace falta). Sin commit.
Informe corto en `design/informes/25-busqueda-radio-y-generos.md`.
