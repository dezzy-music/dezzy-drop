# Encargo 19: el perfil en tema claro y la red social oculta

Antes de nada, lee `AGENTS.md` completo y cúmplelo.

K = `app/src/main/kotlin/com/mochyy/mochymusic`

**Boceto APROBADO (2026-12-09):** `design/perfil-claro-boceto.png`.
- Se hace la pantalla **C** ("Con portada").
- Si la persona no tiene portada, la tarjeta usa la **A** ("Plata").
- Las medidas y colores están en `design/perfil-claro-hacer.py`.

## Reglas
- **Sin git.**
- **Compila solo el código, no el APK.** Usa `./gradlew :app:compileArm64FossDebugKotlin` hasta ver `BUILD SUCCESSFUL`. Antes, mira que haya 8 GB libres en `C:`.
  - Esta comprobación no ve los fallos de Hilt. Por eso no crees clases nuevas con `@Inject` o `@HiltViewModel` si no hace falta. Si hace falta, copia el patrón de una clase parecida que ya exista.
- **Ocultar NO es borrar.** No borres archivos, rutas, clases, datos guardados ni permisos del manifiesto.
  - Todo lo social se apaga con **un solo interruptor en el código**: `object SocialFeatures { const val Enabled = false }` en `K/social/SocialFeatures.kt`.
  - Volver a encenderlo con `true` tiene que dejar la app exactamente como estaba antes de este encargo.
  - El interruptor no va en Ajustes: es una decisión del código, no del usuario.
- **No cambies:** el esquema de Room, la versión, la firma, el app ID, el CI, los `values-*` que ya existen, `docs/` ni `vercel.json`.
  - Si hace falta algún texto nuevo, va en un archivo nuevo `profile_light_strings.xml` dentro de `values/` y `values-es/`.
- **Antes de usar cualquier función, ruta o color, búscalo con Grep.** No inventes nombres.
- **Animaciones:** usa primero las que ya tiene la app. Si hace falta una nueva, tiene que sentirse suave y natural.
- **En `design/` solo escribes el informe.** Va en `design/informes/19-perfil-claro-y-ocultar-social.md`, en español sencillo. Debe decir:
  - qué hiciste;
  - la lista de todo lo que quedó oculto y dónde;
  - qué falta probar en el teléfono;
  - qué archivos tocaste.

## Parte A: el perfil en tema claro

**Solo cambia el tema claro.** En oscuro, todo tiene que verse igual que hoy, píxel por píxel. Usa `AppThemeState.palette` y `palette.isDark` (ya existen en `K/ui/theme/Theme.kt`).

1. **La tarjeta que se mueve** (`ProfileIdCard`, en `K/ui/screens/setup/onboarding/ProfileIdCard.kt`, usada en `K/ui/screens/settings/ProfileScreen.kt`).
   - **Con portada (foto o video), pantalla C del boceto:**
     - el velo pasa de negro a blanco: de izquierda a derecha, blanco al 78 % → 20 %;
     - los textos van en grafito: `#111114`, y el código y "unido el…" en `#2B2B30`.
   - **Sin portada, pantalla A del boceto:** usa la variante `silver` que ya existe en el mismo archivo (`silverSurface`), con su brillo que sigue la inclinación (`rememberDeviceTilt`).
   - Al cambiar de tema con la pantalla abierta, el fondo de la tarjeta pasa con un fundido de ~400 ms.
   - **Sombra suave:** 0 12 30, con negro al 16-18 %.
   - El hueco lateral "TARJETA DE …" toma el color de la cabecera, no un gris oscuro fijo.
   - **No cambies nada del resto de usos de `ProfileIdCard`** (bienvenida, Recap, `CardMoments`). Añade un parámetro con valor por defecto, de forma que solo el perfil lo active.
2. **Cabecera del perfil.**
   - En claro, la cabecera es `palette.stage`.
   - Los puntos del fondo van en negro al 8 % y la "Z" grande en negro al 3,5 %.
   - La estrella, "¡Hola de nuevo!" y "¡¡desliza hacia abajo aquí!!" usan `palette.primary` y `palette.faint`.
3. **Tarjetas de abajo en `ProfileScreen.kt`.** Quita los colores fijos que se ven mal en claro y usa la paleta:
   - `Color(0xFF9A9A9A)` (~l.1291);
   - `Color.White` (~l.1346);
   - `Color(0xFFD9D9D9)` y `Color(0xFF232323)` (~l.1376-1379).
   - El verde `#88FF76` del aviso de actualización solo cambia en claro, a un verde más oscuro que se lea sobre blanco (por ejemplo `#2E8B1F`).
4. **La parte de atrás de la tarjeta** (`K/ui/screens/recap/IdCardBack.kt`, la que sale al "deslizar hacia abajo"): en claro, que combine con la cara de delante (plata o portada con velo blanco).
5. **La hoja de perfiles al mantener pulsada la tarjeta** (`K/ui/screens/profiles/ProfileSheetHost.kt`: `ProfileRowSurface`, `CardStripColor`, `RowStripColor`, `Color(0xFF8A8A8A)`, `Color.White`): en claro usa la paleta.
6. **Perfil completo y "Editar perfil"** (`UserProfilePage.kt`, `ProfileMorph.kt`, `EditProfileSheet.kt`):
   - cambia los grises fijos que se pierden en claro (`ProfilePhotoGrey`, `FigureGrey`, `ProfileDots`, `Color(0xFFB5B5B5)`, `Color(0xFF8A8A8A)`);
   - **no cambies** lo que va encima de una foto (el texto blanco sobre la portada se queda blanco).
7. **No toques:** el gesto de deslizar hacia abajo, el de mantener pulsada la tarjeta, la inclinación ni la animación en la que la foto y el nombre "vuelan" al perfil completo.

## Parte B: ocultar la red social (con `SocialFeatures.Enabled = false`)

**Se queda visible:**
- la tarjeta del perfil;
- ver tu perfil ("Ver perfil completo");
- "Editar perfil": nombre, foto, portada, código y lo que ya edita hoy;
- **el radar de Dezzy Connect**, que encuentra dispositivos y personas cerca por Wi-Fi (`K/ui/screens/connect/ConnectRadarScreen.kt`, `K/connect/`). No es parte de la red social: no lo toques;
- **Escuchar juntos.**

**Se oculta:**
- publicaciones y feed;
- amigos, solicitudes y seguidores;
- chats, grupos y mensajes de voz;
- llamadas y videollamadas;
- "Cerca de ti" y el mapa de la red social (`social/nearby`, `social/map`), que usan zonas de ubicación por Nostr;
- Clips (son videos publicados y amigos);
- actividad y notificaciones sociales;
- buscar personas.

1. **Entradas que se esconden** (búscalas todas con Grep; esta lista es un punto de partida):
   - `HomeScreen.kt`: los círculos sociales de Inicio (`SocialHomeRow`) y el botón de chats, si sigue ahí.
   - `ProfileScreen.kt`: `SocialEntryCard`, y que "Ver perfil completo" no lleve a `social/welcome`.
   - `UserProfilePage.kt`: el botón de mensajes, las cifras de publicaciones y seguidores, la pestaña de publicaciones (`social/post/…`) y "Seguir". Se quedan la foto, el nombre, la portada, la bio y la pestaña de música (la estrella).
     - **En el boceto, el botón "Ver perfil completo" lleva "34 publicaciones · 128 seguidores".** Con lo social oculto, en vez de eso pon algo propio del perfil que ya exista (por ejemplo, el tiempo total de escucha).
   - `EditProfileSheet.kt`: el enlace a `social/welcome` y cualquier opción que solo sirva para la red.
   - `OnlineSearchResult.kt`: los resultados de personas (`social/user/…`).
   - `MusicMapScreen.kt` (~l.772 y ~l.791): el chip "Cerca", que abre `social/map`. **El Mapa musical de Experiencias se queda.**
   - Clips: su entrada (búscala) y `ClipsFriends.kt`.
   - Los menús de canción: "Compartir en Dezzy" o publicar (`social/compose`), si existe.
   - Ajustes: las entradas a ajustes sociales, privacidad social y llamadas.
   - Experiencias, Videos y cualquier otra pantalla que lleve a `social/…`, `call/…` o `clips…`.
2. **Las rutas siguen registradas** en `NavigationBuilder.kt`, pero si alguien llega a una ruta social con el interruptor apagado (por un enlace o una notificación vieja), la app vuelve atrás sin romperse. Hazlo en un solo sitio, dentro de `socialComposable`.
3. **Nada social trabaja en segundo plano mientras esté oculto:**
   - no se programa `ChatSyncWorker`, y si ya estaba programado, se cancela (`ChatSyncWorker.cancel`);
   - no arranca `CallService` (`CallManager.kt`: l.175, 238, 380), ni para recibir llamadas;
   - no se conecta a los relays de Nostr al abrir la app, salvo lo que haga falta para guardar o leer el perfil propio. Si guardar la portada o la bio necesita la cuenta, sigue funcionando: explícalo en el informe;
   - `MainActivity.kt` (~l.1723-1756): las notificaciones de llamada y de chat no abren nada social.
4. **No borres:** los datos guardados de chats o grupos, la cuenta ni los permisos del manifiesto. Solo se dejan de usar.

## Al terminar
- El código compila con `compileArm64FossDebugKotlin` (`BUILD SUCCESSFUL`). No armes el APK.
- Comprueba con Grep que no queda ninguna llamada a `navigate("social`, `navigate("call` o `navigate("clips` alcanzable con el interruptor apagado. Pon la lista en el informe.
- Escribe el informe.
