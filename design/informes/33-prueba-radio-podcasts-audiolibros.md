# 33 · Prueba de Radio, Podcasts y Audiolibros

Las consultas y las muestras de audio son de servidores reales. La revisión del reproductor y de Audio Lab fue por lectura del código. Quedan pendientes la compilación, los tests de Kotlin y la reproducción en un teléfono.

Los scripts Python y los registros quedaron fuera del repositorio, en `C:\Users\dezzy\antigravity\pruebas-contenido\`. Usé las rutas y parámetros de `RadioBrowser`, `PodcastDirectory` e `InternetArchiveAudiobooks`, y el agente `Dezzy/8.5.2 build#1313`. Los tiempos miden cada petición hasta terminar de leer la muestra, incluidas las redirecciones. Los CSV guardan el código HTTP, el tipo de contenido, el destino, los saltos y el motivo cuando falló. Las duraciones de ffprobe pueden corresponder al archivo completo si el encabezado trae ese dato, o solo al fragmento leído.

## Radio

| Prueba | Resultado | Tiempo |
| --- | --- | ---: |
| Descubrimiento y servidor caído a propósito | La lista devolvió HTTP 200 con un servidor, `de1.api.radio-browser.info`. El dominio de prueba `mirror-fallido.invalid` falló sin respuesta HTTP y el siguiente servidor devolvió 60 estaciones con 200. El test local ejercita el reintento de Kotlin con esas dos entradas. | 1212 ms, 107 ms, 1601 ms |
| Populares de México, Estados Unidos y España | HTTP 200 y 60 entradas por país. | 2667, 2781 y 2780 ms |
| Nombre «Radio», ciudad «Ciudad de México» y género «rock» | HTTP 200 y 60 entradas en cada consulta con los campos `name`, `state` y `tag`. También respondieron jazz de EE. UU., noticias de España y NPR. | 3007, 3034 y 2920 ms; adicionales 1288–2906 ms |
| Aviso de clic `/json/url/{uuid}` | 20 respuestas con HTTP 200 y `ok=true`. | 1904–5250 ms |
| MP3 directo | 9 muestras con tramas válidas y `audio/mpeg`. ffprobe leyó MP3 estéreo a 128–192 kb/s, con 4,10–6,14 s por muestra. | 356–5954 ms |
| AAC directo | 6 muestras con tramas ADTS y `audio/aac` o `audio/aacp`. ffprobe leyó AAC estéreo, con 0,52–16,40 s por muestra y 47–217 kb/s estimados. | 1216–8975 ms |
| HLS | 5 listas HTTP 200. BBC 1Xtra, Radio Fórmula 103.3, RNE y Onda Cero entregaron segmentos AAC o MPEG-TS por HTTPS. La lista de BBC Radio 1 se pudo leer por HTTP, pero quedó fuera de la política HTTPS. ffprobe leyó AAC estéreo a 97–196 kb/s en los cuatro segmentos válidos. | Listas 389–15 216 ms; segmentos y sublistas 1244–5478 ms |
| SomaFM Groove Salad, lista `.pls` | Radio Browser publicó la PLS y su clic entregó directamente el MP3. El diagnóstico auxiliar abrió la PLS del emisor, eligió el primer enlace HTTPS con la regla de la app y leyó MP3 estéreo a 128 kb/s, con ICY. En 66 candidatas con lista HTTPS visible en el catálogo, la URL que acababa eligiendo la app fue directa. | Catálogo 1178 ms, clic 784 ms, lista 1254 ms, audio 1150 ms; HTTP 200 |
| ICY con `Icy-MetaData: 1` | 15 respuestas con `icy-metaint`; 6 incluyeron `StreamTitle` en la muestra. Dos ejemplos son «Kerigma - Tres Lunares» y «Chucho Valdés - Mambo Influenciado». Groove Salad agregó otro título en la prueba auxiliar. | Incluido en los tiempos de audio |
| HTTPS y espera corta | 97 de 389 fichas únicas (24,9 %) tenían únicamente URLs HTTP en el catálogo; el resultado del clic puede ser distinto. En las 20 verificadas con clic, 7 quedaron excluidas por HTTP y 13 entregaron audio válido por HTTPS. A 1 ms de límite, la petición al catálogo terminó con `ConnectTimeout`, sin código HTTP. | 18 ms para el timeout forzado |

Las siete de la muestra que la app descartaría son Los 40 Principales México, W Radio CDMX, Exa FM CDMX, 101 Smooth Jazz, BBC Radio 1 UK, Oldies Internet Radio y Panda Show Radio. Seis entregaron tramas de audio por HTTP y la séptima entregó una lista HLS. Por código, el catálogo de Radio tiene un límite de 7 s por petición, se mueve al siguiente servidor ante un fallo y muestra aviso con opción de reintento si se agotan. El reproductor avisa si se cae la emisora o si el teléfono se queda sin conexión. [Cliente de Radio](../../app/src/main/kotlin/com/mochyy/mochymusic/radio/RadioBrowser.kt) · [Pantalla de Radio](../../app/src/main/kotlin/com/mochyy/mochymusic/radio/RadioScreen.kt)

## Podcasts

| Prueba | Resultado | Tiempo |
| --- | --- | ---: |
| Apple / fyyd / gpodder.net · ciencia, historia y misterio | Las 9 peticiones devolvieron HTTP 200. Resultados por servicio, en ese orden, de 24/16/20, 25/25/20 y 25/2/16. | Apple 916–1211 ms; fyyd 1270–1657 ms; gpodder.net 2121–2538 ms |
| Apple / fyyd / gpodder.net · science, history y technology | Las 9 peticiones devolvieron HTTP 200. Resultados de 25/25/20, 23/25/20 y 25/19/20. | Apple 1275–1624 ms; fyyd 1071–1432 ms; gpodder.net 1881–2832 ms |
| Top de México de Apple | La primera URL del código respondió 200 con 25 identificadores, y la consulta a iTunes resolvió los 25. | 4836 y 2795 ms |
| Nuevos resultados RSS | 9 feeds completos, con título, fecha, duración y audio en los episodios aceptados por la réplica del lector. The Changelog (1023 episodios), Acquired (219), Accidental Tech Podcast (722), Planet Money (355), Connected (632), The Talk Show (380), Háblame de Ciencia (109), La Verdadera Historia de México (561) y Misterio OVNI Terror y Paranormal (1441). | HTTP 200, 2673–11 380 ms |
| Capítulos y transcripciones externas | The Changelog publicó 42 capítulos para el episodio consultado. El VTT de Acquired tenía 2546 bloques con tiempos. La Verdadera Historia de México publicó enlaces SRT, TXT y VTT en español. | Capítulos HTTP 200 en 1377 ms; VTT HTTP 200 en 1325 ms |
| Range y capítulos dentro del MP3 | Los 9 episodios devolvieron HTTP 206 y `audio/mpeg`; en todos se encontraron tramas MP3. Connected necesitó ampliar la muestra de 768 KiB a 3 MiB para pasar las etiquetas del inicio. ffprobe leyó 42 capítulos ID3 de The Changelog, 16 de Accidental Tech Podcast, 13 de The Talk Show y 11 de Connected. | 2190–10 311 ms, más 5681 ms para Connected con el rango ampliado |
| OPML | Los cuatro enlaces públicos quedaron en el mismo orden al importar, exportar y volver a importar. | Local, sin petición HTTP |
| Espera corta | Apple devolvió `ConnectTimeout` con límite de 1 ms, sin código HTTP. | 51 ms |

Ejemplos de Range: The Changelog pasó por OP3 y PSCRB antes de su CDN (5489 ms, MP3 estéreo de 192 kb/s, 2 h 19 min según el encabezado). Planet Money pasó por varios intermediarios, entre ellos Podtrac, antes de Simplecast (6200 ms, MP3 estéreo de 128 kb/s). Accidental Tech Podcast llegó a Libsyn después de cinco saltos 302 (9080 ms, MP3 estéreo de 80 kb/s). The Talk Show llegó a Libsyn con un 302 (3376 ms, MP3 mono de 64 kb/s). La Verdadera Historia de México pasó de Podtrac a Spreaker y CloudFront (5708 ms, MP3 estéreo de 128 kb/s).

No Agenda falló al conectar al RSS desde este equipo (298 ms, sin HTTP). The Daily respondió 200 en 11 405 ms y el XML superó los 16 MiB. Quedó fuera de los nueve feeds comprobados y también supera el límite que aplica la app para proteger la memoria. La app usa límites de 15 s para conectar y 25 s por lectura, muestra avisos al fallar el catálogo o el RSS, y permite reintentar. Si se corta el audio, el servicio pausa y avisa. [Cliente de podcasts](../../app/src/main/kotlin/com/mochyy/mochymusic/podcast/PodcastDirectory.kt) · [Pantalla de un podcast](../../app/src/main/kotlin/com/mochyy/mochymusic/podcast/PodcastShowScreen.kt)

## Audiolibros

| Prueba | Resultado | Tiempo |
| --- | --- | ---: |
| Búsquedas en español | «Quijote» 4 resultados de 4; «cuentos» 30 de 86; «poesía» 25 de 25. | HTTP 200; 1325, 1321 y 1321 ms |
| Búsquedas en inglés y por género | «Sherlock» 30 de 50; «poetry» 30 de 2832; género Misterio 18 de 18. El campo `mediatype`, solicitado en una consulta auxiliar, fue `audio` en todos los resultados de las seis páginas. | HTTP 200; 1441, 1654 y 1416 ms; comprobación 1015–2061 ms |
| Quijote, vol. 1 (LibriVox, español) | HTTP 200 en metadata y portada. 111 archivos → 37 capítulos de 64 kb/s. Capítulos 1 y 19, HTTP 206 y MP3. | Metadata 1016 ms; portada 2599 ms; audio 17 692 y 3824 ms |
| Quijote, vol. 2 (LibriVox, español) | 126 → 42 capítulos de 64 kb/s. Capítulos 1 y 22, HTTP 206 y MP3. | Metadata 1379 ms; portada 2605 ms; audio 15 408 y 4771 ms |
| El ingenioso hidalgo Don Quijote de la Mancha (LibriVox, español) | 384 → 128 capítulos de 64 kb/s. Capítulos 1 y 65, HTTP 206 y MP3. | Metadata 1592 ms; portada 2556 ms; audio 18 755 y 4138 ms |
| Cuentos de Hadas (LibriVox, español) | 60 → 20 capítulos de 64 kb/s. Capítulos 1 y 11, HTTP 206 y MP3. | Metadata 1027 ms; portada 2594 ms; audio 15 594 y 4554 ms |
| Sherlock Holmes, `adventures_holmes` | 36 → 12 capítulos de 64 kb/s. Capítulos 1 y 7, HTTP 206 y MP3. | Metadata 1977 ms; portada 2729 ms; audio 11 778 y 8402 ms |
| Sherlock Holmes, edición de 2010 | 36 → 12 capítulos de 64 kb/s. Capítulos 1 y 7, HTTP 206 y MP3. | Metadata 1827 ms; portada 1659 ms; audio 3721 y 4367 ms |
| Sherlock Holmes, segunda versión | 72 → 24 capítulos de 64 kb/s. Capítulos 1 y 13, HTTP 206 y MP3. | Metadata 1774 ms; portada 1618 ms; audio 9325 y 4701 ms |
| Emily Dickinson Rhapsody, caso sin 64 kb/s | 2 archivos para una sola pista de unos 15:30. Se eligió el MP3 VBR antes que OGG. HTTP 206 en la pista única. | Metadata 1792 ms; portada 1622 ms; audio 4838 ms |
| Portadas, redirecciones y espera corta | 8 portadas 200 con `image/jpeg`. Las 15 peticiones Range pasaron por un 302 hacia servidores `dn*.ca.archive.org` y acabaron en `audio/mpeg` con 206. Con un límite de 1 ms, metadata dio `ConnectTimeout`. | Portadas 1618–2729 ms; Range 3721–18 755 ms; timeout 17 ms |
| Range adicional en EE. UU. y OGG | La Edad de Oro y Abrojos llegaron a `dn801300.us.archive.org` y `dn601307.us.archive.org`. Otros dos libros llegaron a servidores de Canadá. El OGG de Dickinson respondió 206 con `application/ogg`, encabezado `OggS` y Vorbis estéreo a 96 kb/s; ffprobe leyó 16 s de la muestra. | Metadata HTTP 200 en 774–1260 ms; MP3 HTTP 206 en 1587–2140 ms; OGG HTTP 206 en 3889 ms |

La réplica del lector agrupó por el nombre de origen de cada archivo, comprobó el orden natural y escogió una versión por capítulo. En el primer Quijote, ffprobe leyó MP3 mono de 64 kb/s y unos 7:00 y 43:17 en los capítulos 1 y 19, respectivamente. En Dickinson se probó el VBR seleccionado por la app y también el OGG como diagnóstico. El host de entrega lo decide Archive. En estas peticiones usó el prefijo `dn` en Canadá y Estados Unidos.

En el código, cada consulta de Archive tiene un límite de 16 s y puede devolver una copia de caché cuando se cae el servidor. La pantalla avisa al fallar sin caché. Si falla el audio, el servicio intenta guardar la posición, pausa y avisa. La prueba corta comprueba el fallo de red del script. El aviso y la capacidad de seguir usando la app quedan por probar en teléfono. [Cliente de Archive](../../app/src/main/kotlin/com/mochyy/mochymusic/audiobook/InternetArchiveAudiobooks.kt) · [Pantalla de Audiolibros](../../app/src/main/kotlin/com/mochyy/mochymusic/ui/screens/audiobook/AudiobooksHubScreen.kt)

## Reproductor, Audio Lab y vuelta a música

Radio pasa una estación `radio:` desde `PlayerConnection`; Podcasts pasa el episodio `podcast:`; Audiolibros entrega capítulos `AB_…_ch_…` al mismo `MusicService`. Los tres construyen `MediaItem` y usan el reproductor principal. El minirreproductor presenta la vista de cada experiencia. La sesión multimedia y la notificación siguen vinculadas al reproductor y los botones de reproducción llegan por esa sesión. El dispositivo Bluetooth es una salida del mismo audio. Falta comprobar en teléfono el cambio de salida, los botones de los auriculares y los metadatos de la notificación. [PlayerConnection](../../app/src/main/kotlin/com/mochyy/mochymusic/playback/PlayerConnection.kt) · [MusicService](../../app/src/main/kotlin/com/mochyy/mochymusic/playback/MusicService.kt) · [Panel del reproductor](../../app/src/main/kotlin/com/mochyy/mochymusic/ui/player/BottomSheetPlayer.kt)

| Ajuste | Radio | Podcasts | Audiolibros |
| --- | --- | --- | --- |
| Ecualizador, volumen y 8D | Los tres reciben la cadena global del reproductor si la salida permite procesar PCM. 8D y su reverberación pueden seguir activos. | Igual que Radio. | Igual que Radio. |
| Ajustes por canción | La estación carece del identificador de canción que activa la afinación y su ecualizador específico. Puede tomar velocidad y tono globales. | Usa su velocidad a partir de 0,5× hasta 3× y deja fuera la afinación de la canción. | Usa su propia velocidad a partir de 0,5× hasta 3× y deja fuera la afinación de la canción. |
| Crossfade | Desactivado por el servicio para este contenido. | Desactivado. | Desactivado, también entre capítulos. |
| Normalización | Carece del dato de volumen que Mochy guarda para una canción de su catálogo. El volumen general sigue disponible y los ajustes de ReplayGain dependen de las etiquetas que entregue la fuente y de la ruta de audio. | Igual que Radio. | Igual que Radio. |
| Saltar silencios | Hereda el ajuste de música. Una radio en directo suele carecer de una duración donde el salto instantáneo pueda operar. | Media3 usa el ajuste propio de Podcasts. El salto instantáneo de Música sigue armado y puede interferir. | La opción normal de Media3 se apaga al entrar. El salto instantáneo de Música sigue armado y puede interferir. |

Al volver a una canción, Radio recupera la repetición y el colector vuelve a aplicar los ajustes de esa canción. Podcasts y Audiolibros restauran de forma explícita la velocidad, el tono y la opción de saltar silencios de Música. El ecualizador específico vuelve al cargar una canción con ajuste propio. El cambio de experiencia reemplaza la cola activa en los tres casos. Podcasts y Audiolibros intentan guardar en disco la cola de música si está activado el guardado. Radio no toma esa copia justo antes de cambiar. Ninguna de las tres salidas repone de forma automática la cola anterior al abrir una canción nueva. [MusicService](../../app/src/main/kotlin/com/mochyy/mochymusic/playback/MusicService.kt) · [Audio Lab](../../app/src/main/kotlin/com/mochyy/mochymusic/eq/AudioLabStore.kt)

Propuesta para aprobación: conservar ecualizador general, volumen y balance. Mantener desactivado el crossfade y dejar fuera la afinación específica por canción. Pausar 8D y su reverberación mientras suena voz o radio; fijar la radio en directo a 1× sin salto de silencios. Conservar la velocidad propia de voz y el control de Media3 de Podcasts, y bloquear el salto instantáneo de Música para las tres experiencias. Probar en teléfono el regreso a una canción con velocidad, silencios y ecualizador distintos, y validar cómo debería reanudarse la cola anterior. En esta entrega no cambié el código de la app ni los ajustes de Audio Lab.

## Tests nuevos y archivos de ejemplo

- `RadioBrowserLiveFixtureTest` lee fichas reales y comprueba el reintento del cliente y que el servidor exitoso se reutilice. Inyecta un error local, sin pedir la red.
- `PodcastLiveFixtureTest` comprueba fecha, duración y enlace de capítulos del RSS de The Changelog; enlaces de transcripción del RSS mexicano y lectura del VTT de Acquired; orden y eliminación de duplicados de los capítulos ID3 usando las entradas que Media3 entrega; y el viaje de ida y vuelta del OPML. La petición real de capítulos JSON se verificó en el script.
- `ArchiveLiveMetadataTest` comprueba una versión de 64 kb/s por capítulo de Quijote incluso con archivos desordenados, la preferencia VBR de Dickinson y el respaldo OGG al retirar el MP3 del ejemplo en memoria.

Los ejemplos en `app/src/test/resources` son extractos de datos públicos. Quité campos ajenos al lector, datos de reseñas y contenido de episodios que sobraba. Los tests de Kotlin se escribieron y se revisaron por código. El test de Archive usa el lector incorporado en el encargo 32, que debe estar presente cuando se ejecute la tanda conjunta.

## Correcciones tras la prueba

Con lo que se vio en la prueba, esto es lo que cambió en el código (no se ha compilado ni probado en el teléfono todavía):

- **8D fuera de la voz:** mientras suena una radio, un podcast o un audiolibro, el 8D y su reverberación se apagan. Los ajustes guardados no se tocan, así que al volver a la música el 8D vuelve exactamente como estaba. Ecualizador, volumen y balance siguen funcionando. La afinación por canción y el crossfade ya estaban apagados para estos contenidos.
- **Salto instantáneo de silencios:** el salto propio de Música ya no actúa en radio, podcasts ni audiolibros. Los podcasts siguen con su propio ajuste de saltar silencios y los audiolibros con el suyo apagado.
- **Radio a 1×:** en directo la radio va siempre a velocidad y tono 1× y sin saltar silencios. Al volver a la música se restauran los ajustes de música, igual que ya se hacía con los podcasts.
- **Cola de música:** al empezar una radio ahora se guarda antes la cola de música, como ya hacían Podcasts y Audiolibros.
- **Radios solo con http://:** ya no se descartan. Primero se prueba la misma dirección con https://; si no responde, la radio se reproduce con una conexión propia solo para radio (archivo `radio/RadioPlainHttp.kt`). La regla de la app que bloquea http para todo lo demás sigue igual. También se aceptan listas .pls/.m3u con entradas http y las redirecciones (máximo 5). El usuario no ve ningún aviso nuevo.
- **Pendiente de probar en el teléfono:** una radio solo-http real, una lista .pls con http, y el paso radio a música y de podcast a radio (velocidad y 8D al volver).
