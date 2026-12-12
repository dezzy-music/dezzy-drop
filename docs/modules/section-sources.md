# Fuentes de Radio, Podcasts y Audiolibros

Un módulo web declara uno o varios nombres en `resources`, de la misma forma que con `search` y `lyrics`. La app solicita los recursos como JSON desde la base del módulo. Por ejemplo, con base `https://example.org/dezzy`, Radio se consulta en `https://example.org/dezzy/radio/search?q=rock&country=MX&genre=rock`.

| Recurso | Petición | Respuesta |
| --- | --- | --- |
| `radio` | `GET /radio/search?q=…&country=…&genre=…` | Una lista. Cada estación tiene `id`, `name` y `url`. Puede añadir `logo`, `country`, `city`, `genre` y `hls`. Una consulta vacía pide las estaciones destacadas. |
| `podcasts` | `GET /podcasts/search?q=…&country=…` | Una lista de objetos con `title`, `feed` (RSS o Atom), y opcionalmente `author` e `image`. Una consulta vacía pide los destacados. |
| `audiobooks` | `GET /audiobooks/search?q=…&language=spanish&genre=…&sort=popular` | Una lista con `id`, `title` y, si los conocen, `author`, `language`, `cover`, `description`, `durationMs` y `chapters`. `language` puede ser `spanish`, `english` o `all`, y `sort` puede ser `popular` o `title`. |
| Detalle de audiolibro | `GET /audiobooks/{id}` | Un objeto del mismo formato con `chapters` en orden. Cada capítulo tiene `title`, `url` y `durationMs`. Reutiliza los identificadores y las URLs de los capítulos para que se mantenga el progreso. |

Sirve las respuestas como `application/json`, con un máximo de 512 KiB por documento. Usa identificadores estables de hasta 128 caracteres con letras ASCII, cifras, punto, guion o guion bajo. El resultado de Audiolibros se mezcla con la primera página de Internet Archive. La app lee hasta 100 estaciones o podcasts, 60 libros y 2000 capítulos por libro. Las imágenes, feeds y audios usan HTTPS público. La petición al módulo pasa por el límite y los permisos de red del anfitrión.

En los [tres ejemplos](../../catalog-repo/examples) cambia el `url` del manifiesto por el de tu servidor. Sirve el `manifest.json` en la raíz de esa base. Sirve `search.json` en la ruta de búsqueda de la tabla y, para Audiolibros, sirve `book-test.json` en `/audiobooks/book-test`. Sustituye las direcciones de ejemplo por tus recursos.

El catálogo puede declarar una entrada `cloudstream` o `stream_repo` con la dirección HTTPS del manifiesto de repositorio en `url`. El botón de añadir registra el repositorio en Películas y series. Cada extensión se instala desde el gestor propio de Películas.
