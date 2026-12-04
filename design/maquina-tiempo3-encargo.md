# Encargo para `escritor`: rehacer Máquina del tiempo con el boceto v3

Boceto APROBADO (2026-12-04): `design/maquina-tiempo3-boceto.png` pantallas 1-11 (medidas en `design/maquina-tiempo3-hacer.py`, estilo `design/estilo-dezzy.md`). Ya existe una versión v1 programada que compila: lógica en `K/timemachine/TimeMachineRules.kt` + `TimeMachineTest.kt`, interfaz en `K/ui/screens/timemachine/*`, ruta `time_machine?year=&month=`, fila en `StatsScreen`, tarjeta en `HomeScreen`, interruptor en `GestureScreen`, compartir vía `RecapShare.kt` y `SocialRepository.uploadShareImage`. **Reutiliza la lógica, los datos y las entradas; rehaz la interfaz** para que sea igual al boceto v3. Borra lo que quede muerto. Toma como modelo de calidad lo hecho en `K/ui/screens/songdna/` (`SongDnaKit.kt`: historia a pantalla completa, color de portada, animaciones ligeras): reutiliza sus piezas si sirven, moviéndolas a un archivo común sin romper Song DNA.
K = `app/src/main/kotlin/com/mochyy/mochymusic`. Reglas: sin Gradle ni git; sin dependencias nuevas; sin cambiar esquema de Room (solo `@Query` de lectura); sin tocar versión, firma, app ID, CI ni `values-*` existentes salvo `timemachine_strings.xml` (mismas claves en inglés y `values-es`, "tú"); firmas e imports con Grep (`by animateFloatAsState` necesita `import androidx.compose.runtime.getValue`). No toques `design/`, `NavCollapse.kt`, `ui/screens/dj/*`, `HeroCarousel.kt`.

## Qué hacer
1. **Entradas** (1-2): tarjeta "Hace un año" en Inicio con el color de la portada de entonces (`launchRise`, `pressBounce`, 28 dp de aire); fila en Estadísticas con velo del color de la portada.
2. **Elegir** (3-4): "Por mes / Todo el año"; la **regla de altura variable** es la protagonista (cada marca = un día, altura = lo escuchado; en Todo el año 12 marcas por año), arrastre con resorte y haptic por mes; mes/año gigante Inter 800 que cambia con fundido; aparato de la década arriba; 3 números (`OdometerText`); "Viajar a …". Años sin historial en gris (tocables → pantalla 8). La barra de navegación y el mini reproductor se ocultan aquí, en el viaje y en la historia.
3. **El viaje** (5): <1 s, el año rueda con `OdometerText`, la regla se enrolla en anillos alrededor del aparato, destello y el color inunda; vibración corta; botón Saltar. Reducir movimiento → fundido directo.
4. **Historia del mes** (6): 5 tarjetas a pantalla completa (Intro, Horas, Canción, Artistas, Final) con datos reales, barras de progreso, toque derecho/izquierdo, mantener pausa, deslizar abajo cierra; la última lleva a la lista.
5. **Lo que sonaba** (7), **Sin historial + Éxitos** (8), **Compartir** (9) como el boceto. Color según la regla de la pantalla 10 (contraste ≥4.5:1).
6. **Aparatos** (11): los seis aparatos con volumen y luz como el boceto, dibujados con paths y degradados en Canvas (sin imágenes nuevas), teñidos con el color de la portada. Reemplazan los de `TimeMachineDevices.kt`.
7. Animaciones ligeras: solo `graphicsLayer` (alpha/translation/scale/rotation), nada de desenfoque ni sombras animadas, pausa fuera de pantalla, todo instantáneo con reducir movimiento. ≥12 sp, 48 dp, TalkBack, insets.

## Pruebas
Actualiza `TimeMachineTest.kt` si cambia la lógica (alturas de la regla por día/mes, mes más intenso del año, tarjetas de la historia sin inventar datos).

## Informe
Corto: archivos nuevos/cambiados/borrados, diferencias con el boceto, lo no verificado.
