# Investigación: chats cifrados MLS (Marmot) y llamadas WebRTC sobre Nostr

Fecha: 2026-12-03. Lo marcado **(no verificado)** viene de mi conocimiento general o de fuentes secundarias; confirmar antes de implementar.
Estado de la app (del manifest): ya tiene `RECORD_AUDIO`, `CAMERA`, `FOREGROUND_SERVICE`, `..._MEDIA_PLAYBACK`, `..._DATA_SYNC`, `..._MICROPHONE`, `..._CONNECTED_DEVICE`, `WAKE_LOCK`. Faltaría `FOREGROUND_SERVICE_PHONE_CALL`/`_CAMERA` según el enfoque.

---

## A) Chats y grupos cifrados con MLS (Marmot)

### Estado
- Marmot es el sucesor de NIP-EE: MLS (RFC 9420) + Nostr (identidad y transporte) + Blossom (medios). El repo oficial ya habla de una versión "adoptada / lista para adopción" y trata los antiguos MIP como versión deprecada ([marmot-protocol/marmot](https://github.com/marmot-protocol/marmot)).
- Fuentes secundarias más antiguas decían MIP-00..04 en "Review", MIP-05 (push) en "Draft" y "no usar en producción" ([espejo del README](https://hn.jakechampion.name/reader/https://github.com/marmot-protocol/marmot), [Build with Marmot](https://whitenoise-web.vercel.app/build)). Hay que releer el repo oficial: el estado cambió.
- Auditorías de Least Authority: revisión del protocolo (nov 2025) y auditoría final de MDK (mar 2026) ([informe](https://leastauthority.com/white-noise-marmot-protocol-review-summary-report/), [PDF MDK](https://leastauthority.com/wp-content/uploads/2026/03/Least-Authority-White-Noise-MDK-Final-Audit-Report.pdf)).

### Kinds de Nostr ([transports/nostr.md](https://raw.githubusercontent.com/marmot-protocol/marmot/master/transports/nostr.md))
- Mensajes de grupo: **kind 445**, firmados con llave efímera nueva por evento, un mensaje MLS cifrado cada uno.
- KeyPackage: **kind 30443** (direccionable), contenido base64 de `MLSMessage`. Se publican en los relays de escritura del NIP-65 (kind 10002). El kind 10051 antiguo ya no se usa.
- Welcome: rumor **kind 444** dentro de seal kind 13 y gift wrap kind 1059 (igual que NIP-17), enviado a los relays de entrada (kind 10050).
- Tamaño de grupo: sin tope fijo; un Welcome cabe hasta ~81 miembros sin el formato NIP-44 extendido (~56 con relays de 64 KiB) y ~1.900 con el extendido. Se piden relays que acepten eventos >= 2 MiB.

### Librerías y licencias
- **MDK** (Marmot Development Kit), Rust, licencia **MIT**, sobre OpenMLS ([marmot-protocol/mdk](https://github.com/marmot-protocol/mdk)). Incluye bindings UniFFI **MarmotKit para Kotlin (Android) y Swift**, más ABI en C. Su CI solo compila arm64-v8a para Android; el empaquetado Android completo no corre en cada PR. Versión ~0.20 (sigue en 0.x, la API cambia).
- OpenMLS: Rust, licencia MIT (**no verificado en esta sesión**).
- `marmot-ts`: biblioteca TypeScript en fase temprana ([docs](https://marmot-protocol.github.io/marmot-ts/guide/architecture.html)). No sirve en Android nativo.

### White Noise
- Tiene app Android propia: [whitenoise-android](https://github.com/marmot-protocol/whitenoise-android), Kotlin + Jetpack Compose, "capa de pantalla mínima" sobre MarmotKit (descarga el artefacto con checksum). Licencia **AGPL-3.0** (la app, no MDK). Distribuida por Zapstore y Play; mínimo Android 11 ([FAQ](https://whitenoise-web.vercel.app/llms-full.txt)). La app antigua Flutter está archivada.
- Misma llave Nostr: Marmot usa la pubkey Nostr como identidad MLS, así que **sí es compatible** usar la misma llave (la firma de credencial MLS usa esa identidad). Detalles de manejo de nsec/Amber no confirmados en la web.
- Interoperabilidad: si implementamos Marmot con MDK, los chats serían compatibles con White Noise.

### Tamaño de una librería nativa Rust (estimación, no verificado)
- Un `.so` UniFFI con OpenMLS + crypto + nostr suele pesar ~3-8 MB por ABI tras strip/LTO; arm64-v8a solo ~4-6 MB. En un APK universal (4 ABIs) serían ~15-25 MB extra; con splits por ABI o solo arm64 el coste real es ese ~4-6 MB. Medir con `MarmotKit` real antes de decidir.
- Soporte de 32 bits (armeabi-v7a) pendiente: el CI oficial prueba solo arm64.

### Qué ganaríamos frente a NIP-17
- NIP-17/59 cifra cada mensaje con la llave de largo plazo (ECDH): **no hay secreto hacia adelante ni seguridad post-compromiso**; si roban la nsec se descifra todo el historial capturado en relays.
- MLS rota llaves por época: forward secrecy y post-compromise security, y altas/bajas de miembros con control criptográfico. Escala a grupos grandes con coste O(log n) en vez de n envíos.
- Contras: complejidad, estado por grupo que no debe perderse (sin respaldo del estado se pierde el chat), multi-dispositivo complejo, dependencia nativa, spec aún joven.

### Alternativa simple para grupos pequeños
- NIP-17 con varios destinatarios: un gift wrap por miembro (n envíos), cada uno de ellos con sus relays 10050. Funciona bien hasta ~10-30 miembros; el coste crece lineal. Sin forward secrecy. Agregar/quitar miembro = solo cambiar la lista (quien sale sigue pudiendo leer lo que ya recibió). Es lo que haría falta para un MVP sin dependencias nuevas. NIP-17 define "chat rooms" por conjunto de `p` tags.

---

## B) Llamadas 1:1 de voz y video

### Señalización por Nostr
- **No hay NIP oficial fusionado.** Propuesta activa: **NIP-AC "P2P Voice and Video calls over WebRTC"**, PR abierto [#2301](https://github.com/nostr-protocol/nips/pull/2301) (Vitor Pamplona, Amethyst, abr 2026). Hay otro PR abierto, [#2461](https://github.com/nostr-protocol/nips/pull/2461)-"WebRTC signaling for p2p connections" (no revisado a fondo). No es compatible con el borrador NIP-100 anterior.
- Detalles verificados: cifrado NIP-44 con gift wrap; el candidato ICE es el **kind 25052**; las señales de llamada pasaron a **"Ephemeral Gift Wraps" kind 21059** ([notas Amethyst v1.09.0](https://newreleases.io/project/github/vitorpamplona/amethyst/release/v1.09.0)). Offer/answer/hangup/reject: los kinds exactos **no verificados** (probable rango 25050-25054); leer el texto del NIP en el PR. Ventana de caducidad de ofertas en discusión (20 s inicial, se pide 30-60 s). Incluye grupos en malla.
- Amethyst ya lo implementa (llamadas, malla de grupo, PiP, ajustes de TURN, servicio en primer plano). Es la referencia a copiar. Pendiente: dónde publicar credenciales TURN, no definido en el NIP.
- Otras convenciones: kind 25050 efímero para señalización de datos P2P en hashtree/iris ([tipos](https://docs.rs/hashtree-cli/0.2.6/src/hashtree_cli/webrtc/types.rs.html)) y borrador NIP-DC ([nostr4j](https://github-users.yhajoa.workers.dev/NostrGameEngine/nostr4j/blob/master/NIP-DC.md)); son para canales de datos, no llamadas. Para Dezzy conviene alinearse con NIP-AC/Amethyst en vez de inventar kinds.

### Librería WebRTC para Android sin Google
- **`io.getstream:stream-webrtc-android`**: Apache-2.0 (WebRTC base BSD), minSdk 21, ABIs arm64-v8a, armeabi-v7a, x86, x86_64, sin dependencias de Play Services mencionadas ([repo](https://github.com/GetStream/webrtc-android)). Versión ~1.3.9. Tamaño típico de libjingle_peerconnection_so: ~**8-12 MB por ABI** (**no verificado**; el repo no lo indica). Con splits ABI, +~9 MB en arm64.
- Alternativa: `io.github.webrtc-sdk:android` (LiveKit, Apache-2.0) ([Maven Central](https://central.sonatype.com/artifact/io.github.webrtc-sdk/android)). Equivalentes; elegir la que se mantenga mejor. La oficial de Google (`org.webrtc:google-webrtc`) está abandonada.
- Ambas son compatibles con GPL-3.0 (Apache-2.0 y BSD se pueden incluir en GPLv3).

### STUN / TURN
- STUN público gratis: `stun.cloudflare.com:3478`, `stun.l.google.com:19302` (Google lo ofrece sin cuenta). Valen para descubrir IP pública, pero no hacen relé.
- Sin TURN fallan una parte de las llamadas (orden de 10-20 % con NAT simétrico o redes móviles CGNAT; cifra de referencia general, no medida aquí).
- Opciones TURN: coturn propio en un VPS barato (UDP 3478 + TLS 443), o servicio gestionado: Cloudflare TURN cobra $0,05/GB saliente, con UDP/TCP/TLS en 3478/443/80 ([docs](https://developers.cloudflare.com/realtime/turn/index.md)). Una llamada de voz Opus usa ~30-50 kbps, ~15-25 MB por hora; el video, ~0,3-1 GB por hora. Credenciales: efímeras por usuario (REST API / HMAC).
- **Hugging Face Space no sirve para TURN fiable**: los Spaces solo exponen HTTP/WebSocket (puerto 7860); no hay documentación oficial que permita UDP entrante. Hay Spaces comunitarios de coturn en 7860 y uno "portmap" que lo tunela fuera, lo que sugiere que UDP directo no llega ([ejemplo](https://huggingface.co/spaces/privateone/coturn/blob/main/turnserver.conf), [portmap](https://huggingface.co/spaces/privateone/portmap/blob/main/init.sh)). TURN sobre TCP/TLS por HTTP no es compatible porque el Space no hace passthrough TCP arbitrario. Conclusión: el Space sirve para señalización/relay Nostr propio, no para medios.
- Opción sin servidor propio: dejar que cada usuario configure su TURN (como Amethyst) y traer una lista por defecto de servicios con crédito gratis.

### Cómo lo hace Signal
- **RingRTC** (Rust sobre WebRTC) usa servidores TURN propios de Signal y un servicio de llamadas; licencia **AGPL-3.0 solo** ([repo](https://github.com/signalapp/ringrtc)). AGPL-3.0 y GPL-3.0 son combinables legalmente (la sección 13 de ambas lo permite) y el resultado se distribuye bajo AGPL; para una app Android GPL-3.0 sería forzar AGPL. Prácticamente no merece la pena: está acoplado a la infraestructura y señalización de Signal, no hay AAR en Maven. Mejor usar stream-webrtc + señalización Nostr.

### Llamada entrante sin FCM
- Con la sincronización cada 15 min (WorkManager) no se llega a tiempo: una oferta caduca en 20-60 s.
- Opciones:
  1. **Servicio en primer plano con conexión persistente a los relays** (notificación fija; como Amethyst/0xchat/Pokey). Fiable, consume algo de batería; en Android 14 requiere tipo `dataSync` (límite de 6 h/día en 15) o `remoteMessaging`/`specialUse` según justificación **(no verificado)**. Es la vía realista en sabor Foss.
  2. **UnifiedPush** (ntfy/gotify): el relay o un servidor propio manda push al llamar. Requiere un servidor push que vea la señal (puede enviar un aviso sin contenido). Buena batería, pero es un componente más y depende de que el usuario tenga distribuidor.
  3. Sabor Play: FCM con push de alta prioridad (sí requeriría un servidor que te mande el push; fuera de la filosofía Foss).
- Dezzy ya tiene un servicio con `FOREGROUND_SERVICE_CONNECTED_DEVICE`/`DATA_SYNC`: se puede reusar para escuchar eventos kind 21059 dirigidos a mí con filtro `since: ahora`.

### Permisos Android (general, **no verificado** versión por versión)
- `RECORD_AUDIO`, `CAMERA` (en tiempo de ejecución), `MODIFY_AUDIO_SETTINGS`, `BLUETOOTH_CONNECT` (auriculares, API 31+), `POST_NOTIFICATIONS` (API 33+), `USE_FULL_SCREEN_INTENT` (pantalla de llamada con bloqueo; en API 34 requiere concesión para apps que no son de llamadas/alarma, pero llamadas sí cuenta).
- Android 14: durante la llamada, servicio en primer plano con tipos `phoneCall` (+`FOREGROUND_SERVICE_PHONE_CALL`, exige ser app de llamadas con `ConnectionService`/`MANAGE_OWN_CALLS`) o, más simple, `microphone` y `camera` (`FOREGROUND_SERVICE_MICROPHONE`/`_CAMERA`). Lo último evita la integración Telecom.
- Notificación: `Notification.CallStyle` (API 31+) con acciones Aceptar/Rechazar y full-screen intent. Para integrarse con el sistema (Bluetooth del coche, pantalla de bloqueo) se usa `TelecomManager` con `PhoneAccount` autogestionado; opcional en una v1. Alternativa para API 24-30: notificación normal de máxima prioridad.

---

## C) Recomendación por fases

1. **Fase 0 (sin dependencias)**: grupos pequeños con NIP-17 multi-destinatario (máx ~20-30). Reusa todo lo existente. Riesgo bajo.
2. **Fase 1: llamadas de voz 1:1** con stream-webrtc + señalización estilo NIP-AC (NIP-44 en gift wrap efímero 21059), STUN público y TURN configurable. Servicio en primer plano ya existente para escuchar, notificación CallStyle, UI de llamada. Prueba temprana: medir tasa de éxito sin TURN.
3. **Fase 2: video** (misma conexión, añade cámara y permisos) y ajustes de TURN por usuario.
4. **Fase 3: MLS/Marmot** solo si se quiere seguridad fuerte o interoperar con White Noise: integrar MarmotKit (mantener revisión de la spec aún joven, 0.x), copia de seguridad del estado de grupo, probar 32 bits.
5. Después: llamadas de grupo en malla (hasta 4-6 personas), UnifiedPush como opción.

### Riesgos
- Spec NIP-AC aún abierta: kinds y ventanas pueden cambiar; seguir Amethyst para no quedar aislados.
- Sin TURN, 10-20 % de llamadas fallan; con TURN hay coste y operación.
- Servicio permanente: batería, límites de Android 14/15 sobre tipos y duración de servicios en primer plano, y que el fabricante lo mate.
- Marmot: dependencia nativa pesada, estado de grupo no recuperable si se pierde, API 0.x.
- Tamaño de APK: WebRTC ~+9-12 MB por ABI, MLS ~+4-6 MB por ABI (estimaciones).
- Licencias: stream-webrtc (Apache-2.0), MDK (MIT) y OpenMLS son compatibles con GPL-3.0; RingRTC y whitenoise-android (AGPL) no conviene mezclar.

### Qué decide el usuario
1. ¿Aceptar librería WebRTC (~+10 MB por ABI) y limitar a arm64 o dividir APKs?
2. ¿Quién paga/monta el TURN: coturn en un VPS, Cloudflare TURN, o solo configurable por el usuario? (El HF Space no vale para esto.)
3. ¿Aceptar un servicio en primer plano permanente con notificación fija para recibir llamadas, o llamadas solo con la app abierta/UnifiedPush?
4. ¿Grupos simples con NIP-17 ahora, o esperar a MLS/Marmot (compatibilidad con White Noise)?
5. ¿Integración Telecom/ConnectionService o notificación CallStyle básica?
