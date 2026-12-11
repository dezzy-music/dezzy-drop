# Encargo para Antigravity: Audiolibros con la hoja que se lee sola

**Estado: ESPERA APROBACIÓN DEL USUARIO. No empezar hasta que diga que sí.**

Boceto: `design/oir-boceto.png`, pantallas 1-6 (medidas y colores en `design/oir-hacer.py`, estilo general en `design/estilo-dezzy.md`). Las pantallas 7-9 (Buscar y Biblioteca para todo) y los Podcasts de verdad van en un encargo aparte, **no** en este.
K = `app/src/main/kotlin/com/mochyy/mochymusic`.

Reglas:
- Sin Gradle ni git.
- Sin dependencias nuevas. El EPUB es un zip con XML: léelo con `java.util.zip` y `XmlPullParser`.
- No cambies el esquema de Room. El avance de cada libro va en DataStore o en un archivo JSON propio, dentro de la carpeta de la app.
- No toques versión, firma, app ID, CI ni los `values-*` existentes. Solo crea `audiobook_strings.xml`, con las mismas claves en `values/` (inglés) y `values-es/` (de "tú").
- Antes de usar cualquier función, Grep para confirmar firmas e imports.
- No toques `design/`, `docs/` ni `vercel.json`.
- Solo fuentes legales: LibriVox, Internet Archive, Project Gutenberg y los archivos del propio usuario. Nada de pago ni de bloqueos: todo gratis para todos.

## Qué hacer

### 1. Quinta pestaña (pantalla 1)

1. Pon un quinto botón en la barra de abajo: icono de audífonos, `AUD_O` y `AUD_F` en `oir-hacer.py`. Pásalo a un vector drawable.
   - Busca dónde se arma hoy la barra de 4 iconos (home, search, lib, videos) y añádelo ahí mismo.
2. La pantalla se arma con las piezas de la Biblioteca:
   - `LibraryScaffold`, con título y campo de búsqueda;
   - `LibraryTabChips`, con dos píldoras: Podcasts y Audiolibros.
3. En este encargo, la píldora Podcasts solo muestra un aviso vacío: "Muy pronto".
4. Recuerda qué píldora eligió el usuario la última vez.

### 2. Estantería (pantalla 2)

1. Las portadas son de libro: proporción 2:3, esquinas 3/6 dp, sombra y lomo con degradado a la izquierda.
2. Si un libro no trae imagen, dibuja la portada tipográfica del boceto:
   - fondo de tela, marco fino, título en serif y autor en cursiva;
   - el color sale del título, siempre el mismo para el mismo libro.
3. Arriba, la tarjeta "Sigues en":
   - portada grande, título, "Capítulo X de Y · quedan N h";
   - botón blanco "Seguir leyendo".
4. Debajo, "Tu estante": una fila horizontal con una línea de estante y una rayita blanca de avance bajo cada portada.
5. Al final, "Gratis en LibriVox":
   - Usa la API pública `https://librivox.org/api/feed/audiobooks?format=json`, que no necesita clave. Filtra por idioma con el del teléfono.
   - Las portadas salen de Internet Archive.
   - Si no hay red, muestra un estado vacío amable.
6. El mini reproductor, cuando suena un libro:
   - lleva la portada de libro dentro de su cuadro;
   - cambia "siguiente" por "+30 s".

### 3. Ficha del libro (pantalla 3)

1. La ficha lleva:
   - fondo con la portada difuminada (fija, no animada) y la portada grande;
   - título, autor y quién narra;
   - tres números: capítulos, horas y páginas. Las páginas solo si hay texto.
2. El botón principal cambia según el libro:
   - "Escuchar y leer" si el libro tiene texto sincronizado (ver punto 7);
   - "Escuchar" si no lo tiene.
3. Debajo, dos botones: "Descargar" (usa el sistema de descargas que ya existe; Grep en `playback/` y en las descargas) y "Capítulos".

### 4. Escuchar: la hoja (pantalla 4)

Esta pantalla **no es el reproductor de música**. Es una pantalla propia, a pantalla completa y sin barra de navegación.

1. Papel:
   - fondo crema en degradado, `#F6EFE1` → `#E4D6BC`;
   - borde derecho con rayitas de hojas;
   - barra de estado en tinta oscura.
2. Texto:
   - letra `FontFamily.Serif` (la del teléfono; no descargues fuentes), 17.5 sp, interlineado 1.6, justificado;
   - sangría en cada párrafo y letra capitular roja al empezar el capítulo;
   - arriba, "Capítulo VII" en cursiva y el nombre del capítulo.
3. Marcas de lectura:
   - Lo ya oído va en tinta `#2B2118`.
   - Lo que falta va en `#A8977D`.
   - La frase que suena lleva fondo de resaltador, ámbar al 42 %, con la forma del boceto.
   - La palabra exacta lleva subrayado rojo `#9B2B23`, **solo si la sincronía es exacta**.
4. Cinta roja (marcapáginas) arriba a la derecha. Su largo baja según el avance del capítulo.
5. La página pasa sola cuando la frase que suena llega al final. Hazlo con un deslizado suave y "reducir movimiento" lo deja sin animación.
6. Al tocar una frase, el audio salta a ella.
7. Abajo, en cursiva pequeña: "pág. N · cap. N · velocidad".
8. Para quien usa TalkBack, cada párrafo es un bloque que se puede leer.

### 5. Al tocar la hoja (pantalla 5)

1. Sube una bandeja de papel `#F3EADA` con esquinas de 30 dp. Lleva:
   - la barra del **capítulo**;
   - el tiempo y lo que queda;
   - −15 s, pausa y +30 s, con los iconos reales `replay` y `ic_untitled_pause`;
   - tres píldoras: velocidad (`speed`), Índice (`list`) y Dormir (`bedtime`).
2. La bandeja se esconde sola a los 3 s.
3. Deslizar hacia abajo cierra la hoja y el libro sigue en el mini reproductor.

### 6. De noche: solo la frase (pantalla 6, cambiada por el usuario)

1. **La hoja sigue siendo blanca** (`#F4EEE2`) con la misma tinta del día, pero casi todo queda a oscuras. **No hay lámpara dibujada.**
2. Una capa oscura cubre la hoja (`#0A0806` al 95 % en las orillas). Solo deja un óvalo pequeño de luz cálida sobre la frase que suena:
   - el óvalo tiene más o menos el ancho del texto y el alto de 3 renglones;
   - por dentro tiene un toque ámbar muy leve;
   - desde el borde del óvalo se oscurece rápido.
   - Valores exactos en `oir-hacer.py`, clase `.foco`.
   - Lo demás casi no se ve, a propósito.
3. Cuando cambia de frase, el óvalo baja suave (unos 600 ms) hasta la nueva:
   - dibújalo en un solo `drawWithContent` con `Brush.radialGradient` encima del texto;
   - anima solo el centro con `animateOffsetAsState`;
   - nada de desenfoque animado;
   - con "reducir movimiento", salta sin animación.
4. La barra de estado y el pie van en tono claro `#CFC4AE`.
5. Se activa:
   - con el tema oscuro de la app; o
   - con un ajuste "luz de lectura": automático, siempre o nunca.
6. "Dormir" acepta 15, 30 o 60 min, o "fin del capítulo". Al acabar, el audio baja poco a poco y se pausa.

### 7. De dónde sale el texto sincronizado

Esta es la parte difícil. Sé honesto en el informe sobre qué quedó exacto y qué no.

1. **Exacto: EPUB 3 con "media overlays".**
   - Son archivos `.smil` que dicen en qué segundo empieza cada frase.
   - El usuario los importa desde sus archivos. Herramientas como Storyteller (código abierto, MIT) los generan.
   - Lee el SMIL y resalta frase y palabra con los tiempos reales.
2. **Aproximado: libro de LibriVox con su texto de Gutenberg.**
   - Reparte el tiempo de cada capítulo entre sus frases según el número de letras.
   - Solo resalta la frase, sin la palabra.
   - Muestra una sola vez el aviso "Sincronía aproximada".
   - Pon un botón "la voz va aquí": el usuario toca una frase y el reparto se reajusta desde ese punto.
   - Si no encuentras el texto del mismo libro y la misma edición, trátalo como "solo audio".
3. **Solo audio: `.m4b` o `.mp3` propios, sin texto.**
   - Abre la misma hoja, pero con la portada grande y la lista de capítulos.
   - El botón de la ficha dice "Escuchar".

### 8. Reproducción

1. Usa el servicio de reproducción que ya existe (Grep en `MusicService` y `PlayerConnection`). Cada capítulo es un elemento de la cola.
2. Con un audiolibro sonando:
   - **CrossMix se apaga** (Grep en `CrossmixDirector`): nunca mezcla un capítulo con una canción;
   - tampoco se activan DJ ni autoplay de música.
3. Guarda el segundo exacto de cada libro al pausar y al cerrar la app, y retómalo al volver.

## Pruebas

Pruebas unitarias para:
- leer un SMIL de ejemplo, con tiempos y frases;
- el reparto aproximado por letras y su reajuste al tocar "la voz va aquí";
- elegir qué frase toca en un segundo dado;
- el avance del libro (capítulo y segundo), guardado y recuperado.

## Informe

Corto y en español sencillo:
- archivos nuevos y cambiados;
- en qué se aparta del boceto;
- qué tipo de sincronía funciona de verdad;
- qué no pudiste verificar.
