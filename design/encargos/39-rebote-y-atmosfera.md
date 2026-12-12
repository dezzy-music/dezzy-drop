# Encargo 39: «Rebote» en el reproductor y efectos de Atmósfera en Audio Lab

Lee `AGENTS.md`. K = `app/src/main/kotlin/com/mochyy/mochymusic`. No compiles hasta el final, no git. Código mínimo; reutiliza lo que existe. Strings nuevos en `values/` y `values-es/`. **Sin bocetos nuevos**: va en el menú del reproductor que ya existe.

## Parte A: efectos de Atmósfera (portados del Dezzy anterior)
El Dezzy anterior (OpenTune) ya los tenía. Fuente, solo lectura, para copiar la idea y los valores:
- `C:\Users\dezzy\antigravity\OpenTune\app\src\main\cpp\dezzy_dsp.hpp/.cpp`: `MuffledFilterState`, low-pass «quirúrgico» de 4.º orden y reverb FDN estéreo «etérea»
- `...\kotlin\com\dezzy\music\audio\DezzyEqManager.kt`: `muffledAmount` 0..1, con corte `20000 * (360/20000)^amount` Hz, y `reverbMix`, `reverbRoomSize`, más un 4.º parámetro (busca su nombre ahí)
- `...\ui\menu\PlayerMenu.kt` ~L1820-1900: `AtmosphereEffectsDialog` y sus presets

Presets: `setAtmosphere(muffled, reverbMix, roomSize, 4.º)`.

| Preset | Valores |
|---|---|
| Original | 0, 0 |
| Bajo el agua | 0.78, 0.42, 0.72, 0.58 |
| Cuarto contiguo | 0.56, 0.28, 0.52, 0.65 |
| Drop etéreo | 0, 0.48, 0.85, 0.35 |
| Catedral | 0.12, 0.58, 0.94, 0.42 |

En Dezzy actual el motor está en `app/src/main/cpp/` (fx/, stage/) y `K/eq/` (`AudioLabStore.kt`, `ReverbSettings.kt`, `FxPreset.kt`, mixer).
- Añade el low-pass «apagado» de 4.º orden donde corresponda en la cadena nativa (busca cómo entran hoy los filtros y la reverb). Reutiliza la reverb existente si alcanza para estos sonidos; si no, porta la FDN.
- El cambio de `muffledAmount` debe ser **suave** (rampa ~30-80 ms, sin clics), porque Rebote lo va a mover en vivo.
- **Audio Lab**: nueva sección «Atmósfera» con los 5 presets como chips y deslizadores Apagado / Reverb / Tamaño del cuarto. Se guarda como el resto de Audio Lab.
- Respetar lo del encargo de audio: en audio hablado (radio, podcasts, audiolibros) se puede usar, pero no se aplica solo.

## Parte B: «Rebote»
**Dónde:** una opción nueva, «Rebote», en el menú de opciones del reproductor (`K/ui/player/menu/PlayerActionMenu.kt`, donde están el temporizador, Audio Lab, etc.). Al tocarla se abre a **pantalla completa** sobre el reproductor y funciona con **cualquier canción** que suene. Salir con atrás o con un botón ✕ deja todo como estaba: atmósfera anterior restaurada.

**Qué se ve** (referencia: los videos virales de «pelota que rebota con música»):
- **Fondo negro siempre.**
- **Anillos concéntricos** (varias capas) en el centro, con el **color dinámico de la carátula**. Usa el extractor de paleta que ya usa el reproductor y haz un degradado entre 2-3 colores de la portada.
- **Una pelota** pequeña y brillante rebota dentro del anillo interior. Cada choque deja una «ranura» fina en el anillo (trazo del color dinámico), así que el disco se va llenando como un vinilo.
- **Contador grande de rebotes** en el centro, blanco, y debajo un discreto título y artista de la canción.
- Cuando la pelota **rompe líneas**, se deshacen en **pequeñas estrellitas / chispas** (partículas que se esparcen y se apagan), y la pelota pasa al siguiente anillo.
- Rendimiento: un solo `Canvas` de Compose; partículas limitadas (≤ 300); 60 fps; sin asignaciones por frame.

**Sonido (lo clave):**
- Mientras la pelota está atrapada dentro de un anillo, la canción suena **apagada / bajo el agua** (Atmósfera de la Parte A).
- Conforme rompe líneas, el sonido se **abre poco a poco** (ver «Sonido según el drop»).
- En el **drop** la canción suena **original** (0, 0); el resto de líneas se rompe con sonido original y la última justo al terminar la canción.

**Algoritmo «inteligente», que cuadre con cualquier canción:**
- Usa el análisis que ya existe: `K/crossmix/CrossmixAnalysis.kt` (`TrackAnalysis`: `beatsMs`, `barBeats`, `sectionBars`, `energy`, `bpm`, `isBeatReliable`) vía `CrossmixAnalysisRepository.analyze(...)`. Si ya está en caché, úsalo; si no, muestra «Escuchando la canción…» unos segundos.
- **Número exacto de líneas según la duración** (pedido explícito; referencia: un video de ~37 s rompe entre **1 500 y 3 000 líneas**):
  - Las líneas son **muchísimos anillos muy delgados** (1-2 px, como los surcos de un vinilo), no unos pocos anillos gruesos. El contador grande muestra **cuántas líneas lleva rotas**.
  - Total: `líneas = round(duraciónSeg × ritmoBase)` con `ritmoBase ≈ 60 líneas/s` (≈ 2 200 en 37 s), entre 40 y 80 según la energía media de la canción. Ejemplos: 37 s ≈ 2 200; 3 min ≈ 10 800; tope 20 000 (canciones muy largas bajan el ritmo para no pasarlo).
  - **Reparto en el tiempo**, no uniforme: la velocidad de ruptura sigue la energía (`energy`) y los beats. En partes fuertes rompe más líneas por segundo y en partes suaves menos. Se integra la curva de energía y se normaliza para que la línea número N (la última) se rompa **exactamente al terminar la canción** (`trailingSilenceStartMs`).
  - Cada choque de la pelota en un beat rompe un «paquete» de líneas (las que tocan hasta el siguiente beat). Entre beats, las líneas de ese paquete caen una a una muy rápido, así el contador sube de forma continua.
  - **Dibujo**: no se dibujan 10 000 círculos por frame. Las líneas que quedan se pintan como un anillo grueso cacheado en un bitmap o `drawWithCache`, con el patrón de surcos, que se redibuja solo cuando cambia el radio interior. Las líneas recién rotas se dibujan sueltas unos frames mientras se deshacen en estrellitas.
  - **Estrellitas**: por cada paquete roto, unas pocas partículas (no una por línea); máximo ~300 vivas.
  - El radio interior crece conforme se rompen líneas: la pelota va abriéndose paso hacia afuera.
- **Sonido según el drop**: el drop es la sección con el mayor salto de energía en los primeros ~60-75 % de la canción; si no se detecta, el primer coro o ~30 % de la duración.
  - antes del drop, el sonido se abre **gradualmente** según la fracción de líneas rotas hasta ese momento: `muffled` baja de 0.85 a ~0.3, y reverb igual
  - al llegar el drop se abre **completo** (0, 0) en ese instante, con un estallido de estrellitas más grande
  - después del drop sigue rompiendo líneas con el sonido original hasta la última, al final de la canción
- **Rebotes en el ritmo**: cada choque con la pared cae en un beat (`beatsMs`). La física se **planifica**: para cada tramo entre dos beats, calcula el punto de impacto siguiente en el anillo y mueve la pelota en línea recta (o con leve gravedad) con la velocidad necesaria para llegar exactamente en ese beat. El último choque antes del cambio de sección rompe el anillo. Se sincroniza con la posición real del reproductor (`player.currentPosition`) cada frame: nunca se desfasa con seek, pausa o buffering.
- Si `isBeatReliable` es falso (balada, sin ritmo claro): rebotes por picos de energía y las líneas se reparten solo con la energía (misma fórmula de duración).
- Si la canción ya va avanzada al abrir Rebote: el contador empieza en las líneas que corresponden a esa posición, o reinicia la canción si el usuario toca «Desde el inicio».
- Determinista: la misma canción produce siempre el mismo dibujo.

**Al terminar la canción**: se rompe la última línea, la pelota queda en reposo y las ranuras forman el «vinilo» final. Opcional, si es fácil: botón compartir que guarda una captura.

## Pruebas
Unit test del planificador: dado `beatsMs` y secciones de ejemplo, los impactos caen en los beats (±10 ms) y el sonido se abre completo en el drop, el total de líneas sale de la duración (37 s ≈ 1 500-3 000), la última se rompe al final (±1 beat) y el contador es monótono. Test del cálculo del drop.

## Informe
`design/informes/39-rebote-y-atmosfera.md` en español sencillo: qué se hizo (archivo:línea), qué podría romperse, qué falta.
