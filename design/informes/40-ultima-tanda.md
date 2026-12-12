# 40 · Última tanda

1. **Atmósfera y Rebote.** Audio Lab guarda cinco presets y ajusta en vivo el filtro de agudos y la reverberación. Rebote aparece en el menú del reproductor. Usa los beats y la energía cuando están disponibles, abre el sonido en el drop y rompe el último surco al terminar el audio analizado. Al cerrar vuelve al ajuste de Atmósfera de la persona. [Informe 39](39-rebote-y-atmosfera.md)
2. **Módulos y looks.** Añadí fuentes de módulos para Radio, Podcasts y Audiolibros, con orden y activación por sección. La tienda acepta repositorios de Películas y los registra con el gestor que ya usa ese apartado. Las pantallas nuevas respetan los fondos y colores del look. El formato, los ejemplos y los tests están enlazados en su informe. [Informe 36](36-modulos-en-secciones-nuevas.md)
3. **Películas.** Separé la caché de video de la de Música. Dejé los archivos de la caché anterior en su sitio. La selección automática y manual revisa el soporte de cada pista antes de usarla. Si el decodificador de audio falla, el reproductor intenta otra pista compatible. Si una fuente anuncia audio y todas sus pistas están marcadas incompatibles, comunica el error al flujo de reproducción. Las conexiones de ambas rutas esperan hasta 15 s por conexión o lectura. Bajé a 1,5 s el umbral de audio y video almacenados para empezar a reproducir una fuente en línea. [CS3IPlayer.kt](../../modules/cloudstream/app/src/main/java/com/lagradost/cloudstream3/ui/player/CS3IPlayer.kt)
4. **Bienvenida.** Retiré el reproductor de ilustración antiguo que había quedado sin uso y que todavía importaba la clase borrada en el árbol compartido. La pantalla ya llama a la ilustración activa de Dezzy. [WelcomeStep.kt:68](../../app/src/main/kotlin/com/mochyy/mochymusic/ui/screens/setup/WelcomeStep.kt#L68)

## Qué probar en el teléfono

- Rebote en una canción con drop, otra sin pulso claro y otra larga. Pausar, mover el tiempo, cerrar el panel y verificar el retorno de Atmósfera. Las fuentes o salidas que usan un flujo de audio directo pueden necesitar volver a preparar el audio para aplicar efectos.
- Cambiar el orden de las fuentes y desactivar la incorporada en las tres secciones. Abrir un feed y reanudar un audiolibro de módulo. Validar imágenes, estados de error y la respuesta de un servidor lento.
- Reproducir las películas que antes salían mudas. Cambiar idioma, probar una pista compatible y otra incompatible, y comprobar la respuesta con Wi-Fi lenta. Empezar con menos audio en el búfer puede ocasionar una pausa adicional en conexiones irregulares.
- Revisar también los fondos, la Bóveda y los mapas del [encargo 38](38-pendientes-fondos-boveda-mapa-descargas.md). Los tests nuevos se escribieron para ejecución local sin red.

## Compilación

Pendiente de registrar el resultado final de Gradle.
