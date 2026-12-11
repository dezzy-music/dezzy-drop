# Encargo 31 · Podcasts en Dezzy

## Qué hice

- Activé **Podcasts** en Experiencias. En Inicio están **Sigue escuchando**, tus programas y los episodios nuevos. Cada programa tiene portada, episodios, filtros para los que faltan por escuchar y los descargados, y ajustes de velocidad, descarga automática y salto de introducción.
- **Descubrir** busca en Apple Podcasts, fyyd y gpodder.net. También abre un enlace RSS pegado y permite importar y exportar suscripciones en un archivo OPML. El destacado sale del primer puesto disponible de la lista de Apple en el país del teléfono.
- El lector toma el audio y los datos publicados en RSS, Atom, iTunes y el espacio de nombres podcast. Consulté AntennaPod para adaptar la lectura y los directorios. Los archivos adaptados llevan cabecera GPL y el proyecto aparece al final de los créditos del README.
- Los episodios suenan en el reproductor de Dezzy. La pantalla tiene velocidad, saltos de −15 y +30 segundos, temporizador, y el interruptor de Media3 para saltar silencios. El minuto se guarda cada cinco segundos mientras suena y también al pausar o cambiar de episodio.
- La barra separa los capítulos cuando los hay. Lee capítulos externos en JSON, capítulos Podlove del feed y capítulos ID3 o Vorbis que entregue Media3. La transcripción admite SRT, VTT, JSON y HTML, y permite tocar una línea con tiempo para saltar ahí.
- Añadí una cola que se puede reordenar con el tirador, quitar elementos o limpiar. Las descargas usan WorkManager y tienen ajustes para Wi-Fi, cantidad por programa y borrado al terminar de escuchar. La revisión de feeds se programa cada seis horas cuando hay suscripciones y también al abrir la app, con un mínimo de una hora entre revisiones.
- El progreso, la cola, los ajustes y las suscripciones se guardan en filesDir/podcasts/. Cada programa tiene su propio archivo de episodios. Las reglas conservan los JSON para las copias o transferencias de Android que estén habilitadas y excluyen podcasts/downloads/. Dezzy conserva su opción global de copia automática desactivada. [Documentación de copias de Android](https://developer.android.com/identity/data/autobackup)

## Qué quedó fuera y por qué

- Spotify y Podcast Index quedan fuera por el alcance del encargo. Los tres directorios incluidos usan búsquedas públicas.
- Un feed o audio que solo funcione por HTTP queda fuera porque Dezzy exige HTTPS. Un enlace HTTP que también esté disponible por HTTPS se intenta abrir por HTTPS.
- El HTML sin marcas de tiempo se muestra como texto para leer. El destacado de Apple representa el primer puesto del ranking vigente, porque el directorio no entrega un conteo semanal de escuchas. Si falla un ranking por género, Dezzy busca ese género en los directorios.

## Revisión manual

Revisé imports, nombres, llaves, textos, iconos y reglas XML. Los dos trabajos usan la forma de registro que ya tiene el proyecto en WorkManager. No requieren inyección por Hilt. Los JSON usan el mismo soporte de serialización y las reglas de ProGuard que ya existen. Revisé el cambio de música a Podcasts: se guarda la cola y la posición si ese guardado está activado, y al volver se aplican la velocidad de la canción y el ajuste de silencios de música. Añadí pruebas del lector con tres feeds de ejemplo. No compilé ni ejecuté las pruebas, según la indicación del encargo.

## Qué probar en el teléfono

1. Entrar en **Experiencias → Podcasts**, cambiar entre los cuatro fondos de Dezzy y seguir un programa desde cada directorio disponible. Pegar un RSS y abrir un feed roto para comprobar el aviso. Exportar las suscripciones e importarlas de nuevo con OPML.
2. Escuchar un episodio, pausarlo, cerrar la app y volver a **Sigue escuchando**. Revisar el minuto, la velocidad por programa, los botones de Bluetooth y la notificación. Volver a escuchar música para comprobar su velocidad habitual.
3. Probar capítulos externos, Podlove y un archivo con capítulos incluidos. Probar una transcripción con tiempos y otra en HTML sin tiempos. Comprobar el resaltado, que tocar una línea con tiempo salta ahí y que la barra se ve entera si el episodio no tiene capítulos.
4. Reordenar la cola, quitar un episodio y dejar que otro termine. Probar el temporizador, el salto de introducción y saltar silencios. Descargar un episodio con Wi-Fi, apagar la conexión y volver a reproducirlo. Probar cancelación, límite por programa y borrado después de escuchar.
5. Suscribirse a un feed de prueba que publique un episodio nuevo. Confirmar que aparece en **Nuevos para ti** después de la siguiente revisión y que el trabajo periódico se cancela al dejar de seguir el último programa.
