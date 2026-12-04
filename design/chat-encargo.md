# Encargo para `escritor`: red social de Dezzy, parte 2 (chat)

Boceto aprobado: `design/social2-boceto.png`, SOLO pantallas 1 (Chats) y 2 (Chat con una amiga). Medidas y colores: `design/social2-hacer.py`. No abras el HTML.
En la interfaz la app se llama **Dezzy**, nunca Mochy. No toques créditos.
K = `app/src/main/kotlin/com/mochyy/mochymusic`. O = `C:\Users\dezzy\antigravity\OpenTune\app\src\main\kotlin\com\dezzy\music` (mismo dueño; copiar con su cabecera GPL, como ya se hizo con `K/p2p/nostr/GiftWrap.kt`).
Sin Gradle ni git de escritura (yo compilo). Sin cambios en el esquema de Room, versión, firma, app ID ni `values-*` existentes (sí los `social_strings.xml` nuevos). El árbol tiene cambios del usuario sin guardar: no reviertas ni reformatees nada ajeno. Comprueba cada firma antes de usarla. Nada de llaves ni textos de mensajes en logs.

## Lo que ya existe (partes 1a y 1b, compilan)
- `K/social/SocialRepository.kt`: identidad, amigos, solicitudes, bloquear/silenciar, ajustes de privacidad (incluye "quién te puede escribir": todos o amigos), y ya tiene un buzón privado: `startInbox`/`stopInbox`/`syncInboxOnce` (~L557-660), `dmRelaysOf`, `publishDmRelaysOnce` (kind 10050). Las solicitudes viajan con `K/p2p/nostr/GiftWrap.kt` (NIP-59). **Amplía ese mismo buzón** para los mensajes; no hagas otro en paralelo.
- `K/ui/screens/social/` (SocialKit, SocialNetworkKit, perfiles, amigos, ajustes). Las preferencias de avisos por tipo ya existen en `PreferenceKeys.kt` (al final, las añadió la tanda 2): úsalas.
- O: `p2p/P2PMessaging.kt` (`sendMessage(peer, text, song, juntosLink)` L221, `messages(peer)` L273, NIP-17 kind 14 dentro de sello 13 y sobre 1059), `p2p/P2PNotifications.kt`, `p2p/P2PInboxWorker.kt` (WorkManager), `ui/screens/p2p/P2PChatScreen.kt`, `p2p/P2PModels.kt` (`P2PMessage`, `P2PSong`).
- Escuchar juntos: rutas `listen_together/*` en `K/ui/screens/NavigationBuilder.kt` (~L549-569). Reproducir por videoId: patrón de `MainActivity.kt` (`playQueue(YouTubeQueue(WatchEndpoint(videoId = id)))`).

## Qué hacer
1. **Mensajes NIP-17** en `K/social/`: enviar (kind 14 sellado y envuelto, una copia para el otro y otra para ti, a sus relés DM kind 10050 o los por defecto), recibir en el buzón existente, deduplicar por id, ordenar por `created_at` del mensaje interior. Tipos: texto, canción (videoId, título, artista, portada) e invitación a escuchar juntos (enlace/código de sala). Notas de voz: NO en esta parte; deja el botón fuera.
2. **Reglas:** si la persona está bloqueada, ni se envía ni se muestra nada suyo. Si "quién te puede escribir" es "amigos" y quien escribe no es amigo, su chat va a una sección "Solicitudes de chat" (aceptar = mostrar en Chats; borrar = ocultar). Silenciados: sus mensajes llegan, pero sin aviso.
3. **Guardado local** sin Room: un archivo JSON por conversación en `filesDir/social/chats/` (cifrado con `K/utils/SecretVault` si su API lo permite con datos grandes; si no, dilo), escrito en IO, con un límite razonable (p. ej. los últimos 2000 mensajes por chat). Estado expuesto como `StateFlow`/`Flow`: lista de chats (último mensaje, hora, no leídos) y mensajes de un chat. Marcar como leído al abrir.
4. **Avisos:** canal nuevo "Mensajes" (y reutiliza o crea uno para "Solicitudes"), respetando las preferencias de la tanda 2 y "Silenciar todo por un rato". Notificación agrupada por chat con respuesta rápida (RemoteInput) si es sencillo con lo que haya; al tocarla abre el chat. Un `CoroutineWorker` periódico (15 min, red requerida) que sincroniza el buzón cuando la app está cerrada, como `P2PInboxWorker` de O. Comprueba que WorkManager ya está en el proyecto (y cómo se inicializa con Hilt); si no está, no lo añadas y dilo.
5. **Pantallas** en `K/ui/screens/social/`:
   - **Chats** (boceto 1): arriba la fila de amigos "escuchando ahora" SOLO si ya hay datos de presencia; si no los hay todavía (llega en la parte 3), omite la fila. Lista de chats con avatar, nombre, último mensaje, hora de 12 h y punto de no leído; sección "Solicitudes de chat" si hay; estado vacío con botón a Amigos.
   - **Chat 1:1** (boceto 2): burbujas, separadores por día (Hoy, Ayer, `dd/MMM/yyyy`), tarjeta de canción tocable que la reproduce, tarjeta de invitación "Escuchar juntos" que abre la sala, campo de texto con `imePadding`, botón enviar de 48 dp, botón para mandar la canción que suena ahora. Estado "enviando / no se envió, toca para reintentar". Menú ⋮ con Ver perfil, Silenciar, Bloquear, Reportar (reusar lo de la tanda 2).
   - Rutas `social/chats` y `social/chat/{pubkey}`. Botón "Mensaje" en el perfil de otra persona y botón de chats en "Mi perfil"; en `SocialHomeCard` el número de no leídos si encaja sin rehacerla.
6. Textos nuevos en `social_strings.xml` (inglés) y `values-es/social_strings.xml` (español neutro de México, "tú"). Mínimo 12 sp, toque 48 dp, insets, TalkBack (cada burbuja se lee como "Nombre, mensaje, hora").
7. Pruebas unitarias de lo puro: envolver y abrir un mensaje kind 14 de ida y vuelta entre dos llaves (y que una tercera no pueda abrirlo), dedupe y orden, y la regla bloqueado/solicitud de chat.

## Informe
Corto: archivos nuevos y cambiados, qué copiaste de O, diferencias con el boceto, dudas y lo que no pudiste verificar.
