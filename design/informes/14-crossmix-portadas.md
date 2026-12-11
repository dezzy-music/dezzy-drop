# Informe del encargo 14: transición de portada con CrossMix

## Parte 1: progreso de la mezcla (`crossmixProgress`)
- **`CrossmixDirector.kt`**:
  - Líneas 80-81: `onMixingProgress(progress: Float?)` en `CrossmixDirector.Host`.
  - Líneas 669-678: al iniciar la mezcla (`startTransition`), emite `host.onMixingProgress(0f)` antes de `promote(incoming, outgoing)` y lanza `trackMixProgress(session)`.
  - Líneas 776-793: `trackMixProgress` lee `inProcessor.currentBeat` (y si aún es `NaN`, `outProcessor.currentBeat` o la posición del saliente) alimentado por `CrossmixClockSink` y publica `(beat / effectiveLengthBeats).coerceIn(0f, 1f)` cada ~33 ms mientras dura la mezcla.
  - Líneas 847, 882: al terminar o abortar la mezcla, limpia con `host.onMixingProgress(null)`.
- **`MusicService.kt`**:
  - Línea 758: `val crossmixProgress = MutableStateFlow<Float?>(null)`.
  - Líneas 5726, 5766-5826, 5837: actualizado también en `crossfadeInto` / `rampCrossfade` (para `AUTO_CROSSFADE` y `MANUAL_CROSSFADE`) usando el progreso real de `heardMs / durationMs`, y limpiado en `finally` y `cleanupCrossfade()`.
  - Líneas 6367-6369: `CrossmixHost.onMixingProgress` actualiza `crossmixProgress.value`.
- **`PlayerConnection.kt`**:
  - Línea 399: expone `val crossmixProgress = service.crossmixProgress`.

## Parte 2: transición de portada en el reproductor grande
- **`MorphingCover.kt`**:
  - Líneas 471-485: lee `CrossmixArtTransitionKey` y `CrossmixMiniArtTransitionKey` (ambos `true` por defecto) y `crossmixProgress`; guarda `outgoingTrack` solo cuando cambia la canción con una mezcla en curso y lo limpia en cuanto `crossmixProgress` vuelve a `null` (al terminar, saltar, pausar o cambiar manualmente).
  - Líneas 505-524: precarga con Coil (`context.imageLoader.enqueue`) la portada del siguiente elemento de la cola y la portada entrante al iniciar la mezcla.
  - Líneas 1105-1174: durante la mezcla (`canBlendArt`), dibuja la portada saliente debajo y la entrante encima con opacidad `mixProgress` y escala `1.04f - 0.04f * mixProgress` hasta `1.0f`.
  - Líneas 1554-1695 y 2021-2085: `SheetBackdrop` → `PlayerBackdropCrossfade` → `CoverBackdropFade` mezclan el fondo `COVER_GRADIENT` de la portada saliente a la entrante siguiendo `mixProgress` (`AmbientBackdrop` y `PlayerBackgroundContent` ya interpolan sus colores suavemente).
- **Portadas en video / Canvas (`CanvasArtworkPlayer.kt`, `YouTubeVideoBackground`)**:
  - Cuando `isVideoActive || liveCanvasShown` es verdadero (`canBlendArt` pasa a `false`), no se mezclan dos videos y se mantiene el comportamiento actual para evitar doble decodificador/superficie.

## Parte 3: transición de portada y texto en el mini reproductor
- **`MorphingCover.kt`**:
  - Líneas 1134-1145: en estado plegado (`progressProvider() < 0.05f`), la portada del mini reproductor sigue `CrossmixMiniArtTransitionKey` y hace el fundido de opacidad siguiendo `mixProgress` (sin el zoom de la portada grande).
  - Líneas 1277-1285 y 1451-1485 (`MiniSongInfo`): cuando `miniArtTransition` está activo y hay mezcla, el título y el artista se mantienen en la canción saliente hasta `mixProgress >= 0.5f` y cambian con un fundido corto (`fadeIn(tween(220)) togetherWith fadeOut(tween(220))`).
- **`ModuleMiniPlayer.kt`**:
  - No dibuja portada propia (usa la de `MorphingCover.kt` a la izquierda de `space.contentStart`), así que hereda automáticamente la transición.

## Parte 4: ajustes, textos, buscador y crédito
- **`PreferenceKeys.kt`** (líneas 306-308): `CrossmixArtTransitionKey` (`"crossmixArtTransition"`) y `CrossmixMiniArtTransitionKey` (`"crossmixMiniArtTransition"`), ambos encendidos por defecto.
- **Textos**:
  - `app/src/main/res/values/audiolab_transition_strings.xml` (líneas 17-20): `xmix_art_transition`, `xmix_art_transition_desc`, `xmix_mini_art_transition`, `xmix_mini_art_transition_desc`.
  - `app/src/main/res/values-es/audiolab_transition_strings.xml` (líneas 17-20): traducciones en español.
- **`CrossmixSettingsScreen.kt`** (líneas 77-84, 169-197): dos interruptores `LabToggleRow` dentro de `LabCollapsible(selectedMode != CrossmixMode.OFF)`, ocultos cuando el modo es `OFF`.
- **`SettingsCatalog.kt`** (líneas 212-213): entradas de búsqueda para `Cover transition` y `Cover transition in mini player` con palabras clave (`portada`, `cover`, `automix`, `crossmix`, `transition`, `mini player`).
- **`README.md`** (línea 258): crédito añadido a **BitChord** (`https://github.com/ayhamo/BitChord`, GPL-3.0).

## Compilación
- `.\gradlew.bat :app:assembleArm64FossRelease` → **`BUILD SUCCESSFUL`** (en 56m 11s, 572 tareas: 30 ejecutadas, 542 actualizadas).

## Qué probar en el teléfono
1. Audio Lab → Transición en CrossMix: salen los dos interruptores nuevos, encendidos.
2. Una lista con varias canciones: en la mezcla, la portada grande pasa poco a poco a la nueva, y el fondo también.
3. Con el reproductor plegado: el mini hace lo mismo y el título cambia a mitad de la mezcla.
4. Apagar los dos interruptores: la portada vuelve a cambiar de golpe, como antes.
5. Saltar de canción a media mezcla: la portada termina en la que suena.
6. Modo apagado o fundido normal: nada se rompe.

## Parte 5: comparación con el motor Automix v2 de BitChord (solo análisis)
- **Qué hace Automix v2 de BitChord vs. qué ya hace CrossMix (`K/crossmix/`)**:
  - **Detección de ritmo / beats**: BitChord usa un modelo neuronal (*Beat This!*) para detectar beats y downbeats; CrossMix ya calcula beats, compases (`barBeats`), secciones (`sectionBars`) y niveles de frase de 1, 2, 4 y 8 compases (`phraseLevel`) mediante DSP propio en `CrossmixAnalysis.kt` y `CrossmixBars.kt`.
  - **Cambio de tempo**: BitChord ajusta el tempo hasta un **12 %**; CrossMix ya soporta ajuste de tempo en `CrossmixTempoMatch.FULL` hasta un **10 %** (`0.10f`) y `GENTLE` al **4 %** (`0.04f`), con relajación gradual posterior (`relaxTempo`).
  - **Frases musicales**: BitChord alinea en frases de **8 o 16 compases**; CrossMix ya puntúa puntos de entrada/salida sobre límites de **8, 4, 2 y 1 compases** y comienzos de sección (`CrossmixPlanner.kt`).
  - **Eco cuando los tempos son muy distintos**: BitChord recurre a eco/cola cuando los BPM no encajan; CrossMix ya tiene estilos dedicados como `EchoOut`, `RewindWash`, `ThunderDrop`, además de 27 estilos en `CrossmixStyles.kt`.
  - **Evitar partes cantadas**: BitChord usa separación/detección vocal con *Open-Unmix*; CrossMix ya calcula `vocalCurve` por energía central/tonal y aprovecha letras sincronizadas (`lyrics`), aplicando `yieldVocals` / `vocalCenterCut` y penalizando puntos de mezcla donde ambas voces se solapan.
- **Qué le faltaría a CrossMix para igualarlo, peso del modelo y si conviene**:
  - La única diferencia real es que BitChord usa **modelos de IA** (*Beat This!* para beat/downbeat en música compleja o sin percusión marcada, y *Open-Unmix* para separación de stems/voz), mientras que CrossMix usa DSP ligero.
  - Empaquetar modelos tipo *Beat This!* + *Open-Unmix* (ONNX/TFLite, incluso cuantizados) suele añadir entre **~40 MB y ~120+ MB** al APK (o descarga bajo demanda) y un coste alto de CPU/RAM/batería en móviles al analizar cada pista.
  - **Conclusión**: **no conviene** traer el motor ni los modelos de BitChord en un encargo 15; CrossMix ya cubre prácticamente todas sus funciones DJ (beats, frases de 8 compases, estilos con eco, detección vocal + letras y ajuste de tempo hasta 10 %) sin peso extra ni consumo de batería. Si se quisiera mejorar algo puntual en el futuro, bastaría con afinar el detector de beats/voz en DSP o subir opcionalmente `CrossmixTempoMatch.FULL` de 10 % a 12 %.
