# 42 · Rebote: el juego de anillos ligado a la canción

Reemplaza la mecánica de `ui/player/menu/ReboundDialog.kt`. La pantalla se sigue abriendo desde el menú del reproductor, como ya está. Lee `AGENTS.md`. No hagas commit.

**Referencia visual y de física, cópiala:** `design/rebote2-boceto.html`. Toma de ahí: `step`, `exitRing`, `hsh`, `omegaB`, `jit`, `gapWi`, `gapAt`, `ringR` y `draw`.
Lo que cambia respecto al boceto está abajo.

## 1. El plan sale de la canción (`crossmix/ReboundPlan.kt`, ya existe)
- `total` = número de anillos. Mantén la fórmula actual: `duraciónSeg × (40 + 40·energíaMedia)`, de 1 a 20 000.
- `brokenAt(pos)` = cuántos anillos deben ir rotos en ese momento. Mantén el reparto actual por golpes de ritmo y energía. Debe ser `total` exacto en `endMs`.
- `dropMs`: se queda igual.
- Quita `muffleAt` y `reverbAt`; el sonido sale del punto 3. Actualiza `ReboundPlanTest` para que siga pasando.

## 2. Física con horario (en el diálogo, estado fuera de la recomposición)
- **Reloj = la canción.** Cada frame (`withFrameNanos`):
  - `dt` = cuánto avanzó `player.currentPosition` en segundos, limitado a 0..0.05.
  - Si la canción está en pausa, `dt = 0`: todo se congela, partículas incluidas.
  - Si la posición salta más de 1.5 s (adelantar o regresar): `broken = plan.brokenAt(pos)`, `off = broken`, la bolita vuelve al centro con su velocidad inicial y se vacían las partículas.
  - Integra en 4 subpasos por frame, como el boceto.
- **Geometría** (en dp, convertida a px):
  - `SP = 4.2dp`, bloques `BS = 40`, `RMIN = 78dp`, bolita de 6dp
  - gravedad 300 dp/s², velocidad inicial 760 dp/s
  - `ringR(i) = RMIN + (i − off)·SP`, con `off += (broken − off)·(1 − e^(−2.5·dt))`
  - `p = broken/total` en todas las fórmulas del boceto, en lugar de `broken/N`
- **Choque exacto:** igual que el boceto. Resuelve la cuadrática con el círculo `R − radioBolita`. Si `|wrap(ángulo − θ)| ≤ ancho/2 − asin(radioBolita/R)`, sale; si no, refleja con `v − 2(v·n)n`. Incluye la prueba del inicio de `step`, para cuando la pared se recorre sobre la bolita.
- **Control para que llegue justo a tiempo.** Cada subpaso:
  - `err = plan.brokenAt(pos) − broken` (positivo = va atrasada)
  - `ritmo = total / (endMs/1000)` (anillos por segundo en promedio)
  - `ancho = clamp(gapWi(i) · e^(0.9·err/max(1, 0.25·ritmo)), 0.18, 2π)`
  - Si `err > 0.5·ritmo`, el ancho es `2π`: los anillos están abiertos del todo y la bolita los cruza sin rebotar.
  - Si `err < −0.5·ritmo` (va adelantada), el anillo no tiene abertura y solo rebota.
  - Aplica este mismo ancho al dibujar el anillo `broken` y los siguientes 40, para que se vea por qué pasa o no pasa.
  - Desde `endMs` en adelante el ancho es `2π`. Cuando `broken == total`: escape (confeti, «ESCAPED!» y el botón de reiniciar), igual que el boceto.
- **Cero asignaciones en el dibujo:**
  - partículas en arreglos de tamaño fijo (máx. 500)
  - un `Path` reutilizado por bloque visible
  - dibuja solo los anillos con radio menor a la media diagonal de la pantalla
  - dos pasadas, como el boceto: halo de 4dp con alfa 0.16 y línea de 1.35dp con alfa 0.95
  - el anillo actual, más brillante
- **Colores:** `hue(bloque·BS/total)` con los mismos STOPS del boceto, ±14/−10 de tono y luminosidad 52/62% en bloques alternos.

## 3. Sonido: el efecto de Audio Lab abriéndose con exactitud
- **Efecto base** = `lab.atmosphere.value` (lo que eligió la persona). Si está apagado (`!enabled`), usa `AtmosphereSettings.Underwater`.
- **Avance del sonido:** `q = clamp(broken / plan.brokenAt(dropMs), 0, 1)`. Usa los anillos rotos de verdad, para que el sonido vaya con lo que se ve.
- **Ley exacta:**
  - `muffled = base.muffled·(1 − q)`
  - `mix = base.mix·(1 − q)²`
  - `room` y `damping` iguales al efecto base
  - El filtro nativo ya convierte `muffled` a frecuencia en escala logarítmica: `fc = 20000·(360/20000)^muffled`. Así, bajar `muffled` en línea recta sube el corte en octavas parejas, que es como oye el oído. No cambies `atmosphere.cpp`.
  - La reverberación baja al cuadrado para que la cola se apague sin un corte brusco.
- Desde `dropMs`: `setReboundAtmosphere(null)` (sonido original).
- Cambia el valor solo cuando `muffled` o `mix` se muevan más de 0.005, para no saturar.
- Al cerrar, al cambiar de canción o al salir de la pantalla: `setReboundAtmosphere(null)`. Mantén lo que ya hace el código actual.

## 4. Pantalla
- Fondo **negro puro `#000000`** siempre, a pantalla completa.
- Arriba solo dos botones redondos de 44dp: **regresar** (chevron, cierra) y **reiniciar** (flecha circular).
  - Íconos vectoriales propios en `res/drawable/`, copiados del boceto. Nada de `Text("✕")` ni íconos genéricos.
  - Reiniciar: `player.seekTo(0)`, `play()` y estado nuevo.
- Centro: círculo negro de 62dp con el contador `total − broken` (con separador de miles, letra gruesa blanca de ~44sp) y «STREAK xN» debajo cuando `N ≥ 3` (rachas con menos de 0.45 s entre salidas).
- Partículas, destello y estela como en el boceto, y solo al salir de un anillo.
- Textos en `values/rebound.xml` y `values-es/rebound.xml`. Agrega los que falten y quita los que ya no se usen.

## 5. Comprobar
- `./gradlew :app:compileArm64FossDebugKotlin` y `./gradlew :app:testArm64FossDebugUnitTest --tests '*ReboundPlanTest*'` (o el nombre de variante de test que exista).
- Escribe al final de este archivo qué cambiaste y en qué archivos.

## Hecho (resumen)
- `ui/player/menu/ReboundDialog.kt`: reescrito. Simulación con reloj de la canción (`ReboundSim`, sin estado de Compose, partículas en arreglos fijos de 500, un `Path` reutilizado), choque exacto, control de ancho de abertura por `err`, escape con confeti, fondo negro, dos botones de 44dp, contador y racha. Sonido: `lab.atmosphere` (o Underwater si está apagado) con `muffled·(1−q)` y `mix·(1−q)²`; `setReboundAtmosphere(null)` desde `dropMs`, al cerrar y al cambiar de canción.
- `crossmix/ReboundPlan.kt`: se quitaron `muffleAt`, `reverbAt` y `beforeDrop`.
- `test/.../ReboundPlanTest.kt`: la prueba del drop ahora comprueba `dropMs` y `brokenAt(dropMs)`.
- `res/values/rebound.xml` y `res/values-es/rebound.xml`: cadenas nuevas (back, restart, streak, escaped, again).
- Nuevos: `res/drawable/ic_rebound_back.xml` y `ic_rebound_restart.xml`.
- Compilación: `:app:compileArm64FossDebugKotlin` BUILD SUCCESSFUL. Prueba `ReboundPlanTest`: NO se pudo ejecutar, `:app:compileArm64FossDebugUnitTestKotlin` falla por errores que ya existían en `app/src/test/.../musicmap/ExperiencesAndMapTest.kt` (referencias sin resolver a `innertube`, `SongItem`, `Artist`); no es de este encargo y no se tocó.
- Sin probar en teléfono: la física, el sonido y el aspecto no se han visto corriendo. Diferencia con el boceto: el brillo del anillo actual usa un halo ancho en lugar de `shadowBlur`, y el destello usa círculos concéntricos en lugar de degradado radial.

## Cambio del 2026-12-12: pegado a la canción (manda sobre lo anterior)
- Causa del desfase: en canciones densas el detector perdía casi todos los golpes (1 de unos 580 en la que falló), el análisis tardaba 94 s y la pantalla solo esperaba 7, y la bola se movía por su cuenta.
- `CrossmixAnalysis.kt`: los golpes se miden contra la variación de la propia canción, no contra su golpe más fuerte. Prueba `BeatTrackingTest`: falla con el código viejo (18 golpes) y pasa con el nuevo.
- `CrossmixAnalysisRepository.kt`: entrega los golpes por partes (a los 12 s de audio y luego cada 20 s). Versión del caché 8: cada canción se vuelve a analizar una vez.
- `ReboundPlan.kt`: la posición de la bola es una fórmula del segundo de la canción; cada viaje toca la pared justo en su golpe. No puede acumular desfase.
- `ReboundDialog.kt`: arranca cuando lleva 4 s de ventaja, dibuja menos por cuadro y no redibuja en pausa.
