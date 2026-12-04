# Encargo para `escritor`: "Escuchar juntos en la llamada" (llamadas 1:1 de voz y video)

Boceto aprobado: `design/llamadas-boceto.png` pantalla 5 (interruptor "Escuchar juntos en la llamada" con la canción que suena) y el chip de canción de la pantalla 6; medidas en `design/llamadas-hacer.py`. La app se llama **Dezzy** en la interfaz.
Base (léela antes): `K/calls/*` (sobre todo `WebRtcSession.kt`, `CallManager.kt`, `CallStateMachine.kt`), `K/ui/screens/calls/{CallScreen,CallVideoLayout}.kt`, y la sincronización de Escuchar juntos ya existente en `K/listentogether/ListenTogetherPlaybackBridge.kt` (modos HOST/GUEST, `reconcile`, `livePosition`, supresión de eco de acciones) para reutilizar ideas o helpers puros, **sin cambiar su comportamiento** con el servidor. Mira también cómo se reproduce una canción por id (`playQueue(YouTubeQueue(WatchEndpoint(videoId = id)))`) y `MusicDuck` en `ui/screens/clips/ClipsScreen.kt`.
K = `app/src/main/kotlin/com/mochyy/mochymusic`. Reglas de siempre: sin Gradle ni git de escritura; sin dependencias nuevas; sin tocar Room, versión, firma, app ID, CI, ni `values-*` salvo los `calls_strings.xml` (mismas claves en inglés y `values-es`, "tú"); nada de SDP, ICE, IPs ni llaves en logs; comprueba firmas con Grep. No rompas voz, video, chat, grupos, muro, Cerca, Clips ni Escuchar juntos con servidor. No toques `ui/screens/connect/*`, `setup/onboarding/*` ni `design/`. Extiende, no reescribas.

## Idea
Durante una llamada conectada, cualquiera de los dos activa el interruptor y la música de Dezzy suena **sincronizada en ambos teléfonos**, cada uno reproduciéndola localmente (no se manda la música por el micrófono). Todo va **P2P por un DataChannel de WebRTC** de la propia llamada: sin servidor, sin salas, cifrado por DTLS como la llamada.

## Qué hacer
1. **DataChannel** `"dezzy-juntos"` (ordenado, fiable) creado por quien llama al armar la PeerConnection; quien contesta lo recibe en `onDataChannel` (hoy vacío). Si el otro cliente no es Dezzy (p. ej. Amethyst) y no abre el canal en ~5 s tras conectar, el interruptor se muestra deshabilitado con "Solo entre usuarios de Dezzy".
2. **Mensajes** JSON pequeños, versionados (`v:1`), con un codec puro y probable: `hello` (capacidades), `start` (quien es anfitrión), `state` (`videoId`, título, artista, url de portada, `playing`, `positionMs`, `sentAt` reloj de pared del emisor, `seq`), `stop`. Ignora mensajes de versión desconocida o mal formados; tamaño máximo 4 KB.
3. **Anfitrión / invitado**: quien enciende es el anfitrión; el otro recibe una invitación en la pantalla de llamada ("{nombre} quiere escuchar juntos · Aceptar / Ahora no"); solo al aceptar su reproductor sigue al anfitrión. Cualquiera puede apagarlo (manda `stop`). Si ambos encienden a la vez, gana la pubkey **mayor** como anfitrión.
4. **Sincronización**: el anfitrión envía `state` al cambiar canción, play/pausa, saltar, y cada 5 s. El invitado carga la canción si cambió, y corrige posición solo si se desfasa más de ~1,5 s (usa el mismo criterio de `reconcile`/`livePosition`; estima la latencia con la mitad del RTT de las estadísticas de WebRTC si es fácil, si no con `sentAt`). Si el invitado toca play/pausa/saltar, se manda como petición y el anfitrión la aplica (como en Escuchar juntos), para que no se peleen.
5. **Música y voz**: mientras está activo **no** se pausa la música al empezar la llamada (hoy se pausa: respétalo solo cuando el interruptor está apagado) y se baja a ~35% para que las voces se oigan (control de volumen del reproductor, no del sistema), y vuelve al volumen anterior al apagar o colgar. Al colgar, el invitado vuelve a su cola anterior (como `MusicDuck`), el anfitrión sigue con su música.
6. **Aviso de audífonos**: al activar, si no hay audífonos conectados, muestra una vez "Usa audífonos para que tu música no se cuele en el micrófono" (sin bloquear).
7. **Interfaz**:
   - Pantalla de voz (boceto 5): fila "Escuchar juntos en la llamada" con interruptor (48 dp, TalkBack con estado), y debajo, cuando está activo, mini tarjeta con portada, título, artista, play/pausa y siguiente.
   - Videollamada (boceto 6): el chip de canción de arriba muestra la canción compartida cuando está activo, con toque = abrir la mini tarjeta en una hoja; un botón de nota musical en la isla para encender/apagar.
   - Estados: desactivado, esperando respuesta del otro, activo como anfitrión, activo como invitado, no disponible. Textos ≥12 sp, insets, sin animaciones si se reduce movimiento.
8. **Registro**: si se usó, la tarjeta del chat añade "· escucharon juntos" (solo local).

## Pruebas (`app/src/test/.../calls/CallJuntosTest.kt`)
Codec ida y vuelta de cada mensaje; rechaza versión desconocida, JSON roto y >4 KB; elección de anfitrión al encender ambos (pubkey mayor); invitado solo sigue tras aceptar; cálculo de posición objetivo con `sentAt` y umbral de 1,5 s (no corrige por debajo, sí por encima); peticiones del invitado no cambian su reproductor hasta que llega el `state` del anfitrión; `stop` devuelve todo a apagado; volumen se restaura al apagar/colgar (lógica pura).

## Informe
Corto: archivos nuevos y cambiados, diferencias con el boceto, dudas y lo no verificado (lo que solo se puede probar con dos teléfonos).
