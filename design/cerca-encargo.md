# Encargo para `escritor`: red social de Dezzy, parte 4 (Cerca de ti y Mapa)

Boceto: `design/social2-boceto.png` pantallas 6 (Cerca de ti) y 7 (Mapa). Medidas: `design/social2-hacer.py`. La app se llama **Dezzy** en la interfaz.
K = `app/src/main/kotlin/com/mochyy/mochymusic`. Reglas de siempre: sin Gradle ni git de escritura; sin tocar esquema de Room, versión, firma, app ID, `values-*` existentes (sí `social_strings.xml` en inglés y `values-es`, mismas claves); nada de llaves, coordenadas ni geohash en logs. Comprueba cada firma. No toques `ui/screens/connect/*`, `setup/onboarding/*`. No rompas partes 1-3 ni el chat.

## Privacidad (lo más importante)
- Apagado por defecto. Solo se enciende con el interruptor "Aparecer cerca" (boceto 6). Se apaga solo a las 24 h (guardar hora de inicio; al vencer, dejar de publicar y publicar borrado).
- Nunca se publica la ubicación exacta: solo un **geohash de 6 caracteres** (zona de ~1 km). La distancia mostrada es aproximada entre centros de zona, redondeada ("a 1 km", "a 3 km", "a más de 10 km").
- Cuentas privadas: no pueden encenderlo (texto que explique que es público en Nostr).
- Bloqueados y silenciados no aparecen. Si "lo que escuchas" (`shareListening`) está apagado, no se publica la canción, solo la presencia.
- Permiso nuevo en el manifiesto: **solo** `ACCESS_COARSE_LOCATION` (nada de fina ni en segundo plano). Pedirlo al encender, con explicación previa. Ubicación de una sola vez con `LocationManager` del sistema (proveedor de red/pasivo, última conocida o una lectura); **no** añadas Google Play Services ni librerías nuevas (hay sabor Foss).

## Qué hacer
1. **Publicar presencia**: evento direccionable **kind 30078** con `d` = `dezzy-nearby`, etiquetas `g` con los prefijos de 4, 5 y 6 caracteres del geohash, `t` = `dezzy`, `expiration` (NIP-40) = encendido + 24 h, y en el contenido (JSON corto) la canción actual si `shareListening` (título, artista, videoId). Refrescar al cambiar de zona o de canción, con antirrebote (≥ 60 s). Al apagar: publicar kind 5 sobre ese evento y uno vacío.
2. **Buscar cerca**: consulta `#g` con tu geohash de 5 y sus 8 vecinos, kind 30078, `#t` dezzy, recientes; ignorar vencidos, el tuyo, bloqueados/silenciados. Geohash: implementación propia pequeña en `K/social/` (codificar, vecinos, centro, distancia haversine), con pruebas.
3. **Pantalla Cerca de ti** (boceto 6): radar con tu foto al centro y avatares alrededor (posición por dirección y distancia aproximadas), interruptor "Aparecer cerca · Zona de unos 1 km, se apaga en 24 h" con cuenta atrás, lista con nombre, "a X km, escucha Canción" y botón "+ Agregar" (usa la solicitud de amistad que ya existe; si ya es amigo, "Mensaje"). Estados: apagado (explicación y botón), sin permiso, buscando, nadie cerca.
4. **Pantalla Mapa** (boceto 7): **sin mapas de terceros** ni calles reales. Fondo estilizado (líneas/calles decorativas como el boceto) y zonas = celdas geohash de 5 alrededor de la tuya, con burbujas de portada en las zonas donde suena algo. Hoja inferior "Lo que más suena aquí": ranking de canciones por número de personas en tu área (geohash de 4), tocar = reproducir (patrón `playQueue(YouTubeQueue(WatchEndpoint(videoId = id)))`). Píldora "Tu ciudad" arriba. Solo gente que encendió "Aparecer cerca".
5. Rutas `social/nearby` y `social/map`. Entradas: botón "Cerca de ti" en la pantalla de agregar amigos y en Mi perfil si cabe; el Mapa desde el botón de capas de Cerca de ti.
6. Textos en ambos `social_strings.xml`. Mínimo 12 sp, toque 48 dp, insets, TalkBack ("Mariana, a 1 km, escucha Luz de neón, botón Agregar").
7. **Pruebas**: geohash (codificar con vectores conocidos, vecinos, bordes), distancia redondeada, construir/leer el evento 30078 (vencido = ignorado), filtro bloqueados, ranking del mapa.

## Informe
Corto: archivos nuevos y cambiados, diferencias con el boceto, dudas y lo no verificado.
