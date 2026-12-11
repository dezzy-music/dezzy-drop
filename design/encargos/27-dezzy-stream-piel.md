# Encargo 27: Dezzy Stream (piel de Dezzy para CloudStream y YouTube) + torrents de vuelta

Boceto aprobado: `design/dezzy-stream-boceto.png` (script `design/dezzy-stream-hacer.py`).
Sigue al encargo 26 (`design/encargos/26-cloudstream-en-videos.md`, informe en `design/informes/`).
Lee AGENTS.md antes de empezar: no se quitan créditos de Mochy ni de CloudStream.

**No compiles por bloque.** Una sola compilación al final de todo (ver "Cómo comprobar").

---

## Hechos del código (revisados por Claude)

- CloudStream abre como **otra Activity**: `app/.../movies/MoviesNavigation.kt` hace
  `startActivity(Intent(context, com.lagradost.cloudstream3.MainActivity))`. Por eso **no** hereda el fondo de Dezzy:
  ese fondo lo pinta `MainActivity.kt` de Dezzy (líneas ~1340-1358) con `ModuleAppBackground(...)` y
  `CustomBackgroundOverlay(...)` (`ui/theme/CustomBackgroundOverlay.kt`, lee `CustomBackgroundStore`).
- La barra propia de CloudStream está en `modules/cloudstream/app/src/main/res/layout/activity_main.xml`:
  `nav_view` (BottomNavigationView, línea ~37) y `nav_rail_view` (línea ~16, tablets).
- El menú lateral de Flow ya existe: `ui/screens/video/VideosDrawer.kt` (`VideosDrawerContent`) y
  `VideosScreen.kt` (`ModalNavigationDrawer`, ~línea 271). Cópiale el estilo; no inventes otro.
- CloudStream tiene 147 layouts XML, muchos con fondo sólido propio (`?attr/primaryBlackBackground`, etc.).

## Bloque A: torrents de vuelta (ya empezado por Claude, falta que compile)

Claude ya hizo: `Torrent.kt` copiado del CloudStream original (`C:\Users\dezzy\antigravity\cloudstream`, commit
`4e4ab08`), `implementation(libs.torrentserver)` en `modules/cloudstream/app/build.gradle.kts` (~línea 129), y en
`app/proguard-rules.pro` las reglas `-keep class torrServer.** { *; }` y `-keep class go.** { *; }`.

Falla: `sh scripts/build-cloudstream.sh` da `Could not determine the dependencies of task
':library:extractAndroidMainAnnotations'` (probablemente no resuelve `com.github.recloudstream:torrentserver:7861970`
desde jitpack dentro de este build, o falta el repo jitpack en `modules/cloudstream/settings.gradle.kts`).
Arréglalo sin cambiar versiones. **Anota en el informe cuántos MB sube el APK** (antes: 152,885,283 bytes).

## Bloque B: nombre "Dezzy Stream"

- Todo texto visible "CloudStream" → "Dezzy Stream" (título, ajustes, diálogos). Solo en `values/strings.xml`
  de CloudStream; **no toques `values-*/`** (traducciones). Paquetes y clases **no se renombran** (las extensiones
  los usan, ver encargo 26).
- Crédito: en Ajustes → Acerca de de Dezzy Stream, una línea tipo "Basado en CloudStream (github.com/recloudstream)".
  El crédito de Mochy no se toca.

## Bloque C: sin barra propia, menú ☰ como Flow

- Oculta `nav_view` y `nav_rail_view` (visibility GONE; no borres los destinos de navegación, se siguen usando).
- Arriba a la izquierda, botón ☰ que abre un lateral con: Inicio, Buscar, Biblioteca, Descargas, Ajustes
  (los mismos destinos que tenía la barra), y debajo "Extensiones" con las fuentes instaladas (punto verde = activa).
- Mismo aspecto que `VideosDrawerContent`: ancho ~296 dp, esquinas derechas de 30 dp, fila activa en píldora
  (blanca en oscuro, negra en claro), **vidrio**: fondo semitransparente con desenfoque, sin bordes ni líneas divisorias.
- Atrás (gesto o botón) cierra el lateral si está abierto.

## Bloque D: colores y fondos de Dezzy (la parte más delicada)

Regla: **tres casos, los tres deben verse bien**:
1. **Tema oscuro** de Dezzy → fondo negro (o el negro puro si está activo `PureBlackKey`).
2. **Tema claro** → fondo claro, letras oscuras.
3. **Fondo de imagen** (`CustomBackgroundStore` activo) → la misma imagen detrás de Dezzy Stream, como en Inicio.

Cómo:
- En la Activity de CloudStream, pon detrás del layout raíz un `ComposeView` que dibuje `CustomBackgroundOverlay`
  (y `ModuleAppBackground` si aplica) igual que `MainActivity` de Dezzy. Si no hay imagen, color del tema.
- Haz **transparentes** los fondos sólidos de pantallas y listas de CloudStream (raíces de fragments, RecyclerViews,
  toolbars, cabeceras). Hazlo cambiando los atributos de color del tema de CloudStream (p. ej. `primaryBlackBackground`)
  a transparente cuando haya imagen, **no** editando los 147 layouts uno por uno.
- Legibilidad sobre imagen: un velo degradado encima de la imagen (como Inicio de Dezzy) para que el texto siempre
  se lea. Tarjetas y botones = píldoras semitransparentes, **sin recuadros ni líneas** (quita strokes/dividers visibles).
- Diálogos y hojas de abajo: vidrio igual que el lateral, nunca un rectángulo gris sólido.
- El reproductor de video se queda con fondo negro (es video).
- Claro/oscuro sigue `DarkModeKey` de Dezzy, no el ajuste propio de CloudStream.

## Bloque E: lo mismo en YouTube (Flow)

- La pestaña Videos ya está dentro de Dezzy; revisa que con fondo de imagen se vea la imagen (no un negro sólido)
  y que con tema claro todo sea claro. Quita fondos sólidos, recuadros y líneas en Inicio, Suscripciones, Shorts,
  Biblioteca y el lateral, igual que en el boceto (pantallas 4 y 5).

---

## Cómo comprobar (obligatorio, una sola vez al final)

1. `./gradlew :app:assembleArm64FossRelease` (no basta la comprobación de Kotlin: no ve R8 ni Hilt).
2. Informe en `design/informes/27-dezzy-stream-piel.md`: qué cambiaste por bloque, archivos, MB del APK y qué no pudiste.
3. No hagas commit.

Claude instalará el APK y revisará en el teléfono, con **fondo de imagen, tema claro y tema oscuro**, estas pantallas:
inicio de Dezzy Stream, lateral, búsqueda, ficha de serie, ajustes, extensiones, descargas, y Videos (Inicio y lateral).
Además probará un video por torrent.
