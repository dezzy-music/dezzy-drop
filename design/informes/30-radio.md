# Encargo 30 · Radio en Dezzy

## Qué hice

- Añadí **Radio** a Experiencias, junto a Audiolibros y Podcasts. La portada muestra la emisora activa cuando la hay, géneros, favoritas, populares por país y recientes. La búsqueda combina nombre, ciudad cuando figura en el catálogo y género. Usa el país del teléfono al principio y recuerda el que elijas.
- Escribí el cliente de radio-browser.info en Kotlin. Consulta la lista de servidores, elige uno al azar y prueba otro si falla. Muestra emisoras que pasaron la última comprobación y cuenta el clic al sintonizar. Consulté el cliente de RadioDroid como referencia. La interfaz es de Dezzy y los créditos están al final de la lista del README.
- La radio usa el reproductor de Dezzy, con un vinilo hecho con **DiscCover**. El logo aporta color y, cuando falta o no carga, aparece la inicial. La radio sigue los ajustes de fondo negro, claro, Dezzy y fondo personalizado. El mini reproductor y la pantalla completa tienen controles de radio en vivo.
- Cuando la emisora envía el nombre de la canción por ICY, Dezzy puede mostrarlo, abrir una búsqueda y guardar una coincidencia en Me gusta desde **Lo que ha sonado**. El historial conserva hasta 30 canciones por emisora. Las favoritas, las recientes y el historial se guardan en un archivo JSON del teléfono.
- Añadí búsqueda, compartir, temporizador para dormir y avisos de carga, sin internet, lista vacía y emisora caída.

## Qué quedó fuera y por qué

- Dejé fuera **Grabar**, como permite el encargo. Guardar audio en segundo plano y cerrar el archivo correctamente si el directo se corta merece una prueba aparte.
- Una emisora con solo HTTP, o que redirige de HTTPS a HTTP, puede aparecer en el catálogo pero no reproducirse. La app ya exige conexiones seguras para el tráfico público.
- Radio-browser.info publica la ubicación en un campo que puede contener la ciudad, el estado o la región. La búsqueda por ciudad depende de lo que haya escrito cada emisora. También hay emisoras que envían un título sin artista o que no publican los datos de la canción.

## Revisiones

Revisé manualmente los imports, los nombres del proyecto, los recursos y las llaves. Verifiqué las firmas de Media3 de la versión que usa el proyecto. Revisé las reglas existentes de ProGuard para los archivos JSON. La función usa las conexiones que ya proporciona la app, así que no requiere cambios en Hilt.

Por la última indicación del encargo, la compilación queda para la tanda conjunta. La compilación preliminar se interrumpió y no validó estos cambios.

## Qué probar en el teléfono

1. Entrar a **Experiencias → Radio**. Buscar una emisora por nombre, por una ciudad conocida y por género. Cambiar de país y cerrar y abrir la app para comprobar que se conserva la elección.
2. Sintonizar emisoras HTTPS de MP3, AAC y HLS. Probar una con enlace M3U o PLS y otra sin logo. Cambiar de emisora y volver a una canción de la biblioteca. Revisar el mini reproductor, la notificación y el botón de pausa de un auricular Bluetooth.
3. Abrir el reproductor de radio desde el mini y desde el vinilo de Inicio. Comprobar que el vinilo gira mientras suena, que los cuatro fondos siguen los ajustes de Dezzy y que la radio no ofrece barra de tiempo, salto de canción ni cola.
4. Marcar una favorita, compartir una estación y usar el temporizador para dormir. En una emisora que envíe títulos, comprobar que **Lo que ha sonado** se actualiza, que la búsqueda abre los resultados de Dezzy y que **+ Guardar** deja la canción en Me gusta.
5. Abrir Radio en modo avión, volver a conectarse y usar **Reintentar**. Probar una emisora que haya dejado de responder y elegir otra cuando aparezca el aviso.
