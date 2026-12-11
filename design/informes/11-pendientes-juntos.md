# Informe del encargo 11: pendientes juntos (A, B, C y D)

## Bloque A: copia completa (`08-copia-completa.md`)
- **Parte 1 ("Qué copiar" y ajustes):** ya estaba implementada.
  - `PreferenceKeys.kt`:419-420 (`CloudBackupDownloadsKey`, `CloudBackupWifiChargingKey`).
  - `BackupScheduleCards.kt`:60-120 (`WhatToBackUpCard`, aviso de WebDAV y opción Wi-Fi/cargando).
- **Parte 2 (subir descargas a WebDAV):** ya estaba implementada.
  - `DownloadMirror.kt` existe y `CloudBackupWorker.kt`:55,71,90,126,220-222 ejecuta el trabajo en primer plano (`setForeground`) y aplica `NetworkType.UNMETERED` + `setRequiresCharging(true)`.
- **Parte 3 (restaurar descargas):** ya estaba implementada en `CloudBackupWorker.kt` y `TransferRestore`.
- **Parte 4 (una sola copia):** ya estaba implementada.
  - `video/notification/AutoBackupWorker.kt`:61-90 cancela la programación automática de Flow y redirige a la copia de Mochy.
- **Textos nuevos/cambiados:** ninguno en este turno (ya existían).
- **Manifiesto / permisos:** sin cambios.

## Bloque B: publicar y portada (`10-publicar-y-portada.md`)
- **Parte 1 (Publicar y Muro en tu perfil completo):** hecha.
  - `UserProfilePage.kt`:170-179 (`ON_RESUME` para refrescar `refreshSocialProfile()` al volver de publicar).
  - `UserProfilePage.kt`:310-339 (píldora "Nueva publicación" con `R.drawable.add` y `R.string.social_compose_title` encima de `ProfilePostsGrid`).
  - `UserProfilePage.kt`:357-362 (`SocialIconButton` con `R.drawable.globe` hacia `SocialRoutes.Feed` antes de Mensajes).
- **Parte 2 (Vista previa de portada):** hecha.
  - `EditProfileSheet.kt`:232-241 (si `newCover != null`, limpia el otro campo para no superponer video viejo sobre foto nueva).
- **Parte 3 (Portada de video de hasta 1 minuto):** hecha.
  - `SocialMedia.kt`:38-45 (`COVER_VIDEO_MAX_MS = 60_500L`, `videoHttp` con `callTimeout` de 5 minutos).
  - `SocialMedia.kt`:73-84 (`prepareVideo` acepta `maxMs: Long = VIDEO_MAX_MS`, sin cambiar Clips).
  - `SocialMedia.kt`:105-198 (`prepareCoverVideo` recorta a 60 s si excede, recodifica con Media3 Transformer a 720 px máx. H.264 sin audio a 2 Mbps, reintenta a 1 Mbps si > 30 MB, y cae a `prepareVideo(..., COVER_VIDEO_MAX_MS)` si falla `ExportException`).
  - `SocialRepository.kt`:451 (`uploadCoverVideo` usa `SocialMedia.prepareCoverVideo`).
  - `EditProfileSheet.kt`:191-196 (muestra `R.string.profile_preparing_video` mientras `saving && newCover != null && newCoverIsVideo`).
- **Textos nuevos:**
  - `profile_preparing_video` ("Preparing video…" / "Preparando el video…") en `values/strings.xml` y `values-es/strings.xml`.
  - `social_media_too_long` se mantuvo intacto porque Clips lo usa para su límite de 15 s.
- **Manifiesto / permisos:** sin cambios.

## Bloque C: Buscar, perfil ajeno y degradado (`12-buscar-y-perfil-ajeno.md`)
- **Parte 1 (Degradado de portada):** hecha.
  - `SocialKit.kt`:221-223 (`Modifier.clipToBounds()` en `CoverMedia` para que `LoopingVideo` con `RESIZE_MODE_ZOOM` no se salga de la caja del degradado).
- **Parte 2 (Perfil de otra persona):** hecha.
  - `SocialProfileViewModel.kt`:28-90 (inyecta `SocialFeed`, expone `posts`, `listeningStatus`, `followersCount`, `followingCount` y `refreshOther()`).
  - `SocialProfileScreen.kt`:78-100 y 459-640 (`OtherUserProfileContent` con portada + degradado a `palette.page`, avatar 98.dp, `PERFIL USR#…`, 3 cifras, píldoras Seguir y Mensaje con `R.drawable.social_messages`, `LockedCard`, pestañas `grid_view` y `star` con cuadrícula de 3 columnas y escuchando ahora).
- **Parte 3 (Buscar con Personas y Publicaciones):** hecha.
  - `SocialFeed.kt`:123-163 (`searchPosts(query)` en `RelayPool.SEARCH_RELAY` + caché local, filtrando bloqueados/silenciados/privados).
  - `OnlineSearchViewModel.kt`:32-65 (inyecta `SocialRepository` y `SocialFeed`, carga `socialPeople` y `socialPosts` con `delay(400)` sin bloquear YouTube).
  - `OnlineSearchResult.kt`:113-125, 156-168, 258-380 y 1151-1206 (chips `Personas` y `Publicaciones` sin pedir a YouTube; en "Todo" muestra Personas arriba y Publicaciones abajo; `SocialPersonRow` con botón Seguir o redirección a `SocialRoutes.Welcome`).
- **Textos nuevos:**
  - `social_posts_label`, `social_followers_label`, `social_following_label`, `social_nothing_listening`, `search_category_people`, `search_category_posts` en `values/strings.xml` y `values-es/strings.xml`.
- **Manifiesto / permisos:** sin cambios.

## Bloque D: el Muro como Instagram y "Te gustaron" (`13-muro-instagram.md`)
- **Parte 1 (Cabecera y pull-to-refresh):** hecha.
  - `SocialFeedScreens.kt`:185-215 (quitado refrescar de la cabecera, añadido `+` → `SocialRoutes.Compose`, `PullToRefreshBox` envolviendo `LazyColumn`, quitado `ComposerBar` de la lista).
- **Parte 2 (Fila de círculos):** hecha.
  - `SocialFeedScreens.kt`:755-845 (`StoriesRow` con "Tú" primero + botón `+`, seguido de seguidos ordenados por `ListeningStatus` activo con anillo verde).
- **Parte 3 (`WallPostCard`):** hecha.
  - `SocialFeedKit.kt`:186-408 (`WallPostCard` con cabecera 34.dp, cuadro cuadrado 1:1 con portada + barra de vidrio ▶ o degradado de texto 26.sp, acciones 24.dp, `N me gusta`, pie con nombre en negrita y `Ver los N comentarios`).
- **Parte 4 ("Te gustaron"):** hecha.
  - `SocialFeed.kt`:165-206 (`likedByMe()` consultando `Kinds.REACTION` propios).
  - `SocialFeedScreens.kt`:847-915 (`LikedPostsScreen`).
  - `SocialAccountScreens.kt`:86 (`SocialRoutes.Liked = "social/liked"`).
  - `NavigationBuilder.kt`:732-734 (ruta `"social/liked"`).
  - `UserProfilePage.kt`:459-472 (opción "Te gustaron" en el menú ⋮).
- **Textos nuevos:**
  - `social_liked_title`, `social_liked_empty`, `social_stories_you` y plurals `social_likes_count`, `social_comments_view` en `values/strings.xml` y `values-es/strings.xml`.
- **Manifiesto / permisos:** sin cambios.

## Compilación
- **No ejecutada por falta de espacio en `C:`**: al comprobar antes de compilar, `C:` tenía **7.16 GB libres** (menos de los 10 GB mínimos requeridos por el encargo).

## Qué probar en el teléfono
### Bloque A (08)
1. Con Dropbox: "Incluir descargas" sale apagado con su aviso.
2. Con WebDAV: activar "Incluir descargas", "Respaldar ahora", cerrar la app y ver que la notificación sigue hasta el final.
3. Repetir la copia: solo sube lo nuevo (casi instantáneo).
4. Borrar datos de la app, restaurar: vuelven primero los datos; luego bajan las descargas; tras reiniciar, las canciones descargadas suenan sin internet y los videos descargados se abren.
5. "Solo con Wi-Fi y cargando": con datos móviles la copia automática no arranca.
6. Restaurar una copia hecha antes de este cambio: funciona igual que antes.

### Bloque B (10)
1. Perfil completo: el globo abre el Muro; "Nueva publicación" abre Publicar; al publicar y volver, sale en la cuadrícula.
2. Con un video de portada puesto, elige una foto: la vista previa muestra solo la foto. Al pulsar Listo, la tarjeta y el perfil muestran la foto.
3. Video de 50 s: se sube y se ve en bucle, sin sonido.
4. Video de 3 minutos: se usa el primer minuto, sin error.
5. Un clip de "Amigos" en Clips sigue limitado a 15 s, como antes.

### Bloque C (12)
1. Tu perfil, la tarjeta y Editar perfil con portada de video vertical y de foto: el degradado llega hasta abajo, sin franja.
2. Perfil de otra persona: portada, tres cifras, Seguir y Mensaje con el icono nuevo, pestañas cuadrícula y estrella, ⋮ con silenciar, bloquear y reportar; con una cuenta privada que no te sigue, sale el aviso.
3. Buscar "mariana": en Todo salen Personas arriba y Publicaciones abajo, además de la música; los chips Personas y Publicaciones muestran solo eso; tocar una persona abre su perfil y tocar una publicación la abre.
4. Sin internet, Buscar música sigue funcionando igual.

### Bloque D (13)
1. Abrir el Muro desde el globo: cabecera con + y campana, fila de círculos con "Tú" primero y anillo verde en quien está escuchando.
2. Una publicación con canción: portada cuadrada a lo ancho, ▶ la pone, me gusta / comentar / compartir funcionan, "N me gusta" y "Ver los N comentarios" correctos.
3. Una publicación solo con texto: cuadro de color con el texto grande.
4. Bajar la lista refresca; al final sale el aviso; sin internet se ve lo guardado.
5. Dar me gusta a dos publicaciones y abrir ⋮ → "Te gustaron" en tu perfil: salen las dos; quitar uno y volver: desaparece.
6. Tema claro: el Muro y "Te gustaron" se leen bien.

## Arreglo de compilación (11b)
- **`SocialFeed.kt`** (`searchPosts`, líneas 138, 151, 157):
  - Parámetro de `RelayPool.query`: `relayUrls = listOf(RelayPool.SEARCH_RELAY)` en lugar de `relays =`.
  - Perfiles en caché: `repository.profiles.value` en lugar de `repository.state.value.users`.
  - Privacidad del autor: `authorUser?.isPrivate == true` sobre `SocialUser`.
- **`UserProfilePage.kt`** (píldora "Nueva publicación", líneas 329, 336, 342):
  - Se usó `AppThemeState.palette.pillActiveBg` y `AppThemeState.palette.pillActiveText` para fondo, icono y texto de la píldora.
- **`OnlineSearchResult.kt`**:
  - Textos del botón Seguir en `SocialPersonRow` (líneas 1034-1035): `R.string.social_add` y `R.string.social_request_sent` en lugar de `social_follow` / `social_requested`.
  - Perfiles: `viewModel.socialRepository.profiles.value` en lugar de `state.value.users`.
  - Bloque `item`/`items` de Personas y Publicaciones movido dentro del `LazyColumn` en la rama `searchFilter == null`.
  - Llamada a `PostCard` con sus parámetros reales (`item`, `user`, `onOpen`, `onLike`, `onComment`, `onShare`, `onPlay`, `onMenu`).
- **`SocialFeedKit.kt`** (`WallPostCard`):
  - Color principal de texto e iconos: `palette.ink` en lugar de `palette.text`.
  - Imports añadidos (`sp`, `aspectRatio`, `fillMaxSize`, `height`, `TextOverflow`).
- **`SocialFeedScreens.kt`** (`SocialFeedViewModel`, `StoriesRow`, `LikedPostsScreen`):
  - Propiedades públicas añadidas en `SocialFeedViewModel` (líneas 126-129): `val statuses = feed.statuses`, `val friends = repository.friends` y `suspend fun likedByMe() = feed.likedByMe()`.
  - Color principal: `palette.ink` en lugar de `palette.text`.
  - Imports añadidos (`width`, `border`, `sp`, `TextOverflow`).
- **`SocialProfileScreen.kt`** (`OtherUserProfileContent`, líneas 681, 701):
  - Color principal: `AppThemeState.palette.ink` en lugar de `palette.text`.
  - Estado escuchando ahora: `listeningStatus.text` (`ListeningStatus.text`) en lugar de `title` / `artist`.
  - Imports añadidos (`LaunchedEffect`, `sp`, `clickable`, `aspectRatio`, `TextOverflow`).

## Atajos quitados (11c)
- **Buscar → chip Publicaciones (`SocialFeed.kt:152-168`, `OnlineSearchResult.kt:294-315`)**:
  - `SocialFeed.searchPosts` ahora guarda los resultados en la caché local (`edit { merge(it, posts = result) }`) y pide sus contadores con `fetchCounts(result.map { it.id })`, igual que `refreshAuthor` y `likedByMe`.
  - En `OnlineSearchResult.kt`, cada publicación recoge `viewModel.socialFeed.observePost(post.id).collectAsStateWithLifecycle(initialValue = initialItem)` usando el `FeedItem` con ceros solo como valor inicial.
  - `onLike` alterna el estado con `viewModel.socialFeed.setLiked(post, !feedItem.liked)`.
  - `onPlay` reproduce la canción con `coroutineScope.playSong(song, playerConnection)`.
  - `onMenu` se mantiene navegando a `SocialRoutes.post(post.id)` porque `PostMenuSheet` del muro depende de acciones de `SocialFeedViewModel` (`delete`, `mute`, `block`).
- **"Te gustaron" (`SocialFeedScreens.kt:131, 908-934`)**:
  - Se expuso `fun observePost(postId: String): Flow<FeedItem?> = feed.observePost(postId)` en `SocialFeedViewModel` (sin modificar `likedByMe()`).
  - En `LikedPostsScreen`, cada tarjeta usa `viewModel.observePost(post.id).collectAsStateWithLifecycle(initialValue = initialItem)` para mostrar los contadores reales de me gusta y comentarios.
- **Botón Seguir en Buscar (`OnlineSearchResult.kt:273-293, 1051-1056`)**:
  - `SocialPersonRow` observa `viewModel.socialRepository.observeFollowState(person.pubkey).collectAsStateWithLifecycle(...)` para actualizar la etiqueta en vivo al seguir.
  - Se quitó `enabled = followState == FollowState.NONE` del `OutlinedButton` en `SocialPersonRow`, y cuando `followState != FollowState.NONE` al tocar se abre el perfil (`"social/user/${person.pubkey}"`) en lugar de volver a llamar a `add`.
- **Corrección adicional durante la compilación**:
  - `SocialFeedScreens.kt:242`: se pasó `friends.toSet()` a `StoriesRow` porque `viewModel.friends` es `List<String>` y `StoriesRow` espera `Set<String>`.
- **Compilación**:
  - `.\gradlew.bat :app:assembleArm64FossRelease` → **`BUILD SUCCESSFUL`** (en 44m 2s, 572 tareas: 21 ejecutadas, 551 actualizadas).
