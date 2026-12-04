# Encargo para `escritor`: la red social en Inicio, opción B "Círculos arriba"

Boceto aprobado (2026-12-04): `design/inicio-social-boceto.png` pantalla **2** (elegida por el usuario), más 4 (hoja al tocar a un amigo), 5 (lo urgente) y 6 (invitación sin cuenta y ajuste "Mostrar en Inicio"); medidas en `design/inicio-social-hacer.py`. Las opciones A y C **no** se hacen; tampoco el ajuste "Estilo" ni "Lugar". La app se llama **Dezzy** en la interfaz.
K = `app/src/main/kotlin/com/mochyy/mochymusic`. Reglas de siempre: sin Gradle ni git de escritura; sin dependencias nuevas; sin tocar Room, versión, firma, app ID, CI, ni `values-*` existentes (añade claves en `social_strings.xml` en inglés y `values-es`, mismas claves, "tú"); comprueba firmas con Grep; revisa tú mismo los imports de cada archivo que toques. No toques `ui/screens/connect/*`, `setup/onboarding/*` ni `design/`. Inicio ya va pesado: nada de trabajo en el hilo principal, imágenes decodificadas a tamaño reducido, y **no abrir conexiones a relays solo por mostrar Inicio** si la red social nunca se ha usado (sin llave → solo la invitación).

## Qué hacer
1. **Fila de círculos** (`SocialHomeRow`, en `K/ui/screens/social/`), arriba en Inicio, debajo de la barra superior y antes de lo principal. Busca en `ui/screens/HomeScreen.kt` dónde van `DjHomeCard`/`ListenTogetherHomeCard` (L~1419 y L~1465, hay dos ramas de diseño) y cómo está la cabecera; pon la fila en ambas ramas, con cambio mínimo.
   - Primer círculo "Tú": tu estado NIP-38 (lo que escuchas si compartes; si no, "Compartir lo que escuchas" que lleva al ajuste existente `shareListening`).
   - Luego amigos con estado NIP-38 activo (portada de la canción en el círculo, avatar pequeño abajo a la derecha, anillo de color de acento, nombre y canción debajo, 12 sp mín.), ordenados por más reciente. Después grupos con música sonando ("Suena en el grupo"). Desplazamiento horizontal (`LazyRow` con `key`).
   - Si nadie escucha: la fila se encoge a una línea compacta "Tu gente · N amigos · {último que escuchó algo}" que abre Amigos (boceto 5, "Nadie escucha ahora").
   - Usa los datos que ya existen (`SocialRepository`/`SocialNetworkViewModel`, el feed de estados NIP-38 de la parte 3, grupos). Reutiliza `SocialHomeCard`/su ViewModel o reemplázala, pero no dejes código muerto duplicado.
2. **Botón de chats** con número de no leídos en la cabecera de Inicio junto al avatar/buscar (boceto 2), solo si tienes cuenta. Abre `SocialRoutes.Chats`.
3. **Lo urgente** (boceto 5) como una píldora debajo de los círculos, solo la más importante y solo si existe: llamada perdida reciente (<24 h, con botón para devolver la llamada) > solicitudes de amistad ("Ver") > nada. Se puede descartar (desaparece hasta que haya algo nuevo).
4. **Hoja al tocar un amigo** (boceto 4): portada, canción, "{nombre} lo escucha ahora"; opciones Escuchar con {nombre} (si hay forma existente de unirse a su sala de Escuchar juntos úsala; si no, abre su chat con una invitación `dezzy_juntos` ya preparada — dilo en el informe), Solo reproducir la canción (`playQueue(YouTubeQueue(WatchEndpoint(videoId = id)))`), Escribirle, Llamar (usa la ruta de llamada existente). Tocar un grupo abre el chat del grupo.
5. **Sin cuenta** (boceto 6): tarjeta de invitación "Escucha con tu gente" con "Crear mi perfil" (ruta existente de crear llave/perfil) y × que la oculta para siempre (preferencia nueva en `PreferenceKeys.kt`).
6. **Ajuste "Mostrar en Inicio"** (encendido por defecto) en los ajustes de la red social; apagado = nada de la red social en Inicio (ni círculos, ni botón de chats, ni invitación).
7. Accesibilidad: cada círculo es un botón 48 dp+ con TalkBack "{nombre}, escucha {canción} de {artista}"; textos ≥12 sp; sin animación de anillo si el sistema reduce movimiento.

## Pruebas (`app/src/test/.../social/SocialHomeTest.kt`)
Orden de círculos (más reciente primero, tú siempre primero, bloqueados nunca); estado vencido no aparece; elección de lo urgente (llamada perdida > solicitudes > nada; descartado no reaparece hasta algo nuevo); fila compacta cuando nadie escucha; sin cuenta = invitación salvo si se cerró; "Mostrar en Inicio" apagado = nada. Pon la lógica en funciones puras para poder probarla.

## Informe
Corto: archivos nuevos y cambiados, diferencias con el boceto, dudas y lo no verificado.
