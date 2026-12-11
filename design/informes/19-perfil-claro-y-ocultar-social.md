# Encargo 19 · Perfil claro y red social oculta

## Qué hice

- Adapté el perfil claro al boceto C con portada de foto o video. La portada lleva un velo blanco del 78 % al 20 %, con el nombre en grafito y un tono algo más suave para el código y la fecha. Sin portada se ve la tarjeta plateada de la pantalla A.
- Reutilicé el brillo que sigue la inclinación del teléfono y añadí un fundido de 400 ms al fondo de la tarjeta cuando cambia el tema. Ajusté la cabecera, la sombra y la franja lateral. El reverso claro usa la misma portada o el acabado plateado.
- Apliqué la paleta clara a las tarjetas de abajo, la hoja que se abre al mantener pulsado, el perfil completo y el editor. Mantuve la apariencia oscura de esos elementos y los gestos existentes. El botón «Ver perfil completo» muestra el tiempo de escucha cuando la red está apagada.
- Dejé un solo interruptor de código, `SocialFeatures.Enabled = false`. Ponerlo en `true` vuelve a habilitar las entradas y el trabajo social. Los datos y permisos siguen en su sitio.
- El perfil completo conserva el nombre, la foto, la portada, el código, la bio que ya tenga la cuenta y la pestaña de música. El editor conserva los controles de nombre, foto y código de acceso que correspondan a cada perfil. Si hay una cuenta existente, leer la bio o la portada y guardar cambios del perfil propio puede usar Nostr y la subida de archivos de esa cuenta. Sin cuenta, la portada elegida se guarda en el teléfono y se recuerda para ese perfil.

## Qué quedó oculto y dónde

| Lugar | Qué se oculta o se detiene |
| --- | --- |
| Inicio | Los círculos sociales con actividad de amigos, mensajes, solicitudes y llamadas. |
| Perfil completo y editor | Contadores de publicaciones, seguidores y seguidos, pestaña de publicaciones, botón de publicar, feed, mensajes, tarjeta social, Me gusta, ajustes y privacidad sociales, salir de la cuenta y el enlace para crearla. La edición del perfil propio sigue disponible. |
| Búsqueda en línea | Personas, resultados de perfiles y publicaciones, con sus categorías y vistas previas. Se omiten también sus consultas a Nostr. |
| Mapa musical de Experiencias | Los dos accesos «Cerca» que llevan al mapa social. Siguen disponibles el Mapa musical, el radar Wi-Fi de Dezzy Connect y Escuchar juntos. |
| Clips | La fila de entrada, el inicio de sesión de Loops, crear clips y la sección de clips de amigos. |
| Máquina del Tiempo y ADN musical | Enviar a amigos y publicar en el muro. Sigue disponible compartir con otras apps o guardar la imagen. |
| Pantallas sociales | Feed, publicaciones y favoritos, perfiles de otras personas y «Seguir», amigos, solicitudes, chats, grupos, voz, llamadas, videollamadas, actividad, notificaciones, privacidad, bloqueos, reportes, «Cerca de ti» y mapa por zonas de Nostr. |
| Inicio de la app y reproductor | Se cancela la sincronización periódica de chats guardada de una versión anterior. Quedan apagados el buzón en vivo, la publicación de lo que suena, «Aparecer cerca» y la escucha de llamadas en segundo plano. |
| Avisos y enlaces viejos | Los avisos de llamada, chat o actividad, la respuesta rápida y el regreso de Loops ya no abren pantallas sociales ni envían mensajes. Las rutas siguen registradas y el bloqueo en `socialComposable` vuelve a la pantalla anterior antes de cargar su contenido. |

## Revisión de rutas

Busqué con `rg` las llamadas a `navigate` que usan `social/`, `call/` y `clips`, incluidas las que arman la ruta a partir de `SocialRoutes` y `CallRoutes`. Revisé también los callbacks que reciben una ruta. Con `Enabled = false`, la revisión de código dio esta lista de accesos protegidos:

- `MainActivity.kt` y `CallScreen.kt` — `call/…`, `social/settings/calls`, `social/activity`, `social/chat/…`, `social/chats` y `clips/loops-login`. Los intentos viejos se consumen y el observador que lleva a la pantalla de llamada queda apagado.
- `ProfileScreen.kt` y `UserProfilePage.kt` — bienvenida social, creación y detalle de una publicación, feed, chats, tarjeta, ajustes, privacidad y favoritos. Los enlaces se crean solo al habilitar la red.
- `OnlineSearchResult.kt` — usuarios, publicaciones y bienvenida social. Las categorías guardadas de personas o publicaciones también quedan bloqueadas.
- `MusicMapScreen.kt` — los dos accesos a `social/map`.
- `ClipsScreen.kt` y `ClipsFriends.kt` — `clips/create`, `clips/loops-login` y la bienvenida social desde la sección de amigos. Solo se componen dentro de las rutas protegidas de Clips.
- Las llamadas internas de las pantallas sociales quedan detrás de la misma barrera. `ClipsEntryRow` y `SocialEntryCard` existían sin un punto de entrada activo en esta copia. Ambos también comprueban el interruptor. En los menús de canción, Experiencias y Videos no apareció otro acceso a publicar o compartir en la red social.

## Compilación

Se comprobaron 27,9 GiB libres en C: antes de ejecutar `./gradlew :app:compileArm64FossDebugKotlin`. El primer intento recibió `Acceso denegado` al abrir `gradle-9.3.1-bin.zip.lck` en la caché de Gradle. Al repetirlo con acceso a esa caché terminó con **BUILD SUCCESSFUL** en 15 min 52 s. La comprobación final dio **BUILD SUCCESSFUL** en 1 min 26 s y Gradle confirmó que el código Kotlin ya estaba al día. No se armó un APK.

## Qué falta probar en un teléfono

- Comparar con el boceto en claro y con la versión anterior en oscuro. Probar sin portada, con foto y con video. Inclinar el teléfono y cambiar de tema con el perfil abierto para revisar el brillo y el fundido.
- Deslizar hacia abajo y comprobar el reverso y el raspado del Recap. Mantener pulsada la tarjeta y comprobar que llega a la fila correcta. Abrir y cerrar el perfil completo para ver el vuelo de la foto y el nombre.
- Cambiar y volver a abrir una portada con y sin cuenta existente. Confirmar que una portada local sigue ahí después de cerrar la app, que queda en el perfil correcto y que la bio y los controles de código de acceso siguen disponibles.
- Arrancar tras actualizar desde una versión con chats y llamadas activos. Tocar un aviso viejo y comprobar que la app no abre la red ni envía una respuesta. Confirmar en el teléfono que el radar Wi-Fi y Escuchar juntos siguen disponibles.
- Volver a probar el inicio y las pantallas sociales con `Enabled = true` para confirmar que se recupera el acceso a la cuenta y a los chats guardados.

## Archivos tocados

Rutas Kotlin desde `app/src/main/kotlin/com/mochyy/mochymusic/`.

- Arranque y audio: `App.kt`, `MainActivity.kt`, `playback/MusicService.kt`.
- Red social y llamadas: `social/SocialFeatures.kt`, `social/SocialRepository.kt`, `social/SocialFeed.kt`, `social/ChatSyncWorker.kt`, `social/ChatReplyReceiver.kt`, `calls/CallManager.kt`, `calls/CallService.kt`.
- Perfil y tarjeta: `ui/screens/settings/ProfileScreen.kt`, `ui/screens/setup/onboarding/ProfileIdCard.kt`, `ui/screens/setup/onboarding/OnboardingDesign.kt`, `ui/screens/recap/IdCardBack.kt`, `ui/screens/profiles/ProfileSheetHost.kt`, `ui/screens/profiles/ProfilesSheet.kt`, `ui/screens/profile/UserProfilePage.kt`, `ui/screens/profile/ProfileMorph.kt`, `ui/screens/profile/EditProfileSheet.kt`, `ui/screens/profile/ProfileStore.kt`, `viewmodels/UserProfileViewModel.kt`.
- Entradas, búsqueda y acciones de compartir: `ui/screens/NavigationBuilder.kt`, `ui/screens/HomeScreen.kt`, `ui/screens/social/SocialEntry.kt`, `ui/screens/search/OnlineSearchResult.kt`, `viewmodels/OnlineSearchViewModel.kt`, `ui/screens/musicmap/MusicMapScreen.kt`, `ui/screens/clips/ClipsEntry.kt`, `ui/screens/clips/ClipsFriends.kt`, `ui/screens/timemachine/TimeMachineShare.kt`, `ui/screens/songdna/SongDnaShare.kt`.
- Textos nuevos: `app/src/main/res/values/profile_light_strings.xml` y `app/src/main/res/values-es/profile_light_strings.xml`.
- Reglas e informe: `.codex/AGENTS.md` (copia de las reglas del repositorio) y `design/informes/19-perfil-claro-y-ocultar-social.md`.
