# Encargo para Antigravity: Podcasts como una radio de madera

**Estado: ESPERA APROBACIÓN DEL USUARIO. Va DESPUÉS del encargo de audiolibros (`audiolibros-encargo.md`), que crea la quinta pestaña y la píldora Podcasts.**

Boceto v2: `design/podcasts-boceto.png`, pantallas 1-6. Las medidas y colores exactos están en el CSS de `design/podcasts-hacer.py`: clases `.radio`, `.madera`, `.vid`, `.kn`, `.pzb`, `.recorte`, `.rc`, `.pr`.

**La idea, para que no se pierda:**
- Los audiolibros son **papel**: la hoja.
- Los podcasts son **una radio**: caja de nogal, bisel de latón y una ventana de dial que se enciende en ámbar.
  - Tus programas son estaciones del dial.
  - Lo que dicen se lee en la ventana encendida.
  - Los temas del episodio son marcas de un segundo dial y la aguja avanza.
- Lo que guardas se vuelve papel: recortes, como en los libros.
- La navegación, la barra, el mini reproductor y la Biblioteca siguen siendo los reales de la app.

K = `app/src/main/kotlin/com/mochyy/mochymusic`.

Reglas:
- Sin Gradle ni git, y sin dependencias nuevas.
- No cambies el esquema de Room. Suscripciones, avance y recortes van en DataStore o en un archivo JSON propio.
- No toques versión, firma, app ID, CI ni los `values-*` existentes. Solo crea `podcast_strings.xml`, con las mismas claves en `values/` (inglés) y `values-es/` (de "tú").
- Antes de usar cualquier función, Grep para confirmar firmas e imports.
- No toques `design/`, `docs/` ni `vercel.json`. De `providers/innertube` solo lee: si necesitas cambiar algo ahí, dilo en el informe y no lo hagas.
- Todo gratis, sin cuentas ni bloqueos.

## Materiales: hazlos una vez y reutilízalos

Créalos en un archivo `PodcastRadioStyle.kt` dentro de la carpeta de la pantalla.

1. **Madera:**
   - un degradado de nogal, de `#5E3B26` a `#2A1910`;
   - vetas hechas con dos patrones de rayas finas muy tenues, en un solo `drawBehind`;
   - nada de imágenes ni de ruido animado.
2. **Latón** (perillas y botones redondos): degradado radial `#F3D79A` → `#C9A45C` → `#7A5A28` y sombra suave abajo.
   - La perilla tiene estrías finas y una rayita que marca la posición.
3. **Ventana del dial:**
   - vidrio oscuro con un degradado radial de `#3A2410` a `#0E0905`;
   - un brillo ámbar suave al centro;
   - un reflejo diagonal arriba;
   - bisel de latón de 2 dp.
4. **El dial:**
   - rayitas cortas y largas al estilo de la regla de la Máquina del tiempo (busca `StatsRuler` o la regla con Grep y reutiliza su forma de dibujar);
   - los nombres van en serif cursiva (`FontFamily.Serif`);
   - la aguja es naranja `#FF6A3D` con un brillo leve.
5. **Papel:** el mismo de la hoja de los audiolibros (`#F4EEE2`, tinta `#2B2118`, rojo `#9B2B23`), con orillas cortadas disparejas, como recorte.

## Qué hacer

### 1. La radio en la pestaña (pantalla 1)

1. En la píldora Podcasts va una caja de madera con:
   - **Dial de estaciones:** cada suscripción es una estación y la que suena va encendida.
     - Si deslizas el dial, la aguja se engancha a la estación más cercana con una vibración corta (háptica) y suena el último episodio de ese programa.
     - Con más de 5 suscripciones, el dial se desplaza de lado.
   - **Perilla "Largo":** al girarla con el dedo, el largo cambia entre 15, 30 y 45 min y Todo, con un clic háptico en cada paso.
   - **Texto:** "Tu programa de hoy", con "N episodios nuevos · N min".
   - **Botón de latón ▶:** empieza tu programa.
2. Debajo, "Después en tu programa" con las dos siguientes.
3. Cómo se arma tu programa, en una función pura que se pueda probar:
   - Toma lo nuevo de las suscripciones, sin escuchar o a medias. El más reciente va primero, alternando programas.
   - Ve sumando hasta llenar el largo elegido.
   - Si un episodio no cabe completo y tiene temas, toma solo los que quepan.
   - Si va a medias, empieza donde te quedaste.
4. Suscribirse: un botón "Seguir" en la página del podcast (búscala con Grep). Se guarda en la app.

### 2. Escuchando (pantalla 2)

1. La pantalla completa es de madera. Arriba van la portada chica, el programa, el episodio y un botón para cerrar.
2. **Ventana encendida** (unos 300 dp de alto) con lo que dicen, en ámbar:
   - la frase que suena en 25 sp bold `#FFE6B5` con un brillo leve;
   - las ya dichas suben y se apagan al 50 % y luego al 28 %;
   - la siguiente va al 32 %;
   - la frase nueva entra subiendo (unos 350 ms, solo con `graphicsLayer`);
   - al tocar una frase, el audio salta a ella.
3. **Dial de temas** debajo:
   - las marcas y los nombres son los temas y la aguja es el momento actual;
   - arrastrar la aguja busca dentro del episodio y se engancha al inicio de un tema con vibración.
4. Controles:
   - el tiempo;
   - −15 s y +30 s en crema (icono real `replay`);
   - **pausa en un botón redondo de latón** (icono `ic_untitled_pause` en tinta oscura);
   - tres píldoras con borde de latón: velocidad (`speed`), Recortar (`library_add`) y Programa (`list`).
5. Con un podcast sonando, **CrossMix se apaga**.

### 3. Recortar (pantalla 3)

1. "Recortar" toma los últimos 30 s y muestra encima un recorte de papel con:
   - el programa, el episodio y los segundos;
   - la frase en serif de 21 sp;
   - **dos marcas rojas** que se arrastran para ajustar el principio y el final (se enganchan a frases enteras);
   - los botones "Guardar" y "Compartir".
2. El recorte entra con un pequeño giro y una sacudida, como si cayera el papel. Con "reducir movimiento" entra sin animación.
3. "Compartir" usa los Clips de la red social (Grep `Clip` en `K/social/`): el audio de esos segundos más el texto del recorte.
   - Si no se puede recortar el audio, comparte el enlace al episodio en ese segundo, con el texto. Dilo en el informe.
4. Si el episodio no tiene texto, el recorte muestra la portada y el minuto.

### 4. Tus recortes (pantalla 4)

1. Van en Biblioteca › Podcasts, con una segunda pista: Programas, Episodios, Recortes y Descargados.
2. Cada recorte es un papel, un poco girado (entre −1.2° y 1°, fijo para cada recorte), con:
   - la frase en serif;
   - la portada chica, el programa y el minuto;
   - un botón ▶ en tinta que suena solo ese pedacito.
3. Al tocar el texto, se abre el episodio en ese segundo.

### 5. La programación (pantalla 5)

1. Desde "Programa" se abre una hoja de papel, igual que la de los libros, impresa como una cartelera de radio:
   - la fecha en cursiva y el título "Tu programa de hoy";
   - una línea por episodio con la **hora real** en que empieza, el programa y el episodio;
   - lo que suena, en rojo;
   - al final, "Termina a las HH:MM".
2. Las líneas se pueden arrastrar para cambiar el orden. Abajo van "Agregar" y "Cambiar largo".
3. **DJ, opcional:** si el DJ de Dezzy está activo (Grep `Dj` en K), entre episodios dice una frase corta como "Y ahora, a Radio Sur: la historia del bolero, en nueve minutos." Usa la voz que ya tiene la app.
   - En la cartelera, esa frase sale en cursiva bajo el episodio.
   - Si el DJ no está activo, no hay frase.

### 6. Sin texto (pantalla 6)

1. Si el episodio no tiene subtítulos ni transcripción, la ventana encendida muestra la portada teñida de ámbar (un filtro de color fijo, sepia y cálido) y el dial de temas sigue igual.
2. Si tampoco hay temas, el dial queda como una barra con la aguja.

## De dónde salen los datos (ya existe, reutiliza)

- **Podcasts y episodios:** YouTube Music, con el código que ya existe (Grep `podcast` en `providers/innertube/.../YouTube.kt` y en `K/video/innertube/YouTube.kt`, donde está `podcastHeader`).
- **Texto:** subtítulos con `providers/innertube/.../Captions.kt` y `K/video/data/video/OfflineSubtitleStore.kt` (`resolveCaptionTracks`).
  - Prefiere los escritos por personas.
  - Junta los trozos cortos en frases usando los signos de puntuación o pausas de más de 0.7 s.
- **Temas:** capítulos del video o marcas de tiempo de la descripción (líneas tipo `12:30 Título`).
- **Seguir donde te quedaste:** `PlayerPreferences.kt` ya tiene algo para "Podcasts y otras pistas largas" (Grep). Reutilízalo.

## Rendimiento

- La madera, el latón y el vidrio son degradados fijos dibujados una vez (`drawWithCache`).
- No uses `blur` animado ni sombras animadas.
- El brillo del texto es una sombra fija, no animada.

## Pruebas

Pruebas unitarias para:
- armar tu programa: que llene el largo, que recorte por temas y que retome los episodios a medias;
- juntar subtítulos en frases;
- leer las marcas de tiempo de la descripción;
- elegir la frase que toca en un segundo dado;
- que el recorte quede en frases enteras;
- que la aguja se enganche a la estación o al tema más cercano.

## Informe

Corto y en español sencillo:
- archivos nuevos y cambiados;
- en qué se aparta del boceto;
- de dónde salió el texto en tus pruebas;
- si compartir lleva el audio o solo el enlace;
- qué no pudiste verificar.
