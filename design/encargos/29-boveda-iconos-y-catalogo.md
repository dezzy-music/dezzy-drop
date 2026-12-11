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

## Bloque C: catálogo gratis de módulos de la comunidad

La tienda que trajo Mochy 10 (`modules/browser/ModuleFeed.kt`) depende del servidor de Mochy, de su Discord y de
builds oficiales firmadas: en Dezzy sale como "no oficial". Dezzy tendrá **su propio catálogo**, gratis para todos,
sin cuentas ni Discord (regla 2 de AGENTS.md).

- Un archivo `app/src/main/assets/catalog/modules.json` con cada módulo: nombre, autor, descripción corta, tipo
  (fuente, letras, tema, otro), enlace del repo y **de dónde se instala** (manifest o el zip de la última release del autor).
  La app descarga siempre desde el repo del autor; Dezzy no copia ni guarda sus archivos.
- Pantalla "Catálogo" dentro de Módulos: tarjetas con nombre, autor (crédito con enlace a su repo) y botón **Instalar**,
  que usa el mismo camino de instalación por enlace/archivo que ya tiene la app (búscalo en `modules/`; no inventes uno nuevo).
  Filtro por tipo. Si un enlace ya no responde: "No disponible por ahora", sin romper la lista.
- Antes de meter cada módulo: abre su repo, confirma que existe, que tiene algo instalable y anota su licencia.
  Fuera los que no tengan archivo instalable (Sol-Music-UI ya queda fuera). Pon en el informe la tabla:
  módulo | autor | licencia | entra sí/no y por qué.
- Lista que dio el usuario:
  - Oficiales (repo de Mochy): Monochrome, JioSaavn, Apple Music, Spotify, Navidrome
  - Qtide: https://github.com/ggottes/qtide (Pool, Tidal, Qobuz, Deezer)
  - Ultima: manifest https://mochy-freeflac.vercel.app/manifest.json, repo https://github.com/Ichiro786/ultima
  - Navichy: https://github.com/1ofx9/navichy ; legacy https://github.com/1ofx9/mochy-navidrome-module
  - Deezer preview y SoundCloud: https://github.com/enakypbek099-bot/mochy-modules
  - Megalobiz y PetitLyrics: https://github.com/Rizky088/Mochy-Lyrics-Modules
  - TasteFM: https://github.com/Darsh-A/TasteFM-Mochy
  - Opux: manifest https://raw.githubusercontent.com/ngominhkhuan/Opux/main/manifest.json, repo https://github.com/ngominhkhuan/Opux
  - Yeno's Orbit: https://github.com/BlurOnGit/Yeno-s-Orbit-Module-for-Mochy (zips teléfono/tablet/lite en sus releases)
  - Bocchi Theme: https://github.com/ka1rw/Bocidarok-theme
  - REZCHY EVOLUTION: https://github.com/therielvokk-eng/RezChy-Evolution
  - Xeneize OS: https://github.com/valenelpequecorbalan/mochy-xeneize-os
  - ChordWave, Kanso, VitroPlayer, AURORA MIRROR, Retro Deck, glitch theme: https://github.com/Rikki53/ChordWave-Modules

---

## Lo que no se toca

Versión, firma, app ID (`com.mochyy.mochymusic`), CI, esquema de base de datos (la bóveda usa su propio índice cifrado,
no tablas nuevas), traducciones `values-*/`, secretos, `local.properties`. Créditos de Mochy y de CloudStream intactos.

---

## Cómo comprobar (una sola vez al final, lo más rápido posible)

**No armes el APK.** Solo valida el código:

1. Si tocaste `modules/cloudstream` (bloque B lo toca), primero `sh scripts/build-cloudstream.sh`.
2. `./gradlew :app:compileArm64FossDebugKotlin`. Debe terminar en BUILD SUCCESSFUL. No borres la caché ni las carpetas `build`.
3. Revisa a mano lo que esa comprobación no ve: manifiesto (permisos o actividades nuevas, `tools:replace`),
   `app/proguard-rules.pro` (clases de biometric/Keystore si hace falta), Hilt (`@Inject`, `@Module`) en archivos nuevos,
   y reglas de backup que excluyan `vault/`.
4. **Haz el commit** en `dezzy-novedades` (sin push). Confírmalo con `git log -1`; el encargo 28 se quedó sin commit.
5. Informe en `design/informes/29-boveda-iconos-y-catalogo.md`: qué hiciste por bloque en palabras simples, la tabla
   del catálogo, y qué no pudiste hacer y por qué.
