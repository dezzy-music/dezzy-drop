# Encargo para `escritor`: videollamadas 1:1 de Dezzy (sobre las llamadas de voz ya hechas)

Boceto aprobado: `design/llamadas-boceto.png` pantalla 6 (videollamada: isla de controles de vidrio, vista propia "Tú", chip de la canción compartida) y el botón de video de la pantalla 3; medidas en `design/llamadas-hacer.py`. La app se llama **Dezzy** en la interfaz.
Base existente (léela antes de tocar nada): `K/calls/{CallSignal,CallStateMachine,IceBuffer,CallSettings,WebRtcSession,CallManager,CallService,CallNotifications}.kt`, `K/ui/screens/calls/{CallScreen,CallSettingsScreen}.kt`, prueba `app/src/test/.../calls/CallTest.kt`, encargo anterior `design/llamadas-voz-encargo.md`. K = `app/src/main/kotlin/com/mochyy/mochymusic`.
Reglas de siempre: sin Gradle ni git de escritura; sin dependencias nuevas (`stream-webrtc-android` ya trae cámara y `SurfaceViewRenderer`); sin tocar Room, versión, firma, app ID, CI, `values-*` existentes salvo los `calls_strings.xml` nuevos de la tanda anterior (mismas claves en inglés y `values-es`); nada de SDP, ICE, IPs ni llaves en logs; comprueba cada firma con Grep (y en el jar de `org.webrtc` si dudas: `~/.gradle/caches/modules-2/files-2.1/io.getstream/stream-webrtc-android/1.3.10/`). No rompas la voz, chat, grupos, muro, Cerca ni Clips. No toques `ui/screens/connect/*`, `setup/onboarding/*` ni `design/`. Cambios pequeños: extiende, no reescribas.

## Qué hacer
1. **Iniciar videollamada**: botón de video junto al teléfono en el chat 1:1 (mismas reglas: solo amigos, 48 dp, TalkBack "Videollamada con {nombre}"). Oferta 25050 con `call-type` = `"video"`. Pide `CAMERA` + `RECORD_AUDIO` justo antes, con explicación si lo niegan (si niega cámara, ofrece seguir solo con voz).
2. **Recibir videollamada**: pantalla 4 y aviso dicen "Videollamada"; Contestar con video / Contestar solo con voz (la respuesta 25051 sin pista de video).
3. **Cambiar a video en plena llamada** (botón Video de la pantalla 5) y apagar cámara: renegociación con **25055** (oferta nueva, mismo `call-id`); quien la recibe contesta con **25051** (ya debería estar; verifica). Choque de ofertas: gana la pubkey **más alta**; la otra hace `rollback` de su descripción local. Pide permiso de cámara antes.
4. **WebRTC**: `EglBase` compartido, `Camera2Enumerator` (o `Camera1` si Camera2 no está soportado), cámara frontal por defecto, captura 720p 30 fps (bajar a 480p si la calidad es mala), `VideoTrack` local + remoto, libera todo al colgar (cámara, renderers, `SurfaceTextureHelper`, EGL). Cambiar de cámara frontal/trasera. Si la app se va a segundo plano, pausa la cámara (envía negro o deshabilita la pista) y reanuda al volver; la voz sigue.
5. **Servicio**: añade el tipo `camera` al `CallService` solo mientras la cámara está encendida (`FOREGROUND_SERVICE_CAMERA` en el manifiesto; el tipo del servicio pasa a `phoneCall|microphone|camera`), con el mismo respaldo que ya hace para `microphone` si falla.
6. **Pantalla de videollamada** (boceto 6), dentro de la ruta de llamada existente:
   - Video remoto a pantalla completa (`SurfaceViewRenderer` en `AndroidView`, escalado para llenar); si el otro apaga su cámara, su avatar con anillos como en voz.
   - Vista propia "Tú" en esquina, redondeada, arrastrable a las 4 esquinas, espejada si es frontal; tocarla intercambia vistas grandes/pequeñas.
   - Isla de controles de vidrio abajo (usa el efecto de vidrio que ya exista en `ui/component/FrostedGlass.kt` si sirve; si no, superficie translúcida): Silenciar, Cámara on/off, Voltear cámara, Altavoz, Colgar. Se ocultan a los 4 s sin tocar y vuelven al tocar (sin animación si el sistema reduce movimiento).
   - Arriba: nombre, cronómetro, calidad; chip de la canción compartida si el otro tiene estado NIP-38 activo (como en la pantalla 4).
   - Altavoz encendido por defecto en video; proximidad desactivada en video.
   - Insets (barras del sistema y recorte de cámara), 12 sp, 48 dp, TalkBack, pantalla encendida.
7. **Imagen en imagen (PiP)**: si es fácil con la `MainActivity` actual (`supportsPictureInPicture`), al salir durante la videollamada entra en PiP mostrando el video remoto. Si choca con algo del reproductor o es arriesgado, no lo hagas y dilo.
8. **Registro**: tarjeta del chat "Videollamada · 3:05" / "Videollamada perdida".
9. **Probar conexión** no cambia.

## Pruebas (añádelas a `CallTest.kt` o `CallVideoTest.kt`)
Oferta con `call-type` video; respuesta nunca lleva `call-type`; 25055 mantiene `call-id` y se contesta con 25051; choque de renegociación (gana pubkey mayor, la menor hace rollback); 25055 de alguien que no está en la llamada se ignora; "contestar solo con voz" deja la llamada como voz; tarjeta de registro de video.

## Informe
Corto: archivos nuevos y cambiados, diferencias con el boceto, dudas y lo no verificado (sobre todo lo que solo se puede probar con dos teléfonos y cámara real).
