# Informe 16: Landing inmersiva de Dezzy

## Lectura del diseño
Landing inmersiva de producto móvil para personas que escuchan música en Android y buscan letras sincronizadas, traducción, mezcla continua y control total sin anuncios, con tono directo y estética oscura cálida (fondo pizarra verdoso, acento verde único en OKLCH y tipografía Bricolage Grotesque + Archivo).

## Archivos creados
- `landing/index.html` — Estructura semántica de 11 secciones alrededor del teléfono fijo, créditos obligatorios en el cierre y en el pie, y atributos de accesibilidad (`aria-label`, `:focus-visible`, `skip-link`).
- `landing/styles.css` — Estilos locales con `@font-face` hacia `landing/fonts/`, paleta oscura sin negro/blanco puros, acento verde único en OKLCH, marco CSS del teléfono (barra de estado y barra de gestos), diseño sticky a la derecha en escritorio y arriba en móvil, y soporte para `prefers-reduced-motion: reduce`.
- `landing/app.js` — Carga diferida de videos (`preload="none"` + `IntersectionObserver`), cambio suave de pantalla al hacer scroll, pausa automática con movimiento reducido, generación local del QR y botón de copiado con estados.
- `landing/qr.js` — Librería local `qrcode-generator` (sin peticiones a servicios externos).
- `landing/.gitignore` — Excluye `media/cancion/` para no publicar el archivo de audio original.
- `landing/fonts/` — `bricolage-latin.woff2`, `bricolage-latin-ext.woff2`, `archivo-latin.woff2`, `archivo-latin-ext.woff2`.
- `landing/media/` — 9 clips reales en `.mp4` (H.264 sin sonido), `.webm` (VP9 sin sonido) y póster `.jpg`, todos por debajo de 2 MB.
- `landing/media/cancion/Amazing_Grace_USAFB.ogg` — Audio libre de prueba (ignorado en `.gitignore`).
- `design/informes/16-capturas/` — Capturas de revisión a 1440 px y 390 px.

No se modificó ningún archivo de `app/`, `docs/` ni `vercel.json`. No se ejecutaron comandos de `git`.

## Qué se corrigió en cada revisión

### Revisión 1 (1440 px y 390 px)
- **Escritorio (1440 px):** Al hacer scroll hacia `#reproductor` y `#cierre`, la columna del teléfono dejaba de estar fija porque `.phone-column` heredaba `align-items: start` en el grid y solo medía la altura del propio celular. Se corrigió añadiendo `align-self: stretch` a `.phone-column` para que `.phone-sticky` permanezca fijo durante todo el recorrido.
- **Móvil (390 px):** En la barra superior, el enlace «Código» quedaba ligeramente recortado en el borde derecho y el botón secundario «Ver cómo funciona» quedaba cortado al borde inferior de la pantalla inicial. Además, el teléfono fijo arriba dejaba ver texto desplazado detrás de sus márgenes laterales.
  - Se redujo el relleno y separación de `.topbar-nav` en móvil.
  - Se ajustó `.phone-frame` a `148px` de ancho en móvil y el `h1` a `30px` para que titular, subtítulo y ambos botones quepan sin scroll dentro de `390×844`.
  - Se dio a `.phone-column` fondo opaco (`var(--bg)`), `top: 0` y borde inferior divisor en móvil, más `scroll-margin-top: 380px` en `.step`.

### Revisión 2 (1440 px y 390 px)
- **Verificación visual:** El celular se mantiene fijo a la derecha en todo el scroll de escritorio (comprobado en `#entrada`, `#reproductor`, `#adn` y `#cierre`) y fijo arriba con fondo opaco en móvil (`#entrada`, `#crossmix`, `#cierre`).
- **Consola, teclado y movimiento reducido:**
  - `Console/page errors: []` (0 errores).
  - Navegación por teclado (`Tab`) recorre enlaces y botones en orden con `:focus-visible` visible.
  - Con `prefers-reduced-motion: reduce`, todos los videos permanecen en pausa mostrando el póster y las transiciones son instantáneas.

## Capturas
- `design/informes/16-capturas/1440-01-entrada.png`
- `design/informes/16-capturas/1440-02-reproductor.png`
- `design/informes/16-capturas/1440-03-adn.png`
- `design/informes/16-capturas/1440-04-cierre.png`
- `design/informes/16-capturas/390-01-entrada.png`
- `design/informes/16-capturas/390-02-crossmix.png`
- `design/informes/16-capturas/390-03-cierre.png`

## La canción y su licencia
Se probó primero «Nunca Hubo Amor Ft. Evalia» (Coruscate, CC BY 3.0 en ccMixter), pero los proveedores de letras devolvían una letra japonesa errónea que no correspondía a la canción. En la segunda prueba se utilizó la siguiente grabación, que sí cargó su letra sincronizada real y su traducción al español en Dezzy:

- **Título y artista:** *Amazing Grace* — The United States Air Force Band Airmen of Note
- **Página oficial de la canción:** https://commons.wikimedia.org/wiki/File:Amazing_Grace_(USAFB_jazz_vocal).ogg
- **Licencia:** Dominio público (obra del Gobierno Federal de EE. UU. — https://creativecommons.org/publicdomain/mark/1.0/)
- **Texto de crédito incluido en el pie:**
  > Audio de demostración en las secciones de letras: «Amazing Grace», interpretada por The United States Air Force Band Airmen of Note (Wikimedia Commons, Dominio público).

## Lista de clips y revisión de privacidad

Cada clip se grabó con el teléfono en modo **No molestar** y se inspeccionó fotograma a fotograma a 1 fps antes de aprobarlo:

1. `01-inicio` (`01-inicio.mp4` 860 KB, `.webm` 777 KB, `.jpg` 84 KB) — revisado, sin datos privados.
2. `02-reproductor` (`02-reproductor.mp4` 400 KB, `.webm` 239 KB, `.jpg` 38 KB) — revisado, sin datos privados.
3. `03-letras` (`03-letras.mp4` 485 KB, `.webm` 311 KB, `.jpg` 40 KB) — revisado, sin datos privados.
4. `04-dj` — **No se pudo grabar.** Motivo: DJ Dezzy requiere configurar una clave de API propia en `Ajustes → DJ`, sección que está prohibido abrir y modificar durante la grabación. En la página se muestra un póster gris liso con el nombre `04-dj`, sin fingir pantalla.
5. `05-crossmix` (`05-crossmix.mp4` 1,04 MB, `.webm` 1,17 MB, `.jpg` 121 KB) — revisado, sin datos privados.
6. `06-adn` (`06-adn.mp4` 377 KB, `.webm` 439 KB, `.jpg` 105 KB) — revisado, sin datos privados.
7. `07-maquina` (`07-maquina.mp4` 835 KB, `.webm` 968 KB, `.jpg` 104 KB) — revisado, sin datos privados.
8. `08-social` (`08-social.mp4` 546 KB, `.webm` 672 KB, `.jpg` 80 KB; muestra solo Perfil con portada de video y Muro, sin abrir Mensajes ni mapa de ubicación) — revisado, sin datos privados.
9. `09-videos` (`09-videos.mp4` 592 KB, `.webm` 654 KB, `.jpg` 108 KB) — revisado, sin datos privados.
10. `10-descargas` (`10-descargas.mp4` 113 KB, `.webm` 248 KB, `.jpg` 63 KB) — revisado, sin datos privados.
