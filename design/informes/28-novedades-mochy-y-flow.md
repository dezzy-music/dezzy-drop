# 28 · Novedades de Mochy y Flow

Rama `dezzy-novedades`, creada desde `dezzy-social-llamadas` en `5fb0f047`. Se fusionaron 191 cambios de Mochy hasta `9c90c46d`. El clon de Flow avanzó de `d588d28` a `495897b` y se usó como referencia para adaptar los cambios de Videos.

## Cambios incorporados

- **Mochy.** Cambios del reproductor de música, pantalla de bloqueo, letras de notificación, transferencias y copias, Discord, búsqueda por servicio, ajustes en cuadrícula, administración de fuentes y módulos, y efectos de vidrio. La base musical avanza de 47 a 48 con la migración de Mochy que añade la fecha de letras pendientes.
- **Flow.** Aviso de directos sin hora, búsqueda y filas de video, Shorts que respetan el ajuste del reproductor, captura de fotogramas, opción para marcar un video como visto, pantalla dividida y panel ancho con chat y comentarios que se pueden cerrar. AV1 por software queda detrás de las opciones aptas para el dispositivo. DeArrow mantiene el último resultado mientras lo actualiza.
- **Suscripciones y descargas.** La actualización mantiene duraciones conocidas y consulta la pestaña de videos del canal para completar las que faltan. Se puede actualizar a mano. Las listas permiten elegir entre video y audio. Se respeta el permiso de la carpeta elegida y se conserva la ubicación visible para Android 8–10.
- **Rendimiento.** Se reduce la memoria de las páginas de canales y del progreso de reproducción. Se aplicaron los ajustes de batería que encajan con Videos, como la planificación de tareas de fondo, el guardado de progreso y los sondeos de espera.

## Choques de la fusión

Git marcó 93 archivos en conflicto. Las resoluciones por zona fueron las siguientes.

| Zona | Resolución |
| --- | --- |
| README y Gradle | Se conservaron los créditos del fork, incluido el README en español. Se sumaron créditos de Mochy. La aplicación conserva su identificador, versión, firma y dependencias de Videos y CloudStream. Se excluyeron los cambios de CI. |
| Arranque, navegación y tema | Se mantuvieron Inicio social, Videos, el descargador de enlaces, llamadas y la paleta de Dezzy. Se incorporaron los cambios de arranque y navegación compatibles de Mochy. |
| Copias y módulos | Se conservaron los ajustes de Dezzy en el gestor y el trabajador de copias y en la tienda. Se sumaron la recuperación de sincronización y el soporte de paquetes y fuentes de Mochy. |
| Música y notificaciones | Se combinaron los cambios del servicio y el control de audio con DJ, las llamadas y las sesiones compartidas de Dezzy. Se conservaron el icono elegido por el usuario, las fuentes locales y la adaptación a Media3 en la respuesta de DRM. |
| Componentes de interfaz | Se conservaron los colores y estilo de Dezzy en tarjetas, menús, ventanas, carruseles, letras, hojas del reproductor, artista y recapitulación. Se sumaron cambios compatibles de animaciones y presentación de Mochy. |
| Búsqueda y recomendaciones | Se mantuvieron los resultados de personas, publicaciones y Videos, la portada de géneros y Tus mixes. Se adaptaron al catálogo de Mochy y a su selector de fuentes. |
| Ajustes, dispositivos y perfil | Se conservaron la piel del perfil, los accesos de DJ y Dezzy Connect y el Laboratorio de Audio. Se incorporó la cuadrícula de Mochy. La nueva integración de dispositivos y el administrador de fuentes sustituyeron sus paneles anteriores. |
| Recursos y pantallas sustituidas | Se retiraron las imágenes antiguas de migración y tienda sin referencias y los recursos de su pantalla sustituida. Se integraron los recursos publicados por Mochy y se conservaron las claves que usan las funciones propias de Dezzy. |

- `App`, `MainActivity`, `HomeScreen`, `Theme` y `PreferenceKeys` mezclan las rutas y el tema de Dezzy con el arranque y las nuevas opciones de Mochy.
- `CloudBackupManager`, `CloudBackupWorker`, `BackupScreen` y `BackupScheduleCards` conservan el aspecto y los ajustes previos y suman las opciones de copia. `ModuleFeed` conserva la URL configurada por el fork. `FindModulesSheet`, `ModuleCards`, `ModuleList` y `ModulesScreen` se adaptaron a la instalación de paquetes de Mochy.
- `MusicService`, `DynamicResolvingMediaSource`, `IslandLyrics`, `CrossmixSettingsScreen`, `MorphingCover`, `PlayerBackgroundStyles`, `StyleKit`, `ProviderLogo`, `InfoSheetKit`, `StreamInfoSheet`, `MenuSheet` y `SleepTimerSheet` conservan las opciones de audio y el aspecto de Dezzy donde chocaban. El temporizador vuelve a enviar sus cambios al dispositivo controlado.
- `FrostedGlass`, `GlassKit`, `RevealOnAppear`, `HeroCarousel`, `HomeCards`, `Menu`, `PopupSheet`, `PlaylistSheetKit`, `PlaylistDetail`, `SettingsGroup`, `SubSettingsScaffold` y `ArtistDesign` combinan los componentes de Mochy con la paleta de Dezzy.
- `AudioLabKit`, `AudioLabScreen`, `AudioQualityScreen`, `LabHeaderCard`, `CustomisationIcons`, `FontCustomizerSheet`, `MochySettingsScreen`, `ExperimentalSettingsScreen`, `DeveloperSpaceScreen`, `ControllingPill`, `DevicesKit`, `DiscordPreview` e `IntegrationRow` conservan la presentación propia y usan la navegación nueva donde corresponde.
- `ProfileScreen`, `EditProfileSheet`, `ProfileSheetHost`, `ProfileIdCard`, `IdCardBack` y `RewrapCard` conservan la marca y la tarjeta de Dezzy. Se adaptó la consulta del perfil al catálogo nuevo y se añadió el control de actividad de la animación.
- `SearchScreen`, `SearchDesign`, `OnlineSearchResult`, `GenreScreen`, `OnlineSearchViewModel` y `MoodAndGenresViewModel` mantienen las pestañas y el contenido de Dezzy. El selector y los resultados de servicios externos usan el catálogo de Mochy.
- `ProviderOrder`, `LyricsProviderSortSheet`, `RemoteControlSheet`, `RemoteSettings`, `SpotifyScreen`, `migration_mascot.webp`, `modules_bar_mochy.webp` y `move_strings.xml` quedaron fuera tras comprobar que sus usos pasan a los componentes nuevos.

## Qué quedó fuera

Del lado de Flow se excluyeron el reproductor de música, letras, radio, reconocimiento, vistas de artistas, traducciones de Weblate y CI. La barra de audio y la sincronización de dispositivos dependen de componentes que no están en Dezzy. La integración de Discord de Mochy ya permite cambiar el tipo de actividad, el texto y los botones, así que se conservó esa implementación. La pulsación prolongada para cambiar la velocidad recibió el ajuste táctil de Flow. Quedaron pendientes el cambio en la tasa del decodificador durante ese gesto y el atajo de teclado que depende de él.

## Comprobaciones

- Se usó `./gradlew :app:compileArm64FossDebugKotlin`. Los intentos iniciales señalaron incompatibilidades de la fusión en componentes de interfaz, búsqueda y perfil, y dos recursos de descargas faltantes. Se corrigieron antes de repetir la tarea.
- En el manifiesto, la aplicación conserva `tools:replace="android:label"` y su etiqueta Dezzy. Se revisaron las entradas nuevas del reproductor de bloqueo y del proceso aislado de paquetes. Los manifiestos revisados de Google Play Services carecen de etiqueta de aplicación. La revisión de XML tampoco encontró componentes ni claves de texto duplicadas dentro de un idioma.
- Las reglas de ProGuard conservan las de Dezzy, incluidas las de `java.beans`, y suman las de los paquetes, el catálogo y los tipos compartidos de Mochy.
- La revisión de Hilt incluyó el enlace entre la aplicación y el filtro de Videos, el acceso a preferencias desde los modelos de pantalla y el servicio aislado de paquetes.
- Sin APK ni pruebas en teléfono. La caché de Gradle se conservó.
