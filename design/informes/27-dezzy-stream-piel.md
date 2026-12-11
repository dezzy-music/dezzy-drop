# Informe 27 · Dezzy Stream

## A · Torrents

Se conservó `torrentserver:7861970` y el reproductor original de torrents. El POM de esa versión respondió en JitPack. El script de publicación toma el SDK de la configuración local de Dezzy cuando falta la variable de entorno. Volví a registrar los enlaces `magnet:` para que los reciba el reproductor existente.

El archivo nativo arm64 de torrentserver ocupa 4,31 MiB comprimido dentro de su AAR. Esa cifra todavía no mide el aumento del APK.

Archivos: `scripts/build-cloudstream.sh` y el manifiesto de CloudStream. Se conservaron las reglas R8 de torrents que ya estaban en Dezzy.

## B · Nombre y créditos

Los textos base muestran «Dezzy Stream». Ajustes muestra el crédito a CloudStream junto al número de compilación. Siguen los créditos de Mochy y el enlace a la documentación de CloudStream. Las traducciones existentes conservan sus textos.

Archivos: `res/values/strings.xml` y `SettingsFragmentScreen.kt` de CloudStream.

## C · Menú lateral

Oculté las dos barras de CloudStream y moví sus cinco destinos al menú ☰. El lateral muestra las fuentes instaladas y señala en verde las que están activas. Atrás cierra el lateral.

Archivos: `MainActivity.kt`, `StreamDrawer.kt`, `activity_main.xml` y `activity_main_tv.xml` de CloudStream.

## D · Apariencia de Dezzy

Dezzy Stream toma el tema claro, oscuro y negro puro de Dezzy. Un `ComposeView` detrás de CloudStream dibuja el fondo personalizado o el de un módulo visual cuando corresponde. En Inicio también puede usar la primera portada como fondo desenfocado. Se cambiaron colores del tema para dejar pasar la imagen, se suavizaron los diálogos y se conservó el negro detrás del video.

Archivos: `MoviesAppearance.kt` y `App.kt` de Dezzy, `StreamSkin.kt`, `MainActivity.kt`, `CommonActivity.kt`, `DownloadedPlayerActivity.kt`, `ComposeFragment.kt`, estilos, fondos de diálogo y ajustes de apariencia de CloudStream.

## E · Videos de YouTube

Inicio usa el fondo de Dezzy o la primera miniatura desenfocada. Se dejaron transparentes las superficies de navegación y las páginas de suscripciones, Shorts y biblioteca. El lateral de Flow usa el vidrio de Dezzy, sin separador.

Archivos: `VideosScreen.kt`, `VideosDrawer.kt`, `FlowBackdrop.kt`, componentes de barra superior y pantallas de suscripciones, Shorts y biblioteca de Flow.

## Verificación

La publicación Maven de CloudStream dio `BUILD SUCCESSFUL` en 2 min 57 s, después de corregir un nombre que hacía que el menú confundiera un color con un drawable. La publicación se hizo al final, antes de lanzar el armado de release de Dezzy.

El APK anterior mide 152 885 283 bytes (145,80 MiB). Quedan por verificar el tamaño final y la prueba de torrents, navegación y temas en teléfono.
