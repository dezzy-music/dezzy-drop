# Inventario 26 · CloudStream en Videos

Fuente comprobada en la copia local, commit `4e4ab0848b455853c198e533392cbc7e491de469`. Los módulos Android salen de `app`, `shared` y `library`, con su Gradle 9.4.1, AGP 9.1.1, Kotlin 2.4.0 y JDK 17 para compilar.

| Grupo | Qué entra | Qué usa Dezzy |
| --- | --- | --- |
| Reproducción | Media3 1.9.3 con Cast, DASH, HLS, sesión y Cronet. NextLib 1.9.3-0.12.0 y PreviewSeekBar | Media3 1.9.3 del Bloque 0b, incluidos Cast, DASH, HLS y sesión. Tiene su propio decodificador FFmpeg |
| Extensiones y red | NiceHttp, OkHttp, Ktor, Jsoup, Ksoup, Jackson, Rhino, Gson, fuzzywuzzy, Zipline, Conscrypt, NewPipeExtractor v0.26.3, SafeFile y bibliotecas de criptografía | Ya tiene OkHttp, Ktor, Jsoup 1.22.1, Gson 2.11.0 y NewPipeExtractor v0.26.3. El catálogo local usa mayúsculas distintas en el grupo Maven de NewPipeExtractor |
| Interfaz y Android | Fragments, Navigation XML, View Binding, AppCompat, Material, ConstraintLayout, Preferences, Palette, biometría, lector de subtítulos, anime-db, selector de colores, OverlappingPanels, QR, WorkManager y Coil | Ya usa AndroidX, Lifecycle, Navigation, WorkManager y Coil 3.3.0 |
| Kotlin y Compose | Corrutinas, serialización, colecciones inmutables, DateTime, AtomicFU, Kotlinx IO y Compose Multiplatform 1.12.0 con Material 3 1.12.0-alpha03 | Usa Kotlin 2.3.10, corrutinas, serialización y Compose Android declarado en 1.10.2. En release se resolvió Compose Android 1.12.0, que requiere AGP 9.1.0 |

## Tamaño nativo estimado para arm64

Medido dentro de los AAR de Maven Central. El tamaño final depende de cómo se empaquete el APK.

| Biblioteca | Comprimido | Descomprimido |
| --- | ---: | ---: |
| NextLib Media3 Extension | 2,44 MiB | 5,28 MiB |
| NextLib MediaInfo | 3,34 MiB | 7,40 MiB |
| Zipline 1.27.0 | 0,40 MiB | 1,03 MiB |
| Conscrypt 2.5.2 | 0,78 MiB | 2,00 MiB |

NextLib repite tres archivos nativos entre sus dos AAR y sus copias coinciden byte por byte en las cuatro arquitecturas. Los nombres únicos suman alrededor de 3,45 MiB comprimidos. El bloque F conserva una copia de cada archivo repetido.

## Exclusiones previstas

- `desktopApp`, `docs` y la configuración de APK independientes quedan fuera de la copia para Dezzy.
- `torrentserver` solo entra al código Android por `Torrent.kt`. Se retira junto con su línea de dependencia en el bloque B.
- El icono de inicio del teléfono y TV, el actualizador, el manejador de errores y cualquier repositorio de fábrica se revisan al conectar el módulo.
- Quitar `tvprovider` excede el límite de tres archivos. Lo usan `AppContextUtils.kt` y `TvChannelUtils.kt`, con llamadas desde `MainActivity.kt` y `HomeFragment.kt`. Se conserva la biblioteca para compilar.
