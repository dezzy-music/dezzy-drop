# Encargo 11c: quitar los atajos que dejó el arreglo 11b

Antes de nada lee `AGENTS.md`. K = `app/src/main/kotlin/com/mochyy/mochymusic`.
**Empieza solo cuando haya terminado la compilación que lanzaste en el 11b.**

Claude revisó el arreglo 11b. Las piezas del encargo 11 siguen ahí, pero para que compilara quedaron datos fijos y botones vacíos. Arregla solo esto, sin tocar nada más:

## 1. Buscar → chip Publicaciones (`K/ui/screens/search/OnlineSearchResult.kt:287-302`)
- Hoy: `FeedItem(post = post, likes = 0, comments = 0, liked = false)`. Siempre muestra 0 me gusta, 0 comentarios y el corazón vacío.
  **Arreglo:** usa los datos reales con `socialFeed.observePost(post.id)` (`K/social/SocialFeed.kt`, ya existe y devuelve `Flow<FeedItem?>`), recogido con `collectAsStateWithLifecycle`, y usa el `FeedItem` de hoy solo como valor inicial. Llama a `fetchCounts` (o a lo que ya use el muro para traer los contadores) para esas publicaciones al cargarlas, sin inventar funciones.
- Hoy: `onLike` siempre da me gusta. **Arreglo:** `setLiked(post, !item.liked)`, como hace el muro.
- Hoy: `onPlay = {}`, así que el ▶ de la canción no hace nada. **Arreglo:** lo mismo que el muro: `scope.playSong(song, player)` (mira cómo lo hace `SocialFeedScreens.kt` y copia).
- Hoy: `onMenu` abre la publicación. Déjalo así si el menú del muro necesita cosas de su ViewModel; dilo en el informe.

## 2. "Te gustaron" (`K/ui/screens/social/SocialFeedScreens.kt`, `LikedPostsScreen`)
- Hoy: `FeedItem(post, likes = 1, comments = 0, liked = true)`. Siempre dice "1 me gusta" y nunca muestra comentarios.
  **Arreglo:** igual que arriba, con `observePost(post.id)`. `likedByMe()` ya mete esas publicaciones en la caché y pide sus contadores, así que `observePost` los tendrá. **No cambies `likedByMe()`.**

## 3. Botón Seguir en Buscar (`OnlineSearchResult.kt`, `SocialPersonRow`)
- Hoy: `followState(person.pubkey)` se lee una vez y no cambia al tocar Seguir. Y si ya lo sigues, tocar vuelve a llamar a `add`.
  **Arreglo:** usa `observeFollowState(pubkey)` (ya existe en `SocialRepository.kt:461`) con `collectAsStateWithLifecycle`. Si el estado no es `NONE`, al tocar abre su perfil en vez de volver a seguir.

## Reglas
Las del encargo 11: sin git, sin cambios de esquema, créditos intactos, textos solo en `values/` y `values-es/`, no tocar `gradle.properties`, versión, firma ni CI. No borres funciones ni dejes `{}` vacíos.

## Compilar e informe
- Compila con `./gradlew :app:assembleArm64FossRelease` hasta que salga `BUILD SUCCESSFUL`.
- Añade al final de `design/informes/11-pendientes-juntos.md`:
  - la sección **"Arreglo de compilación (11b)"**, que todavía falta: qué nombre real usaste en cada error;
  - la sección **"Atajos quitados (11c)"**, con archivos, líneas y el resultado de la compilación.
