# Encargo 10: publicar desde tu perfil y portada de video de hasta 1 minuto

**Hazlo después del encargo 09 (ya hecho e instalado).** Puede ir antes o después del 08, pero nunca a la vez.
Antes de nada lee `AGENTS.md` completo y cúmplelo. K = `app/src/main/kotlin/com/mochyy/mochymusic`.

## Qué falla hoy (probado en el teléfono, 2026-12-05)
1. **No se puede publicar ni entrar al muro.**
   - Desde el 09, `"social/me"` abre `UserProfilePage`. El botón de globo que llevaba al muro (`SocialRoutes.Feed`) estaba en `SocialProfileScreen.kt:167`, solo para `isMe`, y ya nadie llega ahí.
   - El muro (`social/feed`, `SocialFeedScreen`) y "Nueva publicación" (`SocialRoutes.Compose`, `SocialComposeScreen`) existen y funcionan, pero no tienen entrada.
2. **La portada no cambia en la vista previa.** En `K/ui/screens/profile/EditProfileSheet.kt:232-233`, si ya tienes un video de portada y eliges una **foto**, `coverVideoUrl` sigue siendo `socialProfile?.bannerVideo`. El video viejo se pinta encima de la foto nueva.
3. **El video de portada es muy corto.** `K/social/SocialMedia.kt` rechaza más de 15 s (`VIDEO_MAX_MS`) o 30 MB (`VIDEO_MAX_BYTES`) y sube el archivo tal cual, sin hacerlo más ligero. El usuario quiere hasta **1 minuto**, y el peso no debe ser problema suyo.

## Reglas
- **Sin git.**
- **Sin cambios de esquema.**
- **Créditos intactos:** `NOTICE`, README (`mochy-credit`), Acerca de y AGENTS.md.
- **Nada de pago.**
- **Textos nuevos** solo en `values/` y `values-es/`.
- **Cambios pequeños.** No borres archivos.
- **No toques Clips.** `K/clips/ClipVideoPrep.kt:34` también usa `SocialMedia.prepareVideo`, y su límite de 15 s debe seguir igual.
- **Una sola compilación.**
  - Audita cada parte: imports, nombres que existan y recursos.
  - Luego lanza una vez `./gradlew :app:assembleArm64FossRelease`.
  - Si falla, arregla y relanza. Nada de funciones vacías.

## Parte 1: Publicar y Muro en tu perfil completo (`K/ui/screens/profile/UserProfilePage.kt`)
- **Muro.** En la fila de botones de arriba a la derecha (~l.355, donde están `social_messages` y `more_vert`), añade **antes** del de mensajes un `SocialIconButton` con:
  - icono `R.drawable.globe`;
  - descripción `R.string.social_feed_title`;
  - destino `navController.navigate(SocialRoutes.Feed)`.
  - Mismo estilo que los otros dos. Orden: Muro, Mensajes, ⋮.
- **Publicar.**
  - En la pestaña de publicaciones (`selectedTab == 0`, ~l.310), encima de la cuadrícula, pon una píldora ancha "Nueva publicación" con icono `R.drawable.add`. Usa el estilo de la tarjeta "Ver perfil completo" (`pillActiveBg` / `pillActiveText`, esquinas 22.dp). Al tocarla: `navController.navigate(SocialRoutes.Compose)`.
  - Reusa los textos `social_compose_title` / `social_compose_publish`. No crees textos nuevos si ya existen.
  - Con la cuadrícula vacía (`ProfilePostsGrid`, ~l.881), deja el mensaje `profile_posts_empty` y la píldora encima. No dupliques el botón.
- **Al volver de publicar,** la publicación nueva debe salir en la cuadrícula.
  - Comprueba que `SocialFeed` mete en `cache` lo que publicas, para que `postsByAuthor` lo vea.
  - Si no lo hace, llama a `refreshAuthor(miPubkey)` al volver a la pantalla, por ejemplo en un `LaunchedEffect` con el ciclo de vida `ON_RESUME`.
  - No inventes funciones: usa las de `SocialFeed.kt:95-119`.
- La pestaña de la estrella (música) no cambia.

## Parte 2: la vista previa de la portada (`EditProfileSheet.kt:232-233`)
- Si hay portada nueva (`newCover != null`), la vista previa muestra **solo** la nueva:
  - foto nueva → `coverImageUrl = newCover`, `coverVideoUrl = null`;
  - video nuevo → `coverVideoUrl = newCover`, y `coverImageUrl = null` (o el primer cuadro si ya lo tienes).
- Sin portada nueva, se queda como hoy (`socialProfile?.banner` / `bannerVideo`).
- Revisa que la tarjeta de `ProfileScreen.kt` y la portada de `UserProfilePage` se actualicen solas al guardar. Leen `socialProfile` de `UserProfileViewModel`, así que debería bastar.

## Parte 3: portada de video de hasta 1 minuto, más ligera, sin rechazar por peso
**Nostr no guarda videos.** Los relays solo guardan el texto del perfil (los enlaces). El archivo va a los servidores Blossom gratuitos de `SocialMedia.SERVERS`. Por eso el video se hace más ligero en el teléfono antes de subirlo.

- **En `K/social/SocialMedia.kt`:**
  - Añade a `prepareVideo` un parámetro `maxMs: Long = VIDEO_MAX_MS`. Clips no cambia.
  - Añade `const val COVER_VIDEO_MAX_MS = 60_500L`.
- **Nueva función `prepareCoverVideo(context, uri): PreparedVideo`** (suspend, en IO). Hace esto:
  1. **Duración.** Si dura **más de 1 minuto, no lo rechaces**: usa solo el **primer minuto**, con `MediaItem.ClippingConfiguration` de 0 a 60 000 ms.
  2. **Recodifica** con Media3 Transformer. Ya está en el proyecto: `libs.media3.transformer` y `libs.media3.effect`. Mira cómo lo usa `K/ui/screens/recap/RecapShare.kt:665-700` (`runTransformer`, `DefaultEncoderFactory`, `VideoEncoderSettings`) y cópialo sin inventar API.
     - Lado largo de **720 px como máximo** (`Presentation.createForHeight` o `createForWidthAndHeight` con `LAYOUT_SCALE_TO_FIT`, respetando la orientación).
     - Video **H.264 a unos 2 Mbps** (`setRequestedVideoEncoderSettings(...setBitrate(2_000_000)...)`, `setEnableFallback(true)`).
     - **Sin audio** (`EditedMediaItem.Builder(...).setRemoveAudio(true)`): la portada siempre se reproduce muda.
     - 1 minuto queda en unos 15 MB.
     - Salida a un archivo temporal en `context.cacheDir`. Bórralo al terminar, también si falla.
  3. **Comprueba el resultado.** Si el archivo de salida pasa de `VIDEO_MAX_BYTES` (30 MB), repite **una vez** a 1 Mbps. Solo si aun así no cabe, lanza `MediaProblem(TOO_BIG)`.
  4. **Primer cuadro y mime.** Saca el primer cuadro del archivo **ya recodificado** con el mismo código de `prepareVideo`, y devuelve `PreparedVideo(bytes, "video/mp4", jpeg)`.
  5. **Si falla.** Si Transformer falla en ese teléfono (`ExportException`), cae al camino de hoy: `prepareVideo(context, uri, COVER_VIDEO_MAX_MS)` sin recodificar. Solo si eso también falla, muestra el error.
- **En `K/social/SocialRepository.kt:449-455`,** `uploadCoverVideo` usa `SocialMedia.prepareCoverVideo` en vez de `prepareVideo`.
- **Subida.** `http` de `SocialMedia` tiene `callTimeout(90 s)`. Para subidas de video usa un cliente con **5 minutos**, por ejemplo `http.newBuilder().callTimeout(5, TimeUnit.MINUTES).build()`. Así no se corta con datos lentos. Las fotos siguen igual.
- **Mientras sube.** En `EditProfileSheet`, mientras `saving` sea `true` con un video nuevo, el botón "Listo" muestra "Preparando el video…". Es un texto nuevo, en inglés y español. Tarda unos segundos y la persona tiene que saber que no se colgó.
- **Textos.**
  - Cambia `social_media_too_long`, en inglés y español, a: "Ese video dura más de 1 minuto. Usaremos el primer minuto." Ya no se usa como error de portada, pero Clips todavía lo puede mostrar.
  - **No cambies** el texto de 15 s si Clips lo usa. En ese caso crea uno nuevo para la portada y deja el viejo.
  - Revisa con `grep` quién usa cada texto antes de tocarlo.

## Qué probar en el teléfono (ponlo en tu informe)
1. Perfil completo:
   - el globo abre el Muro;
   - "Nueva publicación" abre Publicar;
   - al publicar y volver, sale en la cuadrícula.
2. Con un video de portada puesto, elige una foto: la vista previa muestra solo la foto. Al pulsar Listo, la tarjeta y el perfil muestran la foto.
3. Video de 50 s: se sube y se ve en bucle, sin sonido.
4. Video de 3 minutos: se usa el primer minuto, sin error.
5. Un clip de "Amigos" en Clips sigue limitado a 15 s, como antes.

## Informe
Escríbelo en `design/informes/10-publicar-y-portada.md`. Incluye:
- archivos y líneas de cada parte;
- qué textos creaste o cambiaste;
- el resultado de la compilación.
