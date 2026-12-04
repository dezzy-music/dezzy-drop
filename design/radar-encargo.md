# Encargo 1 para `escritor`: Dezzy Connect sin pantallas

K = `app/src/main/kotlin/com/mochyy/mochymusic`, O = `~/antigravity/OpenTune/app/src/main/kotlin/com/dezzy/music` (SOLO LECTURA). Escritorio (SOLO LECTURA): `~/antigravity/dezzy-desktop/src/main/{connect,link}.ts`.

## Reglas
- Diff mínimo. El árbol tiene cientos de cambios del usuario: no revertir, reformatear ni usar git para escribir.
- No tocar versión, firma, app ID, CI, `values-*/`, esquema de la base de datos ni créditos. Sin secretos. No registrar claves ni códigos en logs.
- Sin Gradle: compila el orquestador.
- Conserva la cabecera de licencia y crédito de cada archivo traído de OpenTune y añade que viene de ahí.
- No tocar `K/link/` (enlace propio de Mochy), salvo reusar `LinkIdentity.name(context)` y `LocalNetworkAccess`.
- Compatible byte a byte con dezzy-connect-v1 y dezzy-link-v1. Solo se añade un campo opcional.

## Qué hacer
1. Traer a `K/connect/`: `DezzyConnect.kt` y `DezzyConnectSession.kt`, adaptando paquetes, `PlayerConnection`, `MediaMetadata`, `ListQueue`, `YouTubeQueue`. La clave de grupo se sella con `SecretVault` (dominio propio `dezzy_connect`), nunca en texto plano. No traer `LinerConnectManager`.
2. Nombre y forma:
   - El nombre es siempre el real que manda cada dispositivo. Nunca inventar "PC 1", ni numerar. Este teléfono manda `LinkIdentity.name(context)`.
   - Campo opcional nuevo `form` en los avisos y en `hi`: `desktop|laptop|phone|tablet|tv`. `kind` sigue siendo `pc|phone`. Enum `DeviceForm`, presente en Device, Peer, Member y en lo guardado.
   - Si no llega `form`: kind phone → Phone; kind pc → Laptop si el nombre (sin mayúsculas) empieza por `laptop` o contiene `laptop`, `notebook`, `macbook` o `thinkpad`; si no, Desktop. Función pura con prueba unitaria.
3. Batería: servidor, UDP, MulticastLock, avisos y `heal()` solo corren mientras haya motivo: radar abierto, reproducción en marcha o conexión activa (o reconectando). API `setRadarOpen(Boolean)`. Sin motivo durante 60 s se cierra todo y se suelta el lock. No arrancar si no hay ningún dispositivo vinculado y el radar está cerrado. Respetar `LocalNetworkAccess.granted`.
4. Vínculo, en `K/connect/link/`: `DesktopLink` más lo imprescindible de `O/p2p/crypto` y `O/p2p/nostr` en `K/p2p/` (se reusará en la red social). Necesita BouncyCastle: mirar cómo lo declara OpenTune, añadirlo a `gradle/libs.versions.toml` y `app/build.gradle.kts` solo si no está, y revisar ProGuard.
   - `send(code)` manda SOLO `connect:{key}` y `device`. Nunca cookies, sesiones de YouTube o Spotify ni claves sociales: no traer ese código.
   - `receive()` nuevo: este teléfono muestra un código y hace el papel del escritorio (mismo protocolo que `link.ts`), para vincular teléfono con teléfono. Al recibir una clave válida (64 hex, mac correcta) la adopta con `DezzyConnect.adoptKey` y reinicia las conexiones. Ignora cualquier otra sesión recibida. Código de un solo uso, con caducidad.
   - Al adoptar una clave se pierden los dispositivos vinculados con la anterior: exponer `hasLinked` para que la pantalla lo avise.
   - Estados: esperando, conectando, hecho, error con mensaje.
5. Enlace `dezzy://link?c=CODIGO` en el Manifest y en el manejo de intents de `MainActivity`: solo guarda el código en un StateFlow para que la pantalla lo rellene. Nunca vincula sin confirmación.
6. Enganches en `MusicService` y `MainActivity` como en OpenTune (líneas 1947, 1964, 3014, 3112 del servicio y 347, 355, 477, 502 de la actividad). Ojo: silencio en REMOTE debe convivir con el volumen, el crossfade y Crossmix de Mochy; y con las salas (`K/listentogether`): si hay una sala activa, Connect no toma el control ni al revés. Si algo no encaja limpio, explicarlo y no forzarlo.
7. Textos visibles en `res/values/` (inglés en un archivo nuevo `dezzy_connect_strings.xml`) y el español en `design/dezzy_connect_strings_es.xml`.
8. Pruebas unitarias: deducción de la forma, ida y vuelta de un aviso cifrado, y vector conocido de las claves derivadas si es fácil.

## Informe
Corto: archivos, API pública para las pantallas (firmas exactas), dudas y lo no verificado.
