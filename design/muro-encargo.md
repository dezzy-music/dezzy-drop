# Encargo para `escritor`: red social de Dezzy, parte 3 (muro, publicar, comentarios, escuchando ahora, actividad)

Boceto: `design/social2-boceto.png`, pantallas 3 (Muro), 4 (Comentarios), 5 (Publicar) y 8 (Actividad). Medidas y colores: `design/social2-hacer.py`. No abras el HTML.
En la interfaz la app se llama **Dezzy**, nunca Mochy. No toques créditos.
K = `app/src/main/kotlin/com/mochyy/mochymusic`. O = `C:\Users\dezzy\antigravity\OpenTune\app\src\main\kotlin\com\dezzy\music` (mismo dueño; si copias algo, con cabecera de crédito como en las partes anteriores).
Sin Gradle ni git de escritura (yo compilo). Sin cambios en el esquema de Room, versión, firma, app ID ni `values-*` existentes (sí los `social_strings.xml`). No toques `ui/screens/connect/*`, `setup/onboarding/*`, `ListenTogetherEntryScreen.kt`. No reviertas ni reformatees nada ajeno. Comprueba cada firma antes de usarla. Nada de llaves ni textos de publicaciones en logs.

## Lo que ya existe (partes 1 y 2, compilan)
- `K/social/SocialRepository.kt`: identidad, amigos (seguidos mutuos, kind 3), solicitudes, bloquear/silenciar (`MuteList`), reportes (kind 1984), borrar (kind 5, `myPostIds()`), ajustes de privacidad, buzón NIP-17 y chat (`ChatStore`, `ChatNotifier`, `ChatSyncWorker`, `ChatRules`). Relés y publicación: mira cómo publica hoy el perfil (kind 0) y el kind 3 y reutiliza eso.
- `K/social/ChatModels.kt`: `ChatCodec` y las etiquetas de canción `dezzy_song` y de invitación `dezzy_juntos`. **Usa el mismo formato de canción** en publicaciones.
- Pantallas en `K/ui/screens/social/` (SocialKit, SocialNetworkKit, chats, perfiles, ajustes). Preferencias de avisos por tipo en `PreferenceKeys.kt` (tanda 2): úsalas para "me gusta" y "comentarios".
- `SocialChatsScreen.kt` tiene un comentario donde va la fila "escuchando ahora".
- Reproducir por videoId: patrón de `MainActivity.kt` (`playQueue(YouTubeQueue(WatchEndpoint(videoId = id)))`). Canción que suena ahora: como lo hace el botón "+" del chat.

## Qué hacer
1. **Publicaciones (kind 1)** en `K/social/`: texto y, opcional, una canción (misma etiqueta que el chat, más una etiqueta `t` = `dezzy`). Solo publicaciones raíz en el muro (sin etiquetas `e`). Muro = publicaciones de la gente que sigues (kind 3) más las tuyas, sin bloqueados ni silenciados, ordenadas por fecha, con paginación hacia atrás (`until`). Caché JSON en `filesDir/social/feed.json` (últimas ~300), sin Room.
2. **Me gusta (kind 7, "+")** con conteo y estado "ya te gustó"; quitarlo = kind 5 sobre tu reacción. **Comentarios** = kind 1 con etiquetas NIP-10 (`e` raíz con marcador `root`, `p` del autor). Conteos de me gusta y comentarios por publicación (consulta `#e` en lote, no una por publicación).
3. **Escuchando ahora (NIP-38, kind 30315, `d` = `music`)**: al cambiar de canción, publicar estado con texto "Título · Artista", etiqueta `r` al enlace de YouTube Music y `expiration` (NIP-40) = ahora + duración restante (o 10 min si no se sabe); al pausar o parar, publicar uno vacío. Con antirrebote (no más de 1 cada ~20 s). Nuevo ajuste en "Ajustes de tu red": **"Mostrar lo que escuchas"**. Por defecto encendido si la cuenta es pública y **apagado y sin poder activarse si es privada** (el estado es público en Nostr; dilo en el texto de ayuda). Leer el estado de amigos para: la fila de Chats (boceto 1, ahora sí), y una línea "escuchando X" en el encabezado del chat y en el perfil si cabe sin rehacerlo. Ignorar estados vencidos.
4. **Actividad** (boceto 8): solicitudes de amistad (las que ya existen, con Aceptar/✕), me gusta agrupados por publicación ("Mariana y 23 más…"), comentarios en tus publicaciones, invitaciones a escuchar juntos que llegaron por chat (con Entrar). Secciones Hoy / Esta semana / Antes. Avisos nuevos para me gusta y comentarios respetando las preferencias de la tanda 2 y "Silenciar todo por un rato"; aprovecha el sincronizado de `ChatSyncWorker` si es sencillo, sin otro worker. Punto en la campana del Muro si hay algo sin ver.
5. **Pantallas** en `K/ui/screens/social/`:
   - **Muro** (boceto 3): campo "¿Qué estás escuchando?" que abre Publicar (el ícono de nota adjunta la canción actual), tarjetas con avatar, nombre, "hace 20 min", texto, tarjeta de canción con botón de reproducir, me gusta, comentarios, compartir (hoja de Android con texto y enlace). Menú ⋮: tuyas = Borrar; de otros = Ver perfil, Silenciar, Bloquear, Reportar (reusar tanda 2). Estados: cargando, vacío (botón a Agregar amigos), sin red.
   - **Comentarios** (boceto 4): publicación arriba, lista de comentarios, campo abajo con `imePadding` y botón enviar de 48 dp.
   - **Publicar** (boceto 5): texto (máx. 1000), canción opcional quitable, "Quién la ve": Pública / "Solo un amigo" (este abre el selector de amigos y la manda por chat, no publica). Aviso de que lo público se queda en los relés.
   - **Actividad** (boceto 8).
   - Rutas `social/feed`, `social/post/{id}`, `social/compose`, `social/activity`. Entradas: botón en "Mi perfil" y en `SocialHomeCard` si encaja sin rehacerla. **No** añadas pestañas a la barra de navegación principal.
6. Textos nuevos en `social_strings.xml` (inglés) y `values-es/social_strings.xml` (español neutro de México, "tú"), las mismas claves en ambos. Mínimo 12 sp, toque 48 dp, insets, TalkBack (cada publicación se lee como "Nombre, hace X, texto, canción").
7. **Pruebas unitarias** de lo puro: construir y leer una publicación con canción; comentario con etiquetas NIP-10 correctas y reconstrucción del hilo; estado NIP-38 (leer, vencido = ignorado, vacío = sin estado); filtro del muro (bloqueados, silenciados, respuestas fuera); agrupado de actividad ("X y N más").

## Informe
Corto: archivos nuevos y cambiados, diferencias con el boceto, dudas y lo que no pudiste verificar.
