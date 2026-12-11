# Informe 26 · CloudStream en Videos

## Bloque 0

La compilación Kotlin venía de dar `BUILD SUCCESSFUL`. Probé solo los dos cambios de versión pedidos en `gradle/libs.versions.toml`, Media3 1.9.3 y NewPipeExtractor v0.26.3. `./gradlew :app:compileArm64FossDebugKotlin` terminó con `BUILD FAILED`, 17 errores en seis archivos.

| Archivos | Qué cambió en Media3 |
| --- | --- |
| `DynamicResolvingMediaSource.kt` y `WidevineDrm.kt` | Las respuestas de activación y licencia deben devolver `MediaDrmCallback.Response`. Hoy la música devuelve los datos como `ByteArray`. |
| `Mp4Remuxer.kt` | Al guardar MP4, el contenedor espera su propio `BufferInfo`. |
| `VideoDecoderSupport.kt` | La comprobación del decodificador ahora pide un `Context`. |
| `VideoPlaybackResolver.kt` | El seguimiento de emisiones HLS pide un parámetro nuevo para ejecutar las peticiones. |
| `InactiveSlotLoadControl.kt` | El control de memoria y la precarga de Shorts ahora piden identificar cada reproductor. |

El cambio afecta reproducción con licencia, emisiones en directo, guardado de MP4 y precarga. Me detuve porque corregir y comprobar esas rutas supera un ajuste pequeño. Revertí las dos líneas a Media3 1.7.1 y NewPipeExtractor v0.25.2. El compilador no señaló errores en `MusicService`, `PrecisionSink`, `CustomEqualizerAudioProcessor` ni `CrossmixDirector`. No edité esos archivos ni Flow. Compose quedó declarado en 1.10.2, sin cambiar su configuración. No comprobé la versión resuelta de Compose con un APK nuevo.

## Bloque 0b

Actualicé Media3 a 1.9.3 y NewPipeExtractor a v0.26.3. Ajusté solo los seis archivos de la tabla. Las licencias siguen usando los mismos datos, el MP4 conserva tamaño, tiempo y marcas de cada fragmento, y el decodificador recibe el contexto de la app. HLS recibe el ejecutor que elige Media3 por defecto y Shorts pasa el identificador de cada reproductor al control de memoria y precarga.

`./gradlew :app:compileArm64FossDebugKotlin` terminó con `BUILD SUCCESSFUL` en 34 min 35 s.
El usuario confirmó que Media3 1.9.3 funciona en el teléfono.

## A · Inventario

El inventario registra los tamaños arm64 y las dependencias compartidas. Kotlin de Dezzy dio `BUILD SUCCESSFUL` en 4 min 43 s. Véase [26-inventario.md](26-inventario.md).

## B · Repositorio Maven local

CloudStream compiló con su propio Gradle 9.4.1 desde el commit `4e4ab08`. Sus módulos `app`, `library` y `shared` se publicaron con POM y metadatos en `modules/cloudstream/repo/`. `sh scripts/build-cloudstream.sh` regenera el repositorio. El APK y la firma independientes de CloudStream y el servidor de torrents quedaron fuera.

Gradle de CloudStream dio `BUILD SUCCESSFUL` en 17 min 47 s. La comprobación Kotlin de Dezzy dio `BUILD SUCCESSFUL` en 51 s.

## C · Conexión con Dezzy

Dezzy carga la biblioteca desde el Maven local e inicializa el contexto de CloudStream en su propia aplicación. La pantalla tiene fondo negro y acento rosa. Conserva los enlaces de repositorio, sin lanzador, sin actualizador de APK ni manejador de errores propio. `mediahome:video` quedó fuera; `tvprovider` se conserva por el límite de archivos del encargo.

Gradle de CloudStream dio `BUILD SUCCESSFUL` en 3 min 44 s. Kotlin de Dezzy dio `BUILD SUCCESSFUL` en 23 min 35 s.

## D · Películas y series

El chip está junto a «Tus videos» y abre la `MainActivity` de CloudStream como pantalla propia. Las actividades muestran el nombre y el logo de Dezzy. Se usó una etiqueta de recursos propia para que las traducciones de la biblioteca no cambien el nombre de Dezzy en el lanzador.

Gradle de CloudStream dio `BUILD SUCCESSFUL` en 54 s. Kotlin de Dezzy dio `BUILD SUCCESSFUL` en 24 min.

## E · Pausa entre reproductores

CloudStream pedía foco de audio, pero su aviso de pérdida de foco no tenía un consumidor que pausara la película. Se añadió una pausa explícita entre los dos reproductores, también cuando la canción está cargando. Se conserva el foco de audio de Android para las otras apps. La prueba en teléfono queda pendiente.

Gradle de CloudStream dio `BUILD SUCCESSFUL` en 39 s. Kotlin de Dezzy dio `BUILD SUCCESSFUL` en 16 min 25 s.

## F · Compatibilidad de extensiones en release

Se añadieron las reglas de R8 del encargo. También se verificó que los tres archivos nativos repetidos de NextLib son idénticos en las cuatro arquitecturas y se indicó al empaquetador que conserve una copia de cada uno.

Kotlin de Dezzy dio `BUILD SUCCESSFUL` en 48 s. La inspección con `dexdump` quedó pendiente porque el release se detuvo antes del empaquetado.

## G · Créditos

Se añadió el crédito a CloudStream en README, NOTICE y Acerca de. La copia local conserva la licencia GPL-3.0 y documenta el commit. La pantalla de repositorios explica que Dezzy no trae contenido y que las fuentes dependen de las extensiones que se agreguen.

Gradle de CloudStream dio `BUILD SUCCESSFUL` en 47 s. Kotlin de Dezzy dio `BUILD SUCCESSFUL` en 16 min 47 s.

## APK y pruebas pendientes

`./gradlew :app:assembleArm64FossRelease` terminó con `BUILD FAILED` en 3 min 33 s en `:app:checkArm64FossReleaseAarMetadata`. Gradle encontró 15 incompatibilidades. Compose Android quedó en 1.12.0, Material3 Android en 1.5.0-alpha22 y Lifecycle Compose en 2.11.0. Estas bibliotecas requieren Android Gradle Plugin 9.1.0 o superior y Dezzy sigue en 9.0.0.

```text
Execution failed for task ':app:checkArm64FossReleaseAarMetadata'.
15 issues were found when checking AAR metadata:
Dependency 'androidx.compose.ui:ui-android:1.12.0' requires Android Gradle plugin 9.1.0 or higher.
This build currently uses Android Gradle plugin 9.0.0.
```

El APK de referencia del bloque A conserva su tamaño de 127 576 299 bytes (121,67 MiB) y su mismo SHA-256. La medición del APK con CloudStream y la comprobación de las seis clases del bloque F siguen pendientes.

En teléfono queda probar el chip, agregar un repositorio e instalar una extensión, comprobar que se llena Inicio, buscar, abrir una ficha, reproducir y descargar un episodio. También queda comprobar la pausa entre los reproductores y la música con ecualizador, crossfade y Sonido Dezzy, incluida la reproducción con licencia.

## Verificación con AGP 9.1.1

El catálogo de Dezzy quedó en AGP 9.1.1. El wrapper ya usaba Gradle 9.3.1, que cumple el mínimo. [Compatibilidad oficial](https://developer.android.com/build/releases/agp-9-1-0-release-notes)

`./gradlew :app:compileArm64FossDebugKotlin` dio `BUILD SUCCESSFUL` en 59 min 38 s.

`./gradlew :app:assembleArm64FossRelease` superó la comprobación de dependencias y terminó con `BUILD FAILED` en 8 min 35 s, en `:app:processArm64FossReleaseMainManifest`. La etiqueta `@string/dezzy_app_label` que añadí en el bloque D entra en conflicto con `@string/app_name` de `tinypinyin-lexicons-android-cncity:2.0.3`. Gradle señala `app/src/foss/AndroidManifest.xml:107` y sugiere que el manifiesto de la app declare `tools:replace="android:label"`. Esta pasada solo autorizó cambiar la versión de AGP, así que el manifiesto queda pendiente.

El APK anterior conserva sus 127 576 299 bytes (121,67 MiB) y el mismo SHA-256. No se produjo un APK nuevo para medir ni revisar con `dexdump`.
