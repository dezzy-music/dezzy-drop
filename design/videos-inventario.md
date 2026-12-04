# Inventario de Flow para migración a Dezzy

- **Repositorio origen**: `https://github.com/Flow-Tube/Flow` (GPL-3.0, A-EDev)
- **Commit clonado**: `d588d288c26e86a5e98de159b185aa8056ec3260`
- **Paquete origen → destino**: `io.github.aedev.flow` → `com.mochyy.mochymusic.video` (`app/src/main/kotlin/com/mochyy/mochymusic/video/`)

## Carpetas de `FLOW/app/src/main/java/io/github/aedev/flow/`

| Carpeta | Archivos | Líneas | Bloque destino | Notas |
|---|---:|---:|---|---|
| `di/` | 8 | 538 | Bloque B | Cualificadores propios para evitar choques con Hilt de Dezzy (`DatabaseProvider`, `OkHttpClient`, `ImageLoader`). Módulos que dependen de bloques C/D se habilitan en su bloque. |
| `network/` | 7 | 502 | Bloque B | Proxy, pool compartido, estado VPN. |
| `innertube/` | 166 | 18,032 | Bloque B | Cliente InnerTube propio de Flow (separado de `:providers:innertube` de Dezzy). |
| `extensions/` | 1 | 119 | Bloque B | Extensiones utilitarias. |
| `util/` | 1 | 43 | Bloque B | Utilidad general. |
| `utils/` | 58 | 8,218 | Bloque B | Incluye cifrado (`cipher/`), PoToken (`potoken/`), dispatcher, etc. |
| `platform/` | 11 | 526 | Bloque B | Memoria, `DeviceTier`, `HeapSampler`. |
| `data/model` | 13 | 636 | Bloque B | Modelos base de video/canal/playlist. |
| `data/innertube` | 2 | 599 | Bloque B | Adaptadores InnerTube. |
| `data/local` | 103 | 16,297 | Bloque B | Base de datos Room aparte (`dezzy_video.db`), entidades, DAOs y preferencias (`PlayerPreferences`). |
| `data/repository` | 16 | 2,351 | Bloque B | Repositorios principales (`YouTubeRepository`, `YouTubePlaylistRepository`). |
| `data/paging` | 9 | 672 | Bloque B | Fuentes Paging 3 (requiere `androidx.paging`). |
| `data/images` | 7 | 259 | Bloque B | Interceptores/utilidades de imágenes Coil. |
| `data/migration` | 1 | 68 | Bloque B | Migraciones internas de Flow. |
| `data/video` | 83 | 8,934 | Bloque C | Datos, descargas y subtítulos offline de video. |
| `data/search` | 1 | 24 | Bloque C | Búsqueda de videos. |
| `data/feed` | 1 | 58 | Bloque C | Feed de inicio. |
| `data/subscriptions` | 21 | 2,081 | Bloque C | Suscripciones y grupos. |
| `data/shorts` | 28 | 2,971 | Bloque C | Datos de Shorts. |
| `data/comments` | 3 | 448 | Bloque C | Comentarios de video. |
| `data/community` | 2 | 230 | Bloque C | Publicaciones de comunidad. |
| `data/engagement` | 8 | 524 | Bloque C | Return YouTube Dislike / SponsorBlock / DeArrow. |
| `data/contentfilter` | 13 | 1,582 | Bloque C | Filtros de contenido / AI list. |
| `data/recommendation` | 66 | 18,734 | Bloque C | Motor `FlowNeuroEngine` (usa `org/tartarus/snowball/` y `resources/neuro/`). |
| `data/download` | 5 | 569 | Bloque C | Gestión de descargas. |
| `data/playlist` | 4 | 531 | Bloque C | Playlists de video. |
| `data/stats` | 10 | 1,448 | Bloque C | Estadísticas / recap de video. |
| `data/profile` | 22 | 1,676 | Bloque C | Perfiles de Flow. |
| `data/backup` | 6 | 794 | Bloque C | Respaldo de datos de video. |
| `data/transcript` | 2 | 256 | Bloque C | Transcripciones. |
| `data/translation` | 2 | 303 | Bloque C | Traducción de subtítulos/comentarios. |
| `data/notes` | 2 | 202 | Bloque C | Notas sobre videos. |
| `data/wellbeing` | 2 | 160 | Bloque C | Límites diarios / descansos. |
| `data/audio` | 9 | 1,127 | Bloque C | Audio asociado a pistas de video. |
| `data/localmedia` | 24 | 1,841 | Bloque C | Videos locales y subtítulos locales. |
| `player/` | 275 | 34,744 | Bloque D | Reproductor ExoPlayer/Media3 de video, caché, Shorts pool, SponsorBlock, PiP. |
| `service/` | 24 | 3,985 | Bloque D | Servicio de reproducción en segundo plano aparte del de música de Dezzy. |
| `notification/` | 22 | 2,462 | Bloque D | Notificaciones de video/descargas/recordatorios. |
| `ui/components/` | 568 | 77,704 | Bloque E | Componentes Compose de Flow. |
| `ui/screens/` (selección video) | ~315 | ~42,000 | Bloque E | `home`, `search`, `channel`, `player`, `shorts`, `subscriptions`, `library`, `history`, `playlists`, `categories`, `notifications`, `post`, `recap`, `notes`, `playon` y ajustes de video dentro de `settings`. |
| `ui/utils/` | 10 | 372 | Bloque E | Utilidades de UI necesarias para las pantallas copiadas. |
| `ui/startup/` | 5 | 481 | Bloque E (si aplica) | Solo utilidades usadas por `home`/pantallas copiadas. |
| `data/music`, `data/newmusic`, `ui/screens/music` | 80 | 11,341 | No se copia | Dezzy ya tiene su reproductor de música. |
| `data/lyrics` | 38 | 4,577 | No se copia | Dezzy ya tiene letras. |
| `data/recognition`, `ui/screens/recognition` | 13 | 1,590 | No se copia | Dezzy ya tiene reconocimiento. |
| `data/scrobble` | 10 | 1,361 | No se copia | Dezzy ya tiene scrobbling. |
| `TvActivity.kt`, `ui/tv` | 39 | 4,417 | No se copia | Dezzy ya tiene soporte TV. |
| `sync/`, `sync2/`, `ui/screens/sync` | 171 | 21,543 | No se copia | No aplica a la pestaña de videos. |
| `discord/` | 3 | 79 | No se copia | Dezzy ya tiene Discord RPC. |
| `applock/` | 3 | 171 | No se copia | No aplica. |
| `widget/`, `ui/screens/widgets` | 56 | 4,831 | No se copia | No aplica. |
| `data/update`, `ui/screens/update` | 14 | 1,223 | No se copia | Dezzy ya tiene su actualizador. |
| `ui/screens/equalizer` | 6 | 1,408 | No se copia | Dezzy ya tiene ecualizador. |
| `ui/screens/crash`, `ui/screens/onboarding`, `ui/screens/lockscreen` | 19 | 3,007 | No se copia | No aplica. |
| `ui/theme/` | 18 | 1,874 | No se copia | La pestaña usa el `MaterialTheme` de Dezzy (solo se adaptan tokens si algún componente lo importa). |

Además, fuera de `io/github/aedev/flow/`:
- `org/tartarus/snowball/` (12 archivos Java, stemmers Snowball con licencia BSD) → se copia tal cual conservando su paquete y licencia (usado por `data/recommendation`).
- `app/src/main/resources/neuro/` (41 archivos `.txt` de diccionarios/frecuencias) → Bloque C.

## Dependencias nuevas requeridas por Flow (y peso aproximado)

Dezzy ya incluye Hilt, Room, Compose, Material 3, Coil (`coil-compose`, `coil-svg`, `coil-network-okhttp`), OkHttp, Ktor (`core`, `okhttp`, `content-negotiation`, `serialization-json`), Media3 1.7.1, WorkManager, DataStore, BouncyCastle, Timber, Brotli y Desugaring.

Las dependencias de Flow que faltan en Dezzy (para los bloques B–E) son:
1. `com.github.MetrolistGroup.quackjs:quackjs:0.1.4` (~1.2 MB con nativos QuickJS) — usada por `utils/cipher/` para descifrar firmas y parámetro `n` de YouTube.
2. `androidx.paging:paging-runtime-ktx:3.3.6` y `androidx.paging:paging-compose:3.3.6` (~250 KB) — usada por `data/paging/` y listas paginadas en `ui/screens/`.
3. `io.coil-kt.coil3:coil-video:3.3.0` y `io.coil-kt.coil3:coil-gif:3.3.0` (misma versión `coil = "3.3.0"` de Dezzy, ~120 KB) — usadas en miniaturas de video local y GIFs en comentarios/comunidad.
4. `io.ktor:ktor-client-encoding:3.6.0` (misma versión `ktor = "3.6.0"` de Dezzy, ~80 KB) — compresión HTTP en Ktor si la usa `network/` o `innertube/`.
5. `com.google.code.gson:gson:2.11.0` (~240 KB) — DTOs legados en Flow (si algún archivo copiado lo importa).
6. `androidx.media3:media3-datasource:1.7.1`, `media3-muxer`, `media3-inspector` — `media3-datasource` viene transitivamente con `media3-exoplayer`; `muxer`/`inspector` solo si se usan en descargas/edición (Bloque C/D).
7. `androidx.graphics:graphics-shapes:1.0.1` (~90 KB) — formas expresivas si `ui/components` las importa.

## Conflictos detectados con Dezzy

1. **Hilt / DI**:
   - `Flow/di/DownloadModule.kt` provee `DatabaseProvider` sin calificador; Dezzy ya provee `DatabaseProvider` en `AppModule.kt`. Se califica el de Flow.
   - `Flow/di/NetworkModule.kt` provee `OkHttpClient` sin calificador; se califica para aislarlo.
   - `Flow/di/AppModule.kt` provee `ImageLoader`; Dezzy ya implementa `SingletonImageLoader.Factory` en `App.kt`. Se califica o delega al de Dezzy.
   - `Flow/di/DatabaseModule.kt` referencia DAOs de módulos excluidos (`RecognitionHistoryDao`, `SyncLogDao`, `SyncPeerDao`, `MusicGraphDao`); se omiten esos DAOs y entidades excluidas.
2. **Base de datos Room**:
   - `AppDatabase` de Flow (`flow_database`) se renombra/aisla a `dezzy_video.db` con su propia carpeta de esquemas o `exportSchema = false` para no tocar `schemas/` ni la BD de música de Dezzy.
3. **minSdk 24 vs 26**:
   - Dezzy tiene `minSdk = 24`; Flow asume `minSdk = 26`. Cualquier llamada API 26+ (p. ej. `NotificationChannel`, `java.nio.file`, `Instant`, `AdaptiveIconDrawable`, `PictureInPictureParams`, `AudioFocusRequest`) se protege con `Build.VERSION.SDK_INT >= Build.VERSION_CODES.O` (desugaring cubre `java.time`).
4. **Kotlin 2.3.10 vs 2.4.10 y Media3 1.7.1 vs 1.11.0**:
   - Se mantiene Kotlin 2.3.10 y Media3 1.7.1 en Dezzy; se adapta cualquier API nueva de Media3 1.11.0 en los bloques C/D si aparece.
5. **Dos clientes InnerTube y dos reproductores**:
   - El InnerTube de Flow vive en `com.mochyy.mochymusic.video.innertube` (sin tocar `:providers:innertube`).
   - En Bloque D, el servicio de video se registra aparte y pausa el reproductor de música de Dezzy al iniciar reproducción.
