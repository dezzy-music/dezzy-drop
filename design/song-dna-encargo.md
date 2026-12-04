# Encargo para `escritor`: ADN de la canción

Boceto APROBADO (2026-12-04): `design/song-dna2-boceto.png` pantallas 1-7 (medidas en `design/song-dna2-hacer.py`, lenguaje visual en `design/estilo-dezzy.md`). Debe verse igual que el boceto: mismos componentes reales de la app (tarjetas de Estadísticas, menús `PlayerActionMenu`/`SongMenu`, `launchRise`, `pressBounce`, `OdometerText`, desenfoque 15 px), mismos iconos de `res/drawable` (ADN = `biotech`). Origen de la mezcla: OpenTune `C:\Users\dezzy\antigravity\OpenTune\app\src\main\kotlin\com\dezzy\music\ui\screens\SongDnaScreen.kt` (solo leer; trae la lógica, no paquetes ni nombres).
K = `app/src/main/kotlin/com/mochyy/mochymusic`. Reglas: sin Gradle ni git; sin dependencias nuevas; sin cambiar el esquema de Room (solo `@Query` de lectura nuevas si hacen falta); sin tocar versión, firma, app ID, CI ni `values-*` existentes (strings en `songdna_strings.xml` nuevo en `values/` y `values-es/`, "tú"); firmas e imports con Grep. No toques `design/`, `ui/screens/timemachine/*` (se rehará), `ui/component/NavCollapse.kt`. Nada pesado en el hilo principal. ≥12 sp, 48 dp, TalkBack, insets; sin animación si se reduce movimiento.

## Qué hacer
1. **Entradas** (boceto 1-2): fila "ADN de la canción" en el menú del reproductor (debajo de las tarjetas, como el boceto) y en el menú de canción de listas/biblioteca/búsqueda (junto a "Ver artista"). Ruta nueva en `NavigationBuilder` con el id de la canción.
2. **Ficha** (boceto 3): cabecera, "Tu historia con ella" (veces, tiempo, mes fuerte, primera vez) de la tabla `event`; Datos reales (género, año, álbum, explícita — solo los que existan); tarjeta "Se parece a" con mini hélice.
3. **Se parece a** (boceto 4): mezcla como OpenTune (artista de la canción + su artista más afín de YouTube Music vía `providers/innertube`; "Cambiar" rota el afín), doble hélice animada (estilo Dezzy, quieta si se reduce movimiento), "Reproducir mezcla", guardar como lista, canciones con motivo solo real: "Mismo artista", "Artista afín", "Mismo género".
4. **Tu historia** (boceto 5): barras por mes con año, mejor mes, última vez, en qué listas está, botón a la Máquina del tiempo (ruta existente `time_machine?year=&month=`).
5. **Compartir** (boceto 6): reutiliza lo de compartir de la Máquina del tiempo (`TimeMachineShare.kt`: solo leer/llamar; si necesitas algo compartido, muévelo a un archivo común sin romperla) e "Incluir mis veces".
6. **Cargando / sin datos / sin internet** (boceto 7). Canción local: solo lo que se sabe, sin "Se parece a".

## Pruebas (`app/src/test/.../songdna/SongDnaTest.kt`)
Cálculos de historia (veces, tiempo, mes fuerte, primera/última vez, año sin datos), motivos de la mezcla (prioridad y que no se inventen), rotación del afín, canción local sin mezcla. Lógica pura.

## Informe
Corto: archivos nuevos y cambiados, diferencias con el boceto, lo no verificado.
