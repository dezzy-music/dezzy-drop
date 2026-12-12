# Encargo 35: pulido de Dezzy Stream, fondos, marca y Biblioteca

Lee `AGENTS.md`. K = `app/src/main/kotlin/com/mochyy/mochymusic`. CS = `modules/cloudstream/`. No compiles, no git add/commit. Código mínimo. No tocar versión, firma, ID, CI, BD, traducciones viejas (`values-*/` solo para cadenas NUEVAS en values-es). Credits de Mochy (README, Acerca de, LICENSE, AGENTS.md) **no se tocan**.

## Parte A · Dezzy Stream (CloudStream)
1. **Botones ilegibles** en "Gestionar las cuentas" (dos botones blancos con texto blanco). Arreglarlo **desde la raíz**: el estilo/tema de botón de CS que da fondo claro + texto claro, para que todos los botones de CS se lean (texto oscuro sobre claro o botón tonal oscuro con texto claro, coherente con Dezzy).
2. **Primer perfil = perfil de la app**: el perfil 1 de CS toma siempre nombre y foto de la cuenta/perfil de Dezzy (el mismo de Música y Videos) y se actualiza solo. Los demás perfiles se añaden después como hoy.
3. **Banner del perfil**: el perfil de CS y el de Videos muestran el mismo banner que el perfil de Música. El banner solo se cambia en Música (en CS/Videos solo se muestra).
4. **Inicio de CS**: la imagen grande del principal se corta con líneas. Ponerle el mismo degradado/difuminado al fondo que el inicio de Dezzy, sin corte. El botón "Reproducir" se ve blanco vacío: corregir colores (texto/icono visibles).
5. **Barra de búsqueda y perfil fijas arriba**: no se van con el scroll (arriba del contenido, con el mismo degradado detrás para que se lean).
6. **Reproducir más rápido**: medir y acelerar el tiempo desde tocar Reproducir hasta que suena:
   - empezar a reproducir con el **primer enlace que sirva** mientras los demás siguen cargando (sin esperar a todos los extractores);
   - límite de tiempo por extractor (p. ej. 8 s) para que uno lento no frene;
   - **recordar la fuente que funcionó** por proveedor y probarla primero;
   - dejar al final fuentes que fallan seguido (Streamtape inválido, captcha);
   - ordenar por calidad solo entre las que ya respondieron.
   Usar lo que CS ya tiene (ajustes de autoplay/orden de fuentes) antes de escribir lógica nueva.

## Parte B · App Dezzy
7. **Fondo de imagen en Videos**: el fondo de pantalla de la app no se aplica en Videos (pestaña principal). Que se aplique igual que en Música (ver la lista de rutas con fondo en `MainActivity` y cómo Música lo pinta).
8. **Quitar "Mochy" visible** en la interfaz: textos de pantallas, términos, inicio, módulos, avisos → "Dezzy". NO tocar: créditos, Acerca de/créditos, README, LICENSE, nombres de paquete/código, ni frases que dicen "basado en Mochy".
9. **Imágenes viejas**: cambiar las ilustraciones que aún usan la chica de Mochy (anime) o la Dezzy gótica vieja por las nuevas de `design/personaje/` y `design/chica/` (ya hay `dezzy_girl_*` en `res/drawable-nodpi/`). Orden: términos, inicio, módulos (tienda/bienvenida), y el resto. **El DJ queda pendiente**, no tocarlo.
10. **Biblioteca con tarjetas** nuevas además de la música: Videos guardados, Videos que me gustan, Listas de videos, Audiolibros (favoritos y descargados), Podcasts (suscripciones y descargados), Radios favoritas. Cada tarjeta abre su pantalla existente. Reusar el estilo de tarjeta que ya tiene Biblioteca. Si una no tiene datos, no se muestra.

## Informe
`design/informes/35-pulido-stream-biblioteca.md`, en español sencillo: qué cambió, qué no y por qué.
