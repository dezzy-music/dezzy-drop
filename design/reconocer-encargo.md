# Encargo para `escritor`: Reconocer música (Dezzy)

Boceto aprobado: `design/reconocer-boceto.png` (míralo una vez), 12 pantallas. Medidas y colores: `design/reconocer-hacer.py` (no abras el HTML). En la interfaz la app se llama **Dezzy**, nunca Mochy. No toques ningún crédito a Mochy.
K = `app/src/main/kotlin/com/mochyy/mochymusic`. Sin Gradle y sin git de escritura (yo compilo). Comprueba cada firma antes de usarla; no inventes funciones.

## Lo que ya existe (verificado por lectura)
- Motor: `K/recognition/MusicRecognitionService.kt`, un `object` con `suspend fun recognize(context): RecognitionStatus` (L43). Graba 10 s del micrófono y manda solo una huella (no audio) a Shazam. `RecognitionStatus` (providers/shazamkit/.../ShazamModels.kt:310-317): Ready, Listening, Processing, Success(result), NoMatch(message), Error(message). Nadie lo llama todavía y no guarda historial.
- Historial: entidad `K/db/entities/RecognitionHistory.kt`. DAO en `DatabaseDao.kt:1466-1493`: recognitionHistory(), recognitionHistoryById(id), searchRecognitionHistory(q), clearRecognitionHistory(), deleteRecognitionHistoryById(id), updateRecognitionHistoryLiked(id, liked), insert(...): Long. Se llaman con `database.query { }` en IO (ejemplo SearchScreen.kt:276). La base se inyecta por Hilt (`MusicDatabase`, ver MusicService.kt:318-324 y PhoneLinkService.kt:34-37).
- Overlay ya hecho: `K/floating/PillWindow.kt` (WindowManager, TYPE_APPLICATION_OVERLAY, L83-176, L590). Copia su forma de montar una ventana flotante (lifecycle y saved state para Compose, si lo usa).
- Navegación: `K/ui/screens/NavigationBuilder.kt` (rutas connect L573-595 como ejemplo). Intents en `K/MainActivity.kt:1609-1686` (`handleDeepLinkIntent`).
- Reproducir por videoId: `playerConnection.playQueue(YouTubeQueue(WatchEndpoint(videoId = id), ...))` (HeroCarousel.kt:272, MainActivity.kt:1672-1686).
- Buscar: `K/ui/screens/search/SearchScreen.kt`, barra `SearchGlassTopBar` L286-345.
- Manifest ya tiene RECORD_AUDIO, POST_NOTIFICATIONS, SYSTEM_ALERT_WINDOW, FOREGROUND_SERVICE. Falta FOREGROUND_SERVICE_MICROPHONE.

## Parte 1: el motor conectado, el servicio, el botón de ajustes rápidos y la burbuja

1. **`K/recognition/RecognitionController.kt`** (singleton, `object` o `@Singleton`): una sola fuente de verdad para todo.
   - `state: StateFlow<RecognizeUi>` con Idle, Listening(secondsLeft), Processing, Found(historyId, title, artist, coverUrl), NotFound, Offline, Error(msg), NeedsPermission.
   - Antes de escuchar: sin red → Offline (sin grabar); sin RECORD_AUDIO → NeedsPermission.
   - Al tener éxito: guarda un `RecognitionHistory` con todos los campos del resultado, **incluido `youtubeVideoId`** y las letras no (la entidad no tiene letra; guarda la letra del último resultado solo en memoria para la pantalla 3/4). Devuelve el id insertado.
   - Cancelar de verdad (cancela la corrutina y suelta el micrófono). Nunca dos escuchas a la vez.
   - Cuenta atrás de 10 s para el anillo (la del motor es fija; la del controlador solo es visual).
2. **`K/recognition/RecognitionForegroundService.kt`** `@AndroidEntryPoint`, `foregroundServiceType="microphone"`, permiso `FOREGROUND_SERVICE_MICROPHONE`. Se usa cuando se reconoce **fuera de la app** (botón de ajustes rápidos). Notificación de canal nuevo `"recognition"` (importancia baja para "Escuchando…", con acción Cancelar). Al terminar: notificación de resultado (importancia por defecto) con portada si se puede, título, artista y acciones **Abrir**, **Reproducir**, **Otra vez** (pantalla 12). No encontrado: notificación breve "No la reconocí" con Otra vez. Para el servicio al terminar (`stopForeground` + `stopSelf`). Si falta POST_NOTIFICATIONS, la burbuja igual funciona.
3. **Botón de ajustes rápidos** `K/recognition/RecognizeTileService.kt` (`TileService`, `BIND_QUICK_SETTINGS_TILE`, icono vectorial de ondas nuevo `ic_recognize.xml`, etiqueta "Reconocer"). Estado activo mientras escucha.
   - En `onClick` NO arranques el servicio con micrófono directamente (Android 14 lo bloquea desde segundo plano). Abre una **actividad trampolín transparente** `RecognizeTrampolineActivity` (tema translúcido, sin animación, `excludeFromRecents`, `noHistory`) con `startActivityAndCollapse(PendingIntent)` en API 34+ y `startActivityAndCollapse(Intent)` antes (con `@Suppress` donde toque). La actividad, ya visible, arranca el servicio y se cierra al instante.
   - Si falta RECORD_AUDIO, la actividad abre la app en la pantalla de permiso (pantalla 7) en vez de escuchar.
4. **Burbuja** (pantallas 10 y 11) en `K/recognition/RecognizeBubble.kt`, solo si `Settings.canDrawOverlays`. Círculo de 72 dp color `#FFC2A3` con borde blanco, icono de ondas, pulso mientras escucha y píldora "Escuchando…". Se arrastra con el dedo; soltarla sobre la X de abajo cancela. Con resultado: tarjeta con portada, título y artista y "Toca para abrirla en Dezzy"; tocar abre la app en el resultado; se quita sola a los 8 s o con la X. No encontrado: píldora "No la reconocí" 3 s. Respetar la escala de animación del sistema. TalkBack: descripción en la burbuja y en la tarjeta. Sin permiso de overlay: solo notificaciones.
5. **Abrir el resultado**: intent a `MainActivity` con extra `recognition_id` (y `FLAG_ACTIVITY_NEW_TASK | SINGLE_TOP`). En `handleDeepLinkIntent` navega a `recognize/result/{id}`. Acción Reproducir: si hay `youtubeVideoId`, reproducir con el patrón de MainActivity.kt:1672-1686 (puede abrir la app y reproducir); si no, buscar "título artista".
6. Manifest: permiso FOREGROUND_SERVICE_MICROPHONE, el servicio, el TileService (con `android:exported="true"` y el permiso de bind), la actividad trampolín. Nada más.

## Parte 2: pantallas dentro de la app (1 a 8)
Paquete `K/ui/screens/recognize/`, con un ViewModel Hilt que usa el `RecognitionController` y el DAO. Dentro de la app se puede reconocer sin el servicio (la app está visible), pero que use el mismo controlador para que el estado sea uno solo.
- Rutas: `recognize` (escuchar, pantalla 2, que muestra 5, 6 o 7 según el estado), `recognize/result/{id}` (pantallas 3 y 4 en una sola lista con scroll), `recognize/history` (pantalla 8).
- Pantalla 1: en `SearchScreen`, un botón redondo de 48 dp color acento junto al campo de búsqueda, con descripción "Reconocer música"; y, si hay historial, la fila "Reconocidas hace poco" (máx. 10) con "Ver todas". No cambies nada más de Buscar.
- Pantalla 2: micrófono de 150 dp, pulsos, anillo de progreso de 10 s, barras que suben y bajan, "Escuchando…", "Acerca el teléfono a la música", Cancelar, "Faltan N segundos". Al entrar empieza solo (si hay permiso).
- Pantalla 3/4: portada grande con degradado, "Encontrada", título, artista; botón blanco **Reproducir en Dezzy**; Guardar (= `liked`), A una lista (usa el diálogo existente de agregar a playlist si hay uno fácil de reutilizar con el videoId; si no, déjalo fuera y dilo), Otra; datos (Álbum, Salió, Sello, Género) solo los que existan; letra si vino; Abrir en Shazam/Spotify/Apple Music solo con URL; compartir con el texto "título – artista" y el enlace de Shazam.
- Pantalla 5 (No la reconocí): chica dormida si hay un recurso real de ella en `res` (búscalo; si no, un icono grande), tres consejos, Intentar otra vez, Buscar con palabras (navega a búsqueda con el título vacío).
- Pantalla 6 (Sin conexión), pantalla 7 (permiso: explica, pide RECORD_AUDIO; si `shouldShowRationale` es falso tras negarlo, el botón abre los ajustes de la app).
- Pantalla 8: lista por día (Hoy, Ayer, fecha `dd/MMM/yyyy`), hora de 12 h, buscador, borrar una (menú o deslizar con alternativa visible), borrar todo con confirmación, botón Reconocer abajo. En API 33+ una tarjeta "Añadir a ajustes rápidos" con `StatusBarManager.requestAddTileService` (ocultarla si ya está o si la rechazaron), y una tarjeta "Burbuja al reconocer" que abre el permiso de overlay (`ACTION_MANAGE_OVERLAY_PERMISSION`).

## Textos y calidad
- Textos en `res/values/recognize_strings.xml` (inglés) y `res/values-es/recognize_strings.xml` (español neutro de México, "tú"). Archivos nuevos; no toques otros `values-*`.
- Texto mínimo 12 sp, toque 48 dp, insets, sin alturas fijas que corten texto, contraste, TalkBack (encabezados, botones con nombre). Animaciones solo con la pantalla visible.
- No cambies el esquema de la base, la versión, la firma ni el app ID.

## Informe
Corto: archivos nuevos y cambiados, diferencias con el boceto, dudas y lo que no pudiste verificar.
