# Encargo 22b: Experiencias y Mapa con los temas de la app

Las pantallas nuevas del 22 tienen colores fijos (`Color(0x…)`), así que siempre salen oscuras.
Archivos: `ui/screens/experiences/ExperiencesScreen.kt`, `ExperiencesVisuals.kt`,
`ui/screens/musicmap/MusicMapScreen.kt`, `MusicMapSheet.kt`, `WhereSongPlaysScreen.kt`.

Que respeten los 3 temas igual que el resto de la app:
- **Oscuro y claro:** toma fondos, tarjetas y textos de `MaterialTheme.colorScheme` / `LocalAppPalette`
  (`ui/theme/Theme.kt`), como hacen las demás pantallas. Fuera los colores fijos de fondo, tarjeta y texto.
  Se pueden quedar fijos solo los colores "de arte" (el globo, los degradados de portada, el tocadiscos).
- **Estilo Dezzy (fondo de pantalla propio, `CustomBackgroundOverlay`):** el fondo de estas pantallas debe ser
  transparente para que se vea el fondo del usuario, con las tarjetas en el vidrio de la app (`GlassKit`)
  como las otras pantallas cuando ese fondo está activo.
- El texto siempre legible en los 3 (contraste AA).

Código mínimo, sin rediseñar. Compila con `./gradlew :app:compileArm64FossDebugKotlin`. Sin APK ni commit.
Informe corto en `design/informes/22b-experiencias-con-temas.md`.
