# Encargo 11: todo lo pendiente en una tanda (copia completa + publicar y portada + Buscar y perfil ajeno + Muro)

Antes de nada lee `AGENTS.md` completo y cúmplelo. K = `app/src/main/kotlin/com/mochyy/mochymusic`.
Este encargo **sustituye** a lanzar el 08, el 10, el 12 y el 13 por separado: haz los cuatro aquí, seguidos, en este orden.

## Qué hay que hacer
1. **Bloque A: copia completa.** Todo lo de `design/encargos/08-copia-completa.md`: partes 1 a 4, con su boceto `design/copia-boceto.png`.
2. **Bloque B: publicar y portada.** Todo lo de `design/encargos/10-publicar-y-portada.md`: partes 1 a 3.
3. **Bloque C: Buscar, perfil ajeno y degradado.** Todo lo de `design/encargos/12-buscar-y-perfil-ajeno.md`: partes 1 a 3, con el boceto `design/perfil-social-boceto.png`, pantallas 3 y 4.
4. **Bloque D: el Muro como Instagram y "Te gustaron".** Todo lo de `design/encargos/13-muro-instagram.md`: partes 1 a 4, con el boceto `design/muro-boceto.png`, pantallas 2 y 3.

Lee los cuatro archivos completos antes de empezar. Lo que dice cada uno vale tal cual, menos estas dos cosas:
- **Compilación.** No compiles al terminar cada bloque. Hay **una sola compilación al final de los cuatro bloques**.
- **Informe.** No hagas dos informes. Haz **uno solo** (ver abajo).

## Reglas (las de los dos encargos, juntas)
- **Sin git.**
- **Sin cambios de esquema** en ninguna base de datos.
- **Créditos intactos:** `NOTICE`, README (`mochy-credit`), Acerca de, AGENTS.md, "Videos basados en Flow, de A-EDev" y cada `// Adapted from Flow…`.
- **Nada de pago.**
- **Sin secretos ni cookies** en lo que se sube (`TransferArchive.LoginKeys`).
- **Textos nuevos** solo en `values/` y `values-es/`.
- **Cambios pequeños.** No borres archivos: desactiva y redirige.
- **No toques Clips** (sigue en 15 s) ni la interfaz `BackupCloud`.
- **Bloques B y C tocan los dos `UserProfilePage.kt` y `SocialKit.kt`:** haz el B antes que el C y no deshagas en el C lo del B.
- **Bloques C y D tocan `SocialFeed.kt` y `SocialFeedKit.kt`:** haz el C antes que el D y no deshagas en el D lo del C. El D también toca `UserProfilePage.kt` (el ⋮): respeta lo del B.
- **No toques** la versión, la firma, el ID de la app ni los flujos de CI.
- **No cambies la memoria de Gradle** (`gradle.properties`). Si una compilación se queda sin memoria, explícalo en el informe y no subas el número.
- **Antes de compilar, mira el espacio libre en `C:`.** La última vez falló por falta de espacio. Si hay menos de 10 GB libres, no lances la compilación: escríbelo en el informe y para.

## Auditoría y compilación
- Al terminar **cada parte** de cada bloque, haz una auditoría de código: imports, nombres que existan, etiquetas de Hilt, recursos que existan y textos en los dos idiomas. Corrige lo que encuentres.
- Con todas las auditorías limpias, lanza **una vez** `./gradlew :app:assembleArm64FossRelease`.
- Si falla, arregla ese error y vuelve a lanzar solo esa. No lo tapes con funciones vacías.

## Informe
Uno solo, en `design/informes/11-pendientes-juntos.md`, con cuatro secciones (Bloque A, B, C y D). En cada parte pon:
- si está hecha o no;
- archivos y líneas;
- textos nuevos o cambiados;
- cambios del manifiesto o permisos, y por qué.

Al final, el resultado de la compilación y la lista **"Qué probar en el teléfono"**: la del 08 (6 puntos), la del 10 (5 puntos) la del 12 (4 puntos) y la del 13 (6 puntos).
