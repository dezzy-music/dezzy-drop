# Encargo para `escritor`: grupos de chat de Dezzy (NIP-17)

Boceto aprobado: `design/llamadas-boceto.png` pantallas 1 (Nuevo grupo), 2 (Chat de grupo) y 8 (aviso del grupo); medidas en `design/llamadas-hacer.py`. Investigación: `design/llamadas-chats-investigacion.md`. La app se llama **Dezzy** en la interfaz.
K = `app/src/main/kotlin/com/mochyy/mochymusic`. Reglas de siempre: sin Gradle ni git de escritura; sin tocar esquema de Room, versión, firma, app ID, CI, `values-*` existentes (añade claves en `social_strings.xml` en inglés y `values-es`, mismas claves); nada de llaves ni contenido de mensajes en logs; comprueba cada firma con Grep. No rompas el chat 1:1, el muro, Cerca ni Clips (el mensaje de llave de clip `dezzy=clip` debe seguir oculto). No toques `ui/screens/connect/*`, `setup/onboarding/*`, ni archivos de `design/`.

## Formato (NIP-17 con varios destinatarios)
- Un mensaje de grupo es un rumor kind 14 (o 15 para voz) con **una etiqueta `p` por cada miembro** y la etiqueta `subject` = nombre del grupo, envuelto con GiftWrap **una vez por miembro** (y una copia para ti), como dice NIP-17. Reusa `K/p2p/nostr/GiftWrap.kt`, `ChatCodec`, `ChatStore`, `SocialRepository`.
- Identidad del grupo: conjunto ordenado de pubkeys (tú incluido) → id estable (hash). Así lo hacen los clientes NIP-17; cualquier cliente compatible lo verá como chat de grupo.
- Portada y cambios del grupo: etiquetas de control propias (`dezzy=group`, `dezzy_cover` = videoId o url de portada, `dezzy_event` = created/renamed/added/left) que el chat muestra como línea de sistema ("Leo creó el grupo"), no como burbuja.
- Máximo **25 miembros**; solo amigos (seguimiento mutuo) al crear o añadir; sin bloqueados. Salir del grupo = mensaje `left` y dejar de mostrarlo.
- Canciones (`dezzy_song`), invitación a Escuchar juntos (`dezzy_juntos`) y notas de voz (kind 15 + `VoiceCrypto`) funcionan igual que en el 1:1.
- Reacciones (boceto 2): kind 7 dentro de GiftWrap a los miembros (NIP-17 lo permite), mostradas como píldora bajo la burbuja. Si es demasiado, déjalo para después y dilo.
- "Suena en el grupo" (boceto 2): miembros con estado NIP-38 activo (`shareListening` ya existe) → tarjeta arriba; "Unirme" reproduce esa canción (`playQueue(YouTubeQueue(WatchEndpoint(videoId = id)))`).

## Qué hacer
1. Modelo y almacenamiento de grupos en JSON junto a los chats (`filesDir/social/`), sin Room.
2. Enviar/recibir/descifrar mensajes de grupo; avisos (el `ChatNotifier` existente, con título = nombre del grupo, respuesta rápida al grupo).
3. Pantalla **Nuevo grupo** (boceto 1): portada elegible (portadas de canciones recientes o de tus listas, o ninguna), nombre, lista de amigos con casilla y lo que escuchan, contador "3 de 25", botón "Crear grupo · N". Entrada: botón lápiz/nuevo de la lista de Chats → "Nuevo grupo".
4. Pantalla **Chat de grupo** (boceto 2): cabecera con portada y nombres, nombre de quien escribe encima de cada burbuja, menú ⋮ (ver miembros, cambiar nombre/portada, añadir amigos, salir, silenciar).
5. Los grupos aparecen en la lista de Chats y en el buscador de chats.
6. Rutas `social/group/new` y `social/group/{id}`.
7. Textos (inglés y español neutro de México, "tú"), mínimo 12 sp, toque 48 dp, insets, TalkBack.
8. **Pruebas**: id estable del grupo (orden de miembros), construir/leer rumor de grupo con `p` y `subject`, eventos de control ocultos como burbuja, límite 25, filtro de no amigos/bloqueados, reacciones (si las haces).

## Informe
Corto: archivos nuevos y cambiados, diferencias con el boceto, dudas y lo no verificado.
