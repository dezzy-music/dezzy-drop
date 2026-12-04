# Encargo para `escritor`: chat de Dezzy, extras (buscador y notas de voz)

Boceto: `design/social2-boceto.png` pantalla 1 (buscador arriba de Chats) y 2 (nota de voz: burbuja con ▶ y duración, botón de micrófono a la derecha del campo cuando está vacío). Medidas: `design/social2-hacer.py`. La app se llama **Dezzy** en la interfaz.
K = `app/src/main/kotlin/com/mochyy/mochymusic`. Reglas de siempre: sin Gradle ni git de escritura, sin tocar esquema de Room, versión, firma, app ID, `values-*` existentes (sí `social_strings.xml` en inglés y `values-es`), nada de llaves, audio ni textos en logs. Comprueba cada firma antes de usarla. No toques `ui/screens/connect/*`, `setup/onboarding/*`.

## Lo que ya existe
- Chat NIP-17: `K/social/ChatModels.kt` (`ChatCodec`, tipos texto/canción/invitación), `ChatRules.kt`, `ChatStore.kt`, `ChatNotifier.kt`, envío en `SocialRepository.kt`; pantallas `K/ui/screens/social/SocialChatsScreen.kt` y `SocialChatScreen.kt`.
- Subida a Blossom: `K/social/SocialMedia.kt` `upload(keys, bytes, mime)` (servidores gratis, firma kind 24242).
- `RECORD_AUDIO` ya está en el manifiesto.

## Qué hacer
1. **Buscador en Chats**: campo "Buscar amigos o mensajes" arriba. Filtra en memoria por nombre del contacto y por texto de mensajes (sin distinguir mayúsculas ni acentos). Resultados: chats que coinciden por nombre y, debajo, mensajes que coinciden (con un fragmento y la hora); tocar uno abre el chat. Amigos sin chat que coinciden también aparecen (abrir chat nuevo).
2. **Notas de voz** como mensaje NIP-17 **kind 15 (archivo)**, siguiendo NIP-17: el audio (AAC en `.m4a`, mono, ~32 kbps, máx. 2 min) se cifra en el teléfono con AES-GCM con llave y nonce aleatorios, se sube cifrado a Blossom con `SocialMedia.upload` (mime `application/octet-stream`), y el mensaje lleva `file-type` `audio/mp4`, `encryption-algorithm` `aes-gcm`, `decryption-key`, `decryption-nonce`, `x` (sha256 del cifrado) y una etiqueta propia con la duración. Al recibir: descargar, comprobar `x`, descifrar y guardar en `cacheDir/social/voice/`; reproducir con un `MediaPlayer`/ExoPlayer local que **no** toque la cola de música (pausar la música mientras suena y reanudarla después si estaba sonando, si es sencillo).
   - Grabar: mantener presionado el micrófono o tocar para empezar/parar (lo que sea más fiable); pedir el permiso de micrófono con explicación si falta; mostrar tiempo y botón cancelar. Si la subida falla: estado "no se envió, toca para reintentar" como los demás.
   - Burbuja: ▶/❚❚, barra de progreso y duración `0:12`. TalkBack: "Nota de voz de Nombre, 12 segundos, hora".
   - En la lista de chats el último mensaje dice "Nota de voz, 0:12".
3. Textos nuevos en ambos `social_strings.xml`, mismas claves. Mínimo 12 sp, toque 48 dp.
4. **Pruebas**: cifrar y descifrar el audio (y que con otra llave falle), construir y leer el kind 15 con sus etiquetas, búsqueda (acentos y mayúsculas).

## Informe
Corto: archivos nuevos y cambiados, diferencias con el boceto, dudas y lo no verificado.
