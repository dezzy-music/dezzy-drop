# Encargo 31: Podcasts (contenido de AntennaPod, cara de Dezzy)

Antes de nada lee `AGENTS.md` completo y cúmplelo. **Boceto APROBADO:** `design/podcasts2-boceto.png` (9 pantallas; medidas y textos en `design/podcasts2-hacer.py`). **Reemplaza** a `design/podcasts-encargo.md` (la radio de madera ya no va).
K = `app/src/main/kotlin/com/mochyy/mochymusic`. Rama `dezzy-novedades`. Va **después del 30** (reúsa su forma de tocar por el reproductor y los 4 estilos). Commit al final, **sin push**. Informe en `design/informes/31-podcasts.md`.

## La idea
AntennaPod (GPL-3, github.com/AntennaPod/AntennaPod) pone **el contenido y el trabajo pesado**: buscar programas, leer los feeds RSS, capítulos, transcripciones, descargas. **Nada de su interfaz.** Todo en Compose con las piezas de Dezzy. **Sin importar de Spotify** (el usuario lo quitó).

## Reglas
- No metas la app entera (es Java y enorme). Haz `git clone` en `C:\Users\dezzy\antigravity\AntennaPod` (fuera del repo), lee sus módulos `parser/feed` (RSS, Atom, iTunes, `podcast:` namespace), `parser/media` (capítulos ID3 y Vorbis), `parser/transcript` y `net/discovery`, y **pórtalos a Kotlin** en `K/podcast/`, solo lo que hace falta. Todo archivo copiado o traducido lleva su cabecera GPL y "basado en AntennaPod".
- Crédito: AntennaPod al final de la lista de créditos del README (sin tocar los que ya están).
- **Directorios sin claves**: Apple Podcasts (`itunes.apple.com/search?media=podcast` y el top por país de `rss.applemarketingtools.com`), fyyd y gpodder.net. **Podcast Index no**: pide clave y AGENTS.md prohíbe meter secretos. Pegar un enlace RSS también vale. Importar y exportar **OPML**.
- **Sin cambios de base de datos.** Suscripciones, episodios, progreso, cola y ajustes van en JSON en `filesDir/podcasts/` (un archivo por programa para los episodios). Escribe con archivo temporal + renombrar, para no corromper.
- **Suena por el reproductor de Dezzy** como `AudiobookPlaybackHelper` (mediaId `podcast:`). Mini reproductor, notificación y Bluetooth como con la música. Guarda el minuto de cada episodio cada pocos segundos y al pausar.
- Descargas con WorkManager a la carpeta de la app; respetar "solo con Wi-Fi". Borrado automático al terminar de escuchar (si está activo).
- Textos nuevos en `res/values/` y `res/values-es/`.

## Qué hacer (pantallas del boceto)
1. **Entrada**: la tarjeta Podcasts de Experiencias hoy dice "pronto" (`ExperiencesScreen.kt`, `ExperienceId.PODCASTS`, ruta `null`). Dale la ruta `podcasts` y quita "pronto".
2. **Inicio** (1-3): píldoras Inicio / Tus programas / Cola / Descargas. "Sigue escuchando" con barra, Continuar, velocidad y Cola. "Tus programas" con globito de nuevos. "Nuevos para ti" = episodios nuevos de tus suscripciones (bandeja de AntennaPod).
3. **Programa** (4): portada grande y **colores de su carátula** de fondo (reúsa `DetailCoverBackground`/`CoverTint`). Seguir / Último / ⚙ (velocidad propia del programa, descarga automática, saltar los primeros N segundos). Pestañas Episodios / Sin escuchar / Descargados. Cada episodio: fecha, duración, NUEVO o "✓ Escuchado", descargar, a la cola, reproducir, barra si va a medias.
4. **Episodio sonando** (5): carátula grande con su paleta, barra partida por capítulos (entera si no hay), velocidad, −15 s / +30 s, temporizador (`SleepTimer`), Capítulos, Transcripción y **Saltar silencios** (Media3 `setSkipSilenceEnabled`).
5. **Transcripción** (6): si el feed trae `podcast:transcript` (SRT, VTT, JSON o HTML), el texto avanza con la voz y la línea actual en grande, como la letra de las canciones de Dezzy. Tocar una línea salta ahí. Si no hay, no se muestra el botón.
6. **Capítulos** (7): hoja de vidrio; de `podcast:chapters` (JSON), Podlove o ID3 del archivo.
7. **Cola y descargas** (8): cola ordenable arrastrando, quitar, limpiar; descargas automáticas solo Wi-Fi, cuántos guardar por programa, espacio usado.
8. **Descubrir** (9): buscador (programas, temas o enlace RSS), píldoras de categorías, top de tu país, "el más escuchado esta semana".
9. **Los 4 estilos** (negro, claro, estilo Dezzy, fondo con imagen) igual que en el encargo 30, sin ajuste nuevo.
10. Revisar feeds: al abrir la app (máx. una vez cada hora) y con WorkManager cada 6 h, solo si hay suscripciones.
11. Estados: cargando, sin internet (lo descargado sí suena), feed roto, vacío ("Busca tu primer programa").

## Lo que no se toca
Versión, firma, ID de la app, CI, base de datos, traducciones viejas. Nada de pagos ni secretos.

## Cómo comprobar
- **No compiles** (el usuario compila todo junto al final de los encargos 29-32). Revisa tu código con cuidado a mano: imports, nombres reales (búscalos con grep) y llaves.
- Pruebas unitarias del lector de feeds con 2-3 RSS de ejemplo guardados en `app/src/test/resources/` (uno con capítulos y transcripción).
- Revisa a mano Hilt, proguard, WorkManager (que el worker esté registrado) y reglas de copia de seguridad (`backup_rules.xml`, `data_extraction_rules.xml`: incluye `podcasts/` en la copia, excluye las descargas).
- Commit en `dezzy-novedades` sin push e informe.
