# Encargo 13: el Muro con forma de Instagram

Va como **bloque D del encargo 11** (`design/encargos/11-pendientes-juntos.md`). Sigue sus reglas, su compilación única y su informe.
Antes de nada lee `AGENTS.md`. K = `app/src/main/kotlin/com/mochyy/mochymusic`.

## Boceto aprobado (2026-12-05)
`design/muro-boceto.png`, **pantallas 2 y 3** (hecho con `design/muro-hacer.py`). La pantalla 1 (el globo en tu perfil) ya es la parte 1 del bloque B: no la repitas.
Cópialo con los estilos reales de la app (colores de `LocalAppPalette` / `AppThemeState.palette`, tema claro y oscuro), nada inventado.

**Solo cambia cómo se ve.** Me gusta, comentar, compartir, el ⋮ de cada publicación (borrar, silenciar, bloquear, reportar), refrescar, cargar más al bajar, lo guardado sin internet y los avisos funcionan igual que hoy. No cambies `SocialFeed` salvo lo que se pide abajo.

## Dónde está hoy
- `K/ui/screens/social/SocialFeedScreens.kt:185-260`: `SocialFeedScreen` (atrás, título 30, refrescar, campana a Actividad con punto melocotón, `ComposerBar`, `LazyColumn` de `PostCard`).
- `K/ui/screens/social/SocialFeedKit.kt:87-192`: `PostAction` y `PostCard` (foto 40, nombre 16, hora 13, texto 16, `SongCard`, me gusta con `LikedColor`, `social_messages`, compartir).
- Círculos de "escuchando ahora": `SocialFeed.statuses` (`SocialFeed.kt:399`, `ListeningStatus` en `PostModels.kt:70`) y cómo los pinta `K/ui/screens/social/SocialHomeRow.kt:135-230`.

## Parte 1: la cabecera
- Título "Muro" grande a la izquierda (mismo tamaño que hoy).
- A la derecha, dos botones de vidrio (`SocialIconButton`, como en `UserProfilePage`):
  - `R.drawable.add` → `SocialRoutes.Compose`;
  - `R.drawable.notification` → `SocialRoutes.Activity`, con el punto melocotón de hoy si hay algo nuevo.
- El botón de refrescar se quita de la cabecera: refrescar es **bajar la lista** (pull to refresh). Si la pantalla aún no lo tiene, añádelo con el componente de refrescar que ya use la app en otra pantalla (búscalo con `grep`), sin librerías nuevas.
- `ComposerBar` deja de salir arriba: su función la hacen el + y el círculo "Tú". No borres `ComposerBar`.

## Parte 2: la fila de círculos (como las historias)
- Fila horizontal desplazable debajo de la cabecera, con una línea fina debajo.
- **Primero "Tú":** tu foto (62.dp) con un + blanco pequeño abajo a la derecha. Tocar → `SocialRoutes.Compose`.
- **Luego la gente que sigues**, foto 62.dp y nombre corto debajo (12 sp, una línea, con puntos suspensivos):
  - **anillo verde** (el color de acento de la app) si tiene un `ListeningStatus` activo en `SocialFeed.statuses`; anillo gris si no;
  - primero los que están escuchando ahora, luego el resto;
  - tocar → `"social/user/{pubkey}"`.
- Usa los datos que ya existen (`repository.friends`/seguidos y `statuses`). No pidas nada nuevo a los relays solo para esto.
- Sin nadie a quien sigues: solo sale "Tú".

## Parte 3: cada publicación, a lo ancho
Rehaz el aspecto de `PostCard` **solo para el Muro** (añade un parámetro de estilo o un composable nuevo `WallPostCard` en `SocialFeedKit.kt`; la búsqueda del bloque C y otras pantallas pueden seguir con el de hoy):
1. **Cabecera:** foto 34.dp, nombre 15 sp negrita, hora 12 sp debajo, ⋮ a la derecha con el menú de hoy. Tocar foto o nombre → su perfil.
2. **Cuadro grande, cuadrado, a todo el ancho:**
   - **Con canción:** la portada de la canción (la de `SongCard`) recortada en cuadrado. Abajo, dentro del cuadro, una barra de vidrio redondeada (alto 56.dp) con botón blanco ▶ (`R.drawable.play`), título y artista. ▶ hace lo mismo que tocar `SongCard` hoy.
   - **Sin canción:** degradado oscuro (gris de `palette.card` a uno un poco más oscuro) con el texto grande (26 sp, negrita) centrado a la izquierda. Si el texto es muy largo, corta con puntos suspensivos y el texto completo sale abajo.
   - Tocar el cuadro (fuera de ▶) abre `SocialRoutes.post(id)`, como hoy.
3. **Acciones:** me gusta (`favorite` / `favorite_border`, con `LikedColor`), comentar (`social_messages`) y compartir, 24.dp, a la izquierda, separadas.
4. **Debajo:**
   - "N me gusta" en negrita (texto nuevo con plural, en los dos idiomas);
   - si lleva canción: **nombre en negrita + el texto** de la publicación;
   - "Ver los N comentarios" en gris (texto nuevo con plural). Tocar → la publicación. Si hay 0 comentarios no sale.
5. Sin bordes ni tarjetas: las publicaciones van una debajo de otra, con 14.dp entre ellas, como en el boceto.
6. Al final de la lista, el aviso de siempre ("Ya viste todo lo nuevo" o el texto que ya exista; búscalo antes de crear uno).

## Parte 4: "Te gustaron" (historial de tus me gusta)
Hoy un me gusta se guarda en Nostr (kind 7, `SocialFeed.setLiked`, `SocialFeed.kt:331`), pero no hay ninguna lista de "publicaciones que me gustaron".
- En `K/social/SocialFeed.kt`, junto a `postsByAuthor`, añade `likedByMe(): List<SocialPost>` (y si hace falta `refreshLikedByMe()`):
  - pide tus reacciones: `NostrFilter(kinds = [Kinds.REACTION], authors = [miPubkey], limit = 100)`;
  - saca los ids de sus etiquetas `e` y pide esas publicaciones (`ids = …`), filtrando por la etiqueta de la app;
  - quita las que ya no tienen tu me gusta (si quitaste el like) y las de autores bloqueados o silenciados;
  - de nueva a vieja según cuándo diste el me gusta.
  - Mira cómo construye hoy `setLiked` y la consulta de Actividad (`SocialFeed.kt:454`) y copia ese estilo; no inventes API.
- **Dónde se ve:** en tu perfil completo (`UserProfilePage`), el ⋮ de arriba a la derecha gana una opción **"Te gustaron"** (`R.drawable.favorite`, texto nuevo en los dos idiomas). Abre una pantalla sencilla con la misma lista del Muro (`WallPostCard`), título "Te gustaron", atrás, y si está vacía un mensaje "Todavía no te ha gustado nada".
- Ruta nueva en `SocialRoutes` (por ejemplo `social/liked`) registrada en `NavigationBuilder.kt` junto a las otras rutas sociales.
- Solo tú ves esta lista. No se publica nada nuevo.

## Qué probar en el teléfono (para el informe del 11)
1. Abrir el Muro desde el globo: cabecera con + y campana, fila de círculos con "Tú" primero y anillo verde en quien está escuchando.
2. Una publicación con canción: portada cuadrada a lo ancho, ▶ la pone, me gusta / comentar / compartir funcionan, "N me gusta" y "Ver los N comentarios" correctos.
3. Una publicación solo con texto: cuadro de color con el texto grande.
4. Bajar la lista refresca; al final sale el aviso; sin internet se ve lo guardado.
5. Dar me gusta a dos publicaciones y abrir ⋮ → "Te gustaron" en tu perfil: salen las dos; quitar uno y volver: desaparece.
6. Tema claro: el Muro y "Te gustaron" se leen bien.
