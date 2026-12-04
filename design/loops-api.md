# API de Loops (leída 2026-12-03, para Clips "Para ti")

Fuentes: joinloops.org/developers (+ rate-limits, authentication, identify-server, resources/video), docs.joinloops.org, loops-server README y routes/api.php. Términos de loops.video NO se pudieron leer (página vacía sin JS).

- Base: cualquier instancia (p. ej. https://loops.video), rutas bajo `/api`, OAuth en `/oauth/*`.
- **Público (sin cuenta):** `GET /api/v1/explore/tags` (tendencias), `GET /api/v1/explore/tag-feed/{id}` (cursor, limit 1-20; forma de respuesta sin documentar), `GET /api/v1/feed/account/{id}`, `GET /api/v1/video/{id}`, `GET /api/v1/tags/video/{id}`, `GET /api/v1/config`, `GET /api/web/feed` (sin documentar).
- **Con cuenta (OAuth):** feed local/para ti, siguiendo, `GET /api/v1/search` (videos y hashtags), `GET /api/v1/sounds/details/{id}` y `/sounds/feed/{id}`, `POST /api/v1/report`.
- **Video:** autor, caption, `tags`, `is_sensitive`, `media.src_url` (MP4), `hls_url`, `duration`, `audio.sound_id` (sin título ni artista), `meta.contains_ai/contains_ad`, `permissions.can_embed/can_download`.
- **OAuth:** registro libre `POST /api/v1/apps` → client_id/secret; `/oauth/authorize` + `/oauth/token` (código). Alcances: solo se vio "read write follow".
- **Límites:** por cuenta e IP, cabeceras `X-RateLimit-*` (ejemplo 300), 429 → esperar hasta `Reset`.
- Términos (leídos en el navegador, act. 27/oct/2025): plantilla genérica; solo "visualización personal, no comercial y transitoria", prohibido copiar, modificar o "espejar" en otro servidor. → Reproducir directo de Loops, sin guardar videos más que en caché temporal, sin reenviarlos a Blossom.
- Sin verificar: forma de tag-feed y sounds, borrados (probablemente 404), tokens de medios privados (`/api/v2026.3/pmt/{id}`).
- README: no hace falta permiso para crear clientes. Servidor AGPLv3.
