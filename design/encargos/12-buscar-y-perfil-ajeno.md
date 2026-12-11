# Encargo 12: Buscar con Personas y Publicaciones, el perfil de otra persona y el degradado de la portada

Va como **bloque C del encargo 11** (`design/encargos/11-pendientes-juntos.md`). Sigue sus reglas, su compilación única y su informe.
Antes de nada lee `AGENTS.md`. K = `app/src/main/kotlin/com/mochyy/mochymusic`.

## Boceto aprobado (2026-12-05)
`design/perfil-social-boceto.png`, **pantallas 3 y 4** (hechas con `design/perfil-social-hacer.py`). Cópialas con los estilos reales, nada inventado.

**Cambios pedidos sobre el boceto, los iconos acordados:**
- **Mensaje:** el botón usa `R.drawable.social_messages`, no el globo cuadrado del boceto.
- **Pestañas del perfil:** `R.drawable.grid_view` (publicaciones) y `R.drawable.star` (música). Nada de nota musical.
- **Arriba:** los botones de atrás y ⋮ son los mismos de vidrio que ya usa tu perfil completo (`UserProfilePage`, `SocialIconButton`).

## Parte 1: el degradado de la portada se corta (bug)
**Qué se ve en el teléfono.** El degradado de la portada no cubre una franja rectangular de la parte de abajo. Esa franja se ve con la imagen o el video normal, sin oscurecer, y parece que el degradado se queda a medias y luego sigue la portada tal cual.

**Dónde mirar.**
- `K/ui/screens/profile/UserProfilePage.kt:196-218`: caja de portada de alto `statusBarTop + 64.dp + ProfilePhotoSize / 2f`, con `CoverMedia` y una caja con `Brush.verticalGradient` encima.
- `K/ui/screens/social/SocialKit.kt:221-300`: `CoverMedia` y `LoopingVideo`.

**Causa probable (compruébala).**
- `LoopingVideo` usa `AspectRatioFrameLayout` con `RESIZE_MODE_ZOOM`, dentro de un `AndroidView`. En modo zoom el video crece más que su caja.
- Ni `CoverMedia` ni la caja de la portada recortan (`clipToBounds`). El video se sale por abajo, fuera de la zona del degradado.
- Con imagen, revisa también que la caja del degradado mida exactamente lo mismo que la imagen.

**Arreglo.**
- `CoverMedia` recorta siempre a su tamaño (`Modifier.clipToBounds()`) para que nada pinte fuera de su caja.
- El degradado cubre exactamente la misma caja que la portada y termina en el color de la página (`pageBg`), sin franja.
- Comprueba las cuatro portadas:
  - la tarjeta que se mueve (`ProfileIdCard`);
  - la vista previa de Editar perfil (`EditProfileSheet`);
  - tu perfil completo;
  - el perfil de otra persona (parte 2).
- Pruébalo con foto y con video, horizontal y vertical.

## Parte 2: el perfil de otra persona (`"social/user/{pubkey}"`)
**Cómo está hoy.**
- `K/ui/screens/social/SocialProfileScreen.kt` (con `SocialProfileViewModel`) tiene un diseño distinto al de tu perfil nuevo.
- Ya tiene:
  - `followState`;
  - cuenta privada bloqueada (`locked`, `LockedCard`);
  - `OtherActions` (seguir, mensaje…);
  - `ProfileMenuSheet` (silenciar, bloquear, reportar);
  - `OfflineBanner` y avisos.

**Qué cambia.** Rehaz **solo la parte visual de la rama "otra persona"** (`!viewModel.isMe`) para que copie tu perfil completo (`UserProfilePage`, boceto 3):
1. **Arriba.**
   - Portada (`CoverMedia`, con el arreglo de la parte 1) y degradado al color de la página.
   - Foto de 98.dp con borde, el nombre grande y "PERFIL USR#…" en monoespaciado, como en `UserProfilePage`.
2. **Tres cifras:** publicaciones, seguidores y seguidos de esa persona.
   - **Seguidos:** de su lista de contactos (kind 3).
   - **Seguidores:** cuenta los kind 3 que la nombran (`#p`), con un límite razonable. Si pasa del límite, muestra "500+".
   - **Publicaciones:** el número de `postsByAuthor(pubkey)`.
   - Mira primero qué ya existe en `SocialRepository` (`followers`, `syncContacts`) y reutilízalo. No inventes funciones.
3. **Botones.**
   - Píldora blanca **Seguir**, con los mismos estados de hoy: Seguir, Solicitado, Siguiendo y Amigos (`FollowState`). Usa la misma lógica de `OtherActions`.
   - Píldora oscura **Mensaje** con `social_messages`, que abre el chat como hoy.
   - Si la cuenta es privada, sale la píldora "Privada", como en tu perfil.
4. **Pestañas** `grid_view` / `star`.
   - **Publicaciones:** cuadrícula de 3 columnas igual que la tuya (`ProfilePostsGrid`). Usa `SocialFeed.postsByAuthor(pubkey)` y `refreshAuthor(pubkey)` al entrar.
   - **Estrella:** lo de música que hoy ya muestra `SocialProfileScreen` de esa persona, por ejemplo "escuchando ahora" si lo comparte. No inventes datos que no existan.
5. **Cuenta privada sin ser amigos (`locked`):** en lugar de pestañas y cuadrícula sale `LockedCard`, como hoy.
6. **Arriba a la derecha:** ⋮ abre el `ProfileMenuSheet` que ya existe.

**No cambies tu propio perfil.** La rama `isMe` ya no se usa para ti: "social/me" abre `UserProfilePage`. No la borres.

## Parte 3: Buscar con Personas y Publicaciones (boceto 4)
**Cómo está hoy.**
- `K/ui/screens/search/OnlineSearchResult.kt:113-121`: `SearchCategories` son filtros de YouTube (Todo, Música, Artista, Video, Álbum, Lista…).
- Buscar gente ya existe: `SocialRepository.searchUsers(query)` (`npub`, enlace o nombre por NIP-50 en `RelayPool.SEARCH_RELAY`).

**Qué cambia.**
1. **Dos chips nuevos al final:** **Personas** y **Publicaciones**, con textos nuevos en los dos idiomas.
   - No son filtros de YouTube. Al elegirlos no pidas nada a YouTube: muestra solo su lista.
   - Haz que la lista de chips acepte ese tipo de entrada sin romper los filtros que hay.
2. **En "Todo",** cuando haya resultados:
   - **Arriba:** una sección **Personas** con hasta 8 círculos en fila horizontal. Cada uno lleva foto (`SocialAvatar`), nombre y una línea pequeña: "412 seguidores", "te sigue" o lo que ya sepas sin pedir más.
   - **Al final:** una sección **Publicaciones** con hasta 3 filas. Cada fila lleva foto del autor, nombre, texto en una línea y la portada de la canción a la derecha si la tiene.
   - Usa los mismos títulos de sección que ya usa "Todo".
3. **Chip Personas:** lista vertical con foto, nombre, handle y botón Seguir pequeño, con la misma lógica de `FollowState`. Tocar la fila abre `"social/user/{pubkey}"`.
4. **Chip Publicaciones:** lista de publicaciones con el mismo componente del muro (`SocialFeedKit`). Tocar una abre `SocialRoutes.post(id)`.
5. **Búsqueda de publicaciones (nueva).** Añade a `K/social/SocialFeed.kt`, junto a `postsByAuthor` y `refreshAuthor`, `searchPosts(query)`:
   - `NostrFilter(kinds = [Kinds.TEXT_NOTE], tags = mapOf("#t" to listOf(SocialUser.APP_TAG)), search = query, limit = 20)`;
   - en `RelayPool.SEARCH_RELAY`;
   - más una coincidencia de texto en lo que ya hay en `cache`;
   - sin duplicados, ordenadas de nueva a vieja;
   - quita autores bloqueados o silenciados y publicaciones de cuentas privadas de las que no eres amigo.
6. **Sin red o sin resultados,** cada sección se oculta. Buscar música nunca debe esperar a Nostr: carga cada cosa por su lado.
7. **Sin cuenta social** también se puede buscar gente. Al tocar Seguir sin cuenta, lleva a `SocialRoutes.Welcome`.
8. **Busca en Nostr después de una pausa** al dejar de escribir, unos 400 ms, igual que hace hoy la búsqueda si ya tiene pausa. Así no manda una petición por cada letra.

## Qué probar en el teléfono (para el informe del 11)
1. Tu perfil, la tarjeta y Editar perfil con portada de video vertical y de foto: el degradado llega hasta abajo, sin franja.
2. Perfil de otra persona:
   - portada, tres cifras, Seguir y Mensaje con el icono nuevo, pestañas cuadrícula y estrella, ⋮ con silenciar, bloquear y reportar;
   - con una cuenta privada que no te sigue, sale el aviso.
3. Buscar "mariana":
   - en Todo salen Personas arriba y Publicaciones abajo, además de la música;
   - los chips Personas y Publicaciones muestran solo eso;
   - tocar una persona abre su perfil y tocar una publicación la abre.
4. Sin internet, Buscar música sigue funcionando igual.
