# Encargo 21: lo mejor del motor de audio de OpenTune, preconfigurado

Antes de nada, lee `AGENTS.md` completo y cúmplelo.

- K = `app/src/main/kotlin/com/mochyy/mochymusic`
- OT = `C:\Users\dezzy\antigravity\OpenTune\app\src\main` (GPL-3.0; si copias algo, conserva su cabecera de licencia)

## La idea
- Dezzy ya tiene un sistema de audio grande:
  - `K/eq/` (ecualizador, AutoEQ, Audio Lab, mezclador nativo, escenario);
  - `K/eq/audio/` (ecualizador, sonoridad, reverb, 8D, espacial, limitador, ReplayGain);
  - `K/playback/audio/` (cadena de efectos, Crossmix);
  - `app/src/main/cpp/` (salida exclusiva USB, `fx`, `stage`).
- OpenTune tiene un motor nativo en C++20 que suena muy bien:
  - `OT/cpp/dezzy_dsp.cpp`, con su puente `OT/kotlin/com/dezzy/music/utils/NativeDspEngine.kt`;
  - el procesador `audio/DezzyBiquadAudioProcessor.kt`;
  - un respaldo en Kotlin, `audio/DspFallbackEngine.kt`;
  - el gestor `audio/DezzyEqManager.kt`;
  - la cadena Hi-Res `audio/HiResAudioProcessorChain.kt`.
- **No se trata de meter un segundo motor encima del que ya hay.** Se trata de **traer lo que a Dezzy le falta** y dejarlo **preconfigurado**, para que la app suene mejor desde que se instala sin que la persona toque nada.

## Paso 1: comparar (antes de escribir código)
Haz una tabla en el informe. En cada fila va una capacidad de OpenTune, con qué tiene hoy Dezzy para eso y la decisión que tomas: **traer**, **ya existe** o **mejorar lo existente**. Las capacidades a comparar:
- ecualizador paramétrico biquad de 64 bits (TDF-II);
- realce de subgraves analógico (68 Hz);
- virtualizador estéreo Mid/Side con fase coherente;
- preamp suavizado;
- limitador soft-knee true-peak anti-clipping (techo de -0,31 dBFS);
- dither TPDF a 16 bits;
- aislamiento de voz por FFT, con protección de graves;
- "Atmósfera" (sonido amortiguado más reverb);
- refuerzo de normalización;
- salida en float de 32 bits (Hi-Res).

**Busca con Grep antes de decidir.** Dezzy ya tiene cosas de voz, dither, salida float y crossfeed. Lo que ya exista no se duplica.

## Paso 2: traer lo que falta
- **Mételo dentro de la cadena que ya existe** (`AudioFxChainProcessor` / `MusicService`), en un solo punto de la cadena. No crees otro `AudioProcessor` que procese el audio dos veces con el mismo efecto.
- **Si traes el C++ de OpenTune:**
  - agrégalo al `CMakeLists.txt` que ya existe en `app/src/main/cpp/`, como archivo o biblioteca propia;
  - no rompas `exclusive_pass`, `usb_pass` ni `stage`;
  - conserva el respaldo en Kotlin para cuando la biblioteca no cargue.
- **La salida exclusiva USB (bit-perfect) no se toca.** Cuando está activa, ningún efecto nuevo se aplica.
- **Ajustes:** los nuevos van en Audio Lab, en la misma pantalla y con el mismo estilo que los que ya hay (búscalos). Nada de pantallas nuevas sueltas. Textos nuevos en `audio_engine_strings.xml` (`values/` y `values-es/`).

## Paso 3: preconfigurado ("Sonido Dezzy")
- Crea un perfil "Sonido Dezzy", **activado de fábrica solo para instalaciones nuevas**. A quien ya tiene ajustes guardados no le cambies nada.
- **Tiene que ser sutil y seguro:**
  - limitador true-peak siempre activo (evita la distorsión cuando el ecualizador sube volumen);
  - subgraves +2 dB;
  - un poco de amplitud estéreo (Mid/Side ~10 %), solo con auriculares;
  - dither al salir a 16 bits;
  - el ecualizador plano.
  - Nada de reverb ni de 8D por defecto.
- **Un solo interruptor** "Sonido Dezzy" para apagarlo todo y oír el audio original.
- **Respeta lo que ya existe:**
  - si la persona tiene un perfil de AutoEQ o un ecualizador propio, "Sonido Dezzy" no lo pisa: solo añade el limitador y el dither;
  - la normalización de volumen y ReplayGain siguen como están.

## Reglas
- **Sin git.**
- **Compila solo el código, no el APK.** Usa `./gradlew :app:compileArm64FossDebugKotlin` hasta ver `BUILD SUCCESSFUL`. Antes, mira que haya 8 GB libres en `C:`.
  - Si añades C++, compila también la parte nativa: `./gradlew :app:externalNativeBuildArm64FossDebug`, o la tarea equivalente que exista (búscala con `./gradlew :app:tasks --all`).
- **Rendimiento:**
  - nada de reservar memoria dentro del bucle de audio;
  - parámetros sin bloqueos, como en OpenTune;
  - tiene que ir bien en teléfonos baratos. Mide el tiempo por bloque en una prueba unitaria con el respaldo en Kotlin.
- **Sin dependencias nuevas.** No cambies el esquema de Room, la versión, la firma, el app ID, el CI ni los `values-*` que ya existen.
- **Antes de usar cualquier función, búscala con Grep.**
- **Pruebas unitarias:**
  - el limitador nunca pasa de -0,31 dBFS con una señal de +6 dB;
  - con "Sonido Dezzy" apagado, la salida es igual a la entrada, bit a bit;
  - el subgrave sube ~2 dB a 68 Hz y no cambia a 1 kHz;
  - Mid/Side al 0 % no cambia nada;
  - con la salida exclusiva USB activa no se procesa nada.
- **En `design/` solo escribes el informe**, en `design/informes/21-motor-de-audio.md`, en español sencillo. Debe llevar:
  - la tabla del Paso 1;
  - qué trajiste;
  - qué hace "Sonido Dezzy";
  - cómo se apaga;
  - qué falta oír en el teléfono (con auriculares, con altavoz, con USB, con AutoEQ);
  - qué archivos tocaste.
