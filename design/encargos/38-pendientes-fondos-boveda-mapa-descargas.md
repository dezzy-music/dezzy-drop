# Encargo 38: fondos, Bóveda con clave propia, mapa nuevo y descargas de sitios para adultos

Lee `AGENTS.md`. K = `app/src/main/kotlin/com/mochyy/mochymusic`. CS = `modules/cloudstream/`. No compiles, no git. Cambios mínimos. Strings nuevos en `values/` y `values-es/`. Sin cambios de BD salvo que sea imprescindible (avisar antes). Referencia visual: la pantalla de Inicio de Música, con el fondo de imagen visible y las imágenes que se funden con él sin bordes.

## 1. Videos: una capa negra tapa el fondo
El fondo de imagen sí se dibuja, pero algún contenedor de la sección Videos pinta negro puro encima. Encuéntralo y hazlo transparente:
- `K/ui/screens/video/VideosScreen.kt` y lo que hospeda
- el NavHost o Scaffold de video bajo `K/video/ui/`
- temas de video (`K/video/ui/theme`)
- `Surface` y `background(...)` en las raíces de las pantallas
- el `windowBackground` del host

Con tema claro ya funciona. Con fondo de imagen tiene que verse igual que Inicio de Música.


### Lo que muestran las capturas del usuario
En las dos pantallas la imagen de fondo se ve nítida **solo en la franja de la barra de estado**. Justo debajo (desde la barra superior hacia abajo) algo pinta encima:
- **Videos** (pestaña ▶, chips "Tus videos / Películas y series / Todo"): negro puro opaco en toda la pantalla, barra superior incluida.
- **Películas y series** (Dezzy Stream, "Catálogo HBO Max"): la imagen se ve, pero con una capa gris oscura semitransparente encima de toda la pantalla.

Como el corte coincide con el borde inferior de la barra de estado, el culpable es el **contenedor que hospeda esas pantallas** (el que respeta los insets), no las tarjetas. Revisa en este orden:
1. El `Scaffold` / `Surface` / `Box(background)` raíz de `K/ui/screens/video/VideosScreen.kt` y del NavHost de `K/video/ui/` (containerColor, `MaterialTheme` de video con `background` negro, `Modifier.background`).
2. El `AndroidView` / `FragmentContainerView` que mete CloudStream dentro de Videos: su `setBackgroundColor`, el `android:windowBackground` / `android:colorBackground` / `primaryBlackBackground` de los temas `DezzyStreamDark/Light` (CS `res/values/styles.xml`) y la raíz de `activity_main*.xml` y `fragment_home.xml` / `fragment_result.xml` de CS.
3. Un scrim o `statusBarsPadding` con fondo.

Compara con cómo Inicio de Música deja ver el fondo (`K/ui/screens/home/`) y copia ese patrón.

## 2. Dezzy Stream: capa gris y fundido de imágenes
- En el encargo 35 se puso `android:background="?attr/dezzyStreamGlassColor"` en la raíz de `CS/app/src/main/res/layout/fragment_home.xml` (línea 6) y de `fragment_result.xml` (línea 9). Eso deja una capa gris encima del fondo. Quítalo (vuelve a transparente) o déjalo en un tono casi invisible si hace falta legibilidad. Antes se veía bien.
- Las imágenes grandes (el hero del inicio y el banner de detalle) tienen que fundirse con el fondo como en Inicio de Música:
  - degradado inferior largo y suave hacia transparente sobre la imagen, sin línea ni corte
  - también un poco en los lados y arriba, si Inicio de Música lo hace (búscalo en `K/ui/screens/home/`)
- Revisa `hero_fade_bottom.xml` y `hero_fade_top.xml`. El degradado debe ir hacia el fondo real, no hacia un color sólido.

## 3. Bóveda con contraseña propia
En `K/` busca la Bóveda (menú lateral de Videos, "Bóveda").
- **Primera vez que se abre:** pedir crear un PIN o contraseña **propia de la Bóveda**, distinta a la del bloqueo del teléfono, y ofrecer activar la huella con `BiometricPrompt` solo como biométrico (BIOMETRIC_STRONG, sin la credencial del dispositivo).
- **Cada vez que se abre:** huella o esa contraseña.
- La contraseña se guarda solo como hash con sal (PBKDF2), usando EncryptedSharedPreferences o Keystore si ya están en el proyecto (búscalo). Nunca en texto plano ni en logs.
- Opción para cambiar la contraseña, pidiendo la actual.
- Si se olvida: explicar claramente que no hay forma de recuperarla sin borrar la Bóveda, y ofrecer borrarla con una confirmación.
- `FLAG_SECURE` en la pantalla de la Bóveda, para que no salga en recientes ni en capturas.

## 4. Mapa nuevo, open source
Mapas actuales: `K/ui/screens/social/SocialNearbyScreens.kt` (dibujado por zonas) y el "Mapa musical" de `K/ui/screens/experiences/ExperiencesScreen.kt`. Reemplazarlos por **MapLibre Native Android** (`org.maplibre.gl:android-sdk`, licencia BSD) con el estilo vectorial gratis de **OpenFreeMap** (`https://tiles.openfreemap.org/styles/liberty`, y "dark" o "positron" según el tema). No pide clave ni cuenta y usa datos de OpenStreetMap.
- Boceto aprobado: `design/mapa2-boceto.png` (+ `.html`). **Cambio pedido:** sin las líneas naranjas de la cuadrícula (se ve como cubo de Rubik). Las zonas se pintan como manchas de calor suaves y difuminadas (círculos con degradado radial / heatmap de MapLibre), sin bordes ni líneas; tu zona lleva un halo durazno suave.
- Atribución visible "© OpenStreetMap contributors · OpenFreeMap" (obligatoria).
- Mantener la privacidad del mapa social: solo zonas aproximadas, nunca la ubicación exacta.
- Si MapLibre no carga (sin internet), mostrar un estado vacío y no romper.
- Agregar la dependencia en `gradle/libs.versions.toml` y en `app/build.gradle.kts`. Ojo con el tamaño: solo la ABI que ya usa el proyecto.

## 5. Descargador universal: sitios para adultos
`K/downloader/LinkExtractor.kt` y `LinkDownloadWorker.kt` usan yt-dlp (youtubedl-android), que ya trae extractores de muchos sitios para adultos. Asegúrate de que nada los bloquee y de que funcionen:
- sin filtros de dominio
- `age_limit` sin restringir
- cookies y user-agent como en los demás sitios

El usuario pidió **quitar cualquier bloqueo**, sin interruptor +18. No había bloqueos en `downloader/` (grep de adult/nsfw/porn/age_limit vacío). Verifica que yt-dlp no reciba `--age-limit` ni filtros, y prueba con un enlace de un sitio para adultos conocido que el extractor lo reconozca. Opcional: botón "Guardar en Bóveda" al descargar.

## 6. Barra superior de Películas (Dezzy Stream) y foto de perfil
Captura del usuario: en Dezzy Stream la fila de arriba tiene ☰ y ★, pero la lupa y el avatar quedaron **una fila más abajo** (la barra fija `home_pinned_bar` del encargo 35, en CS `HomeFragment` / `fragment_home.xml`), y el avatar es **un círculo gris vacío**.
- Mueve la lupa y el avatar a **la misma fila** que ☰ y ★, alineados a la derecha, como en la barra de Videos (☰ ★ … 🔍 avatar). Que esa fila siga fija arriba al hacer scroll. Sin fila extra.
- El avatar tiene que mostrar **la foto real del usuario**, la que eligió al crear su perfil en Dezzy. Es la misma que ya sale en la barra de Videos y en Música. Hoy llega vacía. Revisa:
  - `K/movies/MoviesAppearance.kt`, donde se llena `StreamSkin.profile` desde `ProfilePicUriKey`
  - que la URI sea legible desde CS (un `content://` sin permiso persistente falla). Si hace falta, copia la imagen a un archivo interno o pásala como `File`/bitmap.
  - `CS/ui/StreamSkin.kt` y el código que pinta el avatar en la barra fija y en `AccountScreen`
  - que la foto se cargue también si `StreamSkin.profile` se fija después de crear la vista: observar o refrescar en `onResume`
- En Películas **solo la foto**, **sin banner** en esa barra. Quita cualquier banner o fondo gris mal colocado detrás del avatar o en la cabecera.
- **Videos no se toca** (su barra ya está bien). Solo en la pantalla de perfil o cuenta de Videos, si existe y no lo muestra, enseña el banner de Música. Si no hay pantalla de perfil en Videos, no crees una.

## Informe
`design/informes/38-pendientes-fondos-boveda-mapa-descargas.md` en español sencillo: qué cambió (archivo:línea), qué podría romperse, qué falta.
