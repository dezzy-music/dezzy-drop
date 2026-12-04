# Encargo para `escritor`: DJ nuevo

El usuario aprobó `design/dj-boceto-2.png` (MIRARLO; medidas y CSS en `design/dj-hacer.py`; NO abrir los HTML, pesan mucho).
K = `app/src/main/kotlin/com/mochyy/mochymusic`

## Reglas
- Trabaja solo en: `K/ui/screens/dj/`, `K/dj/DjSession.kt` (cambio mínimo), un archivo nuevo `K/dj/VoiceEnvelope.kt`, `res/values/dj_strings.xml`, `design/`. Nada más sin decirlo en el informe. `HomeScreen.kt` no se toca: `DjHomeCard(onClick, modifier)` conserva su firma.
- El árbol tiene cientos de cambios del usuario: NADA de git, ni revertir ni reformatear.
- NO uses Gradle ni compiles. Por eso, comprueba con grep cada función, import, icono y string antes de usarlo.
- No tocar versión, firma, app ID, CI, `values-*/`, base de datos ni créditos. Sin secretos ni dependencias nuevas.
- Reusa los strings de `dj_strings.xml`. Los nuevos: inglés ahí, español en `design/dj_strings_nuevos_es.xml`.
- Texto mínimo 12 sp, toque mínimo 48 dp, `contentDescription`, insets e IME correctos, sin alturas fijas que corten texto (probar mentalmente con letra al 200 % y pantallas bajas: lo que no quepa se desplaza).
- Conserva TODA la función de hoy: transporte, dictado, errores, ajustes con asistente de claves, prueba de voz, pregunta de gustos, sin conexión. minSdk 24.
- Código claro, pocos comentarios. Divide: `DjGirl.kt` (chica), `DjDisc.kt` (dial y vinilo), y `DjScreen.kt` con las pantallas. Borra lo que quede sin uso en `ui/screens/dj/`.

## La chica (`DjGirl.kt`)
Recursos ya en `res/drawable-nodpi/`. Lienzo 896x1200:
| recurso | x,y | tamaño |
|---|---|---|
| `dj_talk_base`, `dj_search_base` | 0,0 | 896x1200 |
| `dj_mouth_media`, `_a`, `_o`, `_sonrisa` (solo talk; boca cerrada = la base) | 352,264 | 200x122 |
| `dj_eyes_closed` (talk), `dj_search_eyes` (search) | 358,196 | 182x66 |
| `dj_search_hand` (search) | 376,470 | 210x190 |

- `DjGirl(pose, mouthLevel: () -> Float, modifier)`, pose SEARCH / TALK / IDLE (IDLE = talk con sonrisa y parpadeo).
- SEARCH: ojos alternos cada 1.3 s (cambio en 0.75 s), dedos cada 0.65 s (cambio en 0.4 s).
- Cambio de pose: la nueva entra con fundido de 0.35 s sobre la anterior; la anterior no se queda visible debajo al terminar. Al pasar de SEARCH a hablar, primero sonríe.
- Hablar: boca según el volumen de la voz: muy bajo cerrada, luego media, a / o alternando. Cambia como máximo cada 110 ms, para que no tiemble. Parpadeo cada 3.1 s durante 0.13 s. Cabeza y respiración mínimas: giro sin(t/0.9)*0.003 rad y escala vertical 1+sin(t/1.1)*0.004 desde el pie. Parches y base se dibujan con la MISMA transformación.
- Sigue `K/ui/screens/setup/welcome/DezzyWelcomeArt.kt`: decodificar fuera del hilo principal, `inScaled=false`, reloj leído solo en `drawBehind`, unos 30 fps, parado si no está RESUMED o está tapado, sin animación si `AppMotion.enabled` es falso o el sistema las tiene apagadas (fotograma quieto). Cachea los bitmaps mientras vive la pantalla del DJ y suéltalos al salir. No llames `recycle()` sobre bitmaps que aún puedan dibujarse.
- Su pie se funde con el fondo. En TALK el celular bajado está en y 1000-1120: en la pantalla 4 tiene que verse el cuerpo hasta ahí.
- Su cara recortada (para 5 y 6): `dj_talk_base` zona x 300-600, y 60-360.

## Voz
Toda voz es un archivo en `cacheDir` que suena con `MediaPlayer` en `DjSession.playVoice`. `VoiceEnvelope.kt`: función suspend fuera del hilo principal que decodifica el archivo (mp3 o wav) con MediaExtractor/MediaCodec y devuelve un `FloatArray` de volumen normalizado cada 50 ms, o null si falla. Libera siempre codec y extractor, respeta la cancelación, límite de 8 s de trabajo, PCM de 16 bits y de coma flotante.
`DjSession`: lánzala sin retrasar la voz, guarda el resultado solo si `token == voiceToken`, límpialo en `finishVoice` y expón `voiceLevel(): Float` (con `voicePositionMs()`). Sin envolvente, ritmo simulado; en 0 si no está hablando. OJO: el archivo se borra al terminar la voz; un fallo ahí no puede romper nada. Sin permiso de micrófono.

## Pantallas (por fase de `DjState`)
1. Cabina (IDLE): chica IDLE, `dezzy_graffiti` detrás teñido, saludo grande, disco enorme que asoma por abajo con los ánimos en el borde (texto curvo con `drawTextOnPath`): Elige tú, Tranquilo, Con energía, Estudiar, Fiesta. Se gira arrastrando con encaje e impulso suave y vibración ligera al cambiar, y también se toca un ánimo para elegirlo. Accesible: rol, estado del ánimo elegido y acciones de TalkBack para cada uno. Botón central de empezar: `start(pc)` con Elige tú, si no `request(...)` con el texto del ánimo. Debajo, barra de pedir y micrófono. Cadenas cortas para el borde, sin cambiar `dj_mood_*` existentes si otros las usan.
2. Cada ánimo cambia el color de la cabina (fundido suave).
3. Preparando (GENERATING): chica SEARCH, pasos reales de `DjStatus` (hechos con marca, actual grande, siguientes apagados), cancelar. Nunca marques como hecho un paso que no ocurrió.
4. Habla (SPEAKING): chica hablando, anillo de rayas que reacciona a `voiceLevel`, palabras que se encienden (lógica actual de `DjScript`), mini canción con el 20 %, Saltar voz. OJO: si la fase es PLAYING y el estado es WRITING/RECORDING, la canción ya suena: ella sigue en SEARCH en un hueco pequeño o no sale; no tapes los controles.
5. Sonando (PLAYING): vinilo asomando por la derecha con la portada, gira solo si suena; brazo cuya aguja avanza con la canción (posición leída en la fase de dibujo); título, controles, "El DJ dijo", barra de pedir.
6. Al subir: A continuación como surco vertical, cara donde `talksBefore`, Terminar sesión, mini canción arriba.
7. Hoja de pedir: ella asoma sobre la hoja, campo, tres sugerencias, dictar y enviar. Con el teclado abierto ella se oculta si falta sitio.
8. Ajustes: nombre, Cerebro y Voz en tarjetas, Estilo en losetas de color, Cada cuánto habla con puntos, Idioma, texto de privacidad. Misma lógica y hojas de hoy.
9. Tarjeta de Inicio: chica quieta (una imagen, sin reloj) y disco, "Tu DJ", sesión según la hora, Empezar. Debe decodificar a tamaño reducido: Inicio ya va pesado. Altura contenida (unos 190 dp mínimo), que el texto pueda crecer.
10. Sin clave. 11. Pregunta de gustos (ella habla si hay voz). 12. Sin conexión: disco sin color, aviso, Reintentar solo si hay algo real que reintentar (busca qué llama hoy; si no existe, no pongas un botón vacío y dilo).

Estilo: `InterFontFamily`, colores de portada como hoy en `DjBackdrop`, botones principales blancos, nada de rayitas ni textos de relleno. Sin `blur` en vivo a pantalla completa. Disco: surcos dibujados una vez con `drawWithCache` y girados con `graphicsLayer`. Nada se recompone por fotograma. Los tintes del ánimo son constantes en un solo sitio.

## Al terminar
Relee todo lo que escribiste buscando imports que falten o sobren, APIs experimentales sin `@OptIn`, strings sin definir y paréntesis. Informe corto: archivos, decisiones, dudas, lo no verificado.
