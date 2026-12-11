# Encargo 18: pestaña Experiencias y Mapa musical (traídos de OpenTune)

Antes de nada, lee `AGENTS.md` completo y cúmplelo.

**Boceto APROBADO por el usuario (2026-12-09):** `design/experiencias-mezcla2-boceto.png`, pantallas 1-4. Las medidas y colores exactos están en `design/experiencias-mapa-hacer.py`, en la sección "MEZCLA v2". Las notas "Animación" debajo de cada teléfono también son parte del encargo.

K = `app/src/main/kotlin/com/mochyy/mochymusic`
OT = `C:\Users\dezzy\antigravity\OpenTune\app\src\main\kotlin\com\dezzy\music` (el código de origen; OpenTune también es GPL-3.0)

## Reglas
- **Sin git.**
- **Compila solo el código, no el APK.** Usa `./gradlew :app:compileArm64FossDebugKotlin` hasta ver `BUILD SUCCESSFUL`. Antes, mira que haya 8 GB libres en `C:`.
  - Vendrán más encargos antes de armar el APK, así que no lo construyas.
  - Esta comprobación no ve los fallos de Hilt. Por eso, cada clase nueva que lleve `@Inject`, `@HiltViewModel` o un `@EntryPoint` debe seguir el mismo patrón que una clase parecida que ya exista en la app.
- **Animaciones.** Usa primero las que ya tiene la app: `launchRise`, `pressBounce`, los resortes de `StatsRuler.kt`, `OdometerText`, el desenfoque al cambiar texto y el easing Emphasized. Búscalas con Grep.
  - Si hace falta una nueva, tiene que sentirse suave y natural, como las de la app: resortes amortiguados y duraciones de 300-700 ms, sin rebotes bruscos ni parpadeos.
- **Nada de funciones vacías, datos fijos ni contadores inventados** para que compile. Si algo no se puede hacer de verdad, déjalo fuera y explícalo en el informe.
- **Antes de usar cualquier función, clase o ruta de Dezzy, búscala con Grep** para confirmar su nombre, su firma y sus imports. No inventes nombres.
- **Sin dependencias nuevas.** Nada de osmdroid ni de otros mapas de calles: todo se dibuja con Compose `Canvas`.
- **No cambies:** el esquema de Room, la versión, la firma, el app ID, el CI, los `values-*` que ya existen, `docs/` ni `vercel.json`.
  - Los textos nuevos van en un archivo nuevo, `experiences_strings.xml`, con las mismas claves en `values/` (inglés) y en `values-es/` (español, hablando de "tú").
- **En `design/` solo escribes el informe.**
- **Si copias un archivo de OpenTune, conserva su cabecera de licencia.**
- **Rendimiento:** la app tiene que ir fluida en teléfonos baratos.
  - Nada de bitmaps grandes.
  - Las animaciones que se repiten se paran cuando la pantalla no se ve.
  - Respeta la opción de "reducir movimiento" del sistema.
- **Informe** en `design/informes/18-experiencias-y-mapa.md`, en español sencillo. Debe decir:
  - qué hiciste;
  - en qué te apartaste del boceto y por qué;
  - qué falta probar en el teléfono;
  - qué archivos tocaste.

## Parte A: la quinta pestaña pasa a ser "Experiencias" (pantalla 1)

1. **Cambia la quinta pestaña.**
   - Hoy es `Screens.Audiobooks`, con los iconos `ic_audiobooks_*` (`K/ui/screens/Screens.kt`, `MainScreens`).
   - Pasa a ser `Screens.Experiences`, con la ruta nueva `experiences`, el icono `R.drawable.sparks` y el texto "Experiencias".
   - La pestaña de audiolibros deja de existir como pestaña. Su pantalla (`AudiobooksHubScreen`) se queda como ruta normal y se abre desde el mosaico.
   - Las rutas `audiobook/{bookId}` y `audiobook_reader/{bookId}` no cambian.
   - Tocar el mini reproductor durante un audiolibro tiene que seguir abriendo la hoja de lectura. Compruébalo en `BottomSheet.kt`, `BottomSheetPlayer.kt` y `MorphingCover.kt`.
   - Busca cualquier otra referencia a `Screens.Audiobooks` (navegación, la barra ancha `WideBar.kt`, `NavCollapse.kt`, `AppNavigation.kt`, `NavigationBuilder.kt`) y ajústala.
2. **Cabecera.**
   - "Experiencias" a 34 sp, extrabold, con tracking de -0.065 em.
   - Debajo, en gris, el día y cuántas experiencias hay ("Martes 9 de diciembre · 9 cosas para hoy").
   - **Sin avatar ni foto de perfil** en esta pestaña. Es una petición expresa del usuario.
3. **La baraja.**
   - La tarjeta destacada va al frente. Detrás asoman dos tarjetas, con su color y su nombre en pequeño ("02 · Máquina del tiempo").
   - La destacada cambia cada día: se elige por la fecha, siempre la misma para el mismo día.
   - Deslizar hacia arriba pasa a la siguiente: la de atrás sube a su lugar con el resorte de la app (amortiguación 0.82-0.85, rigidez 240-260) y un toque de vibración. Debajo van los puntos de página.
   - La tarjeta del Mapa lleva el globo saliéndose del borde y girando lento, la etiqueta "EN VIVO · N países" (N es real: los países cuyo top se cargó), tres portadas de n.º 1 y el botón "Abrir".
   - Las demás tarjetas usan el dibujo de su experiencia: el vinilo para la Máquina del tiempo, la hélice para el ADN, el aura para el DJ, el dado para la Ruleta y los libros para Audiolibros.
   - Encima de todas va un grano fino (opacidad de ~7 %). Puede ser una textura pequeña de ruido que se repite, generada una sola vez.
4. **"Sigues en".**
   - Solo aparece si hay un audiolibro a medias. Usa los datos reales de `AudiobookRepository`.
   - Lleva la portada del libro con su lomo (`BookCover`), el título, el capítulo y el tiempo que queda.
   - El botón de reproducir lleva un anillo de avance, que se llena al entrar.
   - Al tocarlo, el libro sigue sonando desde donde se quedó.
5. **Mosaico "Todo"**, con la cifra total a la derecha.
   - Tarjetas numeradas como un índice ("01", "02"…), radio de 24 dp, fondo `#0E0E10` con el degradado de su color y una línea de luz arriba.
   - Entran escalonadas con `launchRise`.
   - Orden:
     1. Mapa musical
     2. Máquina del tiempo (ruta `time_machine`)
     3. ADN de la canción (`song_dna/{songId}`, con la canción que suena o la última escuchada; si no hay ninguna, el subtítulo dice "Escucha algo primero" y no abre)
     4. Audiolibros (abre `AudiobooksHubScreen`)
     5. Podcasts (abre la misma pantalla en la píldora Podcasts; lleva la etiqueta "Pronto")
     6. Tu semana (tiempo real escuchado en los últimos 7 días, sacado de los mismos datos que Estadísticas; al tocarla abre `stats`)
     7. Ruleta (Parte D)
     8. DJ Dezzy (ruta `dj`)
   - Nada de Lossless, descargador ni chat con IA.

## Parte B: el Mapa musical (pantallas 2 y 3)

**Origen:** `OT/ui/screens/musicmap/` y `OT/musicmap/`. Los datos se traen; la interfaz se rehace con el boceto.

1. **Datos.**
   - Trae `MusicMapCharts.kt`: son los tops diarios por país de YouTube Music, pedidos desde el teléfono y sin servidor propio.
   - Trae también `MusicMapGenres.kt` y `MusicMapRepository.kt`. Adáptalos al cliente innertube de Dezzy (búscalo con Grep).
   - Guarda en caché un día cada top de país, en un JSON propio dentro de `filesDir`. No uses Room.
   - Pide los países poco a poco y en paralelo limitado (máximo 4 a la vez).
   - **No traigas nada de Spotify ni de kworb.** Tampoco el aviso "Conectar Spotify".
2. **Puntos del mundo.**
   - Genera una vez un archivo pequeño en `res/raw/` con los puntos de tierra, a partir de **Natural Earth 110m land** (es de dominio público).
   - Usa una rejilla de ~2° con la misma densidad en todo el globo, como `puntos()` en `experiencias-mapa-hacer.py`.
   - Objetivo: menos de 4.000 puntos y menos de 40 KB.
   - Explica en el informe cómo lo generaste y deja el script en `tools/world-dots/`, con un README que cite la fuente.
3. **Globo (pantalla 2).**
   - Se dibuja con `Canvas`, en proyección ortográfica, con: estrellas, una retícula fina cada 30°, un borde de luz y un halo verde.
   - Se gira con el dedo, con inercia.
   - Arriba van "Lo que escuchas suena en", la cifra grande "N países" y los chips "Tu música / N.º 1 / Cerca".
   - **Tu música:** cruza tus canciones más escuchadas (los mismos datos de Estadísticas, últimos 7 días) con los tops cargados. N es el número de países donde aparece al menos una de ellas.
     - Los arcos van de tu punto a esos países, con un degradado de durazno `#FFB38F` a verde `#88FF76` y una luz que recorre el arco.
     - **Tu punto no viene del GPS.** Sale del país de la configuración del teléfono o de la región de contenido de Dezzy, si existe (búscala con Grep). Nada de pedir ubicación aquí.
   - **N.º 1:** muestra la portada del n.º 1 de cada país, sin arcos.
   - **Cerca:** abre la pantalla que ya existe, `SocialMapScreen` (Cerca de ti y Mapa de la red social). No la dupliques.
   - Abajo, tarjetas de país que se deslizan, con vidrio como el cromo de la app.
   - **Si un país no está a la vista del globo, no dibujes su arco ni su portada.**
4. **Mapa de puntos (pantalla 3).**
   - Al pellizcar para acercar, el globo se "desenrolla" en el mapa plano (los tres cuadros de la nota del boceto).
   - Cada punto pasa de la posición del globo a la del mapa (equirectangular) según el zoom. Son los mismos puntos y no se cambia de pantalla. Al alejar, vuelve al globo.
   - En el mapa:
     - retícula punteada;
     - un halo verde en los países con top;
     - los puntos de esos países, más grandes y más verdes según el puesto;
     - las portadas de los n.º 1, con su número;
     - tu punto durazno;
     - los chips "Mundo / Cerca de ti / géneros" (de `MusicMapGenres`).
   - Al tocar una portada, el mapa se centra en ese país y sube la hoja del país:
     - se tiñe con el color de la portada de su n.º 1;
     - lleva el código del país, el nombre y "Top 50 · hace N h";
     - en la lista van el puesto, el movimiento (▲ verde / ▼ rojo `#FF6B7A` / –), la portada, el título, el artista y una línea de 7 días;
     - la primera fila va resaltada y los números ruedan (`OdometerText`);
     - "Ver todo" abre el top completo del país.
   - El movimiento y la línea de 7 días salen de los tops guardados de días anteriores. Si todavía no hay historia, se muestra "–" y no se dibuja línea. Nada de inventar.
   - Tocar una fila reproduce la canción. "Radio" la usa como semilla.

## Parte C: "Dónde suena una canción" (pantalla 4)

1. **Entrada:** una opción nueva "Dónde suena" en el menú de canción.
   - Está en `SongMenu.kt` y en `YouTubeSongMenu.kt`. Busca si el menú del reproductor usa el mismo componente.
   - Usa el icono `globe`.
2. **Pantalla.**
   - Fondo con la portada desenfocada, más grano. Portada de 96 dp con sombra y la etiqueta "Dónde suena" en durazno.
   - Tres cifras separadas por líneas finas:
     - países en el top hoy;
     - mejor puesto (y en qué país);
     - días seguidos en el top.
   - **Tarjeta "En el mapa":** el mapa plano con los países donde suena, más verdes cuanto mejor sea el puesto. El país líder lleva un anillo que late y la etiqueta "MX · #1".
   - **Tarjeta "Esta semana":** el puesto por día en el país elegido en el chip, con la rejilla punteada de Estadísticas, área degradada, el punto final y la etiqueta "#1 hoy".
     - La línea se dibuja al entrar (700 ms).
     - Al cambiar de país en el chip, el anillo del mapa se mueve.
3. **Datos.** Busca la canción por su id en los tops guardados de hoy y de días anteriores.
   - Si no está en ningún top, muestra un estado vacío claro: "Hoy no está en los tops de los N países que mira Dezzy".
   - Debajo, siempre, la nota: "Posición en los tops diarios de YouTube Music. No son reproducciones exactas."

## Parte D: Ruleta

1. **Trae la lógica** de `OT/ui/screens/HomeMusicRoulette.kt`: `buildRouletteSongPool`, `pickNextRouletteTargetIndex`, `buildRouletteStrip` y la que calcula el desplazamiento.
   - Elige entre tus canciones, tus favoritas y tu historial, sin repetir las últimas.
2. **Interfaz:** la del boceto `design/experiencias-boceto.png`, pantalla B·2.
   - Lleva la tarjeta con "Obtuviste", el dado que salta mientras gira y la tira de portadas que frena con resorte, con vibración en cada portada.
   - Botones "Reproducir" y "Girar otra vez".
   - Se abre desde la tarjeta Ruleta del mosaico, como una hoja o una pantalla propia. **No va en Inicio.**

## Al terminar
- El código compila con `compileArm64FossDebugKotlin` (`BUILD SUCCESSFUL`). No armes el APK.
- Haz una prueba unitaria para cada una de estas cosas:
  - las proyecciones: globo → plano y vuelta;
  - el cruce entre tus canciones y los tops;
  - el cálculo del movimiento y de los días seguidos a partir de los tops guardados;
  - la elección de la tarjeta destacada del día;
  - la ruleta sin repetir.
- Escribe el informe.
