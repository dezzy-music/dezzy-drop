# Encargo 29: bóveda en Videos, icono en vez del nombre, y catálogo gratis de módulos

Rama: sigue en `dezzy-novedades` (ya trae el encargo 28). Sin push.
Lee `AGENTS.md` antes de tocar nada. Cambios pequeños y solo lo que se pide aquí.

---

## Bloque A: Bóveda privada en la pestaña Videos (como la carpeta privada de SnapTube)

Lo que quiere el usuario: un lugar dentro de Videos donde guardar videos y que **ningún gestor de archivos,
galería ni otra app pueda ver ni abrir**. Solo Dezzy, después de desbloquearla.

**Qué puede entrar a la bóveda**
- Videos locales del teléfono (los que ya lista `video/data/localmedia/LocalMediaStore.kt`).
- Videos descargados por Flow (sus descargas) y por el descargador de enlaces (`downloader/LinkDownloadWorker.kt`,
  hoy guarda en la carpeta pública `Dezzy`).
- Opción "Mover a la bóveda" en el menú de cada video local o descargado, y al terminar una descarga
  (ajuste: "Guardar descargas directo en la bóveda", apagado por defecto).
- Al mover: se cifra, se comprueba que la copia cifrada abre bien, y **solo entonces** se borra el original
  (en Android 11+ con `MediaStore.createDeleteRequest`, que muestra el aviso del sistema). Si algo falla, el original se queda.
- "Sacar de la bóveda": descifra de vuelta a la carpeta pública `Movies/Dezzy` y lo registra en MediaStore.

**Dónde y cómo se guarda (cifrado de verdad)**
- Archivos en el almacenamiento interno privado de la app: `filesDir/vault/` (los gestores de archivos y otras apps no
  pueden entrar ahí). Nombres de archivo aleatorios, sin título ni extensión.
- Cifrado AES-256-GCM por bloques (por ejemplo, de 1 MiB, cada bloque con su propio IV), para poder adelantar el video sin
  descifrar todo. La llave vive en el **Android Keystore** (no se puede sacar del teléfono). Sin librerías nuevas de cifrado:
  `javax.crypto` + Keystore alcanzan.
- Título, duración y miniatura también van cifrados (un índice cifrado dentro de `vault/`). Nada legible en disco.
- Reproducir: una `DataSource` de Media3 que descifra al vuelo, por bloques, en memoria. **Nunca** escribir el video
  descifrado a disco ni a la caché.
- La bóveda no entra en las copias de seguridad de Android ni de la app (excluir `vault/` en las reglas de backup),
  y se avisa al usuario: "Si borras los datos de Dezzy o desinstalas, los videos de la bóveda se pierden".

**Desbloqueo**
- Con huella/rostro o el bloqueo del teléfono (`androidx.biometric`, con `DEVICE_CREDENTIAL` de respaldo).
  Si el teléfono no tiene bloqueo, pedir un PIN propio de la bóveda.
- Se vuelve a bloquear al salir de la bóveda o al mandar la app al fondo.
- Pantalla de la bóveda con `FLAG_SECURE` (sin capturas y oculta en recientes).

**Dónde aparece**
- Una entrada "Bóveda" (icono de candado) en el menú lateral ☰ de Videos (`ui/screens/video/VideosDrawer.kt`).
- Pantalla con la misma piel de Dezzy que el resto de Videos: fondo de la app, colores de `AppThemeState.palette`,
  sin colores escritos a mano. Lista en cuadrícula con miniaturas, estado vacío con explicación corta.

---

## Bloque B: icono de la app en vez de "Dezzy" / "Dezzy Stream"

Hoy la barra de Flow dice **DEZZY** y el menú de Dezzy Stream dice **Dezzy Stream**. El usuario quiere **solo el icono**,
sin texto, y que sea **el mismo icono que eligió para el launcher**.

- Flow: `video/ui/screens/home/HomeScreen.kt` (~línea 183, `R.string.vid_app_name_uppercase`) y
  `ui/screens/video/VideosDrawer.kt` (~línea 215). Cambiar el texto por
  `com.mochyy.mochymusic.ui.component.rememberAppMarkPainter()` (es el que ya usa Inicio en `HomeScreen.kt` ~línea 557),
  teñido con `AppThemeState.palette.primary`. Conservar el `contentDescription = "Dezzy"` para TalkBack y los clics
  que tenga el título (`logoClicks`).
- Dezzy Stream: `modules/cloudstream/.../ui/StreamDrawer.kt` función `brand()`: quitar el `TextView` con `label` y
  usar la marca del icono elegido en vez de `R.drawable.cloudstream_dezzy_mark`. CloudStream no ve las clases de
  Dezzy: pasar la marca por `StreamSkin.Appearance` (por ejemplo, un `Bitmap` o un id de drawable que mande
  `movies/MoviesAppearance.kt` desde `AppIcons.activeMarkBitmap(context)`), con la marca actual como respaldo.
  Busca si hay más lugares visibles de Dezzy Stream con "Dezzy Stream" de título y cámbialos igual.
- Debe cambiar solo cuando el usuario cambia el icono (ver `AppIcons.markChangeFlow`).
- **Por ahora solo la estrella y la D.** Para la familia `Anime` (la chica anime), por ahora mostrar la **estrella**;
  deja un `when` claro en un solo lugar con un comentario para enchufarla después. No añadas arte nuevo.
- El nombre "Dezzy Stream" sigue en el texto de Ajustes y en los créditos de CloudStream: eso no se toca.

---

## Bloque C: catálogo gratis de módulos, todo desde GitHub (estilo Orion Store)

La tienda que trajo Mochy 10 (`modules/browser/ModuleFeed.kt`) pide el servidor de Mochy, su Discord y builds oficiales:
en Dezzy sale "no oficial". **Conserva esa misma pantalla** (más descargados, filtros, botón Instalar, el botón de Ajustes)
pero aliméntala con el catálogo de Dezzy. Gratis, sin cuentas ni Discord (regla 2 de AGENTS.md). El único "servidor" es GitHub.

**C1. Lista de fuentes en el repo** (`catalog/sources.json`, en la raíz)
- Cada entrada: `owner/repo` y, si el repo trae varios módulos, cuáles. Los autores nuevos pueden mandar un pull request a este archivo.
- Ya cargados, de la lista del usuario:
  - Oficiales (repo de Mochy): Monochrome, JioSaavn, Apple Music, Spotify, Navidrome
  - ggottes/qtide (Pool, Tidal, Qobuz, Deezer)
  - Ichiro786/ultima (manifest https://mochy-freeflac.vercel.app/manifest.json)
  - 1ofx9/navichy ; 1ofx9/mochy-navidrome-module (legacy)
  - enakypbek099-bot/mochy-modules (Deezer preview, SoundCloud)
  - Rizky088/Mochy-Lyrics-Modules (Megalobiz, PetitLyrics)
  - Darsh-A/TasteFM-Mochy
  - ngominhkhuan/Opux
  - BlurOnGit/Yeno-s-Orbit-Module-for-Mochy (zips teléfono/tablet/lite en releases)
  - ka1rw/Bocidarok-theme
  - therielvokk-eng/RezChy-Evolution
  - valenelpequecorbalan/mochy-xeneize-os
  - Rikki53/ChordWave-Modules (ChordWave, Kanso, VitroPlayer, AURORA MIRROR, Retro Deck, glitch theme)

**C2. Robot diario: `.github/workflows/module-catalog.yml`** (CI nuevo, aprobado por el usuario el 11 dic 2026)
- Corre una vez al día y a mano (`workflow_dispatch`). Usa solo el `GITHUB_TOKEN` del propio workflow; ningún secreto nuevo.
- Script en `scripts/catalog/` (Python o Node, sin dependencias raras). Para cada fuente lee de la API de GitHub:
  - **descripción**: la del repo y el primer párrafo útil del README (sin insignias ni HTML);
  - **imagen**: la primera imagen del README (URL absoluta) o, si no hay, la imagen social del repo;
  - **autor**: dueño del repo, su avatar y enlace (es el crédito);
  - **instalable**: de la última release, el `.mochypck` o el zip con `manifest.json` (si no hay release, el `manifest.json` de la rama principal);
  - **descargas**: la suma de `download_count` de los archivos de las releases (para "más descargados");
  - **tipo** (fuente, letras, tema, otro): del `manifest.json` del módulo; si no lo dice, "otro";
  - estrellas, licencia (`license.spdx_id`) y fecha de la última actualización.
- Escribe `catalog/catalog.json` y lo sube solo si cambió.
- **Descubrir nuevos**: busca repos con la etiqueta (topic) **`mochy-module`** que no estén en `sources.json`, revisa que tengan algo
  instalable, y **abre un pull request** que los agrega. **Nunca los mete solos**: entran cuando el usuario aprueba el PR.
- Un repo que deja de responder o pierde su instalable se marca `available: false` (no se borra).

**C3. La app**
- Descarga un solo archivo: `https://raw.githubusercontent.com/dezzy-music/dezzy-drop/<rama principal>/catalog/catalog.json`
  (confirma la rama; deja la URL en una constante). Nada de llamadas a la API de GitHub desde el teléfono.
- Guarda la última copia; si no hay internet, muestra esa. Copia de respaldo en `app/src/main/assets/catalog/catalog.json`
  (la primera que genere el script), para el primer arranque sin red.
- En la pantalla de la tienda: orden por más descargados, filtro por tipo, búsqueda, tarjeta con imagen, nombre,
  descripción, autor (enlace a su repo) y **Instalar**, por el mismo camino que ya instala `.mochypck` / zip con `manifest.json`
  (búscalo en `modules/`; no inventes otro). "No disponible por ahora" si `available: false`.
- Las imágenes del README son de terceros: cargarlas con el cargador de imágenes de la app, con tamaño máximo, y si fallan,
  un fondo neutro con la inicial del módulo.

**C4. Para los autores**
- Sección corta en el README de Dezzy: "¿Hiciste un módulo? Ponle la etiqueta `mochy-module` a tu repo y publica una release
  con tu `.mochypck`, o manda un PR a `catalog/sources.json`".
- En el informe, tabla: módulo | autor | licencia | instalable sí/no | entra sí/no y por qué.

---

## Lo que no se toca

Versión, firma, app ID (`com.mochyy.mochymusic`), los demás workflows de CI (solo se agrega `module-catalog.yml`), esquema de base de datos (la bóveda usa su propio índice cifrado,
no tablas nuevas), traducciones `values-*/`, secretos, `local.properties`. Créditos de Mochy y de CloudStream intactos.

---

## Cómo comprobar (una sola vez al final, lo más rápido posible)

**No armes el APK.** Solo valida el código:

1. Si tocaste `modules/cloudstream` (bloque B lo toca), primero `sh scripts/build-cloudstream.sh`.
2. `./gradlew :app:compileArm64FossDebugKotlin`. Debe terminar en BUILD SUCCESSFUL. No borres la caché ni las carpetas `build`.
3. Corre el script del catálogo una vez en local (con red) para generar el primer `catalog/catalog.json` y la copia de `assets`.
4. Revisa a mano lo que esa comprobación no ve: manifiesto (permisos o actividades nuevas, `tools:replace`),
   `app/proguard-rules.pro` (clases de biometric/Keystore si hace falta), Hilt (`@Inject`, `@Module`) en archivos nuevos,
   y reglas de backup que excluyan `vault/`.
5. **Haz el commit** en `dezzy-novedades` (sin push). Confírmalo con `git log -1`; el encargo 28 se quedó sin commit.
6. Informe en `design/informes/29-boveda-iconos-y-catalogo.md`: qué hiciste por bloque en palabras simples, la tabla
   del catálogo, y qué no pudiste hacer y por qué.
