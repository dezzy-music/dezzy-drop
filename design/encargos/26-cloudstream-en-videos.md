# Encargo 26: migrar CloudStream a Videos (películas, series y anime)

Igual que con Flow: el **código original de CloudStream** dentro de Dezzy. Su interfaz tal cual; solo cambian logo,
nombre y colores. Se entra desde un chip "Películas y series" en la pestaña Videos. Boceto: `design/cloudstream-boceto.html`.

Fuente ya clonada (revisada por Claude): `C:\Users\dezzy\antigravity\cloudstream`, commit `4e4ab08` (8 dic 2026), GPL-3.0.
**Usa ese commit fijo**; no actualices a otro durante el encargo.

Lee todo antes de empezar. Cada punto de abajo sale de revisar el código real; no es teoría.

---

## Lo que ya sabemos de CloudStream (y por qué importa)

1. **Las extensiones usan las clases de la app directamente.** `plugins/PluginManager.kt:611` carga cada `.cs3` con
   `PathClassLoader(filePath, context.classLoader)`: la extensión llama a clases de CloudStream (`com.lagradost.cloudstream3.*`,
   incluido el módulo `app`, no solo `library`) y a sus librerías (Kotlin, coroutines, NiceHttp, OkHttp, Jsoup, Ksoup,
   Jackson, Rhino, NewPipe, Gson, fuzzywuzzy). Por eso:
   - **Ningún nombre de paquete ni de clase de CloudStream se cambia.** Ni `CloudStreamApp`, ni `MainActivity`, ni
     `AcraApplication`, ni el `namespace` (`com.lagradost.cloudstream3`, así `R` queda igual).
   - **R8 no puede borrar ni renombrar nada de eso.** CloudStream se publica con `isMinifyEnabled = false` justo por esto;
     Dezzy sí achica en release. Es **el fallo más probable**: en debug todo funciona y en release las extensiones
     truenan con `ClassNotFoundException`/`NoSuchMethodError`.
2. **Tres módulos:** `library` (176 archivos, Kotlin Multiplatform con `expect/actual`), `shared` (71, Multiplatform)
   y `app` (270 .kt + 667 XML; Fragments + Navigation + XML, con 24 archivos en Compose).
3. **Usa herramientas más nuevas que Dezzy:** Kotlin 2.4.0 (Dezzy 2.3.10), AGP 9.1.1 (Dezzy 9.0.0), Media3 1.9.3
   (Dezzy 1.7.1), NewPipeExtractor v0.26.3 (Dezzy v0.25.2), Compose Multiplatform 1.12. Coil 3.3.0 es igual en ambos.
   Gradle sube solo a la versión más alta, así que **meter CloudStream cambia las librerías de la música de Dezzy**.
4. **Tiene su propia `Application` (`CloudStreamApp`).** Guarda el `context` en un estático que usan las extensiones
   (`getKey`/`setKey`). Dezzy ya tiene la suya (`App`, con Hilt), así que hay que inicializarlo a mano.
5. **Usa las preferencias por defecto** (`getDefaultSharedPreferences`, 70 lugares) y `rebuild_preference`.
   Dezzy no usa las preferencias por defecto: no chocan.
6. **Su manifiesto** trae su ícono de inicio (LAUNCHER y LEANBACK_LAUNCHER), esquemas `cloudstreamrepo://`,
   `cloudstreamapp://`, `magnet:`, etc., un `provider` con `${applicationId}.provider` (Dezzy usa `.FileProvider`:
   no chocan), servicios de descarga y un servidor de torrents nativo (`torrentserver`).

---

## Decisiones (ya tomadas; no las cambies)

- **Se abre como pantalla propia, no incrustada.** El chip "Películas y series" abre la `MainActivity` de CloudStream
  a pantalla completa, con su barra de abajo (Inicio, Buscar, Biblioteca, Descargas, Ajustes). Atrás regresa a Videos de
  Dezzy. Meter toda su navegación de Fragments dentro de un chip de Compose es frágil. Así funciona igual que en CloudStream.
- **Sin extensiones ni repositorios de fábrica.** Al abrir sin extensiones se ve su pantalla vacía y el botón para agregar
  repositorio. Al instalar una extensión, su Inicio se llena solo (es lo que CloudStream ya hace).
- **Sin ícono extra en el teléfono:** quita LAUNCHER y LEANBACK_LAUNCHER de su `MainActivity`. Deja los esquemas
  `cloudstreamrepo://` y `cloudstreamapp://`, así un enlace de repositorio abre Dezzy.
- **Sin TV**: quita LEANBACK_LAUNCHER y lo de `tvprovider` y `mediahome:video` si se puede sin tocar más de 3 archivos.
- **Torrents fuera**: no incluyas `torrentserver` (pesa mucho y es nativo). Si quitarlo obliga a tocar más que
  `ui/player/Torrent.kt` y la línea de la dependencia, déjalo y anótalo en el informe con lo que pesa.
- **Sin su manejador de errores**: no instales el `ExceptionHandler` de `CloudStreamApp`; Dezzy ya tiene el suyo (MochyCrash).
- **Sin actualizador propio, sin analítica.**

---

## Cómo se arma (la forma que no rompe a Dezzy)

**El código de CloudStream se compila con su propio Gradle, no con el de Dezzy.** Así no hay que subir Kotlin ni AGP de Dezzy.

1. Copia la fuente a `modules/cloudstream/` (con su `gradlew`, `gradle/libs.versions.toml` y `settings.gradle.kts`,
   sin `desktopApp` ni `docs`).
2. Ahí cambia `app` de `com.android.application` a `com.android.library` (mismo `namespace`). Quita `applicationId`,
   `versionCode`, firma, `applicationIdSuffix` y los `buildTypes`/`flavors` que solo sirven a una app.
3. Publica `library`, `shared` y `app` a un repositorio Maven de carpeta: `modules/cloudstream/repo/`
   (con `maven-publish`; así viajan sus dependencias en el POM). Haz un script `scripts/build-cloudstream.sh`
   que lo regenere con un solo comando.
4. En Dezzy: agrega ese repositorio en `settings.gradle.kts` (`maven { url = uri("modules/cloudstream/repo") }`)
   y `implementation("com.lagradost:cloudstream3-app:…")` (o como quede el nombre) en `app/build.gradle.kts`.
5. El paquete de CloudStream se queda `com.lagradost.cloudstream3`. Lo propio de Dezzy (el chip y el arranque) va en
   `com.mochyy.mochymusic.movies`.

Si el paso 2 o 3 no compila en el Gradle de CloudStream, detente y explica el error. No sigas con otro camino por tu cuenta.

---

## Por bloques (cada uno compila antes del siguiente)

**Bloque 0: subir las librerías de Dezzy primero, solas.** Antes de tocar CloudStream, en Dezzy sube solo esto:
Media3 1.7.1 → 1.9.3 y NewPipeExtractor v0.25.2 → v0.26.3. Compila, arma el APK de release y **anota en el informe**
qué tuviste que cambiar en `MusicService`, `PrecisionSink`, `CustomEqualizerAudioProcessor`, `CrossmixDirector` y
el reproductor de Videos (Flow). Si algo de la música no compila con 1.9.3 y el arreglo no es pequeño, **detente aquí** y
explícalo: es la parte que más puede romper la música. Compose: deja que Gradle resuelva; anota a qué versión quedó.

**A. Inventario** → `design/informes/26-inventario.md`: dependencias que entran, cuáles ya tiene Dezzy, tamaño aproximado
de cada nativa (nextlib, zipline, conscrypt) y lo que se quitó.

**B. Compilar CloudStream como librería** (pasos 1–3 de arriba) y publicar en `modules/cloudstream/repo/`.

**C. Conectar a Dezzy:**
- En `App.onCreate` de Dezzy, inicializar CloudStream: agrega en `CloudStreamApp` (companion) una función pública
  pequeña `fun initFromHost(app: Application)` que asigne `context` (hoy su `set` es privado). Es el único cambio de
  lógica en su `Application`.
- Manifiesto: registra sus activities, services, receivers y provider; quita LAUNCHER y LEANBACK; mantén sus permisos solo
  si Dezzy no los tiene ya (no dupliques).
- Tema: las activities de CloudStream usan su tema; cambia solo colores (fondo negro, acento de Dezzy) en sus `values/`
  de `colors.xml`/`themes.xml`. No toques `values-*` (traducciones).

**D. Chip "Películas y series"** en la pestaña Videos (junto a "Tus videos") que abre su `MainActivity`.
Logo y nombre: cambia su ícono y el texto "CloudStream" visible por "Dezzy" **solo en las pantallas**, nunca en paquetes.

**E. Dos reproductores:** si empieza una película, pausa la música de Dezzy (`PlayerConnection`), y si suena música,
pausa la película. Si CloudStream ya pide foco de audio y con eso basta, no agregues nada; compruébalo.

**F. R8 (obligatorio).** En `app/proguard-rules.pro` de Dezzy, mínimo:
```
-keep class com.lagradost.** { *; }
-keep class kotlin.** { *; }
-keep class kotlinx.** { *; }
-keep class okhttp3.** { *; }
-keep class okio.** { *; }
-keep class org.jsoup.** { *; }
-keep class com.fleeksoft.ksoup.** { *; }
-keep class com.fasterxml.jackson.** { *; }
-keep class org.mozilla.** { *; }
-keep class org.schabi.newpipe.** { *; }
-keep class com.google.gson.** { *; }
-keep class me.xdrop.fuzzywuzzy.** { *; }
-keepattributes Signature,*Annotation*,InnerClasses,EnclosingMethod,RuntimeVisible*
```
Después del APK de release, **comprueba que siguen enteras** con `apkanalyzer dex packages` (o `dexdump`):
`com.lagradost.cloudstream3.MainAPI`, `com.lagradost.cloudstream3.plugins.CloudstreamPlugin`,
`com.lagradost.cloudstream3.utils.ExtractorApiKt`, `com.lagradost.nicehttp.Requests`, `org.jsoup.Jsoup`,
`kotlin.collections.CollectionsKt`. Pega la salida en el informe.

**G. Créditos (AGENTS.md regla 1):**
- Cada archivo de `modules/cloudstream/` conserva su aviso. Agrega el `LICENSE` de CloudStream en esa carpeta y un
  `README.md` corto: "Código de CloudStream (recloudstream), GPL-3.0, commit 4e4ab08, cambios: …".
- `NOTICE`: sección para CloudStream. README de Dezzy: en la lista de créditos (sin tocar el bloque `mochy-credit`).
- Acerca de: "Películas y series basadas en CloudStream" (en `res/values/`).
- En su pantalla de agregar repositorio, texto visible: "Dezzy no trae contenido. Lo que veas depende de las extensiones
  que agregues."

Si un bloque no compila, deshaz solo ese bloque, detente y explícalo.

---

## Comprobar (todo, en este orden)
1. `./gradlew :app:compileArm64FossDebugKotlin` tras cada bloque.
2. Al final `./gradlew :app:assembleArm64FossRelease` (la comprobación de Kotlin no ve Hilt ni R8).
3. La revisión de clases del bloque F.
4. Anota cuánto pesa el APK antes y después.

Sin commit. Informe en `design/informes/26-cloudstream-en-videos.md`: qué funciona, qué falta, qué cambió en la música
por el Bloque 0, tamaño del APK, y la lista de pruebas para el teléfono:
abrir el chip, agregar un repositorio, instalar una extensión, ver que su Inicio se llena, buscar, abrir una ficha, reproducir,
descargar un episodio, y que la música de Dezzy sigue sonando bien (ecualizador, crossfade, Sonido Dezzy).
