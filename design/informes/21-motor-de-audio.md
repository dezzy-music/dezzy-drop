# Encargo 21 · Sonido Dezzy

| Capacidad de OpenTune | Qué tenía Dezzy | Decisión |
| --- | --- | --- |
| EQ biquad TDF‑II de 64 bits | Bi­quads y estados en `Double` en el ecualizador de Audio Lab | Ya existe |
| Realce de subgraves a 68 Hz | Filtros de graves y AutoEQ, sin este realce de fábrica | Traer el realce usando el filtro que ya existe |
| Estéreo Mid/Side con fase coherente | Crossfeed y altavoces virtuales. El mezclador de transiciones ya usa Mid/Side para separar voz e instrumentos | Traer la apertura Mid/Side con graves centrados al perfil |
| Preamp suavizado | El ecualizador hace un fundido al cambiar de curva o de ganancia | Ya existe |
| Limitador de pico verdadero con techo de −0,31 dBFS | Limitador enlazado con anticipación y medición de pico verdadero en el mezclador | Mejorar el limitador existente con medición entre muestras y entrada gradual |
| Dither triangular de 16 bits | Dither TPDF en la salida de precisión y el mezclador nativo | Reutilizar el dither en la conversión del perfil |
| Aislamiento de voz por FFT con protección de graves | El escenario separa voz y graves por FFT y aplica retardos para alinearlos | Ya existe |
| Atmósfera | Reverb ajustable y filtros de paso bajo del mezclador | Ya existen sus componentes |
| Refuerzo de normalización | Ganancia de sonoridad, normalización y ReplayGain | Ya existe |
| Salida Hi‑Res float de 32 bits | `PrecisionSink` y salida directa USB | Ya existe |

Sonido Dezzy se activa de fábrica en una instalación nueva. Añade unos +2 dB a 68 Hz y una apertura estéreo suave solo con auriculares identificados. Usa el limitador de pico verdadero y dither al escribir PCM de 16 bits. El ecualizador queda plano. Con un EQ propio o AutoEQ, el perfil aporta solo protección y dither. La salida USB exclusiva toma la ruta directa existente.

Para apagarlo, entra en **Audio Lab → FX → Sonido Dezzy**. Los ajustes propios de ecualización, sonoridad y ReplayGain conservan su selección.

Queda escuchar el perfil en un teléfono con auriculares, altavoz, salida USB exclusiva y AutoEQ. El respaldo Kotlin se integra en el ecualizador existente. Con el perfil activo, la ruta normal usa PCM de 16 bits, que es el formato de esa cadena.

Archivos principales · `DezzyTone.kt`, `TruePeakMeter.kt`, `PeakLimiter.kt`, `CustomEqualizerAudioProcessor.kt`, `EqualizerService.kt`, `AudioLabStore.kt`, `StageOutput.kt`, `PrecisionSink.kt`, `MusicService.kt`, `AudioLabViewModel.kt`, `AudioFxScreen.kt`, `audio_engine_strings.xml` en inglés y español y `AudioLabDspTest.kt`.

`./gradlew :app:compileArm64FossDebugKotlin` dio **BUILD SUCCESSFUL**. Había 25,3 GiB libres en C:. Sin APK ni commit.

Pasaron cuatro pruebas unitarias que cubren el pico verdadero con +6 dB, el silencio del canal derecho con amplitud cero, la respuesta a 68 Hz y a 1 kHz y la salida idéntica con el perfil apagado o en modo exclusivo. La primera prueba de estéreo arrastraba el final de la señal anterior del limitador. Con las señales separadas pasó. La mediana en este equipo fue de 57,3 µs por bloque estéreo de 512 cuadros. Falta medir en el teléfono.
