# Encargo 09: la red social dentro de tu perfil (portada en la tarjeta, "Ver perfil completo", Editar perfil)

**Hazlo solo después de los encargos 07 y 08.** Antes de nada lee `AGENTS.md` completo y cúmplelo.
K = `app/src/main/kotlin/com/mochyy/mochymusic`.

Bocetos aprobados (2026-12-05): `design/perfil-tarjeta-boceto.png` (pantallas 1, 2 y 3, hechas con
`design/perfil-tarjeta-hacer.py`). Cópialos con los estilos reales que ya usan esas pantallas, nada inventado.
**Dos cambios sobre el boceto, pedidos después:** el botón de mensajes usa el icono nuevo `R.drawable.social_messages`
(no `chat_msg`), y la pestaña de música del perfil usa la estrella `R.drawable.star` (no la nota musical).

## Idea
Hoy la red social está regada en unas 30 páginas aparte. Se junta en tu perfil:
- la tarjeta que se mueve (la de "¡Hola de nuevo!") es la vista previa;
- debajo, un botón lleva al perfil completo;
- el lápiz (tocar la tarjeta) abre directo "Editar perfil".

## Reglas
- Sin git en el repo de Dezzy.
- **Sin cambios de esquema** en ninguna base de datos. Los ajustes nuevos van en preferencias, como los que ya hay.
- Créditos intactos: `NOTICE`, README (bloque `mochy-credit`), Acerca de, AGENTS.md.
- Nada de pago ni "premium".
- Textos nuevos solo en `values/` y `values-es/`.
- Cambios pequeños: no reordenes ni reformatees lo que no toca este encargo.
- **No toques:**
  - "desliza hacia abajo" (abre el Recap; `HeaderStage`, `IdCardBack`, rascar);
  - mantener pulsada la tarjeta (abre la hoja de perfiles, `profileSheet.open`);
  - la inclinación de la tarjeta (`rememberDeviceTilt`).
- **No borres archivos.** Lo que se retira se deja de mostrar y se redirige.
- **Una sola compilación, igual que en los encargos 07 y 08.** Haz todas las partes seguidas.
  - Al terminar cada parte, haz una auditoría de código: imports, nombres que existan, etiquetas de Hilt y recursos que existan. Corrige lo que encuentres.
  - Solo con todas las auditorías limpias, lanza una vez `./gradlew :app:assembleArm64FossRelease`.
  - Si falla, arregla ese error y vuelve a lanzar solo esa. No lo tapes con funciones vacías.

## Cómo está hoy (compruébalo tú mismo)
- **La página de la tarjeta:** `K/ui/screens/settings/ProfileScreen.kt`.
  - La tarjeta es `ProfileIdCard` (`K/ui/screens/setup/onboarding/ProfileIdCard.kt`), con fondo fijo `Color(0xFF2F2F2F)` en la línea ~122.
  - Tocar la tarjeta llama a `profile.open()` (~l.695): es la animación en la que la foto, el nombre y el número "vuelan" a `UserProfilePage` (`K/ui/screens/profile/UserProfilePage.kt`, `ProfileMorphHost`).
  - Debajo están `ListeningTimeCard`, `VersionCard`, `SupportDezzyCard`, `DeveloperCard`, `DiscordCard` y, al final, `SocialEntryCard` (~l.863).
- **Editar perfil:** `K/ui/screens/profile/EditProfileSheet.kt` (nombre, foto, código; guarda con `ProfileStore.save`).
- **La red social ya tiene portada de foto o de video:**
  - `SocialUser.banner` y `SocialUser.bannerVideo` en `K/social/SocialModels.kt`;
  - se suben con `SocialRepository.uploadCoverPhoto` / `uploadCoverVideo`;
  - se guardan como en `SocialEditViewModel.save` (`K/ui/screens/social/SocialEditViewModel.kt`);
  - se muestran con `CoverMedia(pubkey, imageUrl, videoUrl, modifier)` (`SocialKit.kt:221`, el video en bucle con `LoopingVideo`).
- **Cuenta privada:** `isPrivate` en `SocialUser` y en la privacidad del estado social (mira cómo la cambia hoy la página de privacidad, `social/privacy`).
- **Seguidos y seguidores ya existen:** `SocialRepository.following` y `state.followers` (`syncContacts`).
- **Publicaciones:** `K/social/SocialFeed.kt` (`SocialPost`, `PostCodec`). Hoy solo carga el feed de amigos; **no hay** una consulta de "las publicaciones de esta persona".
- **El botón de chats de Inicio:** `SocialHomeChatsButton` (`K/ui/screens/social/SocialHomeRow.kt:490`), puesto en `K/ui/screens/HomeScreen.kt:1917` junto a tu foto.
- **Iconos nuevos, ya creados por Claude (no los cambies):**
  - `res/drawable/social_messages.xml`: globo redondo con tres puntos;
  - `res/drawable/star.xml` ya existía.

## Parte 1: la tarjeta lleva tu portada
- `ProfileIdCard` acepta, opcionales, `bannerUrl: String?`, `bannerVideoUrl: String?` y `bannerKey: String?`.
  - Si hay portada, en lugar del fondo `0xFF2F2F2F` dibuja `CoverMedia` llenando la tarjeta (recortada con la misma forma de 22 dp).
  - Encima va un degradado oscuro de izquierda a derecha (negro ~55 % → ~15 %) para que el número, el nombre y "unido el…" se lean igual que hoy.
  - El video va en bucle y sin sonido (como ya hace `LoopingVideo`).
  - Sin portada, todo queda exactamente como hoy (gris).
  - La versión plateada (`silver`) no cambia.
- En `ProfileScreen.kt` pásale la portada de tu cuenta social (`repository.me` → perfil → `banner` / `bannerVideo`).
  - Usa el ViewModel o repositorio que ya tengas a mano, por Hilt; no crees otro camino a los relays.
  - Sin cuenta social, sin portada.
- La hoja de perfiles (mantener pulsado) y la parte de atrás del Recap no cambian.

## Parte 2: el lápiz abre "Editar perfil" y el botón "Ver perfil completo"
- **Tocar la tarjeta** (el lápiz) abre directo `showEditProfileSheet(...)` con el nombre y la foto actuales, en lugar de `profile.open()`. Mantener pulsado sigue igual.
- **Botón nuevo "Ver perfil completo"**, entre la cabecera y `ListeningTimeCard`, como en el boceto (pantalla 1):
  - tarjeta blanca de 22 dp con texto negro (el botón activo de la app: `pillActiveBg` / `pillActiveText`);
  - a la izquierda tu foto en círculo de 44 dp;
  - "Ver perfil completo" en 16 bold, y debajo, en monoespaciada pequeña, "N publicaciones · N seguidores";
  - a la derecha, un círculo negro de 36 dp con `chevron_right_px`;
  - sin cuenta social, la segunda línea dice "Crea tu perfil social" (nuevo texto).
- Al tocarlo se abre el perfil completo con **la misma animación de hoy**: llama a `profile.open()`. La animación pasa de la tarjeta a este botón; sale de la tarjeta igual que ahora.
- **Quita `SocialEntryCard` de `ProfileScreen`.** Deja el archivo: puede que se use en otro lado, compruébalo.
- **Quita `SocialHomeChatsButton` de la cabecera de Inicio** (`HomeScreen.kt`). Los chats pasan al perfil (Parte 4).

## Parte 3: Editar perfil con portada y cuenta privada
- En `EditProfileSheet.kt`, igual que en el boceto (pantalla 3), cambia "foto de perfil" por **"foto y portada"**:
  - una vista previa con la portada (rectángulo de 22 dp, ~132 dp de alto) y tu foto redonda encima de su borde de abajo;
  - cada una con su lápiz: tocar la portada la cambia y tocar la foto la cambia;
  - la foto usa el recortador de hoy;
  - la portada acepta foto o video de la galería (mira qué acepta hoy `SocialEditScreen` para la portada y haz lo mismo).
- Debajo, **"privacidad"**: una fila con interruptor "Cuenta privada" y la línea "Solo quien te sigue ve tu música y tus publicaciones".
  - Usa el mismo interruptor de la app.
  - Al activarlo, muestra la hoja de aviso que ya existe (`social_private_sheet_*`).
- El código de acceso queda como está.
- **Al pulsar "Listo":**
  - guarda nombre y foto con `ProfileStore.save`, como hoy;
  - si hay cuenta social, publica también nombre, foto, portada y privacidad por el mismo camino que `SocialEditViewModel.save`. **Reutiliza ese código** (sácalo a una función común si hace falta); no copies la subida.
  - Sin cuenta social, la portada y "Cuenta privada" salen apagadas (semitransparentes) con la línea "Crea tu perfil social para usar portada" (nuevo texto). Al tocarla va a `SocialRoutes.Welcome`.
  - Si la subida falla, muestra el error que ya usa `SocialEditScreen` y no cierres la hoja.

## Parte 4: el perfil completo
En `UserProfilePage.kt`, igual que en el boceto (pantalla 2), sin perder nada de lo que tiene hoy:
- **Arriba, la portada** a lo ancho (~210 dp), con `CoverMedia`, y un degradado a negro por abajo.
  - Tu foto (98 dp) queda montada sobre el final de la portada, con un borde negro de 4 dp.
  - El nombre y "PERFIL USR#…" siguen como hoy, porque la animación de la tarjeta aterriza ahí. Comprueba que siga cayendo en su sitio.
- **Arriba a la derecha:** el botón de mensajes, de vidrio, de 48 dp, con `R.drawable.social_messages`.
  - Muestra el globito de no leídos (el mismo que tenía `SocialHomeChatsButton`, con `SocialHomeViewModel.unread`).
  - Al tocarlo va a `SocialRoutes.Chats`.
  - A su lado, los tres puntos con lo que ya ofrece el menú de `SocialProfileScreen` para tu propio perfil (ajustes de la red, privacidad, cerrar sesión…).
- Bajo el nombre, **tres cifras**: publicaciones, seguidores y seguidos (número 20 bold y texto 12,5 gris, como en el boceto).
- Junto a "Editar perfil", si tu cuenta es privada, una píldora igual con candado: "Privada".
- **Dos pestañas** con iconos y una raya blanca bajo la elegida:
  - `R.drawable.grid_view` muestra las publicaciones;
  - `R.drawable.star` muestra la música: **todo lo que la página tiene hoy**, sin cambios (escuchas totales, escuchando, tus listas, artistas principales).
  - Empieza en publicaciones si tienes alguna; si no, en música.
- **Publicaciones**, en cuadrícula de 3 columnas con 2 dp de separación, cuadros 1:1.
  - Si la publicación lleva canción, se ve su portada; si es solo texto, un cuadro gris con el principio del texto.
  - Al tocar una, se abre `social/post/{id}`.
  - Hace falta una consulta nueva y mínima en `SocialFeed` o `SocialRepository`: las publicaciones de un autor (`NostrFilter(authors = [pubkey], kinds = [el mismo kind que usan las publicaciones])`), con caché como el resto del feed.
  - Sin publicaciones: "Aún no has publicado nada".
- **Sin cuenta social,** la página queda como hoy y, en lugar de cifras y pestañas, una tarjeta "Crea tu perfil social" que lleva a `SocialRoutes.Welcome`.
- **`social/me` ya no es una página aparte:**
  - la ruta abre este mismo perfil completo, para que los demás caminos (el círculo "Tú" de Inicio, los ajustes) lleguen aquí;
  - `SocialProfileScreen` se sigue usando para los perfiles de **otras personas**, sin cambios.

## Parte 5: el icono de mensajes en toda la app
Cambia `R.drawable.chat_msg` por `R.drawable.social_messages` donde signifique chatear o comentar:
- `SocialChatsScreen.kt:417`
- `SocialFeedKit.kt:181`
- `SocialHomeRow.kt:475`
- `SocialProfileScreen.kt:141` y `:312`
- `SocialSettingsScreens.kt:91`
- `ListenTogetherRoomScreen.kt:163`
- `SongDnaShare.kt:206`
- `TimeMachineShare.kt:238`

No borres `chat_msg.xml`.

## Al terminar
Informe en `design/informes/09-perfil-social.md`:
- por cada parte: hecha o no, y archivos tocados (archivo:línea);
- la consulta nueva de publicaciones;
- qué quedó sin usar (`SocialEntryCard`, `SocialHomeChatsButton`, `SocialEditScreen`);
- qué probar en el teléfono:
1. Sin portada, la tarjeta se ve gris como antes; con portada de foto, se ve la foto; con video, se mueve en bucle y sin sonido. Al inclinar el teléfono, la tarjeta se sigue moviendo.
2. Tocar la tarjeta abre "Editar perfil". Mantenerla pulsada abre la hoja de perfiles. Deslizar hacia abajo abre el Recap.
3. "Ver perfil completo" abre el perfil con la animación de siempre. La flecha de atrás regresa a la tarjeta.
4. En Editar perfil: cambiar la portada (foto y video), activar "Cuenta privada" y pulsar Listo. La tarjeta y el perfil muestran la portada nueva.
5. El perfil completo muestra cifras, publicaciones en cuadrícula y la pestaña de la estrella con lo de antes. El botón de mensajes abre los chats y muestra los no leídos.
6. En Inicio ya no está el botón de chats. En la página de la tarjeta ya no está "Tu red social".
7. Sin cuenta social, nada se rompe y aparece "Crea tu perfil social".
