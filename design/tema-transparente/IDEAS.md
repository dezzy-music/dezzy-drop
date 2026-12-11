# Tema transparente (fondo propio detrás de toda la app)

Estado: **ideas, sin aprobar.** Falta el boceto. Nadie escribe código todavía.
Si se acaban los tokens, Antigravity puede leer esto, pero **solo para investigar y proponer**: no programa nada hasta que el usuario apruebe un boceto.

## Qué pidió el usuario
- Un tema donde la app es transparente y se ve un fondo propio, como en OpenTune, pero hecho diferente.
- El fondo puede ser:
  - una imagen de **Pinterest**;
  - una imagen de la **galería**;
  - un **video en movimiento**.

## Qué hace OpenTune (lo que NO hay que copiar tal cual)
Pone una imagen fija detrás de todo, con desenfoque y oscurecido parejos. Todo se ve igual de apagado y el texto a veces cuesta leerlo.

## Ideas para Dezzy
1. **Oscurecer solo donde hay texto.** No se apaga toda la imagen: solo se pone un degradado suave detrás de títulos y listas. La app mide qué tan clara es la imagen en cada zona y oscurece solo lo necesario.
2. **Colores sacados del fondo.** Botones, píldoras y la barra de abajo toman el color del fondo elegido. Usa `ArtworkPalette` y `CoverThemeColor`, que ya existen.
3. **Tarjetas de vidrio.** Cada tarjeta desenfoca solo lo que tiene detrás. Usa lo que ya existe: `GlassKit`, `FrostedGlass` y `BlurEffectCache`. En Android 11 o anterior se usa un tinte semitransparente, sin desenfoque.
4. **Pinterest sin API ni cuenta.** Desde Pinterest se toca "Compartir → Dezzy" y Dezzy recibe el enlace o la imagen. Así no hacen falta claves ni login. También se puede pegar un enlace.
5. **Video: un bucle corto.**
   - El usuario recorta de 3 a 8 s de un video de la galería.
   - Se guarda sin sonido, a 720p como máximo y a 30 fps.
   - Se pausa con la pantalla apagada, con la app en segundo plano o con el ahorro de batería activo.
6. **Usar un Clip de Dezzy como fondo.** Los Clips ya son videos cortos de la red social de Dezzy, así que cualquiera puede servir de fondo. OpenTune no tiene nada así.
7. **Fondo que respira con la música.** Un brillo muy leve al ritmo de la canción. Viene apagado por defecto y se desactiva solo si la animación del sistema está reducida.
8. **Encuadre.** Al elegir la imagen se toca su punto importante, por ejemplo una cara. Así ese punto nunca queda tapado en ninguna pestaña ni en una tablet.
9. **Compartir tu tema.** El fondo y sus ajustes se mandan a un amigo por la red social (Nostr) y lo aplica con un toque. Es gratis y sin tienda.
10. **Fondo por momento (opcional).** Un fondo de día y otro de noche, o uno por pestaña.

## Recomendación para la primera versión
Ideas 1, 2, 3, 4 y 5. Las ideas 6 y 9 van después, y la 7, la 8 y la 10 son extras.

## Dónde mirar en el código (K = app/src/main/kotlin/com/mochyy/mochymusic)
- `K/ui/theme/Theme.kt`, `ArtworkPalette.kt`, `CoverThemeColor.kt`: tema y colores.
- `K/ui/component/GlassKit.kt`, `FrostedGlass.kt`, `BlurEffectCache.kt`, `AgslShader.kt`: vidrio y desenfoque.
- `K/modules/skin/SkinParser.kt` y `K/modules/ModuleLooks.kt`: ya existe un sistema de "skins"; ver si el fondo cabe ahí.
- `K/ui/player/customize/PlayerBackgroundStyles.kt`: fondos del reproductor; no deben pelear con el fondo global.
- `K/constants/PreferenceKeys.kt`: `DynamicThemeKey`, `PureBlackKey`.
- `K/MainActivity.kt` y `K/ui/component/AppNavigation.kt`: dónde se pinta el fondo de toda la app.

## Riesgos
- **Batería y fluidez con video.** Hay que usar un solo reproductor, decodificar por hardware y pausar siempre que no se vea.
- **Texto ilegible.** La idea 1 lo evita. Hay que medir el contraste (4.5:1).
- **Derechos de las imágenes de Pinterest.** El fondo es solo para uso personal. Al compartir un tema (idea 9) se avisa que la imagen es de otra persona.
- **No tocar el esquema de Room.** El fondo se guarda como archivo en la carpeta de la app y su ruta en DataStore.

## Siguiente paso
1. El usuario elige ideas.
2. Boceto con la UI real, en `design/tema-transparente/`.
3. El usuario aprueba el boceto.
4. Se escribe el encargo en `design/encargos/`.
5. Antigravity lo programa.
