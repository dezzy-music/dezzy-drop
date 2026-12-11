# Encargo 24: la chica nueva en la app

Boceto aprobado: `design/chica-pantallas.html` (y `design/chica-animada.html`).
**Las imágenes ya están puestas** en `app/src/main/res/drawable-nodpi/` (no las toques):

| Archivo | Tamaño | Qué es |
|---|---|---|
| `dezzy_girl_base.webp` | 875×1520 | chica con teléfono; la pantalla del teléfono está vacía (negra) |
| `dezzy_girl_eyes_closed.webp` | 290×86 | parche de ojos cerrados, va en (228, 372) de la base |
| `dezzy_girl_mouth_open.webp` | 160×94 | parche de boca abierta, va en (300, 468) de la base |
| `dezzy_girl_terms.webp` | 640×848 | NUEVA: chica leyendo una hoja |
| `migration_mascot`, `donate_character`, `tv_mascot`, `module_store_welcome` | — | mismas proporciones de antes, solo cambió el dibujo: **no requieren código** |

Regla: código mínimo (estilo "ponytail"). Nada de clases o archivos nuevos si no hace falta. No toques
traducciones, versión, esquema de base de datos ni otros archivos.

## 1. `ui/screens/setup/welcome/DezzyWelcomeArt.kt`

Coordenadas en píxeles de la base nueva (875×1520):
- `CanvasW = 875f`, `CanvasH = 1520f`, `SplitX = 622`, `EyesX = 228f`, `EyesY = 372f`, `MouthX = 300f`, `MouthY = 468f`, `HeadTop = 120f`.
- **Pantalla del teléfono**: esquinas arriba-izq (653,103), arriba-der (779,89), abajo-der (829,394), abajo-izq (694,412).
  En `loadDezzy`, antes de partir la base, cópiala a un bitmap mutable y píntale UNA vez la pantalla:
  un `Path` con esas 4 esquinas relleno de `#0B0B10`, y encima la estrella del ícono "Medianoche"
  (`res/drawable/ic_app_fg_star_1.xml`): usa sus dos `pathData` con `PathParser.createPathFromPathData`
  (androidx.core.graphics), la estrella exterior `#F7F5FF` con `FillType.EVEN_ODD` y el centro `#7C3AED`.
  Los paths ocupan 80..880 en ambos ejes: escálalos para que la estrella mida 0.66 del ancho de la pantalla,
  centrada en el centro del cuadrilátero un poco arriba (46 % de la altura), y gíralos con el ángulo del borde
  de arriba (atan2(89-103, 779-653)). Así la estrella se mueve sola con el brazo, sin código por frame.
- **Quitar** el graffiti y las estrellas que orbitan: ya no se dibujan (`drawStars`, `star`, `moon`,
  `GraffitiW/Ratio`, cargar `dezzy_graffiti`). No borres el archivo del graffiti.
- **Tamaño**: la chica va pegada abajo, ancho `min(1.15 * w, 560dp)`, pero nunca tan alta que su tope (`HeadTop`)
  quede por encima de `statusTop + 110dp` (ahí está el título). Centrada en x. Mantén el degradado de abajo.
- **Movimiento** (mismos mesh, `Rows` y `ArmCols` de ahora): respiración igual; la cabeza se ladea solo en `y < 620`
  (cero a partir de 620, más fuerte arriba); el brazo (`x > SplitX`) se mece solo en `y < 650`, más fuerte arriba,
  así el teléfono se mueve con la mano. Parpadeo y boca (hablar) como están, con las coordenadas nuevas.
- **Letras de fondo**: detrás de la chica, llama a `WelcomeWords(clock, fontSize = 64.dp, firstRowTop = <statusTop + 150dp>)`
  que ya existe en `WelcomeBackdrop.kt` (hoy no se usa). Envuelve en un `Box` el `Spacer` actual y pon
  `WelcomeWords` primero. Con animaciones apagadas el reloj no avanza, así que quedan quietas: bien.

## 2. `ui/screens/listentogether/ListenTogetherEntryScreen.kt` (`DezzyGirl`)
Cambia 1200f/896f → 1520f/875f, el offset de los ojos a (228, 372) y su tamaño a 290×86, todos sobre 875×1520.
Actualiza el comentario de arriba.

## 3. `ui/screens/setup/onboarding/TermsPage.kt`
`PoppingMascot(R.drawable.dezzy_girl_terms, entrance, contentScale = ContentScale.Fit, alignment = Alignment.TopCenter)`
y borra `DezzyHeadCrop`. Si `PoppingMascot` fija una proporción (`MascotAspect`), usa 640/848 para esta.

## 4. `ui/screens/social/SocialAccountScreens.kt`
No cambia nada.

## Comprobar
`./gradlew :app:compileArm64FossDebugKotlin` hasta BUILD SUCCESSFUL. No hagas APK, no hagas commit.
Al final di qué archivos cambiaste y cualquier cosa que no pudiste hacer como dice aquí.
