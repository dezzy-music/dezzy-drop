# Encargo 07: tema claro en toda la app, Videos en la copia de seguridad y reproductor de video bien encajado

Antes de nada lee `AGENTS.md` completo y cúmplelo. K = `app/src/main/kotlin/com/mochyy/mochymusic`, V = `K/video`.

## Reglas
- Sin git en el repo de Dezzy.
- **Sin cambios de esquema** en ninguna base de datos (ni `song.db` de Dezzy ni `dezzy_video.db`): nada de columnas,
  tablas, versiones ni migraciones nuevas. No unas las dos bases de datos.
- Créditos intactos: `NOTICE`, README (incluido el bloque `mochy-credit`), Acerca de, "Videos basados en Flow, de A-EDev"
  y el aviso `// Adapted from Flow…` de cada archivo.
- Cambios pequeños: en cada archivo, solo los colores. No muevas, renombres ni reformatees nada más.
- Textos nuevos solo en `values/` y `values-es/`.
- **La RAM del PC va muy justa: una sola compilación en todo el encargo.** Forma de trabajar:
  1. Haz las cuatro partes de un solo golpe, sin compilar entre medias.
  2. Al terminar **cada parte**, haz una auditoría de código tú mismo, leyendo lo que cambiaste: imports, nombres que
     existan de verdad (búscalos), tipos, paréntesis, y que no queden colores fijos o entradas a medias. Para lo que
     se inyecte con Hilt (`@Inject`), que cada `OkHttpClient` lleve su etiqueta (`@VideoScope`, `@ImageClient` o
     `@MetadataClient`), y que todo recurso `@color/…`, `@drawable/…` o `R.string.…` que uses exista. Corrige lo que
     encuentres antes de seguir.
  3. Solo si las cuatro auditorías salen limpias, lanza **una** compilación, la que arma el APK de verdad:
     `./gradlew :app:assembleArm64FossRelease`. La de siempre (`compileArm64FossDebugKotlin`) no ve los fallos de Hilt ni
     de recursos; ya pasó que decía "compila" y la app no se podía armar.
  4. Si falla, arregla el error concreto y vuelve a lanzar solo esa. No hagas compilaciones "de prueba".

## Ya cambiado por Claude (no lo deshagas)
- `K/App.kt`, `newImageLoader`: ahora añade `DrawnSizeImageInterceptor`, `MediaRetrieverDecoderFactory` y
  `MediaStoreThumbnailFetcher` de Videos. Sin esto, las miniaturas de Videos salían como cuadros grises.
- `V/di/AppModule.kt` da el `ImageLoader` de Dezzy a Videos, y 7 clases de Videos llevan ya `@VideoScope` en su
  `OkHttpClient`.
- `values/colors.xml`: añadido `vid_icon_bg_expressive_segmented`.
Tu compilación final también comprueba estos cambios: si alguno falla, dilo en el informe.

## Parte 1: menú lateral y logo con el tema de la app
Hoy las pantallas de Flow ya siguen el tema claro/oscuro de Dezzy (usan `MaterialTheme.colorScheme`), pero lo que
añadió el encargo 05 tiene colores oscuros fijos y con tema claro se ve mal.

- `K/ui/screens/video/VideosDrawer.kt`: cambia los colores fijos (`DrawerBackground`, `DrawerPillBackground`,
  `DrawerSectionHeaderColor`, `DrawerSubtitleColor`, `DrawerDividerColor`, el fondo del avatar `0xFF242429`, y los
  `Color.White` / `Color.Black` de texto e íconos) por colores de `MaterialTheme.colorScheme`.
  - Mira primero qué colores usan las hojas y superficies de Dezzy (por ejemplo `K/ui/player/menu/PlayerActionMenu.kt`
    y su `MenuRow`) y usa esos mismos, para que el panel se vea igual que el resto de la app.
  - La fila activa: píldora con `onSurface` de fondo y `surface` de texto (en oscuro queda blanca con texto negro,
    como ahora; en claro, al revés).
  - El punto verde de videos nuevos: usa `newBadgeColor(...)` de `V/ui/theme/VideoThemeBridge.kt`, que ya elige el
    verde según el fondo.
- `V/ui/screens/home/HomeScreen.kt`: la D de Dezzy tiene `tint = Color.White`; cámbialo al color de texto del tema
  (`LocalContentColor.current` o `colorScheme.onSurface`). El botón ☰ igual, si tiene color fijo.
- No toques los colores fijos que trae Flow a propósito: reproductor, subtítulos, chat en vivo, SponsorBlock, perfiles
  y `V/ui/theme/*Colors.kt`.

## Parte 2: la copia de seguridad de Dezzy incluye Videos
Las suscripciones, me gusta de videos, historial, playlists y notas de Videos viven en `dezzy_video.db`
(`V/data/local/AppDatabase.kt`, `AppDatabase.device(context)`) y hoy **ninguna** copia de Dezzy las guarda.

Dezzy tiene dos caminos de copia; los dos deben llevar Videos:
1. **El principal, el que usa la copia en la nube** (Dropbox, OneDrive, WebDAV) y "pasar a otro teléfono":
   `K/importer/transfer/` — `TransferExport.kt` (`pack(...)`, que mete `database/library.db` y `database/media.db`),
   `TransferArchive.kt` (nombres de las entradas), `TransferImport.kt` (qué entradas acepta, línea ~200) y
   `TransferRestore.kt` (`replaceDatabase(...)`, línea ~106).
   - Añade en `TransferArchive` una entrada nueva, por ejemplo `database/video.db`.
   - En `pack`: copia `dezzy_video.db` a la carpeta de trabajo igual que se hace con `media.db` (con su vuelco del WAL
     antes, `PRAGMA wal_checkpoint(TRUNCATE)`), súmala a `totalBytes` y métela al zip. Si no existe, sáltala sin error.
   - En `TransferImport`: acepta la entrada nueva. En `TransferRestore`: si viene, reemplaza `dezzy_video.db` con el
     mismo `replaceDatabase(...)` (que ya se encarga de `-wal`/`-shm`; compruébalo) y cierra antes la base de Videos.
2. **El archivo manual antiguo**: `K/viewmodels/BackupRestoreViewModel.kt` (`backup` / `restore`). Añade la misma
   base con el nombre `dezzy_video.db` al copiar, y un caso para restaurarla (cerrar, sobrescribir, borrar `-wal`/`-shm`).

- **Ajustes de Videos:** averigua si Flow guarda sus ajustes en un DataStore distinto del de Dezzy (busca
  `preferencesDataStore` / `dataStore(` en V). Si es así, llévalo también en los dos caminos (en el 1, como los
  `PrefsToCarry` / `preferencesToJson` que ya existen).
- Una copia vieja (sin la entrada nueva) debe seguir restaurándose como hasta ahora, sin errores.
- No metas la cookie ni ningún secreto en la copia: respeta `TransferArchive.LoginKeys` como hasta ahora.
- No metas aún los archivos de video descargados (son muy grandes); eso será otro encargo.
- No cambies la versión del formato de la copia ni el `manifest` salvo lo mínimo para la entrada nueva; si hace falta
  tocarlos, explica por qué en el informe.

## Parte 3: tema claro en TODA la app (auditoría completa)
Con tema claro activado, varias pantallas de Dezzy siguen con fondo oscuro. Hay unos 130 archivos con colores oscuros
fijos (`Color(0xFF0…)`, `Color(0xFF1…)`, `Color(0xFF2…)`, `Color.Black` de fondo, `Color.White` de texto). Están sobre
todo en `K/ui/screens/`: settings (15), setup (14), social (12), recap (11), connect (6), timemachine,
listentogether y clips (5 cada una), songdna, dj y audiolab (4), update y profiles (3), search, profile, library,
calls y `K/ui/component/` (2 o menos). También `K/ui/mixit/` y `K/floating/PillLook.kt`.
Para sacar la lista exacta:
`grep -rlE "Color\(0xFF(0|1|2)[0-9A-Fa-f]{5}\)|Color\.Black|Color\.White" app/src/main/kotlin/com/mochyy/mochymusic/ui`.

Cómo se hace bien en Dezzy (`K/ui/theme/Theme.kt`):
- `LocalAppPalette.current`, que en oscuro y en claro da el color correcto:
  - fondos: `page` (página), `card` (tarjeta), `row` / `rowSelected` (filas), `field` / `fieldFocused` (campos),
    `chip`, `tile` / `tileHigh`, `menuSurface` / `menuRowSurface` (hojas y menús);
  - líneas: `divider`, `cardBorderColor`;
  - textos: `primary`, `secondary`, `faint`, `placeholder`;
  - píldoras: `pillActiveBg` / `pillActiveText`, `pillTrack`; acento: `accent`.
- O `MaterialTheme.colorScheme` (`background`, `surface`, `onSurface`, `onSurfaceVariant`…).
- Usa la pantalla que ya funciona bien en claro como modelo, por ejemplo Ajustes, para que todo se vea igual.

Qué cambiar: todo color fijo que pinte el **fondo de una página, tarjeta, fila, hoja, menú o campo**, o el **texto e
iconos encima de ellos**. Pasa cada uno al color de la paleta que haga el mismo papel. En oscuro debe verse
exactamente como hoy.

Qué **no** cambiar (son oscuros o fijos a propósito):
- lo que va encima de una imagen o un video: degradados, sombras, texto sobre carátulas o portadas;
- el reproductor y la letra;
- las tarjetas que se guardan como imagen para compartir (`*Share*.kt`);
- las historias a pantalla completa de Recap y de la Máquina del tiempo;
- las pantallas de TV (`K/ui/tv/`) y los widgets;
- los colores de marca o de estado (verde, rojo, acentos), los de `K/ui/theme/` y los fijos de Flow que ya nombra la
  Parte 1.
Si dudas de alguno, déjalo como está y anótalo en el informe con archivo:línea y el motivo.

Orden: primero lo que el usuario ve más (Inicio, Biblioteca, Buscar, Ajustes, Social, Perfil, hojas y menús), luego el
resto. Si no te da tiempo para todo, para en un punto limpio y apunta lo que falta.

## Parte 4: el reproductor de video y Shorts dentro de Dezzy
Fallos vistos en el teléfono (capturas del usuario):
1. Con un video abierto en grande, y en Shorts, siguen viéndose la barra de navegación de Dezzy y el mini reproductor.
2. Sobra una franja negra arriba en el reproductor y en Shorts: el video empieza más abajo de donde debería.
3. Al minimizar el video, su mini reproductor queda **debajo** de la barra de Dezzy, tapado.

Causas (compruébalas):
- `K/ui/screens/video/VideosScreen.kt` mete todo en un `Scaffold` con los márgenes por defecto, que ya incluyen la
  barra de estado. Las pantallas de Flow ponen ese margen otra vez, y por eso queda doble. En Flow
  (`ui/FlowApp.kt` ~l.442) el `Scaffold` usa `contentWindowInsets = WindowInsets.systemBars.only(Top + Horizontal)`, y en la
  ruta de Shorts no aplica el margen de arriba. Copia ese comportamiento. El reproductor (`VideoPlayerHost`) tampoco
  debe heredar el margen de arriba del `Scaffold`.
- `VideoPlayerHost` tiene el parámetro `bottomPadding`, y Dezzy no se lo pasa (queda en 0). Flow le pasa la altura de su
  barra más la zona de gestos (`bottomPaddingTarget`, ~l.540). Pásale la altura de la barra de Dezzy más la zona de
  gestos: sácala de `LocalPlayerAwareWindowInsets` o de las mismas constantes que usa `MainActivity`
  (`NavigationBarHeight`…).
- `LocalFlowBottomInsets` (`V/ui/components/layout/FlowBottomInsets.kt`) nunca se provee en Dezzy, así que las
  páginas de Videos no saben que hay una barra abajo y su último elemento queda tapado. Provéelo en `VideosScreen` con
  los valores de Dezzy (barra, zona de gestos y mini reproductor), como hace `FlowApp.kt` ~l.489.
- Compara también los demás `CompositionLocal` que `FlowApp.kt` provee en ese mismo bloque (~l.480-495) con los que
  provee `VideosScreen`. Si falta alguno que las pantallas de Videos lean, provéelo y anótalo.

Cómo debe quedar:
- **Video abierto en grande o en Shorts:** sin barra de Dezzy y sin mini reproductor de música. Usa el mecanismo que ya
  existe, `LocalHideAppChrome` (ver `HideAppChrome()` en `K/ui/screens/timemachine/TimeMachineKit.kt`): actívalo
  mientras `playerSheetState` esté `Expanded` o la ruta empiece por `shorts`, y desactívalo al salir.
- **Video minimizado:** la barra de Dezzy se ve, y el mini reproductor del video va justo **encima** de ella, nunca
  debajo.
- **Un solo mini reproductor a la vez:** mientras haya un video visible (grande o mini), el mini reproductor de música
  de Dezzy no se muestra. Flow hace lo mismo con su `resolveActiveMiniPlayer`. Si para esto hace falta una
  bandera aparte de `hideAppChrome` en `MainActivity.kt` (que oculte solo el mini de música y deje la barra), añádela
  igual que `LocalHideAppChrome`. Al cerrar el video, todo vuelve como estaba.
- El reproductor de video empieza pegado bajo la barra de estado, sin franja negra extra. Lo mismo en Shorts, cuyo video
  llena la pantalla desde arriba como en Flow.
- No cambies el reproductor de música ni cómo se ve la barra de Dezzy en las demás pestañas.

## Al terminar
Informe en `design/informes/07-videos-tema-y-copia.md`: por cada parte, hecha o no, qué encontró su auditoría, archivos tocados (archivo:línea),
qué colores usaste y de dónde los sacaste, la lista de archivos de la Parte 3 cambiados y los que dejaste a propósito (con motivo), qué archivos entran ahora en la copia, y qué probar en el teléfono:
1. Con tema claro: abrir Videos, ver la cabecera (D visible) y abrir el menú lateral.
   Las miniaturas de los videos se ven (ya no cuadros grises).
2. Con tema oscuro: lo mismo; debe verse como ahora.
   Recorrer con tema claro: Inicio, Biblioteca, Buscar, Ajustes (todas sus páginas), Social, Perfil, Recap, Máquina del
   tiempo, ADN, DJ, Clips, llamadas, Escuchar juntos y la configuración inicial: ningún fondo oscuro fuera de lo
   que la Parte 3 dice que se queda. Repetir con tema oscuro: nada cambió.
3. Hacer una copia, desinstalar o borrar datos, restaurar, y comprobar que vuelven suscripciones, me gusta de videos,
   historial y notas.
4. Restaurar una copia hecha antes de este cambio: debe funcionar igual que antes.
5. Videos: abrir un video, sin barra ni mini de música y sin franja negra arriba. Minimizarlo: el mini queda encima de
   la barra. Abrir Shorts: pantalla llena, sin barra. Cerrar el video: vuelven la barra y el mini de música. Al final
   de una lista larga de Videos, el último elemento se ve entero sobre la barra.
