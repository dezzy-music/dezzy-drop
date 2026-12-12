# 40 · Última tanda: todo lo que falta, junto

Lee `AGENTS.md` antes de empezar. Haz las partes en este orden, una compilación al final.
No hagas commit. Explica todo en español sencillo en el informe.

## Parte 1 · Encargo 39 completo
`design/encargos/39-rebote-y-atmosfera.md`: Atmósfera en Audio Lab y Rebote en el menú del reproductor.
Respeta el conteo de líneas por duración (miles de líneas delgadas, ~60 por segundo, la última al terminar la canción).

## Parte 2 · Encargo 36 completo
`design/encargos/36-modulos-en-secciones-nuevas.md`: módulos para radio, podcasts, audiolibros, experiencias y DJ.

## Parte 3 · Arreglos pequeños
1. **Caché de video compartida.** `CS3IPlayer.kt` (~línea 862, en `modules/cloudstream`) y el reproductor de la app usan la misma carpeta `cache/exoplayer` con dos `SimpleCache`. Android avisa "Another SimpleCache instance uses the folder". Dale a Dezzy Stream su propia carpeta (por ejemplo `cache/exoplayer_stream`) o comparte una sola instancia. No borres la caché del usuario sin necesidad.
2. **Películas sin sonido o que tardan en empezar** (reportado en el teléfono). Revisa la selección de pista de audio y el tiempo de espera en `CS3IPlayer.kt`. Si no hay pista de audio compatible, elige la siguiente en lugar de reproducir mudo. Documenta lo que encontraste aunque no lo puedas reproducir.
3. **Informe 38**: anota en `design/informes/38-pendientes-fondos-boveda-mapa-descargas.md`, sección «Compilación», el resultado real de la compilación.

## No tocar
- Las imágenes de la chica (`dezzy_girl_*`, `dj_*`, `mochy_box`, `mochy_discord`, `mochy_reading`, `ic_launcher_anime`): ya se cambiaron a la chica de Dezzy. No vuelvas a poner a Mochy ni a la chica gótica.
- Los créditos (README, About, `frame_51_3` y `dev_keycii` son avatares de los autores: se quedan).
- Versión, firma, app ID, traducciones `values-*/` (salvo cadenas nuevas en `values-es`), esquema de la base de datos.

## Al terminar
1. `./gradlew :app:compileArm64FossDebugKotlin` y luego `./gradlew :app:assembleArm64FossRelease` (la primera no ve errores de Hilt; la segunda sí).
2. Si cambiaste algo en `modules/cloudstream`, antes corre `sh scripts/build-cloudstream.sh`.
3. Escribe `design/informes/40-ultima-tanda.md`: qué cambió en cada parte, qué falta probar en el teléfono y qué puede romperse.
