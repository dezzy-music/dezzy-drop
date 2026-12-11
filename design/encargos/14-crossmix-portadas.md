# Encargo 14: transición de portada con CrossMix (reproductor y mini reproductor)

**Hazlo después del encargo 11, nunca a la vez.**
Antes de nada lee `AGENTS.md` completo y cúmplelo. K = `app/src/main/kotlin/com/mochyy/mochymusic`.

## Contexto (léelo antes de tocar nada)
El usuario quiere lo que hace la app **BitChord** (https://github.com/ayhamo/BitChord, GPLv3): "Automix", que calcula y mezcla cada transición a partir de las propias canciones, con dos opciones:
- **Transición de portada** (en BitChord: `automix_art_transition`);
- **Transición de portada en el mini reproductor** (`automix_mini_art_transition`).

**Dezzy ya tiene la mezcla.** Se llama **CrossMix** y es el modo por defecto:
- `K/constants/PreferenceKeys.kt:276-295`: `CrossmixMode` (`OFF`, `AUTO_CROSSFADE`, `MANUAL_CROSSFADE`, `CROSSMIX`) y `DefaultTransitionMode = CROSSMIX`.
- `K/crossmix/`: análisis (tempo, golpes, compases, secciones, tonalidad, energía, voz), planificador y estilos.
- `K/playback/audio/CrossmixTransitionAudioProcessor.kt`: la mezcla del sonido.
- `K/ui/screens/settings/CrossmixSettingsScreen.kt`: la pantalla de ajustes (Audio Lab → Transición).
- `playerConnection.isCrossmixing` ya dice cuándo se está mezclando (lo usa `BottomSheetPlayer.kt:1411` para la nota "mezclando" de `MixingNote.kt`).

**Por eso no hay que hacer otro Automix.** No copies el motor de BitChord, no añadas el modelo descargable de IA (Beat This!, Open-Unmix) y no cambies cómo suena CrossMix. Lo que falta en Dezzy es **solo lo visual**: que la portada cambie con la mezcla.

## Reglas
- **Sin git.**
- **Sin cambios de esquema.**
- **Créditos intactos:** `NOTICE`, README (`mochy-credit`), Acerca de y AGENTS.md.
- **Crédito a BitChord** si copias o adaptas código suyo: comentario `// Adapted from BitChord (github.com/ayhamo/BitChord, GPLv3)` encima de lo adaptado, y añádelo a la lista de créditos del README ("These incredible project helped mochy a lot!"). Si solo te inspiras en la idea, basta con el README.
- **Nada de pago.**
- **Textos nuevos** solo en `values/` y `values-es/`.
- **Cambios pequeños.** No borres archivos.
- **No toques** el sonido de CrossMix, la versión, la firma, el ID de la app ni los flujos de CI.
- **No cambies la memoria de Gradle.** Antes de compilar, mira que haya al menos 10 GB libres en `C:`.
- **Una sola compilación** al final: audita cada parte (imports, nombres que existan, recursos, textos en los dos idiomas) y lanza una vez `./gradlew :app:assembleArm64FossRelease`. Si falla, arregla y relanza. Nada de funciones vacías.

## Parte 1: saber cuánto va de mezcla
- Hoy `isCrossmixing` solo dice sí o no. Para animar la portada hace falta el avance de la mezcla, de 0 a 1.
- Mira en `CrossmixTransitionAudioProcessor.kt` y en el servicio (`K/playback/MusicService.kt`) dónde se sabe el inicio y la duración de la mezcla actual, y expón en `PlayerConnection` un `crossmixProgress: StateFlow<Float?>` (null cuando no hay mezcla). Calcúlalo desde el reloj de reproducción que ya usa CrossMix (`CrossmixClockSink.kt`), no con un temporizador aparte.
- Si de verdad no se puede saber el avance exacto, usa la duración planificada de la mezcla y el tiempo desde que `isCrossmixing` pasó a sí. Explícalo en el informe.
- Con fundido cruzado normal (`AUTO_CROSSFADE` / `MANUAL_CROSSFADE`) también sirve: usa su duración.

## Parte 2: transición de portada en el reproductor grande
- Dónde: la portada del reproductor (`K/ui/player/MorphingCover.kt` y lo que la dibuja en `BottomSheetPlayer.kt`).
- Hoy, cuando cambia la canción, la portada salta de golpe a la nueva al final de la mezcla.
- Con el ajuste encendido y durante la mezcla, la portada de la canción que viene **aparece poco a poco encima** de la que se va, siguiendo `crossmixProgress`:
  - fundido de opacidad, con un pequeño acercamiento (escala de 1.04 a 1.0) de la nueva;
  - el fondo del reproductor (colores o desenfoque sacados de la portada) cambia también poco a poco, no de golpe;
  - al acabar la mezcla, queda solo la nueva, sin parpadeo ni salto doble.
- La portada de la canción siguiente ya se conoce (es el siguiente elemento de la cola). Precárgala con Coil al empezar la mezcla para que no salga en blanco.
- Si saltas, pausas o cambias de canción a mano a media mezcla, la portada termina en la canción que suena, sin quedarse a medias.
- Con portadas en video (Canvas, `CanvasArtworkPlayer.kt`): no mezcles dos videos; deja el comportamiento de hoy y explícalo en el informe.

## Parte 3: transición de portada en el mini reproductor
- Dónde: la portada pequeña del mini reproductor (el estado plegado de `MorphingCover.kt`, y `K/ui/player/styles/ModuleMiniPlayer.kt` si ese estilo dibuja la suya).
- Mismo efecto que la parte 2, a su tamaño: fundido de la portada nueva encima de la vieja, siguiendo `crossmixProgress`.
- El título y el artista del mini cambian con un fundido corto al llegar a la mitad de la mezcla, no antes.

## Parte 4: los dos ajustes
- En `CrossmixSettingsScreen.kt`, debajo de las opciones de mezcla y con el mismo estilo de interruptor que ya usa esa pantalla, dos interruptores nuevos:
  - **"Transición de portada"** / "Cover transition": "La portada cambia poco a poco mientras se mezclan las canciones";
  - **"Transición de portada en el mini reproductor"** / "Cover transition in mini player": "Lo mismo en el reproductor pequeño".
- Claves nuevas en `PreferenceKeys.kt`, junto a las de Crossmix: `CrossmixArtTransitionKey` y `CrossmixMiniArtTransitionKey`, las dos **encendidas por defecto**.
- Solo se ven si el modo no es `OFF`. Si el modo es `OFF`, no hay mezcla y no hacen nada.
- Añádelos al buscador de ajustes (`K/ui/screens/settings/SettingsCatalog.kt`, junto a la entrada "Transition") con palabras como "portada", "cover", "automix".

## Parte 5: informe sobre el motor de BitChord (sin código)
No cambies nada del sonido. Solo escribe, al final del informe, una comparación corta:
- qué hace el Automix v2 de BitChord (detección de ritmo con modelo de IA, cambio de tempo hasta 12 %, frases de 8 o 16 compases, eco cuando los tempos son muy distintos, evitar las partes cantadas) y qué de eso ya hace CrossMix (`K/crossmix/`);
- qué le faltaría a CrossMix para igualarlo, cuánto pesaría el modelo y si convendría traerlo.
Con eso decidiremos si hay un encargo 15.

## Qué probar en el teléfono (ponlo en tu informe)
1. Audio Lab → Transición en CrossMix: salen los dos interruptores nuevos, encendidos.
2. Una lista con varias canciones: en la mezcla, la portada grande pasa poco a poco a la nueva, y el fondo también.
3. Con el reproductor plegado: el mini hace lo mismo y el título cambia a mitad de la mezcla.
4. Apagar los dos interruptores: la portada vuelve a cambiar de golpe, como antes.
5. Saltar de canción a media mezcla: la portada termina en la que suena.
6. Modo apagado o fundido normal: nada se rompe.

## Informe
Escríbelo en `design/informes/14-crossmix-portadas.md`: archivos y líneas de cada parte, textos nuevos, el resultado de la compilación, la lista de pruebas y la comparación de la parte 5.
