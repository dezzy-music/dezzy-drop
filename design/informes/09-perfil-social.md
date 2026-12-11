# Informe: Encargo 09 — La red social dentro de tu perfil

## Estado de compilación
- **Último intento**: `.\gradlew.bat :app:assembleArm64FossRelease --console=plain --max-workers=1`
- **Resultado**: Se corrigieron los 4 errores iniciales de compilación (`ProfileMorphState(startOpen = true, scope = morphScope)`, imports `showEditProfileSheet` y `AsyncImage` en `ProfileScreen.kt`, y `socialRepository.refresh()` en `UserProfileViewModel.kt`). En la siguiente ejecución, `:app:compileArm64FossReleaseKotlin` completó la compilación sin errores de código y falló en la fase de escritura de salida (`JvmWriteOutputsPhase`) por **espacio en disco insuficiente en `C:`** (`java.io.IOException: Espacio en disco insuficiente`).
- **Pendiente de usuario**: liberar espacio en `C:` (por ejemplo, borrando builds/cachés antiguos o archivos temporales) y volver a lanzar `.\gradlew.bat :app:assembleArm64FossRelease --console=plain --max-workers=1`.

---

## Parte 1 — La tarjeta lleva tu portada
- **Estado**: Hecha y auditada.
- **Cambios**:
  - `app/src/main/kotlin/com/mochyy/mochymusic/ui/screens/setup/onboarding/ProfileIdCard.kt:110-143`: parámetros opcionales `bannerUrl`, `bannerVideoUrl`, `bannerKey`. Si `!silver` y hay portada, dibuja `CoverMedia` recortado a `22.dp` con un degradado horizontal oscuro (`0.55f → 0.15f`) encima para mantener la legibilidad del texto. La versión `silver`, el giro a Recap y la hoja de perfiles no cambian.
  - `app/src/main/kotlin/com/mochyy/mochymusic/viewmodels/UserProfileViewModel.kt:42-78`: inyecta `SocialRepository` y `SocialFeed` por Hilt (sin abrir otra conexión a relays) y expone `socialPubkey`, `socialProfile`, `socialFollowersCount`, `socialFollowingCount`, `unreadChats`, `privacy` y `myPosts`.
  - `app/src/main/kotlin/com/mochyy/mochymusic/ui/screens/settings/ProfileScreen.kt:270-280,715`: pasa `bannerUrl`, `bannerVideoUrl` y `bannerKey` a `ProfileIdCard`.

## Parte 2 — El lápiz abre "Editar perfil" y botón "Ver perfil completo"
- **Estado**: Hecha y auditada.
- **Cambios**:
  - `app/src/main/kotlin/com/mochyy/mochymusic/ui/screens/settings/ProfileScreen.kt:702`: tocar `ProfileIdCard` abre `zoomOutState.showEditProfileSheet(...)` con el nombre y foto actuales. Mantener pulsado (`profileSheet.open(...)`) y deslizar hacia abajo (Recap) siguen igual.
  - `app/src/main/kotlin/com/mochyy/mochymusic/ui/screens/settings/ProfileScreen.kt:845,1380`: añadido `ViewFullProfileCard` entre la cabecera y `ListeningTimeCard` (tarjeta de `22.dp` con `pillActiveBg`/`pillActiveText`, foto de `44.dp`, título bold, subtítulo monoespaciado con conteo de publicaciones y seguidores —o `"Crea tu perfil social"` si no hay cuenta— y círculo con `chevron_right_px`), llamando a `profile.open()`.
  - Se retiró `SocialEntryCard` de `ProfileScreen.kt` (sin borrar `SocialEntry.kt`) y `SocialHomeChatsButton` de `app/src/main/kotlin/com/mochyy/mochymusic/ui/screens/HomeScreen.kt:1915` (sin borrar `SocialHomeRow.kt`).
  - Textos añadidos en `values/profile_strings.xml:68-81` y `values-es/profile_strings.xml:71-84`.

## Parte 3 — Editar perfil con portada y cuenta privada
- **Estado**: Hecha y auditada.
- **Cambios**:
  - `app/src/main/kotlin/com/mochyy/mochymusic/social/SocialRepository.kt:84,354-409`: expone `followers` y extrae `saveEditedProfile(...)` como función compartida entre `SocialEditViewModel.save` (`app/src/main/kotlin/com/mochyy/mochymusic/ui/screens/social/SocialEditViewModel.kt:114`) y `UserProfileViewModel.saveSocialProfile` (`UserProfileViewModel.kt:80`).
  - `app/src/main/kotlin/com/mochyy/mochymusic/ui/screens/profile/EditProfileSheet.kt:75-466`: cambia "foto de perfil" por "foto y portada" (`EditablePhotoAndCover` con vista previa de `132.dp`, foto circular solapada de `86.dp`, lápiz en ambas, recortador para foto y `PickVisualMedia.ImageAndVideo` para portada), añade sección "privacidad" con `AppSwitch` y hoja de aviso `social_private_sheet_*`, atenúa portada y privacidad si no hay cuenta social (enlazando a `SocialRoutes.Welcome`), y en "Listo" publica en la red social sin cerrar la hoja si falla la subida.

## Parte 4 — El perfil completo y consulta de publicaciones
- **Estado**: Hecha y auditada.
- **Consulta nueva de publicaciones**:
  - `app/src/main/kotlin/com/mochyy/mochymusic/social/SocialFeed.kt:95-119`: añadidos `postsByAuthor(pubkey)` (lee del caché local ordenado por `createdAt` descendente) y `refreshAuthor(pubkey)` (`NostrFilter(authors = listOf(pubkey), kinds = listOf(Kinds.TEXT_NOTE), tags = mapOf("#t" to listOf(SocialUser.APP_TAG)), limit = 40)` fusionando resultados y conteos en `cache`).
- **Cambios en UI y navegación**:
  - `app/src/main/kotlin/com/mochyy/mochymusic/ui/screens/profile/UserProfilePage.kt:148-1020`: portada superior con `CoverMedia` y degradado, foto de `98.dp` manteniendo las coordenadas exactas del morph, botones superiores de vidrio (`R.drawable.social_messages` con globo de no leídos hacia `SocialRoutes.Chats` y menú de 3 puntos con tarjeta QR, ajustes, privacidad y cerrar sesión), tres cifras (publicaciones, seguidores, seguidos), píldora `Privada` si aplica, pestañas `R.drawable.grid_view` y `R.drawable.star` (arranca en publicaciones si hay alguna, si no en música), cuadrícula de 3 columnas (`2.dp`, `1:1`) enlazada a `social/post/{id}` o mensaje vacío, y tarjeta `"Crea tu perfil social"` cuando no hay cuenta.
  - `app/src/main/kotlin/com/mochyy/mochymusic/ui/screens/NavigationBuilder.kt:646`: la ruta `"social/me"` ahora abre `UserProfileScreenRoute(navController)` (los perfiles de otras personas siguen usando `SocialProfileScreen`).

## Parte 5 — Icono `social_messages` en toda la app
- **Estado**: Hecha y auditada (`chat_msg.xml` intacto).
- **Archivos tocados** (`R.drawable.chat_msg` → `R.drawable.social_messages`):
  - `SocialChatsScreen.kt:417`
  - `SocialFeedKit.kt:181`
  - `SocialHomeRow.kt:475`
  - `SocialProfileScreen.kt:141,312`
  - `SocialSettingsScreens.kt:91`
  - `ListenTogetherRoomScreen.kt:163`
  - `SongDnaShare.kt:206`
  - `TimeMachineShare.kt:238`

## Qué quedó sin usar (sin borrar)
- `SocialEntryCard` (`SocialEntry.kt`)
- `SocialHomeChatsButton` (`SocialHomeRow.kt`)
- `SocialEditScreen` (`SocialEditScreen.kt`)

## Qué probar en el teléfono (tras liberar espacio en C: y compilar el APK Release)
1. Sin portada, la tarjeta se ve gris como antes; con foto/video de portada se ve la foto o video en bucle sin sonido y sigue inclinándose con el teléfono.
2. Tocar la tarjeta abre "Editar perfil"; mantener pulsada abre la hoja de perfiles; deslizar hacia abajo abre Recap.
3. "Ver perfil completo" abre el perfil con la animación de siempre y atrás vuelve a la tarjeta.
4. En Editar perfil: cambiar portada (foto/video), activar "Cuenta privada" y pulsar Listo; ambos sitios muestran la portada nueva.
5. El perfil completo muestra cifras, cuadrícula de publicaciones, pestaña de estrella con música, botón de mensajes con no leídos y menú de 3 puntos.
6. En Inicio ya no aparece el botón de chats; en la página de la tarjeta ya no aparece "Tu red social".
7. Sin cuenta social, todo funciona sin fallos y muestra "Crea tu perfil social".
