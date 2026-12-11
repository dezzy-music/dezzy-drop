# Encargo 11b: arreglar la compilación del encargo 11

Antes de nada lee `AGENTS.md`. K = `app/src/main/kotlin/com/mochyy/mochymusic`.

## Qué pasó
Claude compiló el encargo 11 (`./gradlew :app:assembleArm64FossRelease`) y **falló con unos 130 errores de Kotlin**. Todos están en código nuevo del 11, en estos archivos:
- `K/social/SocialFeed.kt` (`searchPosts`)
- `K/ui/screens/profile/UserProfilePage.kt` (píldora "Nueva publicación")
- `K/ui/screens/search/OnlineSearchResult.kt` (Personas y Publicaciones)
- `K/ui/screens/social/SocialFeedKit.kt` (`WallPostCard`)
- `K/ui/screens/social/SocialFeedScreens.kt` (cabecera, círculos, `LikedPostsScreen`)
- `K/ui/screens/social/SocialProfileScreen.kt` (perfil de otra persona)

Son de cuatro tipos:
1. **Nombres que no existen.** Por ejemplo `palette.pillActiveBg` / `pillActiveText` / `palette.text`, `repository.state.users` (es privado y no tiene `users`), `isPrivate`, `relays =` en una consulta, `social_follow` / `social_requested`, `feed.statuses` / `friends` en un ViewModel que no los tiene, `viewModel.feed` (es privado).
   **Busca con `grep` el nombre real** (colores en `K/ui/theme/`, perfiles en `SocialRepository`, textos en `values/`) y úsalo. Si hace falta exponer algo, añade una propiedad pública pequeña, no cambies la visibilidad de todo.
2. **Imports que faltan.** `sp`, `width`, `height`, `border`, `clickable`, `aspectRatio`, `fillMaxSize`, `TextOverflow`, `LaunchedEffect`…
3. **Llamadas con parámetros inventados.** En `OnlineSearchResult.kt:344-355` se llama a un componente de publicación con `post`, `authorName`, `likeCount`, `onOpenPost`… que no tiene. Mira la firma real de `PostCard` / `WallPostCard` y pásale lo que pide.
4. **`items`/`item` fuera de un `LazyColumn`** (`OnlineSearchResult.kt:215-255`): ese bloque está en un sitio donde no hay `LazyListScope`. Ponlo dentro de la lista o usa `Column` + `forEach`.

**No cambies `likedByMe()` en `SocialFeed.kt`:** Claude ya la corrigió (ahora tiene en cuenta los me gusta quitados).

## Reglas
Las mismas del encargo 11: sin git, sin cambios de esquema, créditos intactos, textos solo en `values/` y `values-es/`, no tocar `gradle.properties`, versión, firma ni CI. No tapes errores borrando funciones ni dejándolas vacías: lo que pide el 11 tiene que seguir funcionando.

## Compilar
- Esta vez **sí compila tú** al terminar: `./gradlew :app:assembleArm64FossRelease`. Hay unos 8 GB libres en `C:` y basta (la compilación de Claude llegó a los errores sin problema de espacio). Si baja de 3 GB, para y avisa.
- Si falla, arregla y relanza hasta que salga `BUILD SUCCESSFUL`.

## Informe
Añade al final de `design/informes/11-pendientes-juntos.md` una sección **"Arreglo de compilación (11b)"**: qué nombre real usaste en cada caso, archivos y líneas, y el resultado de la compilación.

## La lista completa de errores (de `build/build11.log`)
```
e: social/SocialFeed.kt:138:17 No parameter with name 'relays' found.
e: social/SocialFeed.kt:151:32 Cannot access 'val state: MutableStateFlow<SocialState>': it is private in 'com.mochyy.mochymusic.social.SocialRepository'.
e: social/SocialFeed.kt:151:44 Unresolved reference 'users'.
e: social/SocialFeed.kt:157:33 Unresolved reference 'isPrivate'.
e: ui/screens/profile/UserProfilePage.kt:329:41 Unresolved reference 'pillActiveBg'.
e: ui/screens/profile/UserProfilePage.kt:336:36 Unresolved reference 'pillActiveText'.
e: ui/screens/profile/UserProfilePage.kt:342:37 Unresolved reference 'pillActiveText'.
e: ui/screens/search/OnlineSearchResult.kt:1196:71 Unresolved reference 'social_follow'.
e: ui/screens/search/OnlineSearchResult.kt:1197:76 Unresolved reference 'social_requested'.
e: ui/screens/search/OnlineSearchResult.kt:215:25 Unresolved reference 'item'.
e: ui/screens/search/OnlineSearchResult.kt:216:29 @Composable invocations can only happen from the context of a @Composable function
e: ui/screens/search/OnlineSearchResult.kt:217:40 @Composable invocations can only happen from the context of a @Composable function
e: ui/screens/search/OnlineSearchResult.kt:218:55 @Composable invocations can only happen from the context of a @Composable function
e: ui/screens/search/OnlineSearchResult.kt:223:103 Cannot infer type for value parameter 'post'. Specify it explicitly.
e: ui/screens/search/OnlineSearchResult.kt:223:25 Unresolved reference 'items'.
e: ui/screens/search/OnlineSearchResult.kt:223:90 Unresolved reference 'it'.
e: ui/screens/search/OnlineSearchResult.kt:224:69 Cannot access 'val state: MutableStateFlow<SocialState>': it is private in 'com.mochyy.mochymusic.social.SocialRepository'.
e: ui/screens/search/OnlineSearchResult.kt:224:81 Unresolved reference 'users'.
e: ui/screens/search/OnlineSearchResult.kt:224:92 Unresolved reference 'author'.
e: ui/screens/search/OnlineSearchResult.kt:225:29 @Composable invocations can only happen from the context of a @Composable function
e: ui/screens/search/OnlineSearchResult.kt:229:136 Unresolved reference 'id'.
e: ui/screens/search/OnlineSearchResult.kt:233:51 Unresolved reference 'author'.
e: ui/screens/search/OnlineSearchResult.kt:234:52 Unresolved reference 'name'.
e: ui/screens/search/OnlineSearchResult.kt:234:65 Unresolved reference 'author'.
e: ui/screens/search/OnlineSearchResult.kt:235:55 Unresolved reference 'picture'.
e: ui/screens/search/OnlineSearchResult.kt:241:56 Unresolved reference 'name'.
e: ui/screens/search/OnlineSearchResult.kt:241:69 Unresolved reference 'author'.
e: ui/screens/search/OnlineSearchResult.kt:248:53 Unresolved reference 'text'.
e: ui/screens/search/OnlineSearchResult.kt:255:38 Unresolved reference 'song'.
e: ui/screens/search/OnlineSearchResult.kt:255:55 Cannot infer type for type parameter 'R'. Specify it explicitly.
e: ui/screens/search/OnlineSearchResult.kt:255:55 Cannot infer type for type parameter 'T'. Specify it explicitly.
e: ui/screens/search/OnlineSearchResult.kt:255:61 Cannot infer type for type parameter 'T'. Specify it explicitly.
e: ui/screens/search/OnlineSearchResult.kt:341:65 Cannot access 'val state: MutableStateFlow<SocialState>': it is private in 'com.mochyy.mochymusic.social.SocialRepository'.
e: ui/screens/search/OnlineSearchResult.kt:341:77 Unresolved reference 'users'.
e: ui/screens/search/OnlineSearchResult.kt:344:33 No parameter with name 'post' found.
e: ui/screens/search/OnlineSearchResult.kt:345:33 No parameter with name 'authorName' found.
e: ui/screens/search/OnlineSearchResult.kt:345:54 Unresolved reference 'name'.
e: ui/screens/search/OnlineSearchResult.kt:346:33 No parameter with name 'authorPicture' found.
e: ui/screens/search/OnlineSearchResult.kt:346:57 Unresolved reference 'picture'.
e: ui/screens/search/OnlineSearchResult.kt:347:33 No parameter with name 'liked' found.
e: ui/screens/search/OnlineSearchResult.kt:348:33 No parameter with name 'likeCount' found.
e: ui/screens/search/OnlineSearchResult.kt:349:33 No parameter with name 'commentCount' found.
e: ui/screens/search/OnlineSearchResult.kt:350:33 No parameter with name 'onOpenPost' found.
e: ui/screens/search/OnlineSearchResult.kt:351:33 No parameter with name 'onOpenAuthor' found.
e: ui/screens/search/OnlineSearchResult.kt:355:33 No parameter with name 'onPlaySong' found.
e: ui/screens/search/OnlineSearchResult.kt:355:33 No value passed for parameter 'item'.
e: ui/screens/search/OnlineSearchResult.kt:355:33 No value passed for parameter 'onMenu'.
e: ui/screens/search/OnlineSearchResult.kt:355:33 No value passed for parameter 'onOpen'.
e: ui/screens/search/OnlineSearchResult.kt:355:33 No value passed for parameter 'onPlay'.
e: ui/screens/search/OnlineSearchResult.kt:355:33 No value passed for parameter 'user'.
e: ui/screens/search/OnlineSearchResult.kt:430:69 Cannot access 'val state: MutableStateFlow<SocialState>': it is private in 'com.mochyy.mochymusic.social.SocialRepository'.
e: ui/screens/search/OnlineSearchResult.kt:430:81 Unresolved reference 'users'.
e: ui/screens/search/OnlineSearchResult.kt:440:52 Unresolved reference 'name'.
e: ui/screens/search/OnlineSearchResult.kt:441:55 Unresolved reference 'picture'.
e: ui/screens/search/OnlineSearchResult.kt:447:56 Unresolved reference 'name'.
e: ui/screens/search/OnlineSearchResult.kt:578:69 Cannot access 'val state: MutableStateFlow<SocialState>': it is private in 'com.mochyy.mochymusic.social.SocialRepository'.
e: ui/screens/search/OnlineSearchResult.kt:578:81 Unresolved reference 'users'.
e: ui/screens/search/OnlineSearchResult.kt:588:52 Unresolved reference 'name'.
e: ui/screens/search/OnlineSearchResult.kt:589:55 Unresolved reference 'picture'.
e: ui/screens/search/OnlineSearchResult.kt:595:56 Unresolved reference 'name'.
e: ui/screens/search/OnlineSearchResult.kt:655:69 Cannot access 'val state: MutableStateFlow<SocialState>': it is private in 'com.mochyy.mochymusic.social.SocialRepository'.
e: ui/screens/search/OnlineSearchResult.kt:655:81 Unresolved reference 'users'.
e: ui/screens/search/OnlineSearchResult.kt:665:52 Unresolved reference 'name'.
e: ui/screens/search/OnlineSearchResult.kt:666:55 Unresolved reference 'picture'.
e: ui/screens/search/OnlineSearchResult.kt:672:56 Unresolved reference 'name'.
e: ui/screens/social/SocialFeedKit.kt:226:41 Unresolved reference 'text'.
e: ui/screens/social/SocialFeedKit.kt:227:39 Unresolved reference 'sp'.
e: ui/screens/social/SocialFeedKit.kt:235:39 Unresolved reference 'sp'.
e: ui/screens/social/SocialFeedKit.kt:250:36 Unresolved reference 'text'.
e: ui/screens/social/SocialFeedKit.kt:261:18 Unresolved reference 'aspectRatio'.
e: ui/screens/social/SocialFeedKit.kt:270:26 Unresolved reference 'fillMaxSize'.
e: ui/screens/social/SocialFeedKit.kt:280:26 Unresolved reference 'height'.
e: ui/screens/social/SocialFeedKit.kt:304:43 Unresolved reference 'sp'.
e: ui/screens/social/SocialFeedKit.kt:312:43 Unresolved reference 'sp'.
e: ui/screens/social/SocialFeedKit.kt:322:26 Unresolved reference 'fillMaxSize'.
e: ui/screens/social/SocialFeedKit.kt:332:41 Unresolved reference 'text'.
e: ui/screens/social/SocialFeedKit.kt:333:39 Unresolved reference 'sp'.
e: ui/screens/social/SocialFeedKit.kt:335:41 Unresolved reference 'sp'.
e: ui/screens/social/SocialFeedKit.kt:352:64 Unresolved reference 'text'.
e: ui/screens/social/SocialFeedKit.kt:360:32 Unresolved reference 'text'.
e: ui/screens/social/SocialFeedKit.kt:368:32 Unresolved reference 'text'.
e: ui/screens/social/SocialFeedKit.kt:382:33 Unresolved reference 'text'.
e: ui/screens/social/SocialFeedKit.kt:383:31 Unresolved reference 'sp'.
e: ui/screens/social/SocialFeedKit.kt:395:37 Unresolved reference 'text'.
e: ui/screens/social/SocialFeedKit.kt:396:35 Unresolved reference 'sp'.
e: ui/screens/social/SocialFeedKit.kt:403:35 Unresolved reference 'sp'.
e: ui/screens/social/SocialFeedScreens.kt:186:18 Property delegate must have a 'getValue(Nothing?, KProperty0<ERROR CLASS: Cannot infer argument for type parameter T>)' method. None of the following functions is applicable:
e: ui/screens/social/SocialFeedScreens.kt:186:21 Cannot infer type for type parameter 'T'. Specify it explicitly.
e: ui/screens/social/SocialFeedScreens.kt:186:31 Unresolved reference 'statuses'.
e: ui/screens/social/SocialFeedScreens.kt:186:40 Cannot infer type for type parameter 'T'. Specify it explicitly.
e: ui/screens/social/SocialFeedScreens.kt:187:17 Property delegate must have a 'getValue(Nothing?, KProperty0<ERROR CLASS: Cannot infer argument for type parameter T>)' method. None of the following functions is applicable:
e: ui/screens/social/SocialFeedScreens.kt:187:20 Cannot infer type for type parameter 'T'. Specify it explicitly.
e: ui/screens/social/SocialFeedScreens.kt:187:30 Unresolved reference 'friends'.
e: ui/screens/social/SocialFeedScreens.kt:187:38 Cannot infer type for type parameter 'T'. Specify it explicitly.
e: ui/screens/social/SocialFeedScreens.kt:262:94 Unresolved reference 'text'.
e: ui/screens/social/SocialFeedScreens.kt:776:41 Unresolved reference 'width'.
e: ui/screens/social/SocialFeedScreens.kt:792:34 Unresolved reference 'border'.
e: ui/screens/social/SocialFeedScreens.kt:805:41 Unresolved reference 'text'.
e: ui/screens/social/SocialFeedScreens.kt:806:39 Unresolved reference 'sp'.
e: ui/screens/social/SocialFeedScreens.kt:808:36 Unresolved reference 'TextOverflow'.
e: ui/screens/social/SocialFeedScreens.kt:819:41 Unresolved reference 'width'.
e: ui/screens/social/SocialFeedScreens.kt:825:30 Unresolved reference 'border'.
e: ui/screens/social/SocialFeedScreens.kt:838:41 Unresolved reference 'text'.
e: ui/screens/social/SocialFeedScreens.kt:839:39 Unresolved reference 'sp'.
e: ui/screens/social/SocialFeedScreens.kt:841:36 Unresolved reference 'TextOverflow'.
e: ui/screens/social/SocialFeedScreens.kt:847:21 Argument type mismatch: actual type is 'Map.Entry<uninferred K (of fun <K, V> Map.Entry<K, V>.copy), uninferred V (of fun <K, V> Map.Entry<K, V>.copy)>', but 'Color' was expected.
e: ui/screens/social/SocialFeedScreens.kt:847:29 Unresolved reference 'text'.
e: ui/screens/social/SocialFeedScreens.kt:847:34 Cannot infer type for type parameter 'K'. Specify it explicitly.
e: ui/screens/social/SocialFeedScreens.kt:847:34 Cannot infer type for type parameter 'V'. Specify it explicitly.
e: ui/screens/social/SocialFeedScreens.kt:847:34 This declaration needs opt-in. Its usage must be marked with '@kotlin.ExperimentalStdlibApi' or '@OptIn(kotlin.ExperimentalStdlibApi::class)'
e: ui/screens/social/SocialFeedScreens.kt:869:46 Cannot access 'val feed: SocialFeed': it is private in 'com.mochyy.mochymusic.ui.screens.social.SocialFeedViewModel'.
e: ui/screens/social/SocialProfileScreen.kt:527:82 Unresolved reference 'text'.
e: ui/screens/social/SocialProfileScreen.kt:528:35 Unresolved reference 'sp'.
e: ui/screens/social/SocialProfileScreen.kt:541:39 Unresolved reference 'sp'.
e: ui/screens/social/SocialProfileScreen.kt:627:34 Unresolved reference 'clickable'.
e: ui/screens/social/SocialProfileScreen.kt:633:105 Unresolved reference 'text'.
e: ui/screens/social/SocialProfileScreen.kt:662:50 Unresolved reference 'aspectRatio'.
e: ui/screens/social/SocialProfileScreen.kt:664:50 Unresolved reference 'clickable'.
e: ui/screens/social/SocialProfileScreen.kt:677:114 Unresolved reference 'text'.
e: ui/screens/social/SocialProfileScreen.kt:678:67 Unresolved reference 'sp'.
e: ui/screens/social/SocialProfileScreen.kt:697:59 Unresolved reference 'title'.
e: ui/screens/social/SocialProfileScreen.kt:697:86 Unresolved reference 'artist'.
e: ui/screens/social/SocialProfileScreen.kt:732:74 Unresolved reference 'text'.
e: ui/screens/social/SocialProfileScreen.kt:733:27 Unresolved reference 'sp'.
e: ui/screens/social/SocialProfileScreen.kt:739:27 Unresolved reference 'sp'.
e: ui/screens/social/SocialProfileScreen.kt:79:9 Unresolved reference 'LaunchedEffect'.
```
