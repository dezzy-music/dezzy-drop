# Encargo 22b · Temas en Experiencias y Mapa

- Experiencias, el Mapa musical, la hoja de país y «Dónde suena» toman el fondo, las tarjetas y los textos de la paleta de la app. El arte del globo y las portadas conservan sus colores.
- Con el fondo propio activo, la página deja ver la imagen o el video y las tarjetas usan el vidrio de la app. El vidrio toma solo el fondo. Calculé el contraste de los colores de texto de las tarjetas sobre fondos blanco y negro y quedó por encima de 4,5:1 en las paletas probadas.
- Queda probar en teléfono los temas claro, oscuro y papel cálido, con fotos y videos de fondo, y revisar el contraste al abrir la búsqueda y la hoja de país.

La primera compilación de Kotlin dio `cannot be called in this context with an implicit receiver` en dos tarjetas de «Dónde suena». Corregí su ubicación. La ejecución final de `./gradlew :app:compileArm64FossDebugKotlin` terminó con **BUILD SUCCESSFUL** en 12 min 30 s. Sin APK ni commit.
