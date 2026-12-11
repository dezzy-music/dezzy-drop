# Encargo 15: detalles finos (dock, perfil, red social, mensajes y Videos)

**Hazlo después del 14, nunca a la vez.**
Antes de nada lee `AGENTS.md` completo y cúmplelo. K = `app/src/main/kotlin/com/mochyy/mochymusic`.

Son correcciones que el usuario vio en el teléfono (2026-12-06). Ninguna es una función nueva grande: es pulir lo que ya hay para que **todo combine con la app**.

## Reglas
- **Sin git.** **Sin cambios de esquema.**
- **Créditos intactos:** `NOTICE`, README (`mochy-credit`), Acerca de, AGENTS.md, "Videos basados en Flow, de A-EDev" y cada `// Adapted from Flow…`.
- **Nada de pago.** **Textos nuevos** solo en `values/` y `values-es/`.
- **Cambios pequeños.** No borres archivos: para quitar algo, oculta la entrada y deja el código.
- **No toques** la versión, la firma, el ID de la app, los flujos de CI ni `gradle.properties`.
- **No inventes nombres.** Antes de usar un color, una función o un texto, búscalo con `grep`. (En el encargo 11 salieron ~130 errores por nombres inventados: no se repite.) Los colores reales están en `K/ui/theme/` (`AppThemeState.palette`, `LocalAppPalette`).
- **Compila tú** al final con `./gradlew :app:assembleArm64FossRelease` hasta `BUILD SUCCESSFUL`. Antes mira que haya al menos 8 GB libres en `C:`. Nada de funciones vacías ni datos fijos para que compile.

## Parte 1: dock inteligente, mini reproductor encogido
- Dónde: `K/ui/component/NavCollapse.kt` y donde `MainActivity.kt` dibuja el mini reproductor dentro del dock.
- **Qué pasa:** al hacer scroll el dock se encoge y el mini reproductor se hace tan pequeño que del título y el artista solo se ven 2 letras cortadas.
- **Arreglo:** cuando el mini está encogido, **el título y el artista se ocultan** con un fundido corto. Quedan solo la portada, **Play/Pausa** y **Siguiente**. Al volver a su tamaño, el texto reaparece con el mismo fundido. Usa el mismo avance (0 a 1) que ya usa `NavCollapse` para encoger, no un temporizador aparte.

## Parte 2: el banner de tu perfil se funde con el fondo
- Dónde: `K/ui/screens/profile/UserProfilePage.kt:201-230` (caja de portada, `CoverMedia` y `Brush.verticalGradient` que termina en `pageBg`).
- **Qué pasa (captura del usuario):** se ven **dos cortes duros**.
  1. A la altura de la foto, la portada cambia de tono de golpe: el degradado empieza en una línea recta.
  2. Donde termina la portada, por debajo de "Editar perfil", hay un borde recto contra el fondo de puntitos de la página. El degradado acaba en color liso (`pageBg`), y la página tiene un patrón de puntos.
- **Arreglo:**
  - El banner se **difumina y degrada poco a poco** hasta desaparecer en el fondo, sin ninguna línea: la parte de abajo de la portada con desenfoque creciente (`Modifier.blur` en una copia, o el desenfoque que ya use la app en otro sitio; búscalo) y transparencia hasta 0.
  - Que termine en **transparente**, no en `pageBg` liso, para que los puntitos de la página se vean a través y no haya corte.
  - Busca por qué la portada llega más abajo que su caja en la captura (probable: otra capa de portada detrás, o el video en zoom). Explícalo en el informe.
  - Haz lo mismo en el perfil de otra persona (`K/ui/screens/social/SocialProfileScreen.kt`, `OtherUserProfileContent`) y en la vista previa de `EditProfileSheet`.

## Parte 3: la red social con las animaciones de la app
- Dónde: `K/ui/screens/social/` (Muro, publicación, Actividad, perfil de otra persona, "Te gustaron") y `UserProfilePage.kt`.
- **Qué pasa:** estas pantallas no tienen las animaciones que tiene el resto de Dezzy.
- **Arreglo:** primero **busca qué animaciones usa ya la app** (al entrar a una pantalla, al tocar botones, al cambiar de pestaña, al aparecer listas). Por ejemplo, las transiciones de `NavigationBuilder.kt`, `PlayerPageTransition.kt` o las de Inicio y Biblioteca. Aplica **esas mismas** a las pantallas sociales:
  - entrar y salir de cada pantalla social con la transición que usa la app;
  - botones con la misma respuesta al tocar (escala o rebote) que los de la app;
  - el corazón de me gusta con un pequeño salto al marcarlo (si la app ya tiene uno, como `LikeBurst.kt`, reúsalo);
  - pestañas del perfil (cuadrícula / estrella) cambiando con deslizamiento suave;
  - publicaciones y círculos apareciendo con un fundido corto al cargar.
- Nada de animaciones nuevas inventadas si ya hay una en la app para lo mismo. Di en el informe cuál reusaste en cada sitio.

## Parte 4: Mensajes con el estilo de Dezzy
- Dónde: `K/ui/screens/social/SocialChatsScreen.kt` (lista de chats) y `SocialChatScreen.kt` (conversación).
- **Qué pasa:** se ve básico y no combina con la app.
- **Arreglo, sin cambiar cómo funcionan los mensajes:**
  - **Lista de chats:** cabecera con título grande como el Muro y botones de vidrio (`SocialIconButton`). **Arriba, tu foto de perfil y tu banner**: una franja con tu portada degradada como en tu perfil (parte 2), tu foto y tu nombre, y tocarla abre tu perfil. Cada chat con la foto de la persona, su nombre, el último mensaje en una línea, la hora y el punto de no leídos con los colores de la app.
  - **Conversación:** arriba la foto y el nombre de la persona (tocar abre su perfil) sobre su portada difuminada. Burbujas con esquinas y colores de la paleta de la app, las tuyas de un color y las suyas de otro, en tema claro y oscuro. Barra de escribir con el mismo estilo de vidrio que el resto.
  - Mismas animaciones de la parte 3.
  - No cambies el cifrado, el envío, los grupos, las llamadas ni las notas de voz.

## Parte 5: Videos, menú lateral: Ajustes tapado
- Dónde: `K/ui/screens/video/VideosDrawer.kt:76-182`.
- **Qué pasa:** al abrir el menú lateral y bajar hasta Notas, el botón **Ajustes** de abajo queda **tapado por la barra de Dezzy**: solo usa `navigationBarsPadding()` y no cuenta el alto del dock.
- **Arreglo:** suma al relleno de abajo el alto de la barra de la app (`LocalAppBarHeight`, que ya usa `VideosScreen.kt`; búscalo) para que Ajustes se vea entero y se pueda tocar. O, si es más limpio, oculta la barra de Dezzy mientras el menú lateral está abierto (`LocalHideAppChrome`). Elige uno y explícalo.

## Parte 6: Videos, Ajustes que no llevan a nada
- Dónde: `K/video/ui/screens/settings/` (índice en `index/SettingsIndex.kt` y los `*Index.kt`).
- **Qué pasa:** hay entradas que al tocarlas no abren nada, como **"Estilo del reproductor"**, que era el de la música en Flow. En Dezzy la música va aparte, así que sobran.
- **Arreglo:**
  1. Recorre **todas** las entradas de Ajustes de Videos, una por una.
  2. Haz una lista de las que no navegan a ninguna parte o son de música de Flow (estilo del reproductor de música, letras, cosas de YouTube Music, etc.).
  3. **Ocúltalas** (no borres el código), también del buscador de ajustes (`SettingsSearch.kt`).
  4. Pon la lista en el informe: qué ocultaste y por qué. Si dudas de alguna, déjala y dilo.

## Parte 7: Videos con tu mismo perfil
- **Qué quiere el usuario:**
  - En Videos, **al lado del botón de buscar** (`K/video/ui/screens/home/HomeScreen.kt`, ~l.205), tu **foto de perfil de Dezzy**, la misma del perfil (`UserProfileViewModel` / `socialProfile`; si no tienes perfil social, la foto de la cuenta que ya use Dezzy, o un círculo con tu inicial).
  - Al tocarla se abre **"Tú"**, como en Flow: tus videos con like, tus videos guardados (ver más tarde, listas), Shorts guardados, historial y descargas. Reúsa lo que ya existe en `K/video/ui/screens/library/` (`LibraryScreen`, `SavedShortsGridScreen`, `DownloadsScreen`) y en `history/`. No hagas pantallas nuevas si ya están.
  - Los me gusta de videos musicales ya se sincronizan con Dezzy (`K/video/data/engagement/SharedLikeBridge.kt`): que se vean ahí.
- Si el perfil de Videos tiene su propio nombre o foto (de Flow), que use los de Dezzy. No cambies la base de datos de Videos.

## Parte 8: video a pantalla completa, siempre de borde a borde y en negro
- Dónde: `K/video/ui/screens/player/effects/PlayerWindowEffects.kt` (~l.140-230, `insetsController.hide(systemBars())`), `K/ui/screens/video/VideosScreen.kt` y el contenedor del reproductor.
- **Qué pasa (captura del usuario, tema claro):** a pantalla completa queda una **franja blanca** a un lado y bordes de otro color. El reproductor no llena la pantalla, y lo que asoma es el fondo de la app.
- **Arreglo:**
  - A pantalla completa el reproductor ocupa **toda** la pantalla: sin barras del sistema, sin relleno de `Scaffold`, sin la barra de Dezzy, y también la zona de la cámara (`layoutInDisplayCutoutMode` en modo `SHORT_EDGES`/`ALWAYS` mientras dure, y se restaura al salir).
  - El fondo detrás del video es **siempre negro**, en tema claro y oscuro (como YouTube). Si el video no llena por su forma, las bandas son negras.
  - Al salir de pantalla completa todo vuelve como estaba, con el tema de la app.
  - Revisa también los Shorts y el giro horizontal o vertical.

## Parte 9: portada de video que siempre se aplica (la más importante para el usuario)
- **Qué pasa:** al elegir un video de portada en Editar perfil, a veces no se aplica y se queda la portada de antes, sin explicación. La regla es que **cualquier video sirve**: si dura más de 1 minuto, se usa su **primer minuto**. Nunca se rechaza por largo.
- **Causas que encontró Claude en el código** (compruébalas y di en el informe cuáles eran):
  1. `K/social/SocialMedia.kt`, `prepareCoverVideo` (~l.128-190): si Media3 Transformer falla, el `catch (_: ExportException)` cae a `prepareVideo(context, uri, COVER_VIDEO_MAX_MS)`, y `prepareVideo` (l.102) **lanza `TOO_LONG` si el video pasa de 1 minuto**. O sea: con un video largo, si el recorte falla, se rechaza en vez de recortarse. Además solo se atrapa `ExportException`; cualquier otro error del Transformer (por ejemplo `IllegalStateException`) acaba en "no se pudo subir".
  2. `K/ui/screens/profile/EditProfileSheet.kt:150-156`: `newCoverIsVideo` sale de `contentResolver.getType(uri)`. Si devuelve `null` (pasa en algunas galerías y apps de archivos), el video se trata como **foto** y falla o no se ve.
  3. El `uri` del selector solo vale un rato. Si el usuario tarda en guardar o la app pasa a segundo plano, al subir ya no se puede leer.
  4. `SocialMedia.upload` (l.248-273) prueba solo dos servidores (`SERVERS`, l.59) y no registra el código HTTP. Un video de 20-30 MB puede rechazarse en los dos sin que sepamos por qué.
  5. Tras guardar, mira si el perfil que se ve se recarga con la portada nueva o si una lectura vieja de los relays la pisa (evento de perfil anterior que llega después). Si la portada se ve bien un momento y vuelve a la antigua, es esto.
- **Arreglo:**
  - **Copia el video a la caché de la app en cuanto se elige** (no al guardar), y trabaja siempre con esa copia.
  - **Detecta el video bien:** `getType`, y si es null, la extensión del nombre (`OpenableColumns.DISPLAY_NAME`) o `MediaMetadataRetriever` (si tiene pista de video, es video).
  - **Recorte siempre a 60 s:** si el Transformer falla, el plan B también recorta (por ejemplo, otro intento del Transformer sin el cambio de tamaño, o con un bitrate menor), y **nunca** rechaza por largo. Atrapa cualquier excepción del Transformer, no solo `ExportException`. `TOO_LONG` no debe salir nunca para la portada.
  - **Que se vea el avance:** mientras se prepara y se sube, la hoja muestra "Preparando video…" y "Subiendo…" (con porcentaje si es fácil) y el botón Guardar queda bloqueado. Si falla, un **mensaje claro** con la causa (no se pudo leer / muy pesado / sin conexión / el servidor lo rechazó) y un botón **Reintentar** que no obligue a elegir el video otra vez. Nunca se cierra la hoja en silencio con la portada vieja.
  - **Subida más firme:** registra en el log el código HTTP de cada servidor, reintenta una vez cada servidor si es un fallo de red, y si ambos fallan da el error. No añadas claves ni cuentas nuevas.
  - **La portada nueva se ve al momento:** al guardar bien, el perfil local se actualiza con la URL nueva del video y del póster, y una lectura más vieja de los relays no la pisa (compara la fecha `created_at` del evento).
- No cambies cómo se guardan las fotos de portada ni de perfil, salvo si comparten el mismo fallo.

## Qué probar en el teléfono (ponlo en tu informe)
1. Hacer scroll en Inicio: el mini se encoge y quedan solo portada, Play y Siguiente, sin letras cortadas.
2. Tu perfil, con portada de foto y de video: el banner se difumina hasta el fondo de puntitos, sin ninguna línea. Igual en el perfil de otra persona.
3. Muro, publicación, perfil y "Te gustaron": entran y salen con las transiciones de la app y el corazón salta al dar me gusta.
4. Mensajes: la lista con tu foto y tu banner arriba, y la conversación con el estilo de la app en tema claro y oscuro.
5. Videos → menú lateral, bajar hasta abajo: Ajustes se ve entero y abre.
6. Videos → Ajustes: ninguna entrada que no haga nada; "Estilo del reproductor" ya no está.
7. Videos: tu foto junto a Buscar; al tocarla, tus likes, guardados, Shorts guardados, historial y descargas.
8. Tema claro, video a pantalla completa (horizontal y vertical): todo negro de borde a borde, sin franjas blancas. Al salir, la app vuelve normal.
9. Portada de video, cinco veces seguidas: un video corto, uno de más de 1 minuto (queda su primer minuto), uno desde la app de Archivos, uno eligiéndolo y esperando 1 minuto antes de guardar, y uno sin internet (sale el error y Reintentar funciona al volver la conexión). En todos, la portada nueva se ve y sigue al cerrar y abrir la app.

## Informe
Escríbelo en `design/informes/15-detalles-finos.md`: por parte, si está hecha, archivos y líneas, qué animación reusaste, la lista de ajustes ocultados, textos nuevos, el resultado de la compilación y la lista de pruebas.
