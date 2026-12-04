# Encargo para `escritor`: red social de Dezzy, parte 1

Bocetos aprobados (míralos una vez cada uno, no abras los HTML): `design/social-boceto.png` (pantallas 1-10), `design/perfil-boceto.png` (1-8) y `design/cuentas-boceto.png` (1-8). Medidas y colores: los `*-hacer.py` del mismo nombre.
En la interfaz la app se llama **Dezzy**, nunca Mochy. No toques ningún crédito a Mochy.
K = `app/src/main/kotlin/com/mochyy/mochymusic`. O = `C:\Users\dezzy\antigravity\OpenTune\app\src\main\kotlin\com\dezzy\music` (proyecto del mismo dueño, se puede copiar con su cabecera GPL tal cual, igual que ya se hizo en `K/p2p/crypto/CryptoUtils.kt` L2-3).
Sin Gradle y sin git de escritura (yo compilo). No cambies el esquema de Room, la versión, la firma, el app ID ni los `values-*` que ya existen (sí puedes crear archivos nuevos `res/values/social_strings.xml` y `res/values-es/social_strings.xml`). Comprueba cada firma antes de usarla; no inventes funciones. Nunca escribas llaves ni secretos en logs.

## Lo que ya existe (verificado)
- `K/p2p/crypto/`: `CryptoUtils` (sha256, hkdf, pbkdf2Sha512, toHex/hexToBytes), `Nip44` (conversationKey, encrypt, decrypt), `Secp256k1` (generatePrivateKey, xOnlyPublicKey, sign, verify).
- `K/p2p/nostr/NostrEvent.kt`: `NostrKeys(privateKey)`, `NostrEvent.sign(keys, kind, tags, content)`, `rumor(...)`, `NostrFilter`, `Kinds` (0, 1, 3, 5, 7, 13, 14, 1059, 10050, 30315).
- `K/p2p/nostr/RelayPool.kt`: `publish(event, relays): Int`, `query(filters, relays, timeoutMs): List<NostrEvent>`, `stream(filters, relays): Flow<NostrEvent>`, relés por defecto L51-58, `SEARCH_RELAY` (NIP-50).
- `K/utils/SecretVault.kt`: cifrado con Android Keystore. Léelo y úsalo para guardar la llave privada (o di por qué no sirve).
- Preferencias: `UsernameKey`, `ProfilePicUriKey` (PreferenceKeys.kt:263-264), DataStore `app.dataStore`.
- `K/ui/component/DeviceTilt.kt`: `rememberDeviceTilt(maxDegrees = 14f)` → `rotationX`/`rotationY` en grados; léelo solo en `graphicsLayer`.
- QR: zxing + CameraX ya están. Generar: `ConnectLinkScreen.kt` L82-84/L318. Escanear: `ConnectScanScreen.kt`, `ConnectQr.kt`. Reutilízalos.
- Video: ExoPlayer/Media3 ya está (ver `ui/screens/recap/RecapSnippetPlayer.kt` como ejemplo de AndroidView + ExoPlayer sin sonido en bucle).
- Navegación: `K/ui/screens/NavigationBuilder.kt` (ejemplo `connect` L573-595, `recognize` L599).
- OpenTune ya resolvió casi todo esto: `O/p2p/P2PIdentity.kt`, `P2PSocial.kt`, `P2PMessaging.kt` (solicitudes), `P2PModels.kt`, `nostr/GiftWrap.kt`, `crypto/Bech32.kt`, `crypto/Bip39.kt` y `OpenTune/app/src/main/assets/bip39_english.txt`. **Cópialos y adáptalos** en vez de reescribir. No traigas su Room (`P2PDatabase`) ni `SessionCrypto`: aquí la caché va en archivos JSON en `filesDir/social/` o DataStore, y la llave en SecretVault.

## Reglas de Nostr que tiene que cumplir
- Perfil = kind 0 (siempre público: nombre, @usuario, foto, portada, descripción, canción de perfil, y una etiqueta `["t","dezzy"]` como hace OpenTune). Campo `"dezzy_private": true` si la cuenta es privada.
- Amigos = seguirse mutuamente con kind 3. Cuenta pública: agregar = seguir y listo. Cuenta privada: agregar manda una **solicitud** cifrada (NIP-17/NIP-59 con GiftWrap, como `requestFollow`/`approveFollower`/`rejectFollower` de OpenTune); al aceptar, quien acepta lo añade a su kind 3. Rechazar no avisa a nadie. Cancelar una enviada la borra localmente y manda la cancelación.
- Publicaciones solo para amigos de cuentas privadas: en esta parte no se publica nada todavía, pero deja la función de cifrar para amigos lista si OpenTune la tiene (`storePrivatePost`), sin pantalla.
- Silenciadas y bloqueadas = lista NIP-51 kind 10000 (bloqueadas y silenciadas en entradas `p` **cifradas con NIP-44 para uno mismo** en el `content`, para que nadie vea a quién bloqueaste). Bloquear también quita de amigos y rechaza solicitudes y mensajes de esa persona.
- Reportar = NIP-56 kind 1984 con etiqueta `p` (y `e` si es una publicación) y el motivo (`spam`, `profanity`, `nudity`, `illegal`, `impersonation`, `other`). Oculta al momento para uno mismo.
- Borrar publicaciones = NIP-09 kind 5 con todas las `e` propias.
- Foto y video de portada: súbelos como hace OpenTune (`uploadPhoto`, `prepareBannerVideo`, servidores Blossom con kind 24242). Video de hasta 15 s y 30 MB, sin sonido, en bucle, difuminado abajo como en el boceto. Si subir falla, error claro y reintentar.

## Tanda 1 (este encargo): motor y pantallas de cuenta y perfil
1. `K/social/` (paquete nuevo): `SocialIdentity` (crear llave con 12 palabras NIP-06, recuperar con palabras o nsec, cerrar sesión borrando la llave; npub/nsec con Bech32), `SocialRepository` (@Singleton Hilt) con: mi perfil como `StateFlow`, `updateMyProfile`, `profile(pubkey)`, `searchUsers(q)`, amigos, `FollowState` (NONE, REQUESTED, FOLLOWING, FRIENDS), solicitudes recibidas y enviadas como `StateFlow`, aceptar/rechazar/cancelar, quitar de amigos, silenciar, bloquear, desbloquear, reportar, borrar publicaciones, y ajustes de privacidad (cuenta pública/privada, quién te puede escribir: todos o amigos, compartir lo que escucho, mostrar amigos, aparecer cerca). Todo en IO; nada bloquea la interfaz. Sin red: muestra lo de la caché y dilo.
2. Pantallas `social-boceto` 1-3 (Bienvenida, Tu llave con las 12 palabras y aviso de guardarlas, Recuperar) y `perfil-boceto` 1-5 y 8 (perfil público, privado, mi perfil, editar arriba y abajo, hoja para pasar a privada). Paquete `K/ui/screens/social/`, ViewModels Hilt. Rutas: `social/welcome`, `social/key`, `social/restore`, `social/me`, `social/edit`, `social/user/{pubkey}`.
3. Entrada: en `ProfileScreen` (ajustes, el perfil actual) un acceso "Tu red social" que lleva a `social/welcome` si no hay llave o a `social/me` si sí. El nombre y la foto locales (`UsernameKey`, `ProfilePicUriKey`) se usan para rellenar el primer perfil.

## Tanda 2 (te la paso después)
Tarjeta que se inclina y su reverso con QR (`perfil-boceto` 6-7, `social-boceto` 5), amigos y agregar (`social-boceto` 6, 8), privacidad (9), en Inicio (10), y todo `cuentas-boceto` (solicitudes, menú de perfil, bloquear, reportar, ajustes de la red, bloqueadas, notificaciones, borrar publicaciones).

## Textos y calidad
- Textos en `social_strings.xml` (inglés) y `values-es/social_strings.xml` (español neutro de México, "tú"). Dezzy, nunca Mochy.
- Texto mínimo 12 sp, toque 48 dp, insets, sin alturas fijas que corten texto, TalkBack (encabezados, botones con nombre, interruptores en un solo nodo). Fechas `dd/MMM/yyyy`, hora de 12 h.
- Las 12 palabras y el nsec: pantalla con `FLAG_SECURE`, nada en logs, copiar al portapapeles marcado como sensible (API 33+) y que se borre del portapapeles al minuto si se puede.
- Pruebas unitarias para lo puro: Bech32 (npub/nsec ida y vuelta), Bip39 → llave (vector conocido de NIP-06), y armado de la lista kind 10000 cifrada.

## Informe
Corto: archivos nuevos y cambiados, qué copiaste de OpenTune, diferencias con los bocetos, dudas y lo que no pudiste verificar.
