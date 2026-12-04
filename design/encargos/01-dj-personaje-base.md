# Encargo 01 (prueba): base de datos de "Tu propio DJ"

Eres el programador de este encargo. Antes de nada lee `AGENTS.md` completo y cúmplelo. Contexto de diseño (solo leer): `design/dj-personaje-decisiones.md` y pantallas 1-7 y 12 de `design/dj-personaje-boceto.png`.
K = `app/src/main/kotlin/com/mochyy/mochymusic`.

## Reglas de este encargo
- **NO uses git** (ni commit, ni ramas, ni stash, ni checkout): hay cambios sin guardar de otra tarea que no debes tocar.
- Solo **archivos nuevos**, más **una línea** nueva en `K/constants/PreferenceKeys.kt` (junto a `DjIntroNotNowKey`). No modifiques nada más.
- Sin dependencias nuevas, sin tocar Room, versión, firma, app ID, CI ni `values-*`. Sin interfaz (nada de Compose) en este encargo.
- Comprueba con búsqueda cada clase o función que uses; no inventes APIs.

## Qué hacer
1. `K/dj/character/DjCharacterState.kt`: enum de los 10 estados en este orden: REPOSO, BOCA_A, OJOS_CERRADOS, SONRISA (las 4 obligatorias), BOCA_MEDIA, BOCA_O, BUSCANDO, BUSCANDO_OJOS_CERRADOS, SALUDO, SIN_CONEXION. Con `required: Boolean` y respaldo: BOCA_MEDIA→BOCA_A, BOCA_O→BOCA_A, BUSCANDO→REPOSO, BUSCANDO_OJOS_CERRADOS→OJOS_CERRADOS, SALUDO→SONRISA, SIN_CONEXION→REPOSO (la app lo pondrá gris). Función pura `resolve(state, available: Set<State>): State?` que sigue la cadena de respaldos hasta encontrar uno disponible.
2. `K/dj/character/DjCharacterRules.kt`: funciones puras de validación: mínimo 512×640 px, máximo 8 MB, proporción 4:5 con tolerancia ±3 %, todas las imágenes del mismo tamaño, las 4 obligatorias presentes. Devuelve una lista de problemas (sealed class) en vez de lanzar errores.
3. `K/dj/character/DjCharacterStore.kt`: guarda y lee el personaje en el **almacenamiento privado de la app** (`context.filesDir/dj_character/`): copia una imagen elegida (Uri) como `NN_estado.png`, guarda `ajustes.json` (versión 1, nombre, archivo por estado, encuadre x/y/zoom) con `org.json`, lee el paquete, borra todo. Todo en `Dispatchers.IO`. Al leer, ignora campos desconocidos y archivos fuera de la carpeta (nada de rutas con `..`).
4. Preferencia nueva: `DjCustomCharacterKey` (boolean, apagado por defecto) = usar el personaje propio.
5. Pruebas en `app/src/test/kotlin/com/mochyy/mochymusic/dj/DjCharacterTest.kt`: respaldos (incluida la cadena completa y el caso sin nada), cada regla de validación, lectura/escritura de `ajustes.json` (versión, campos desconocidos, ruta con `..` rechazada).

## Verificación (obligatoria, tú la corres)
```
./gradlew :app:compileArm64FossDebugKotlin :app:testArm64FossDebugUnitTest --tests '*DjCharacterTest*' --console=plain
```
Si falla, corrígelo y vuelve a correrlo. Copia en el informe la línea `BUILD ...` y el número de pruebas que pasaron.

## Informe (lo último que haces)
Escribe `design/informes/01-dj-personaje-base.md` con: archivos nuevos/cambiados, resultado exacto de la compilación y pruebas, dudas, y lo no verificado. Escríbelo solo al terminar; otro proceso espera ese archivo.
