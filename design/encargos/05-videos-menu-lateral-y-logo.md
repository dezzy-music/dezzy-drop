# Encargo 05: menú lateral en Videos y logo de Dezzy

**Lánzalo cuando el 02 compile.** Puede ir antes o después del 03 y el 04, pero nunca a la vez que otro encargo.
Antes de nada lee `AGENTS.md` completo y cúmplelo. K = `app/src/main/kotlin/com/mochyy/mochymusic`, V = `K/video`.
Boceto aprobado por el usuario (opción B): `design/videos-nav-boceto.png` (pantallas 2 y 3), hecho con
`design/videos-nav-hacer.py`. Medidas y colores en `design/estilo-dezzy.md`.

## Reglas
- Sin git en el repo de Dezzy. Sin cambios de esquema de base de datos.
- No reescribas pantallas de Flow: el lateral solo **navega** a rutas que ya existen.
- No añadas botones a la barra de abajo de Dezzy (sigue con 4: Inicio, Buscar, Biblioteca, Videos).
- **Créditos intactos:** `NOTICE`, README (incluido el bloque `mochy-credit`), Acerca de, la línea
  "Videos basados en Flow, de A-EDev" y el aviso `// Adapted from Flow…` de cada archivo se quedan como están.
- Textos nuevos solo en `values/` y `values-es/`.
- Compila al final: `./gradlew :app:compileArm64FossDebugKotlin`. Si falla, deshazlo y explica el error.

## Parte 1: logo y nombre de Dezzy
- Cabecera de Inicio de Videos (`V/ui/screens/home/HomeScreen.kt`, `FlowTopBar` hacia la línea 161):
  - El logo de Flow (`FlowHeaderLogoIcon`) se cambia por la D de Dezzy (`R.drawable.nav_d_filled`, 28 dp, blanco).
    Conserva lo que hace al tocarlo y al mantenerlo pulsado (`homeLogoClicks`).
  - El nombre: `vid_app_name_uppercase` pasa de "FLOW" a "DEZZY" (en `values/` y `values-es/vid_strings.xml`).
- `vid_app_name` "Flow" → "Dezzy" **solo donde nombra a la app que el usuario está usando** (por ejemplo, textos
  de compartir o notificaciones). Donde "Flow" se refiere a la app original o a su formato (p. ej. "importar copia
  de Flow" `vid_import_flow_backup_desc`), se queda "Flow". Si dudas en un texto, déjalo y anótalo.
- Íconos de Flow que se ven: `vid_ic_flow_logo`, `vid_ic_notification_logo` (notificaciones de videos) y
  `vid_ic_splash_logo`. Busca dónde se usan y cámbialos por el ícono de Dezzy equivalente que ya use la app
  (el de las notificaciones de música para las notificaciones). Si alguno no se usa en ningún sitio, no lo toques.

## Parte 2: menú lateral
- En la cabecera de Inicio de Videos, a la izquierda del logo, un botón de menú (☰, 24 dp) que abre un
  `ModalNavigationDrawer` desde la izquierda, dentro de la pestaña Videos (`K/ui/screens/video/VideosScreen.kt`,
  alrededor del `NavHost`). También se abre deslizando desde el borde izquierdo, salvo dentro del reproductor y de Shorts.
- Estilo como el boceto, con los valores de Dezzy: panel `#0B0B0C`, ancho ~300 dp, esquinas derechas 30 dp;
  filas `#161619`, radio 16, alto ~46 dp, ícono 22 + texto 14 semibold; la fila activa en píldora blanca con texto negro;
  títulos de sección 12 sp `#5C5C63`. Fondo oscurecido al 60 %.
- Contenido, de arriba abajo (todas son rutas que ya existen en `V/ui/FlowNavigation.kt`):
  1. Cabecera del panel: D de Dezzy + "DEZZY" + "Videos" en gris.
  2. **Inicio** → `home` · **Shorts** → feed de Shorts (`openShorts(ShortsQueueSource.Feed)`) · **Suscripciones** → `subscriptions`.
  3. **Tus canales**: los canales suscritos (de `SubscriptionRepository`, el mismo que usa `SubscriptionsViewModel`),
     foto redonda 30 dp + nombre; punto verde `#88FF76` si tiene videos nuevos, solo si Flow ya sabe eso (busca
     cómo lo marca Suscripciones; si no existe, sin punto). Tocar uno abre su canal (`navigateToYoutubeChannel`).
     Muestra los 8 primeros y una fila "Ver todos" que abre `subscriptions`.
  4. **Biblioteca**: Historial → `history` · Playlists → `playlists` · Me gusta → la lista de me gusta que abre la
     Biblioteca de Flow · Ver más tarde → `playlist/${PlaylistRepository.WATCH_LATER_ID}` · Descargas → `DOWNLOADS_ROUTE`
     · Notas → `notes`. Copia cada destino de lo que hace hoy `page("library")` (línea ~166), no lo inventes.
  5. Al final: **Ajustes de Videos** → la ruta `settings` de Flow.
- La fila activa sigue a la ruta actual (`currentRoute` en `VideosScreen.kt`). Tocar una fila cierra el panel y navega
  sin apilar pantallas repetidas (`launchSingleTop`).
- El botón atrás del teléfono cierra primero el panel si está abierto.
- Iconos: usa los que ya están en `res/drawable` (`home_filled`, `vid_ic_shorts`, `vid_ic_widget_subscriptions`,
  `history`, `playlist_play`, `vid_ic_like`, `vid_ic_widget_watch_later`, `download`, `edit`, `settings`).
  Para el ☰, el `Icons.Filled.Menu` de Material.

## Al terminar
Informe en `design/informes/05-videos-menu-lateral-y-logo.md`: archivos tocados (archivo:línea), qué textos
cambiaron de "Flow" a "Dezzy" y cuáles dejaste, y qué probar en el teléfono.
