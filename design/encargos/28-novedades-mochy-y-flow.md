# Encargo 28: meter las novedades de Mochy Music y de Flow en Dezzy

Lee AGENTS.md antes de empezar. Créditos de Mochy, Flow, CloudStream, ViviMusic y Metrolist **no se tocan**.

Rama de trabajo: crea `dezzy-novedades` desde `dezzy-social-llamadas` (que ya tiene commit de todo lo anterior).
**No trabajes en `dezzy-social-llamadas` ni en `main`.** No hagas push.

---

## Parte 1: Mochy Music (191 commits nuevos)

- Remoto `origin` = `https://github.com/realidkroo/Mochy-Music.git`. Base común con Dezzy: `fda4661f` (29 nov 2026).
  Nuevos hasta `origin/main` (último: `9c90c46d`, versión 10.2.0).
- `git fetch origin` y `git merge origin/main` en la rama `dezzy-novedades`.
- Al resolver choques, **lo de Dezzy gana** en:
  - nombre y marca (Dezzy en la interfaz, Mochy solo en créditos), app ID, firma, número de versión de Dezzy;
  - todo lo propio de Dezzy: social, llamadas, Clips, grupos, DJ, Máquina del tiempo, Videos/Flow, Dezzy Stream
    (`modules/cloudstream`, `movies/`), "Tus mixes", Inicio social, la barra con la pestaña Videos;
  - las reglas de `app/proguard-rules.pro` de Dezzy (se suman las nuevas de Mochy, no se quitan las nuestras).
- **Lo de Mochy entra** en todo lo demás: arreglos del reproductor, ajustes en cuadrícula, recomendaciones,
  vidrio de módulos, pantalla de bloqueo, animaciones, transferencias, Discord, etc.
- Si un cambio de Mochy choca con una pantalla que Dezzy rediseñó (p. ej. Inicio, perfil, ajustes), conserva el diseño
  de Dezzy y mete solo la lógica/arreglo de Mochy. Anota cada caso en el informe.
- Base de datos: si Mochy trae migraciones nuevas, deben ir **después** de las de Dezzy sin chocar números.
  Si chocan, para y anótalo en el informe (no inventes una migración).
- Traducciones (`values-*/`): acepta las de Mochy tal cual; no traduzcas tú.

## Parte 2: Flow (128 commits nuevos)

- Flow **no es un remoto git** de Dezzy: su código se copió y adaptó a `app/src/main/kotlin/com/mochyy/mochymusic/video/`
  (cada archivo con el aviso `// Adapted from Flow by A-EDev ...`). Plan original: `design/videos-plan.md`.
- Clon local: `C:\Users\dezzy\antigravity\Flow` (remoto `https://github.com/Flow-Tube/Flow`). Copiado desde `d588d28`
  (4 dic 2026). Haz `git pull` ahí y revisa `git log d588d28..HEAD`.
- Muchos son traducciones de Weblate: **sáltalas**.
- Porta a mano los arreglos y funciones reales (p. ej. `fix(player): keep software AV1 out of the first pick`,
  `fix(music): release a leftover session`, `fix(ui): read cover colours in sRGB`, `fix(dearrow)...`, `fix(sync)...`)
  en los archivos equivalentes de `video/`, respetando los cambios de Dezzy (piel, fondo, menú ☰, sin barra propia).
- **Salta todo lo del reproductor de música de Flow** (commits `feat(music)`, `fix(music)`, `refactor(music)`,
  letras de música, Immersive, artista, radio, música parecida, reconocimiento de canciones). Dezzy tiene su propio
  reproductor de música. Solo entra lo de video, suscripciones, descargas, Shorts, batería/memoria y Discord.
- Salta lo de CI (`.github/`) y lo que no exista en Dezzy.

## Lo que no se toca

Versión, firma, app ID, CI, esquema de base de datos de Dezzy (salvo lo de arriba), secretos, `local.properties`.

---

## Cómo comprobar (una sola vez al final, lo más rápido posible)

**No armes el APK.** Solo valida el código:

1. Si cambiaste algo dentro de `modules/cloudstream`, primero `sh scripts/build-cloudstream.sh` (unos 3-5 min).
2. `./gradlew :app:compileArm64FossDebugKotlin` (solo compila el código Kotlin). Debe terminar en BUILD SUCCESSFUL.
   No borres la caché de Gradle ni las carpetas `build`: es lo que hace rápida la compilación.
3. Antes de terminar, busca a mano los fallos que esa comprobación **no ve** (fallaron antes al armar el APK):
   - etiquetas repetidas en `AndroidManifest.xml` entre Dezzy y las librerías nuevas (ya pasó con `android:label`);
   - clases nuevas que las librerías nuevas necesiten en `app/proguard-rules.pro` (ya pasó con `java.beans`);
   - inyección de Hilt (`@Inject`, `@Module`) en archivos que cambiaron.
   Anota en el informe lo que revisaste.
4. Commit en `dezzy-novedades` con mensaje claro (sin push).
5. Informe en `design/informes/28-novedades-mochy-y-flow.md`:
   - qué entró de Mochy y de Flow (en palabras simples, por tema),
   - cada choque y cómo lo resolviste,
   - qué dejaste fuera y por qué.
