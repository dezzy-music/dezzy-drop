# Progreso de Dezzy (lista viva)

Se actualiza al terminar cada función. Leer esto primero en vez de releer el código.
K = `app/src/main/kotlin/com/mochyy/mochymusic`. Nada de esto está en git todavía (sin commit).

## Hecho (compila y pasan las pruebas)
| Función | Dónde | Bocetos / encargo | Notas |
|---|---|---|---|
| Reconocer música (pantallas, historial, botón en ajustes rápidos, burbuja, avisos) | `K/recognition/`, `K/ui/screens/recognize/` | `design/reconocer-*` | Falta probar en el teléfono: botón de ajustes rápidos en Android 14, burbuja, Reproducir desde aviso con app cerrada |
| Red social 1a: llave (12 palabras), recuperar, perfil público/privado, mi perfil, editar con video de portada | `K/social/`, `K/ui/screens/social/`, `K/p2p/crypto/{Bech32,Bip39}.kt`, `K/p2p/nostr/GiftWrap.kt` | `design/social-boceto.png` 1-4, `perfil-boceto.png` 1-5 y 8, `social-encargo.md` | Llave sellada con SecretVault; caché en JSON (sin Room) |
| Red social 1b: tarjeta que se inclina con QR, amigos, agregar, solicitudes, menú de perfil, bloquear, reportar, ajustes de la red, bloqueadas/silenciadas, privacidad, notificaciones (solo ajustes), borrar publicaciones | `K/ui/screens/social/` | `perfil-boceto.png` 6-7, `social-boceto.png` 5-10, `cuentas-boceto.png` 1-8 | `SocialHomeCard` existe pero NO está puesta en Inicio todavía |
| Términos de uso con la chica de Dezzy | `setup/onboarding/TermsPage.kt` | — | `mochy_reading.webp` ya no la usa nadie |
| Ojos de la chica en Dezzy Connect vacío | `listentogether/ListenTogetherEntryScreen.kt` (`DezzyGirl`) | — | Transparencia aplicada a toda la chica |
| Escáner QR se cerraba al dar Permitir | `ui/screens/connect/ConnectQr.kt` L32, `ConnectScanScreen.kt` | — | Alto mal pasado a zxing; prueba con imagen rectangular añadida (6/6 pruebas de QR pasan, 2026-12-03) |

| Red social parte 2: chat cifrado NIP-17 (Chats, chat 1:1, canción e invitación a Escuchar juntos, solicitudes de chat, avisos con respuesta rápida, sincronizar cada 15 min) | `K/social/Chat*.kt`, `K/di/SocialEntryPoint.kt`, `K/ui/screens/social/SocialChat{s,}Screen.kt` | `chat-encargo.md`, `social2-boceto.png` 1-2 | 10 pruebas pasan (2026-12-03). Sin probar en teléfono: respuesta desde el aviso, entrar a sala desde invitación. El sincronizado en segundo plano solo arranca tras abrir la red social una vez. Falta: fila "escuchando ahora" (parte 3), buscador, notas de voz |

| Red social parte 3: muro, publicar, comentarios, me gusta, "escuchando ahora" (NIP-38), actividad | `K/social/{PostModels,SocialFeed}.kt`, `K/ui/screens/social/{SocialFeedKit,SocialFeedScreens,SocialActivityScreen}.kt`, `MusicService.kt` (publica estado) | `muro-encargo.md`, `social2-boceto.png` 3-5 y 8 | 18 pruebas pasan (2026-12-03). Entrada: botón globo en Mi perfil. Reportar desde el muro reporta a la persona, no la publicación. Avisos de me gusta/comentarios solo desde el sincronizado en segundo plano. Sin probar en teléfono |
| Chat: buscador y notas de voz cifradas (NIP-17 kind 15, AES-GCM, Blossom) | `K/social/{VoiceCrypto,VoiceFiles,VoiceRecorder,ChatSearch}.kt`, pantallas de chat | `chat2-encargo.md` | 9 pruebas pasan (2026-12-03). El audio se baja al tocar ▶. Grabar = tocar micrófono, máx. 2 min. Sin probar en teléfono (micrófono, Blossom con octet-stream) |
| Red social parte 4: Cerca de ti (radar, Agregar) y Mapa (zonas, lo que más suena) | `K/social/{Geohash,NearbyModels,NearbyManager}.kt`, `K/ui/screens/social/SocialNearbyScreens.kt` | `cerca-encargo.md`, `social2-boceto.png` 6-7 | 24 pruebas pasan (2026-12-03). Geohash 6 (~1 km), solo ubicación aproximada, apagado por defecto, 24 h, kind 30078. Para ver gente hay que tener el interruptor encendido. Al cerrar sesión el evento queda hasta vencer. Sin probar en teléfono |
| Clips tanda 1: "Para ti" con Loops (deslizar, solo musicales, solo wifi), Completa (reconoce el audio del clip), Conectar Loops (OAuth PKCE), Tú decides, entrada en Buscar | `K/clips/`, `K/clips/loops/`, `K/ui/screens/clips/`, `MusicRecognitionService.identify` | `clips-encargo.md`, `clips-boceto.png` 1, 2, 7, 8 | 18 pruebas pasan (2026-12-04). Sin `androidx.browser`: login y "Ver en Loops" abren el navegador normal. Regla estricta `can_embed`: si Loops no manda permisos, se oculta (puede dejar el feed vacío). Un invitado solo ve las 8 etiquetas en tendencia. OAuth/token/revoke sin probar contra el servidor real. `clips-boceto.png` fue re-renderizado (idéntico a la vista, no byte a byte). Sin probar en teléfono |
| Clips tanda 2: Amigos (NIP-71 kind 22; solo amigos = video AES-GCM y llave por NIP-17 con etiqueta `dezzy=clip`, que el chat no muestra), comentarios (Loops `video/comments/{id}` público para leer; amigos kind 1 NIP-10, cifrados con la llave del clip si es solo amigos), crear (Photo Picker, quita audio y ubicación con MediaExtractor+MediaMuxer, tramo de 15 s), publicar (+ "También en Loops" por `studio/upload`) | `K/clips/{ClipCodec,ClipKeyStore,ClipVideoPrep,ClipsFriendsRepository}.kt`, `K/ui/screens/clips/{ClipsFriends*,ClipsCreate*,ClipsComments}.kt`, `SocialRepository` (`sendClipToFriends`) | `clips-encargo.md` 4-7, `clips-boceto.png` 3-6 | 21 pruebas pasan + todas las anteriores (2026-12-04). Faltan: corazón y compartir en clips de amigos, corazones en comentarios. El video se corta a sus primeros 15 s; la canción puede desfasarse un poco del bucle. Amigos: pausa la música de Dezzy, guarda la cola (canción y segundo) antes de que la canción del clip la reemplace y la devuelve al salir (`MusicDuck` en `ClipsScreen.kt`); "Escuchar completa" deja la canción sonando. Otros clientes Nostr pueden ver el mensaje de llave como mensaje vacío. Subida a Loops sin probar (403 si la cuenta no puede subir). Sin probar en teléfono |
| Grupos de chat (NIP-17, hasta 25, solo amigos): Nuevo grupo, chat de grupo con nombre de quien escribe, líneas de sistema, "Suena en el grupo", menú ⋮ (miembros, renombrar/portada, añadir, salir, silenciar), en lista y buscador de Chats, avisos | `K/social/{GroupModels,GroupStore}.kt`, `K/ui/screens/social/{SocialGroupScreens,SocialGroupKit}.kt`, `SocialChatScreen`/`SocialChatsScreen`/`SocialRepository`/`ChatNotifier` | `grupos-encargo.md`, `llamadas-boceto.png` 1, 2, 8 | 13 pruebas pasan + todas las anteriores (2026-12-04). Id fijo en etiqueta `dezzy_gid`. Faltan reacciones. Grupo de alguien que no es tu amigo solo entra con "quién puede escribirme: Todos" (sin pantalla de solicitud). Reintentar tras renombrar puede duplicar. Salir sin internet no avisa a los demás. Renombrar/portada es diálogo. Sin probar en teléfono ni con relays reales |
| Llamadas de voz 1:1 (NIP-AC: kinds 25050-25055 en gift wrap efímero 21059, WebRTC `stream-webrtc-android` 1.3.10): botón en chat de amigo, Te están llamando (pantalla completa, Responder con mensaje), En llamada (cronómetro, calidad, Silenciar, Altavoz, Música), Ajustes de llamadas (Recibir llamadas apagado, Quién puede llamarte, TURN, Ocultar mi IP, Probar conexión), avisos CallStyle, llamada perdida, tarjetas de registro solo locales | `K/calls/`, `K/ui/screens/calls/`, `GiftWrap` (`wrapEphemeral`), manifiesto (`CallService` phoneCall\|microphone, receptores) | `llamadas-voz-encargo.md`, `llamadas-boceto.png` 3-5, 7, 8 | 20 pruebas pasan + todas las anteriores (2026-12-04). Caducidad 60 s (el borrador dice 20). Sin selector Bluetooth (el sistema elige). "Música" solo vuelve atrás sin colgar. Sin fila para el permiso de pantalla completa de Android 14 (sin él es aviso normal). En Android 15 el servicio no arranca al encender el teléfono, sino al abrir Dezzy. Sin probar con dos teléfonos ni con Amethyst/Noscall |
| Videollamadas 1:1: botón de video en el chat, contestar con video o solo voz, encender/apagar cámara a media llamada (renegociación 25055, gana pubkey mayor), pantalla de video (remoto a pantalla completa, "Tú" arrastrable que se intercambia, isla de controles que se oculta, chip de canción), voltear cámara, cámara en pausa en segundo plano, imagen en imagen (solo durante videollamada), tarjetas "Videollamada" | `K/calls/` (+`CallPip.kt`), `K/ui/screens/calls/CallVideoLayout.kt`, `MainActivity` (`onUserLeaveHint`), manifiesto (tipo camera, PiP) | `llamadas-video-encargo.md`, `llamadas-boceto.png` 6 | 10 pruebas pasan + todas las anteriores (2026-12-04). Isla translúcida, no vidrio real (`FrostedChromeGlass` necesita el fondo de la app). "Llamar" desde llamada perdida de video llama solo con voz. Si el otro enciende video a media llamada, el altavoz no se activa solo. Cabecera del chat puede quedar apretada. EGL no se libera al colgar (se reutiliza). Sin probar con dos teléfonos ni cámara real, ni PiP |
| Escuchar juntos en la llamada (voz y video): DataChannel WebRTC `dezzy-juntos` P2P sin servidor, invitación Aceptar/Ahora no, anfitrión controla (gana pubkey mayor), invitado pide play/pausa/siguiente, corrige desfase >1,5 s, música baja con el "duck" temporal del DJ (20%, no se guarda), aviso de audífonos, invitado recupera su cola al colgar, tarjeta "· escucharon juntos" | `K/calls/{CallJuntos,CallJuntosPlayback}.kt`, `K/ui/screens/calls/CallJuntosUi.kt`, `WebRtcSession`, `CallManager`, pantallas de llamada | `llamadas-juntos-encargo.md`, `llamadas-boceto.png` 5-6 | 18 pruebas pasan + todas las anteriores (2026-12-04). Solo entre usuarios de Dezzy. La oferta ahora lleva sección de datos: probar que Amethyst/Noscall sigan conectando voz. Canciones locales no se comparten. Saltar desde el aviso del invitado no pide "siguiente". Pantalla de voz no se desplaza (teléfonos bajos). Sin probar con dos teléfonos |

"Escuchando ahora" es un solo ajuste `shareListening`, apagado por defecto, público en Nostr, imposible en cuenta privada.


## En curso
- Grupos y llamadas: investigación en `design/llamadas-chats-investigacion.md`. Decisiones del usuario (2026-12-04): grupos con **NIP-17** (un gift wrap por miembro, hasta ~25), MLS/Marmot después solo si hace falta; **acepta** `io.getstream:stream-webrtc-android` (~10 MB/ABI); TURN **configurable** en ajustes (solo STUN público por defecto, sin servidor propio); "Recibir llamadas" = interruptor **apagado por defecto** con servicio en primer plano y conexión persistente a relays. Señalización: NIP-AC (PR nostr-protocol/nips#2301, Amethyst) — leer el texto del PR antes de programar. Bocetos `design/llamadas-boceto.png` (8 pantallas, `llamadas-hacer.py`) APROBADOS (2026-12-04), incluidos los extras "Escuchar juntos en la llamada" y "Probar conexión". Orden: 1) grupos HECHO, 2) llamadas de voz 1:1 HECHO, 3) video HECHO, 4) escuchar juntos en la llamada HECHO. Todo el plan de llamadas 1:1 está programado; faltan llamadas de grupo (no pedidas aún) y reacciones en grupos.

## Pendiente
### Videos (traído de Flow, GPL-3.0)
- Plan en `design/videos-plan.md` (2026-12-04): la 4.ª pestaña (Ajustes) pasa a ser Videos; Ajustes sigue en el menú del perfil. Ícono elegido: 1 "Pantalla con play". Encargo 02 = migración grande por bloques A-F (pestaña, base, datos, reproductor, interfaz, créditos) en `design/encargos/02-videos-pestana-e-inventario.md`, sin lanzar.
- Pendiente (después del 02): encargo 03 `design/encargos/03-ver-en-videos.md`. Fila "Ver en Videos" encima de "Full video" en la hoja del reproductor; abre el video de la canción en la pestaña Videos (reproductor de Flow). "Full video" pasa a llamarse "Cambiar pantalla a horizontal". Shorts = los de Flow tal cual (estilo TikTok con perfiles); Compartir y Ver video no se tocan.
- Pendiente (después del 03): encargo 04 `design/encargos/04-videos-y-musica-conectados.md`, las 5 conexiones aprobadas 2026-12-04: me gusta compartido (solo videos musicales), artista ↔ canal, buscador con sección Videos, videos descargados en la Biblioteca, traer de la cuenta de YouTube ya iniciada en Dezzy (solo lectura): suscripciones, playlists de videos, me gusta, ver más tarde e historial (opcional).
- Pendiente (después del 02): encargo 05 `design/encargos/05-videos-menu-lateral-y-logo.md`. Elegido 2026-12-05 el **menú lateral** (opción B del boceto `design/videos-nav-boceto.png`): Inicio, Shorts, Suscripciones, tus canales, Biblioteca y Ajustes de Videos. Logo y nombre de Flow en la cabecera → los de Dezzy; los créditos a Flow y a Mochy se quedan. Sin cambiar esquemas de base de datos.

### Integrar de otros proyectos (ideas aprobadas 2026-12-04, después de Flow)
Antes de cada una: bajar su código, contar líneas, confirmar licencia exacta y boceto.
1. Podcasts (AntennaPod, GPL-3): RSS, descargas, capítulos, velocidad.
2. Radio en vivo (RadioDroid, GPL-3; radio-browser.info).
3. Servidor propio (Tempo, GPL-3): Navidrome/Subsonic/Jellyfin, **configurable** en ajustes con dirección propia, incluida IP local de casa (p. ej. `http://192.168.x.x:4533`).
4. SoundCloud y Bandcamp para escuchar directo (NewPipeExtractor, ya está en Dezzy).
5. Audiolibros con marcadores (Voice, GPL-3).
6. Visualizador estilo Milkdrop a pantalla completa (projectM, LGPL-2.1).
7. Mejor música local: gapless, carpetas, ReplayGain (Gramophone, GPL-3).
8. Autoetiquetar archivos locales por huella (AcoustID/Chromaprint).
9. Afinador, tono, BPM y acordes (TarsosDSP, GPL-3).
10. Karaoke: quitar la voz en el teléfono (Demucs, MIT); opcional y descargable aparte por su peso.
11. Recortar canción para tono/alarma (Ringdroid, Apache-2.0).
12. App de reloj Wear OS (Horologist, Apache-2.0).
13. Estaciones por receta de ListenBrainz Radio (Troi, GPL-3).
14. Despertador con tu playlist o el DJ (Fossify Clock, GPL-3).
15. Setlist del último concierto del artista (API de setlist.fm, cada usuario pone su propia clave).

### DJ
- Tarjeta del DJ en Inicio ("aura del DJ", `dj-inicio-boceto.png`, `dj-inicio-encargo.md`): HECHA 2026-12-04, compila, 8 pruebas `DjHomeTest`. "DJ Dezzy" por defecto. Sin probar en teléfono; sin subir a GitHub. Diferencias: sin desenfoque en reposo→hablando (solo fundido), guion en tandas de 12 palabras, compacta sin boca animada, primer uso = sin clave y sin "usar sin clave".
- "Tu propio DJ" (`dj-personaje-boceto.png` 1-7, decisiones en `dj-personaje-decisiones.md`): aprobado, SOLO subir imágenes + guía con prompts para copiar; sin IA dentro de la app.

### Tienda de módulos propia (`dezzy-drop-modules`, abierta a forks)
Ideas aprobadas 2026-12-04. Vive en GitHub (catálogo JSON + Releases + página en GitHub Pages; altas por pull request = moderación); Discord solo comunidad. Módulos "de datos" (sin código) para todos; los de código (APK) solo revisados a mano.
Tipos: personajes del DJ, personalidades del DJ, voces del DJ, estilos de reproductor, estilos de interfaz completos (Retro 2000, Neón nocturno, Papel, Glass), aparatos de la Máquina del tiempo, tarjetas para compartir, visualizadores, ecualizador, sonidos de interfaz.
Extras: destacado de la semana, "probar 30 s", combos (p. ej. Modo Noche), insignia de creador en el perfil. Todo gratis. Primero revisar qué tipos soporta ya la app; necesita boceto.

### Red social
- Rehacer interfaz social y ajustes sociales con `estilo-dezzy.md` (el usuario dijo que los botones son genéricos y los ajustes están mal). Bocetos primero.
- Parte 3: muro, publicar, comentarios, "escuchando ahora" (NIP-38), actividad. Bocetos `social2-boceto.png` 3-5 y 8.
- Notas de voz en el chat. Clips (falta decidir dónde se guardan los videos).
- Red social en Inicio (opción B, círculos): hecho 2026-12-04, compila, 11 pruebas `SocialHomeTest`. Límites: solo en estilos compactos (no en MOCHYY), "Escuchar con" solo invita si ya estás en una sala, línea compacta sin "último que escuchó". Sin probar en teléfono.
- Chats: buscador (boceto `social2` 1).

### Bocetos ya hechos sin programar
- `generos-boceto.png` 1-3: mosaico de géneros con arte propio en Buscar y página de un género. No existe en el código.
- `generos-boceto.png` 4-8: clips (deslizar, comentar, crear con pedazo de canción, publicar, "Tú decides"). Falta decidir dónde se guardan los videos.
- Ya programados: `reconocer`, `social`, `perfil`, `cuentas`, `social2` 1-5 y 8, `radar` (banner y radar de Connect), `vincular`, `escuchar-juntos`, `dj-boceto-2`.

### Traer de OpenTune (`C:\Users\dezzy\antigravity\OpenTune\app\src\main\kotlin\com\dezzy\music`)
Necesitan boceto antes de programar. Orden recomendado:
1. ~~Máquina del tiempo~~ HECHA 2026-12-04: `K/timemachine/`, `K/ui/screens/timemachine/`, boceto `maquina-tiempo-boceto.png`, encargo `maquina-tiempo-encargo.md`, 14 pruebas. Tu historia + Éxitos del año, aparatos/portal, tarjeta Hace un año (solo estilos compactos), compartir (amigo/muro mandan enlace de imagen, no imagen nativa). Sin probar en teléfono.
2. ~~Song DNA~~ HECHO 2026-12-04 como "ADN de la canción" (boceto `song-dna3-boceto.png`, encargo `song-dna3-encargo.md`, `K/songdna/`, `K/ui/screens/songdna/`, 18 pruebas). Ficha + historia en tarjetas + mezcla con hélice 3D. Sin probar en teléfono. Máquina del tiempo v3 HECHA 2026-12-04 (`maquina-tiempo3-encargo.md`, 22 pruebas). Navbar inteligente (`NavCollapse.kt`) hecha, compila, sin probar. Todo subido a `dezzy-music/dezzy-drop` (commit 74f9df8c).
3. Experiencias, mosaico (`ui/screens/ExperiencesScreen.kt`) y ruleta en Inicio (`ui/screens/HomeMusicRoulette.kt`)
4. Mapa musical, rankings y estadísticas por canción (`ui/screens/musicmap/`)
5. Créditos de la canción (`utils/SongCreditsResolver.kt`) y género automático (`utils/GenreClassifier.kt`)
6. Tarjeta para compartir en video (`utils/CanvasCardVideoComposer.kt`)
7. Pantalla siempre encendida (`ui/screens/AlwaysOnDisplayScreen.kt`) y fondo de Pinterest (`utils/PinterestWallpaper.kt`)
8. Descarga sin pérdida FLAC (`lossless/`) — revisar fuente y licencias antes
9. Descargador universal y chat IA — preguntar al usuario antes (riesgo legal y de servicios de terceros)

Ya los tiene Dezzy (no traer): crossfade, temporizador, widgets, letras y traducción, ecualizador, listas automáticas, DJ, Escuchar juntos, Android Auto, TV, respaldos en la nube, módulos, Connect.

### Sin probar en el teléfono
Todo lo de esta lista desde la última instalación (APK universal release, 2026-12-03). La firma es la de prueba de esta PC.
