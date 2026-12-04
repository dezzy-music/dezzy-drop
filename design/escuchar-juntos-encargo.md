# Encargo para `escritor`: pantallas de Escuchar juntos

El usuario aprobó `design/escuchar-juntos-boceto.html` (imagen: `design/escuchar-juntos-boceto.png`; medidas y CSS: `design/escuchar-juntos-hacer.py`, NO abrir el HTML, pesa 520 KB).

K = `app/src/main/kotlin/com/mochyy/mochymusic`

## Reglas
- Diff mínimo. El árbol tiene cientos de cambios del usuario: no revertir, reformatear ni hacer git.
- No tocar versión, firma, app ID, CI, `values-*/`, esquema de la base de datos ni créditos. Sin secretos.
- Sin Gradle: compila el orquestador, una sola vez y nunca dos compilaciones en paralelo.
- Textos en `res/values/`. Reusar los `listen_together*` de `mochy_strings.xml` (desde l.623). El español nuevo va a `design/escuchar_juntos_strings_es.xml`.
- Texto mínimo 12 sp, toque mínimo 48 dp, `contentDescription` en iconos, insets e IME correctos, sin alturas fijas que corten texto.
- Antes de usar una función o recurso, comprobar que existe.

## Qué sabe hacer el servidor (comprobado en `~/antigravity/listen-together/src/ws.rs`)
Sí: crear, entrar (inmediato con el código), reconectar, salir, acciones, ajustes de sala, proponer/aceptar/descartar, chat, escribiendo, salas públicas.
No, y por tanto NO van en la interfaz: solicitudes de entrada, expulsar, pasar el mando, votos, panel, editar mensajes, estado de entrega.
Si sale el anfitrión, el servidor pasa el mando a otra persona. El chat no guarda historial.

## Cliente (`K/listentogether/ListenTogetherClient.kt`, @Singleton)
Usar `connectionState, roomState, role, userId, bufferingUsers, pendingSuggestions, messages, typingUsers, events`, y `createRoom(username, isPublic)`, `joinRoom`, `leaveRoom`, `suggestTrack`, `approveSuggestion`, `rejectSuggestion`, `sendChat(message, messageId?, replyToId?, replyToText?, type)`, `sendTyping`, `resumePersistedSession`.
- Falta un método para ajustes: añadir `updateSettings(RoomSettings)` (tipo UPDATE_ROOM_SETTINGS, ver `setAutoQueueVotes`) y llamarlo tras `RoomCreated` con los dos permisos.
- Salas públicas: GET `https://dezzyyyy-listen-together.hf.space/api/v1/public-rooms` → `{"rooms":[{hostName, code, sessionId, theme, participantCount, currentTrackTitle, currentTrackArtist, currentTrackThumbnail, isPublic}]}`. Solo con la pantalla de entrada visible, cada 10 s. Comprobar los nombres reales de los campos en `messages.rs` (PublicRoomItem).
- No conectar al arrancar la app ni al abrir Inicio.
- El puente necesita el servicio de música vivo: usar `LocalPlayerConnection`.

## Pantallas (paquete nuevo `K/ui/screens/listentogether/`, ViewModel Hilt)
1. Entrada: la chica (`dezzy_girl_base`), grafiti (`dezzy_graffiti`), resplandor, título grande, código de 6 casillas (un solo campo accesible; se acepta pegar), Entrar, Crear sala, carrusel de salas públicas.
2. Crear sala: portada de lo que suena, nombre editable, Privada/Pública, dos interruptores.
3. Sala: portada a todo el ancho difuminada hacia abajo, caras, 2 últimos mensajes flotantes, título, barra, controles (inactivos si el invitado no puede controlar), compartir código, Propuestas (anfitrión) con contador, escribir.
4. Chat: burbujas, respuesta, canción compartida como portada con agregar/proponer, emoji, nota de voz (máx. 30 s, Base64, `type=audio`, pedir micrófono al usarla), escribiendo. Formato de canción igual que OpenTune (`~/antigravity/OpenTune/app/src/main/kotlin/com/dezzy/music`).
5. Personas: en círculo alrededor de la portada hasta 6; con más, lista. Aro de carga con `bufferingUsers`. Código y Salir de la sala.
6. Propuestas: cartas apiladas, botones descartar/aceptar.
7. Tarjeta en Inicio (como `K/ui/screens/dj/DjHomeCard.kt`, junto a `HomeScreen.kt:1418`), entrada en el menú del reproductor, "Proponer a la sala" en el menú de canción cuando se está en una sala, y caras más chat en el mini reproductor solo si hay sala.
8. Servidor apagado o 503: chica con ojos cerrados (`dezzy_girl_eyes_closed` en x=362, y=194 sobre la base) y Reintentar. Estados de carga y lista vacía.

Rutas: `K/ui/screens/NavigationBuilder.kt` (ejemplo `dj_settings`, l.541). Modelo de estilo: `K/ui/screens/dj/`. Fuente `InterFontFamily`, colores de la portada con `AppThemeState.palette`.

## Rendimiento
Nada de `blur` en vivo a pantalla completa: usar una copia diminuta de la portada (unos 24 px) ampliada. Animaciones solo con la pantalla visible. La posición se lee en la fase de dibujo, sin recomponer la pantalla entera. Sin sala, el mini reproductor no hace trabajo extra.

## Informe final
Archivos, decisiones, dudas y lo no verificado. Corto.
