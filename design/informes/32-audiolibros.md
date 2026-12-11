# Encargo 32 · Audiolibros de Internet Archive

## Qué hice

- Renové la entrada de **Audiolibros** en Experiencias con **Sigue escuchando**, español por defecto, géneros y los más escuchados. La búsqueda combina título, autor o tema, con filtros por idioma, duración y orden. La biblioteca muestra en curso, terminados, descargados y favoritos.
- El único catálogo nuevo es Internet Archive, incluida su colección de LibriVox. El cliente guarda las respuestas un día, usa la portada de Archive y muestra la descripción sin formato web. Lee los archivos de cada edición, agrupa las copias y elige 64 kbps MP3, luego VBR MP3 y finalmente el primer MP3 u Ogg. Ordena por nombre sin poner el capítulo 10 antes del 2. [Documentación de metadatos de Internet Archive](https://archive.org/developers/md-read.html)
- El reproductor de Dezzy conserva el capítulo y la posición en milisegundos al pausar, cambiar de capítulo o cambiar a Música. Al volver a una canción se aplican sus ajustes de velocidad y silencios. Audiolibros tiene velocidad propia, saltos de 30 segundos, temporizador al final del capítulo y marcadores con nombre. La portada reutiliza el lomo de Dezzy, y las pantallas siguen los cuatro fondos de Radio y Podcasts.
- Las descargas comparten el motor de Podcasts y su ajuste de Wi-Fi. WorkManager guarda cada capítulo completo antes de continuar al siguiente. Los marcadores, favoritos y progreso son JSON en la carpeta audiobooks. Las reglas de Android excluyen las nuevas descargas, con la opción global de copia de la app tal como estaba.

## Qué quité

- Quité el lector de texto, el parser EPUB/SMIL y la sincronización aproximada. También quité las llamadas a las APIs de LibriVox y Gutendex y la descarga de texto de Gutenberg. Sustituí las pruebas de esas funciones por pruebas del formato de Archive y de lectura de datos guardados.
- Conservé los recursos de traducción anteriores. Los textos nuevos están en los archivos de español e inglés.

## Qué quedó fuera y por qué

- El estante y el progreso siguen en los mismos archivos. Las entradas antiguas del estante se conservan como favoritas. Los audios locales antiguos, incluido el audio extraído de EPUB, siguen disponibles si sus archivos aún existen. No se ofrece importar libros de texto nuevos.
- Para una edición de Archive ya guardada, se intenta identificar el capítulo por el nombre del archivo. Si no hay coincidencia segura, se conserva la lista de audio anterior cuando existe. Si solo quedó el número del capítulo, se conserva ese número, aunque el catálogo ya no permita comprobar que corresponde al mismo audio. Las entradas sin audio y los identificadores antiguos sin edición reconocible conservan sus datos, pero necesitan una edición accesible para volver a reproducirse.
- Las descargas completas del sistema anterior se reutilizan si el capítulo guardado se puede identificar y sus bytes siguen en la caché. No se convierten a la carpeta de descargas nueva. El filtro de duración muestra los libros que tienen ese dato publicado en el índice de Archive. Si falta la valoración, el detalle omite ese dato.

## Revisión manual

Revisé imports, nombres, llaves, rutas, recursos y reglas de copia. Busqué referencias al lector eliminado y a las llamadas viejas. Añadí un JSON de prueba con variantes de audio y capítulos 1, 2 y 10. No compilé ni corrí las pruebas, por la indicación de hacerlas en la tanda conjunta.

## Qué probar en el teléfono

1. Entrar en **Experiencias → Audiolibros**. Cambiar idiomas, géneros y los cuatro fondos. Buscar por título, autor y tema, y probar cada duración y orden. Abrir un libro con varios formatos y comprobar el orden y el número de capítulos.
2. Escuchar un capítulo, adelantar y retroceder, cambiar a una canción y volver al libro. Confirmar el minuto y la velocidad del libro y comprobar la velocidad, silencios, cola y crossfade de Música. Probar también los controles Bluetooth y la notificación.
3. Añadir un marcador y volver a él desde otro capítulo. Activar **Dormir al acabar el capítulo** y comprobar que pausa al terminar, incluso con el teléfono bloqueado.
4. Descargar un audiolibro por Wi-Fi, activar modo avión y reproducirlo en varios capítulos. Probar cancelar y continuar una descarga parcial, y verificar el aviso si Archive tarda o falla.
5. Actualizar una instalación que ya tenga un libro de Archive y otro audio local guardados. Comparar el capítulo, el minuto y las descargas disponibles antes y después.
