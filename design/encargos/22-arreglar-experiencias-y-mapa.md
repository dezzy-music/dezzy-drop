# Encargo 22: Experiencias y Mapa musical: que funcionen y que se vean inmersivos

Antes de nada, lee `AGENTS.md` completo y cúmplelo. K = `app/src/main/kotlin/com/mochyy/mochymusic`.

Esto **arregla y rediseña** lo que hicieron los encargos 18 y 20, de una vez. Primero los arreglos (parte A), luego el diseño nuevo (parte B). Haz las dos; no dejes ninguna a medias.

## Lo que se vio en el teléfono (APK release, 10-dic-2026)
1. **El mapa congela la app.**
   - Al abrir el Mapa musical desde Experiencias, la app deja de responder y Android muestra "Dezzy no responde".
   - Los toques no hacen nada (el chip "N.º 1" no cambia).
   - El informe de ANR muestra el hilo principal ocupado ~6 s de CPU, dentro de un `onClick` que inicializa una clase (`<clinit>`, estado D = esperando disco).
2. **El mapa dice "0 países" y no pinta nada**: ni puntos por país ni tops. No se sabe si los datos de Apple y kworb llegaron, porque en release Timber no escribe nada.
3. **En Experiencias, la tarjeta grande del carrusel ("Tu semana") sale vacía**: un rectángulo verde con texto, sin dibujo ni contenido. Las tarjetas pequeñas de "Todo" sí tienen dibujo.

## Sospechosos (compruébalos; no los des por buenos)
- `MusicMapScreen.kt`:
  - `LaunchedEffect(Unit)` corre en el hilo principal y llama `WorldDots.load(context)`, que lee `R.raw.world_dots` y lo convierte ahí mismo.
- El globo:
  - El `Canvas` proyecta y dibuja ~2.747 puntos con trigonometría **en cada fotograma**.
  - Dos animaciones infinitas (`arcPulse`, `haloPulse`) lo obligan a redibujar sin parar.
- `MusicMapAnalytics.crossUserDbSongsWithUnified(...)` va dentro de `remember(userTopSongs, charts)`, en el hilo principal. Se repite con cada carga parcial de países (77 países × 100 canciones contra tus 100 canciones).
- Cualquier `object` del mapa que lea caché de disco al inicializarse.

## Qué hacer
1. **Reproduce el congelamiento.**
   - Arma un APK release y mira el ANR con `adb shell dumpsys dropbox --print data_app_anr`.
   - Desofusca con `app/build/outputs/mapping/arm64FossRelease/mapping.txt` y escribe en el informe qué línea era la culpable.
   - **Esta es la única vez que puedes armar el APK; al terminar, solo compila el código.**
2. **Nada pesado en el hilo principal:**
   - la lectura de puntos, del caché y de los JSON, y los cruces con tus canciones, van en `Dispatchers.Default` o `IO`;
   - las cargas parciales se juntan, como máximo una actualización cada ~300 ms.
3. **Globo fluido:**
   - Precalcula los puntos en 3D una sola vez. En cada fotograma solo se rota.
   - Las animaciones de pulso solo redibujan la capa que pulsa, no todo el globo.
   - Meta: 60 fps en un teléfono barato (este es de 720×1640).
4. **Datos que lleguen de verdad:**
   - Agrega un registro de diagnóstico que **sí salga en release** con la etiqueta `DezzyMap` (`android.util.Log`). Por cada fuente: cuántos países cargó, cuántos fallaron y por qué. Nada de datos personales.
   - Comprueba en el teléfono que Apple y kworb responden. Si R8 rompe el JSON (`@Serializable`) o Jsoup, arregla las reglas en `proguard-rules.pro`.
   - **Si sigue en 0 países**, la pantalla dice claro por qué ("Sin conexión", "Cargando 23/77…") y tiene un botón para reintentar. Nunca un "0 países" mudo.
   - En "Tu música", **0 es un resultado válido** (tus canciones no están en los tops). En ese caso muestra un texto amable y cambia solo a "N.º 1", para que el globo nunca quede vacío.
5. **Tarjeta vacía de Experiencias:**
   - Cada tarjeta del carrusel grande debe llevar el mismo dibujo que su tarjeta pequeña de "Todo", más grande.
   - "Tu semana" lleva su gráfica de la semana.
   - Si falta un dibujo, usa el de la tarjeta pequeña. Nunca un rectángulo vacío.
6. **Revisa que todo responda:** cada tarjeta de Experiencias abre su pantalla, y en el mapa funcionan los chips, tocar un país, la búsqueda y "Dónde suena" desde el menú de una canción. Lo que no funcione, arréglalo y anótalo.

## Parte B: el diseño nuevo (boceto final)
Abre y copia **`design/experiencias2-boceto.png`**. Cada pantalla tiene, debajo, una nota con el movimiento y las reglas: síguelas. El código que dibujó el boceto está en `design/experiencias2-hacer.py`, por si necesitas medidas exactas. Los borradores descartados están en `experiencias2-borradores.png`; no los copies.
1. **Experiencias al abrir:**
   - Arriba va la experiencia del día "a sangre" (hoy, el globo real girando despacio, con las portadas de los n.º 1), con título grande y "N.º 1 en México: …".
   - Cada día rota cuál va arriba; usa el mismo orden que el carrusel de hoy.
   - **El carrusel actual se quita**: esta portada lo reemplaza.
   - Debajo, la galería empieza con "Hace 1 año" y "Tu semana".
2. **Galería viva:**
   - Cada tarjeta lleva su dato real: portadas de hace un año, horas y barras de la semana, ADN de lo que suena, DJ, Ruleta, "Sigues en" (audiolibro) y Podcasts con "Pronto".
   - Sin datos, la tarjeta lleva su dibujo y una frase amable. **Nunca un rectángulo vacío.**
   - Al bajar, el globo hace paralaje y se desvanece.
   - Las tarjetas entran con `launchRise`, escalonadas.
   - Al tocar una, crece hasta ser la pantalla (transición compartida).
3. **Mapa musical:**
   - El globo llena la pantalla y gira solo. Con el dedo se gira con inercia.
   - Portadas solo en la cara visible, **máximo 8**, sin que se encimen (si dos chocan, gana la de mejor puesto).
   - Chips "Los n.º 1" (por defecto) y "Tu música · N".
   - Abajo, un carrusel de países: deslizarlo gira el globo hacia ese país.
4. **País abierto:**
   - El globo gira hacia el país y se encoge arriba; sube una hoja con su top real (portada, reproducciones de hoy de kworb, flecha que sube o baja) y "Poner todo".
   - Tocar una canción la reproduce.
5. **Cargando y sin conexión:**
   - Mientras carga, el número de países sube como odómetro (`OdometerText`) con una barrita, y los países se encienden en verde conforme llegan.
   - Sin red, una tarjeta con "Reintentar" y los tops guardados detrás.
- **Colores, letras y radios** como el boceto y el resto de Dezzy: fondo negro, acento verde `#88FF76`, el punto del usuario en durazno `#FFB38F`, letra Inter de la app y botones redondos de vidrio.
- **Vinilos, tocadiscos y reproductores: usa los que ya tiene la app; no dibujes nuevos.**
  - Reutiliza `DiscCover`, `DiscTonearm` y `drawVinyl` / `drawTonearm` de `K/ui/player/customize/` (`DiscCover.kt`, `TurntableArt.kt`), con la portada real de la canción.
  - El `VinylVisual` casero de `K/ui/screens/experiences/ExperiencesVisuals.kt` (el disco con etiqueta durazno) se reemplaza por esos. Si ya nadie lo usa, bórralo.
  - Lo mismo con cualquier otro reproductor o carátula: si la app ya lo tiene, se usa ese.
- **Sin texto fijo en el código:** los textos nuevos van en `res/values/experiences_v2_strings.xml` y `values-es/`.
- **Tamaños mínimos:** botones de 48 dp, nada de texto menor a 12 sp y TalkBack con nombres en cada tarjeta y país.
- **Movimiento reducido:** si Android tiene las animaciones apagadas, el globo no gira solo.

## Reglas
- **Sin git.** No agregues dependencias nuevas. No toques el esquema de Room, la versión, la firma, el app ID, el CI ni los `values-*` que ya existen.
- **Animaciones:** usa las que ya tiene la app. Si agregas nuevas, que sean suaves y naturales.
- **Busca con Grep antes de usar cualquier función.**
- **Al final, compila solo el código** con `./gradlew :app:compileArm64FossDebugKotlin` hasta `BUILD SUCCESSFUL`. Antes, mira que haya 8 GB libres en `C:`.
- **Informe:** incluye capturas del teléfono si puedes armarlas; si no, lo que falta probar. Va en `design/informes/22-arreglar-experiencias-y-mapa.md`, en español sencillo:
  - la causa real del congelamiento;
  - qué arreglaste;
  - cuántos países cargó cada fuente en el teléfono;
  - qué falta probar.
