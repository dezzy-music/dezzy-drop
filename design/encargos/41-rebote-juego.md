# 41 · Rebote como minijuego «ball escape»

> **Reemplazado por el encargo 42** (Rebote ligado a la canción). No hacer este.

Lee `AGENTS.md` antes de empezar. No hagas commit. Explica todo en español sencillo en el informe.

**Esto reemplaza la Parte B del encargo 39** (Rebote sincronizado con la canción). La Atmósfera en Audio Lab (Parte A del 39) se queda como está.
Si ya existe `app/src/main/kotlin/com/mochyy/mochymusic/ui/player/menu/ReboundDialog.kt` y su opción en `PlayerActionMenu.kt`, quítalos y deja este juego en su lugar. Rebote ya no toca el audio: no debe interferir con la música.

**Boceto aprobado, cópialo tal cual:** `design/rebote2-boceto.html`. Ábrelo en un navegador: ahí están los colores, el tamaño de cada cosa, los íconos propios (salir, reiniciar, el ícono de Rebote con anillos y bolita) y la física.
Nada de íconos genéricos: dibuja esos íconos como vectores en `res/drawable/`, iguales al boceto.

## Mecánica
- En el centro hay un círculo negro con un contador grande (ej. 3,000).
- Alrededor hay N anillos concéntricos (por defecto 3,000) que llenan la pantalla, como arcos finos con un pequeño espacio entre ellos.
- Una bolita brillante con estela rebota dentro del anillo intacto más interno. Física: velocidad, gravedad suave y rebote elástico.
- **Los anillos se ven uno por uno:** líneas finas (1.35 px con un halo suave de 4 px) separadas 4.2 px, como en el boceto. Solo se ven los ~100 más cercanos; los demás quedan fuera de la pantalla y van entrando.
- **Las aberturas van por bloques de 40 anillos.** Cada bloque gira como una pieza, en sentido contrario al bloque de al lado. Así se forma una cuña oscura con el borde dentado y curvo. Cada bloque tiene su tono de color.
  - **Si la bolita choca contra la pared**, solo rebota: no hay partículas y no se rompe nada.
  - **Si pasa por la abertura**, sale de ese anillo. El anillo se rompe con partículas en el punto de salida, el contador baja 1 y el hoyo crece. Luego los anillos de afuera se recorren suavemente hacia dentro.
- **Fórmulas exactas.** Cópialas del boceto, en `rebote2-boceto.html` → `hsh`, `omegaB`, `jit`, `gapWi`, `gapAt`, `ringR`, `step`:
  - `p = anillosRotos / N`; anillo i, bloque `b = i / 40`
  - `hsh(n) = frac(sin(n·127.1 + 311.7)·43758.5453)` (ruido fijo, no aleatorio)
  - giro del bloque: `rotB[b] += ω_b·dt`, con `ω_b = 0.9·(1 + 0.9p)·(b par ? +1 : −1)·(0.75 + 0.5·hsh(b))` rad/s. Inicio: `rotB[b] = hsh(7b+3)·2π`.
  - centro de la abertura del anillo i: `θᵢ = rotB[b] + 0.22·sin(0.16i + b) + 0.09·(2·hsh(i) − 1)`
  - ancho: `wᵢ = 2.1 − 0.6p + 0.14·(2·hsh(i+9999) − 1)` rad
  - radio: `rᵢ = RMIN + (i − off)·4.2`, con `off += (rotos − off)·(1 − e^(−2.5·dt))`
  - **Choque exacto, sin pasos fijos:** resuelve la intersección del segmento de movimiento con el círculo `r − radioBolita` (ecuación cuadrática). En ese instante, si `|wrap(ángulo − θᵢ)| ≤ wᵢ/2 − asin(radioBolita/r)`, sale. Si no, refleja la velocidad con `v − 2(v·n)n`. Repite con el tiempo restante del frame.
  - Cuando la pared se recorre hacia dentro y alcanza a la bolita, se aplica la misma prueba: si está en la abertura, sale; si no, rebota.
  - gravedad 300 px/s², velocidad inicial 760 px/s (en dp en la app)
  - Probado: 3,000 anillos tardan entre 1½ y 2 minutos, 500 unos 15 s, y nunca se atora.
- Si rompe varios anillos seguidos rápido, aparece «STREAK xN» bajo el contador y el multiplicador crece.
- El color de los anillos cambia de forma continua según cuántos quedan. Recorre el espectro azul → cian → morado → magenta → rosa → rojo → naranja → verde, en HSL con el tono en función del progreso.
- En 0 la bolita escapa: confeti de colores, el texto «ESCAPED!» en el centro y un botón «Otra vez».

## Implementación
- Todo en un solo Canvas con un bucle de animación (`withFrameNanos` en Compose). La física se actualiza fuera de la recomposición. Dibuja con `drawArc`/`drawCircle`.
- Rendimiento: 3,000 anillos a 60 fps.
  - Dibuja solo los anillos visibles.
  - Dibuja solo los anillos visibles, un Path por bloque y dos pasadas (halo y línea), como el boceto. Cada arco va de `θ+w/2` a `θ−w/2+2π`. Reutiliza los Path sin crear objetos nuevos.
  - Cero asignaciones dentro del bucle de dibujo.
- La bolita deja una estela corta semitransparente. El destello y las partículas salen solo al salir de un anillo, no en los rebotes.
- Controles: selector de anillos 500 / 1,000 / 3,000, pausa al tocar la pantalla y reiniciar.
- Pausa automática si la pantalla deja de verse o la app pasa a segundo plano.
- Opcional, si encaja: vibración háptica muy leve al salir de cada anillo, y que el color o la velocidad reaccionen al espectro FFT que ya calcula el motor de audio. Que solo lea el espectro, sin cambiar el sonido.

## Entrega
- Pantalla integrada en la navegación existente, con el tema de Dezzy: fondo azul noche `#0a0f1f` y acentos lavanda `#b9a8ff`, como el boceto.
- Se abre desde Ajustes (fila «Rebote» con su ícono) y como easter egg al mantener presionado el logo de Dezzy.
- Textos en `values/` y `values-es/` (español).
- Compila con `./gradlew :app:compileArm64FossDebugKotlin` y luego `./gradlew :app:assembleArm64FossRelease`. Verifica que la reproducción sigue igual.
- Informe en `design/informes/41-rebote-juego.md`: en qué archivos quedó y cómo se abre el juego.
