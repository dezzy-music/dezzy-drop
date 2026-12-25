# CloudStream incluido en Dezzy

Código de [CloudStream (recloudstream)](https://github.com/recloudstream/cloudstream) bajo GPL-3.0, commit `e873fe0`.

Se compila con su Gradle y se publica como biblioteca para Dezzy. La integración conserva los paquetes y la interfaz de CloudStream, aplica el nombre, el logo y los colores de Dezzy y comparte el control de reproducción con la música. No incluye el servidor de torrents, un lanzador independiente, el actualizador de APK ni fuentes preinstaladas.

Desde la raíz de Dezzy, `sh scripts/build-cloudstream.sh` regenera `modules/cloudstream/repo/`.
