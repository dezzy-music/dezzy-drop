# Encargo para `escritor`: llamadas de voz 1:1 de Dezzy (NIP-AC sobre WebRTC)

Boceto aprobado: `design/llamadas-boceto.png` pantallas 3 (llamar desde el chat), 4 (te están llamando), 5 (en llamada), 7 (ajustes de llamadas) y 8 (avisos); medidas en `design/llamadas-hacer.py`. La app se llama **Dezzy** en la interfaz. **Solo voz 1:1** en esta tanda: el botón de video, la pantalla 6, llamadas de grupo y "Escuchar juntos en la llamada" vienen después (deja el botón de video oculto y el interruptor de escuchar juntos fuera por ahora).
K = `app/src/main/kotlin/com/mochyy/mochymusic`. Reglas de siempre: sin Gradle ni git de escritura; sin tocar esquema de Room, versión, firma, app ID, CI, `values-*` existentes (crea `res/values/calls_strings.xml` y `res/values-es/calls_strings.xml`, mismas claves, español neutro de México con "tú"); nada de llaves, SDP, candidatos ICE ni IPs en logs; comprueba cada firma con Grep antes de usarla. No rompas chat 1:1, grupos, muro, Cerca ni Clips. No toques `ui/screens/connect/*`, `setup/onboarding/*` ni `design/`.

## Dependencia (aprobada por el usuario)
- Añade `io.getstream:stream-webrtc-android:1.3.10` a `gradle/libs.versions.toml` y a `app/build.gradle.kts` (solo la línea de dependencia; nada más en ese archivo). Si ProGuard lo pide, añade `-keep class org.webrtc.** { *; }` en `app/proguard-rules.pro`.

## Protocolo NIP-AC (borrador, PR nostr-protocol/nips#2301, como Amethyst y Noscall)
- Eventos internos firmados con tu llave: 25050 oferta (SDP), 25051 respuesta (SDP), 25052 candidato ICE (content = JSON `{"candidate","sdpMid","sdpMLineIndex"}`), 25053 colgar, 25054 rechazar (content `"busy"` = ocupado), 25055 renegociar (no hace falta en esta tanda, pero acepta y contesta con 25051 si llega).
- Etiquetas en todos: `p` (destinatario), `call-id` (UUID, igual en toda la llamada), `alt` ("WebRTC call offer", "WebRTC call answer", "WebRTC ICE candidate", "WebRTC call hangup", "WebRTC call rejection"). `call-type` = `"voice"` solo en la oferta.
- Envoltura: el evento firmado va **directo** dentro de un **kind 21059** (sin seal kind 13), cifrado NIP-44 con llave desechable, etiqueta `p` del destinatario, sin `expiration`. Añade `wrapEphemeral/unwrapEphemeral` a `K/p2p/nostr/GiftWrap.kt` sin cambiar lo existente (1059 sigue igual); verifica la firma del evento interno al abrir.
- Al contestar o rechazar, manda además una copia a **tu propia** pubkey (otros dispositivos dejan de sonar: "Contestada en otro dispositivo"). Las copias propias solo cuentan mientras suena y si el `call-id` coincide; ignora tus propios ICE y colgar.
- Descarta eventos con `created_at` de más de **60 s** (el borrador dice 20, pero en el PR piden 60 por relojes desfasados; usa una constante). Deduplica por id de evento.
- Si llega una oferta mientras ya estás en llamada: responde 25054 `"busy"` y sigue en la tuya.
- Sonar 60 s máximo en ambos lados; luego "Sin respuesta" / llamada perdida.
- ICE: trickle, un 25052 por candidato. Dos búferes: uno global por pubkey para candidatos que llegan antes de crear la PeerConnection (mientras suena), y uno por sesión para los que llegan antes de `setRemoteDescription`; vacíalos después. Unified Plan.
- Estados: Inactiva, Llamando, Entrante, Conectando, Conectada, Terminada (vuelve a Inactiva a los ~2 s).
- Publicar en los relays del destinatario (los mismos que usa el chat NIP-17; busca cómo los resuelve `SocialRepository`) más los tuyos. Escuchar con `RelayPool.stream` filtrando kind 21059 con `#p` = tu pubkey.

## Reglas de Dezzy
- Solo suenan llamadas de **amigos** (seguimiento mutuo) y nunca de bloqueados; las demás se ignoran en silencio. Ajuste "Quién puede llamarte": Solo amigos (por defecto) / Nadie.
- **"Recibir llamadas"** = interruptor **apagado por defecto**. Encendido: servicio en primer plano (`foregroundServiceType="phoneCall"`, aviso persistente discreto "Dezzy puede recibir llamadas") que mantiene la suscripción a relays; se reinicia tras reiniciar el teléfono solo si estaba encendido. Apagado: solo suena si la app está abierta. Explica esto en el ajuste.
- STUN público por defecto (`stun:stun.l.google.com:19302`, `stun:stun.cloudflare.com:3478`). TURN **configurable**: lista en ajustes (url, usuario, contraseña), la contraseña guardada con `SecretVault`, nunca en logs. Sin servidor propio.
- **"Ocultar mi IP"**: solo activable si hay al menos un TURN; usa `IceTransportsType.RELAY`. Explica que sin TURN no se puede.
- **"Probar conexión"**: junta candidatos sin llamar a nadie y dice en palabras simples qué encontró (directa / a través de STUN / a través de TURN / no hay conexión) en ≤10 s.
- Durante la llamada, pausa la música de Dezzy y la reanuda al colgar si estaba sonando (mira `MusicDuck` en `ui/screens/clips/ClipsScreen.kt` como ejemplo; no lo muevas).
- Audio: `AudioManager.MODE_IN_COMMUNICATION`, foco de audio, altavoz/auricular, Silenciar; vuelve a `MODE_NORMAL` al colgar. Pide `RECORD_AUDIO` justo al llamar o contestar, con explicación si lo niegan.
- Registro de llamadas: tarjetas en el chat 1:1 (boceto 3: "Llamada de voz · 4:12", "Llamada perdida") guardadas **solo en local** como mensajes de sistema en `ChatStore` (no se envían; no hay estándar todavía).

## Android
- Permisos nuevos en el manifiesto: `FOREGROUND_SERVICE_PHONE_CALL`, `USE_FULL_SCREEN_INTENT`, `MODIFY_AUDIO_SETTINGS`, `BLUETOOTH_CONNECT` (si haces Bluetooth; si no, déjalo para después y dilo), `RECEIVE_BOOT_COMPLETED` si no existe. Busca antes cuáles ya están.
- Servicio de llamada en primer plano (`phoneCall`) mientras hay llamada activa, con aviso `NotificationCompat.CallStyle` (entrante: Contestar/Rechazar; en llamada: Colgar) e intent de pantalla completa para la pantalla 4 con el teléfono bloqueado. Android 14+: si no hay permiso de pantalla completa, solo aviso con prioridad alta. Canal de avisos nuevo "Llamadas" con tono del sistema y vibración.
- Aviso de llamada perdida con "Llamar" y "Mensaje" (boceto 8).
- minSdk 24: protege con `Build.VERSION` lo que haga falta.

## Pantallas
1. **Chat 1:1** (boceto 3): botón teléfono en la cabecera (48 dp, TalkBack "Llamar a {nombre}"); solo si es amigo.
2. **Te están llamando** (boceto 4): anillos que laten (sin animación si el sistema reduce movimiento), avatar, nombre, chip "Escuchando …" si comparte NIP-38, Rechazar / Contestar / "Responder con mensaje" (manda un chat 1:1 corto elegido de 3 opciones y rechaza).
3. **En llamada** (boceto 5): avatar con anillos, nombre, cronómetro, calidad de conexión (buena/regular/mala desde estadísticas de WebRTC), Silenciar, Altavoz, Música (abre el reproductor mínimo sin colgar), Colgar. Funciona desde la pantalla de llamando hasta terminar.
4. **Ajustes de llamadas** (boceto 7): entrada desde los ajustes de la red social. Recibir llamadas, Quién puede llamarte, Servidores TURN (Agregar / quitar), Ocultar mi IP, Probar conexión.
- Rutas nuevas `call/{id}` y `social/settings/calls` (o la convención que usen las rutas sociales). Insets, 12 sp mínimo, 48 dp, TalkBack, pantalla encendida durante la llamada y sensor de proximidad (apaga pantalla con auricular).

## Organización sugerida
`K/calls/` con: `CallSignal.kt` (modelos y codec NIP-AC, puro y probable), `CallStateMachine.kt` (estados y transiciones, puro), `IceBuffer.kt`, `CallSettings.kt`, `WebRtcSession.kt` (envoltorio de PeerConnection), `CallManager.kt` (une señalización, máquina de estados y WebRTC), `CallService.kt`, `CallNotifications.kt`; pantallas en `K/ui/screens/calls/`.

## Pruebas (`app/src/test/.../calls/CallTest.kt`)
Construir/leer cada kind con sus etiquetas (`call-type` solo en oferta), codec de candidato ICE con comillas y barras escapadas, ida y vuelta de `wrapEphemeral` (kind 21059, sin seal, firma interna verificada, rechaza firma mala), descartar eventos viejos (>60 s), deduplicar, ocupado al recibir oferta en llamada, copia propia solo actúa mientras suena con `call-id` igual, ignorar no amigos y bloqueados, tiempo de espera de 60 s, búferes de ICE (antes de PeerConnection y antes de descripción remota), "Ocultar mi IP" sin TURN no se activa.

## Informe
Corto: archivos nuevos y cambiados, diferencias con el boceto, dudas y lo no verificado (sobre todo lo que solo se puede probar con dos teléfonos).
