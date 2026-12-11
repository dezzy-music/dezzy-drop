# Informe 23: descargador universal y videos del teléfono

## Qué funciona (según el código; compila, pero no se probó en un teléfono)
- Enlaces de YouTube (youtube.com, youtu.be, shorts, music.youtube.com) van a la cola de descargas de Flow
  (`DownloadController`), con sus calidades. Si Flow falla, se intenta con yt-dlp.
- Otros sitios van por yt-dlp (youtubedl-android + FFmpeg). Se actualiza solo en segundo plano (como máximo una vez por semana); si falla, usa la versión incluida.
- Nunca se bajan formatos con marca de agua (se descartan los marcados como watermark, en todos los sitios).
- Calidades reales con peso, solo audio (MP3 320, M4A, Opus), "Guardar como canción", elegir varias publicaciones.
- Descarga con WorkManager, notificación con "Cancelar", se reanuda al volver internet.
- Pinterest: imágenes por el camino simple (`og:image`, cambiada a `/originals/`), se guardan en Pictures/Dezzy, con botón "Usar como fondo de pantalla". Los videos de Pinterest los baja yt-dlp.
- Importar videos del teléfono (archivos sueltos o carpeta) a Movies/Dezzy; se ven en la pestaña Videos y se abren en el reproductor de Flow.
- Créditos de yt-dlp, youtubedl-android, FFmpeg y gallery-dl en el README y en Acerca de.
- Sin cambios en la base de datos.

## Qué se dejó fuera y por qué
- **gallery-dl no está integrado.** Tableros completos y otros sitios de imágenes no se pueden bajar. Integrarlo limpio exigiría empaquetar el módulo en el Python de youtubedl-android, y no hay una forma limpia comprobada; el encargo dice parar y explicarlo. Ojo: el crédito de gallery-dl ya está en README y Acerca de, pero hoy la app no lo usa. Decide si lo dejas o lo quitas.
- Tamaño extra del APK arm64: no se midió (no se armó APK).

## Falta probar en el teléfono
- Pegar y compartir enlaces de YouTube, TikTok, Instagram, X, Pinterest, y comprobar que no hay marca de agua.
- Descarga con la app cerrada, cancelar, pausa sin internet.
- Importar videos y carpeta, abrirlos en el reproductor, "Tus videos" sin internet.
- Guardar como canción, fondo de pantalla.
- Hilt: la comprobación de compilación no lo ve; el código usa un punto de entrada (`DownloadDependencies`), conviene verificar con un APK.

## Compilación
`./gradlew :app:compileArm64FossDebugKotlin`: BUILD SUCCESSFUL in 22m 12s.

## Archivos
Carpeta `downloader/` (LinkExtractor, LinkDownloaderUi, LinkDownloadWorker, LocalVideoImport), `downloader_strings.xml` (values y values-es), build.gradle.kts, AndroidManifest.xml, MainActivity, NavigationBuilder, LibraryHomeScreen, LibraryLocalTab, AboutSheet, README y varios archivos de `video/`.
