# Encargo 16: la página de Dezzy con el celular que cambia al hacer scroll

Antes de nada lee `AGENTS.md` completo y cúmplelo.

Es una página web, no código de la app. **No toques nada de `app/`, `docs/` ni `vercel.json`.**
- `docs/` es la web de Mochy (`mochy.fun`): es del autor original y se queda como está.
- Todo lo nuevo va en una carpeta nueva: **`landing/`**.

## La idea (obligatoria)
La página gira alrededor de **un celular que está en pantalla desde que entras**.
- **En escritorio:** el celular queda fijo a la derecha y el texto pasa por la izquierda.
- **En móvil:** el celular queda fijo arriba y el texto pasa debajo.
- **Al hacer scroll,** cada sección cambia lo que muestra el celular, con una transición suave de 400 a 600 ms, como si alguien estuviera usando la app.

### Lo que muestra el celular: videos reales, no imitaciones
La pantalla del celular reproduce **videos cortos grabados de la app real** (los grabas tú desde el teléfono del usuario: mira la parte "La canción y los videos").
- **Prohibido** dibujar pantallas de la app con `div`s, inventar pantallas o usar capturas de otra app.
- Los videos estarán en `landing/media/` con estos nombres: `01-inicio`, `02-reproductor`, …, `10-descargas`, en `.mp4` y `.webm`, con su póster `.jpg`.
- Si algún video no se pudo grabar, esa pantalla muestra un póster gris liso con el nombre del archivo que falta. Así se ve que falta, sin fingir nada.
- Los videos van en bucle, sin sonido, con `playsinline`. Se cargan solo cuando la sección está cerca: `preload="none"` y `IntersectionObserver`.

### Secciones (cada una con su video)
Solo funciones que **existen de verdad** en Dezzy.

| # | Sección | Video | Qué se ve |
|---|---|---|---|
| 1 | Entrada | `01-inicio` | Inicio de Dezzy: portadas, mixes, tarjeta del DJ |
| 2 | Reproductor | `02-reproductor` | Reproductor con la letra sincronizada resaltándose |
| 3 | Letras y traducción | `03-letras` | La letra traducida |
| 4 | DJ Dezzy | `04-dj` | El DJ hablando entre canciones |
| 5 | CrossMix | `05-crossmix` | Dos canciones mezclándose y la portada cambiando poco a poco |
| 6 | ADN de la canción | `06-adn` | Pantalla "ADN de la canción" |
| 7 | Máquina del tiempo | `07-maquina` | Cambio de año, con portadas y lista |
| 8 | Red social | `08-social` | Muro, perfil con portada de video, Mensajes y el mapa de "Cerca de ti" |
| 9 | Videos | `09-videos` | La pestaña Videos y un video a pantalla completa |
| 10 | Sin anuncios y sin conexión | `10-descargas` | Una descarga completándose |
| 11 | Cierre | — | Descarga de la app, QR y enlace al código |

- **El QR** se genera en la propia página (librería pequeña incluida en `landing/`, sin servicios externos) y apunta a `https://github.com/dezzy-music/dezzy-drop/releases/latest`.

### Lo que NO se puede decir
- **No digas "audio FLAC sin pérdida"** como si fuera todo. Puedes decir que muestra el formato real de cada canción y que reproduce archivos FLAC propios.
- **No digas "mapa musical de artistas y géneros":** no existe. Lo que hay es el mapa de "Cerca de ti".
- **No uses "YouTube" ni "YouTube Music" en titulares ni en logos.** Como mucho, una mención en texto pequeño ("usa el catálogo público de YouTube").
- **Ni números inventados** (descargas, usuarios, estrellas), **ni opiniones falsas**.

## La canción y los videos (hazlo primero)

### 1. Buscar la canción
- Busca **una canción con voz y letra** cuya licencia permita usarla en una web pública. Valen:
  - **CC0 o dominio público:** lo mejor, porque no pide nada.
  - **CC BY:** vale si pones el crédito al artista en el pie.
  - **No valen** NC (no comercial), ND (sin cambios) ni "solo uso personal".
- Dónde buscar:
  - Free Music Archive;
  - ccMixter;
  - Jamendo, solo pistas con licencia CC BY o CC0;
  - Wikimedia Commons.
- Comprueba la licencia en la página de la canción, no en un listado.
- En el informe pon:
  - el título y el artista;
  - el enlace a la página de la canción;
  - la licencia, con enlace;
  - el texto de crédito que va en el pie.
- Descarga solo el archivo de audio de esa página oficial. Guárdalo en `landing/media/cancion/` (no se publica: añade esa carpeta a `landing/.gitignore`).
- Pásala al teléfono a `/sdcard/Music/Dezzy/` con `adb push`.
- En Dezzy, añádela como música local y mira si sale la **letra sincronizada**.
  - Si no sale, prueba otra canción (hasta 5).
  - Si ninguna tiene letra sincronizada, usa la mejor que encuentres y apunta en el informe que las secciones 2 y 3 se quedan sin letra. El usuario decide.

### 2. Grabar los 10 videos desde el teléfono
- **Teléfono:**
  - adb en `C:/Users/dezzy/AppData/Local/Programs/platform-tools/adb`, número de serie `863d00583048313238511082d0586c`;
  - pantalla de 720×1640;
  - la app se abre con `adb shell am start -n com.mochyy.mochymusic/.IconStar8`.
- **Cómo grabar:**
  - Graba con `adb shell screenrecord --time-limit 20 /sdcard/dz_XX.mp4` mientras manejas la app con `adb shell input tap/swipe`.
  - Busca dónde tocar con `adb shell uiautomator dump` + `adb pull`, no a ciegas.
  - Bájalo con `adb pull` y borra el archivo del teléfono.
- **Cada clip:**
  - de 6 a 15 segundos, enseñando una sola cosa (la tabla de secciones dice cuál);
  - sin toques de más ni pantallas de carga largas.
- **Convertir:** con ffmpeg (`C:/Users/dezzy/AppData/Local/Microsoft/WinGet/Packages/Gyan.FFmpeg_Microsoft.Winget.Source_8wekyb3d8bbwe/ffmpeg-8.0.1-full_build/bin/ffmpeg.exe`) saca:
  - `.mp4` (H.264, sin sonido);
  - `.webm` (VP9, sin sonido);
  - un póster `.jpg` del primer fotograma.
  - Máximo 2 MB cada video; si pasa, baja calidad o recorta.
- **Antes de empezar:**
  - pon el teléfono en **No molestar**, para que no salgan notificaciones;
  - pon la batería y la hora como estén, sin trucos.
- **Privacidad (muy importante, la página es pública):**
  - **No abras ninguna conversación real** de Mensajes ni notas de voz. Para la sección 8 graba solo la lista de chats si no muestra el texto de los mensajes; si lo muestra, graba solo el Muro y el perfil.
  - No enseñes la cuenta de Google, correos, números de teléfono, claves (`Ajustes → DJ` tiene claves de API: **no entres ahí**), ni la ubicación exacta del mapa de "Cerca de ti" (si sale, deja esa parte fuera).
  - **Mira cada clip fotograma a fotograma** (saca 1 fotograma por segundo con ffmpeg y míralos) antes de darlo por bueno. Si algo privado aparece, vuelve a grabarlo.
  - En el informe, una línea por clip: "revisado, sin datos privados".
- No cambies ajustes de la app para grabar, salvo poner la canción. Si cambias algo (por ejemplo, el tema), déjalo como estaba al terminar.

## Créditos (obligatorio, regla 1 de AGENTS.md)
- **En el pie de la página**, visible y con texto normal (no diminuto): que Dezzy está hecha a partir de **Mochy Music de realidkroo** (`https://github.com/realidkroo/mochy-music`). Y también de ViviMusic, Metrolist y Flow de A-EDev. Copia los nombres y enlaces exactos de la lista de créditos del `README.md`.
- **Junto al botón de GitHub del cierre**, otra mención de Mochy con palabras distintas, por ejemplo "Nació como fork de Mochy Music".
- **Licencia GPL-3.0** en el pie.
- **El código** se enlaza a `https://github.com/dezzy-music/dezzy-drop`, en ningún otro repositorio.

## Diseño
- **Antes de escribir código,** pon en el informe una línea con tu lectura del diseño: tipo de página, público, tono y estética.
- **Letras:**
  - Bricolage Grotesque para títulos y Archivo para el texto. Nada de Inter.
  - Las fuentes van **dentro de `landing/fonts/`** (`woff2`), sin Google Fonts, para no mandar visitas a terceros.
  - Cada tamaño al menos 1,25 veces el anterior.
  - Interlineado de 1,5 a 1,6 en el texto y de 1,1 a 1,2 en los títulos.
  - Líneas de 65 a 75 caracteres como máximo.
- **Color:**
  - Un solo acento verde en OKLCH, con saturación por debajo del 80 %, igual en toda la página.
  - Nada de negro puro ni de blanco puro.
  - Contraste de al menos 4,5:1 en el texto y 3:1 en los títulos.
  - Ni degradados morados o azules, ni brillos, ni neón, ni texto con degradado.
- **Espacios:**
  - Medidas en múltiplos de 4 y 8 px, con espacio generoso.
  - Un solo radio de esquinas, como máximo 16 px.
  - Sin tarjetas dentro de tarjetas ni filas de tres tarjetas iguales.
- **Prohibido:**
  - el titular centrado por defecto;
  - emojis como iconos;
  - efecto de vidrio por defecto;
  - una etiqueta pequeña encima de cada sección;
  - cifras en la entrada;
  - dibujos tipo boceto.
- **La entrada** cabe en la pantalla, sin scroll: titular de 2 líneas como máximo, subtítulo de 20 palabras como máximo y el botón de descarga visible.
- **El celular:** marco realista, con barra de estado (hora, batería) y barra de gestos. El marco se hace con CSS o SVG, pero **la pantalla siempre es el video**.
- **Movimiento:**
  - Solo `transform` y `opacity`. Nunca `transition: all`.
  - Botones y enlaces: transiciones de menos de 300 ms, con `cubic-bezier(0.23, 1, 0.32, 1)`. Nada empieza en `scale(0)`: empieza en 0,95 con opacidad. Al pulsar, `scale(0.97)`.
  - Con `prefers-reduced-motion`: cambios al instante y videos en pausa, mostrando el póster.
- **Botones y enlaces:**
  - Todos los estados: normal, encima, foco, pulsado, desactivado, cargando, error y hecho.
  - Foco visible con `:focus-visible`, nunca quitado.
  - Zonas táctiles de al menos 44 px.
- **Textos:**
  - En español, directos, sin rayas largas (—) y sin palabras vacías de publicidad.
  - Un `<h1>` y títulos en orden.
  - Los videos con `aria-label` que diga qué muestran.
- **Ligera:**
  - HTML, CSS y JS simples, sin frameworks y sin pasos de compilación.
  - Nada de analítica, rastreadores ni cookies.
- **No instales "skills" ni paquetes de `npx`.** Las reglas de diseño están todas aquí.

## Revisar antes de entregar
1. Abre `landing/index.html` en el navegador a **1440 px** y a **390 px** de ancho. Haz capturas, guárdalas en `design/informes/16-capturas/` y corrige espacios, jerarquía, contraste y el cambio del celular al hacer scroll.
2. Repite la revisión al menos una vez más, con ojos nuevos.
3. Comprueba:
   - que no haya errores en la consola;
   - que funcione con el teclado (Tab, foco visible);
   - que con movimiento reducido todo se entienda.

## Informe
Escríbelo en `design/informes/16-landing.md`:
- tu lectura del diseño;
- los archivos creados;
- qué corregiste en cada revisión;
- las capturas;
- la canción y su licencia;
- la lista de clips, con la revisión de privacidad de cada uno, y los que no se pudieron grabar con el motivo.

**Sin git:** no publiques la página. La publicación la decide el usuario.
