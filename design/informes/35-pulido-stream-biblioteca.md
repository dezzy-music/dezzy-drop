
## Parte B (app Dezzy)

**7. Fondo en Videos.** El fondo ya se pintaba para Videos, pero las pantallas principales (Inicio, Suscripciones, Biblioteca, Listas, Historial) tapaban con su propio color de fondo. Ahora esas pantallas tienen el fondo transparente (`containerColor = Color.Transparent`), así se ve el fondo de pantalla igual que en Música. Sin fondo elegido, se ve lo mismo que antes (VideosScreen pone su color debajo). Otras pantallas de Videos (Notas, Recap, Notificaciones...) no se tocaron.

**8. "Mochy" visible a "Dezzy".** Cambiadas 54 cadenas en `values/` y `values-es/` (conexión, escuchar juntos, módulos, integraciones, señal/audio, perfiles, seguridad, captura de pantalla, etc.) y 12 textos escritos en el código (Discord, importación, paquetes de módulos, módulos web, reloj de pantalla de bloqueo, modo sin paquete). No se tocó: créditos, Acerca de, "Apoya a los creadores", "agradecimiento", textos de apoyo a Mochy, "Mochy's Bar" (nombre real del servidor de Discord), ".mochypck", enlaces, "¿Creando tu propia versión de Mochy?" / "Obtener Mochy oficial" (bloque de fork), README, LICENSE, AGENTS.md, nombres de paquete ni el DJ. En values-es solo se cambió la marca; otros idiomas no.

**9. Imágenes viejas.** `mochy_discord.webp` (la Dezzy gótica vieja, usada en Perfil y Ajustes) se sustituyó por un recorte cuadrado 512x512 de la chica nueva (`dezzy_girl_base`). Términos, tienda y TV ya tenían el dibujo nuevo (`dezzy_girl_terms`, `mochy_box`, etc.). Quedan sin cambiar: `mochy_reading.webp` (no se usa en ningún sitio), `ic_launcher_anime` (icono alternativo "Anime" a elegir) y el DJ (pendiente).

**10. Tarjetas en Biblioteca.** Archivo nuevo `ui/screens/library/LibraryStreamCards.kt` (usa las mismas tarjetas de Biblioteca). Se ven al final de las tarjetas de música, solo si hay datos: Videos guardados, Videos que me gustan, Listas de videos, Audiolibros (mi estantería), Podcasts (suscripciones), Radios favoritas. Abren las pantallas existentes (`playlist/watch_later`, `playlist/liked_videos`, `playlists`, `audiobooks/library`, `podcasts`, `radio`). Para abrir pantallas internas de Videos se añadió `requestRoute` en `VideoLaunchBridge` y un pequeño efecto en `VideosScreen`. Cadenas nuevas en `values/` y `values-es/dezzy_strings.xml`.

**Límites.** No se compiló ni se probó en el teléfono. Los audiolibros y podcasts descargados no tienen tarjeta aparte (cuentan dentro de su tarjeta). Si la biblioteca de música está totalmente vacía, sigue saliendo el mensaje de "vacía" y no las tarjetas nuevas.
# Informe 35: pulido de Dezzy Stream, fondos, marca y Biblioteca

## Parte A: Dezzy Stream (CloudStream)

No se compiló nada ni se ejecutó la app. Todo está revisado a mano y falta probarlo.

1. **Botones ilegibles.** La causa era que el botón "blanco" usaba como color de texto un color casi transparente del tema de Dezzy (blanco sobre blanco). Ahora hay un color propio para el texto de ese botón (`whiteButtonContent`): oscuro en tema oscuro y claro en tema claro. También se arregló la versión de los diálogos nuevos (`Colors.kt`): elige texto claro u oscuro según el fondo del botón, así nunca queda ilegible.
2. **Perfil 1 = perfil de Dezzy.** El primer perfil de CS toma siempre el nombre y la foto del perfil de Dezzy, y se actualiza solo (se lee cada vez, no se copia). Los demás perfiles funcionan como antes. Si el nombre de Dezzy está vacío se queda el de CS.
3. **Banner.** CS muestra el mismo banner del perfil de Música en la pantalla de cuentas, solo para ver (no se cambia ahí). Videos es el mismo CS, así que usa esa misma pantalla. Pendiente: si la cuenta social (Nostr) está activa, el banner viene de la red y no se lee todavía; solo se muestra el banner local.
4. **Inicio de CS.** El degradado de la imagen grande terminaba en un color transparente, por eso se veía el corte. Ahora hay un difuminado de varios pasos (`hero_fade_bottom`) hacia el mismo tinte que ahora cubre todo el fondo del inicio. El botón "Reproducir" se arregló con el punto 1. Efecto secundario: el inicio de CS tiene un tinte oscuro (o claro) suave sobre el fondo de pantalla.
5. **Búsqueda y perfil fijos.** Hay una barra nueva arriba, encima del contenido, con un sombreado detrás (`home_pinned_bar`). Solo en teléfono. Las copias que se iban con el scroll quedan ocultas pero conservan su espacio. En TV hay marcadores ocultos para que no falle.
6. **Reproducir más rápido.**
   - Causa principal: CS arranca solo cuando llega un enlace con prioridad 10, pero el máximo posible con los valores por defecto es 9. Así que siempre esperaba a todos los extractores. Bajé ese umbral a 6: arranca con el primer enlace de 720p o más (de una fuente normal) sin esperar al resto.
   - Cada extractor tiene un límite de 8 segundos (`loadExtractor`), para que uno lento no frene.
   - **Ranking por velocidad real** (archivo nuevo `SourceSpeedStats.kt`): guarda en el teléfono, por nombre de extractor, los últimos 10 intentos: lo que tarda en llegar el enlace, lo que tarda en empezar a sonar y los fallos. Da un bonus pequeño a las fuentes rápidas y un castigo grande (al final de la lista) a las que fallan 6 de cada 10 veces. Es automático, sin pantalla nueva y sin tocar la base de datos (SharedPreferences `dezzy_source_speed`).
   - Lo que no hice: no se recuerda por proveedor (solo por extractor), no hay etiqueta "rápida" en la lista de fuentes y no hay lista fija de fuentes malas (Streamtape): el castigo se aprende solo. Las fuentes de calidad menor a 720p siguen esperando a las demás.

### Riesgos
- Si un enlace de 720p arranca primero, uno mejor que llegue después no se usa (era lo pedido).
- El umbral 6 y el bonus se pueden ajustar si se nota que arranca con calidad baja.
- Fallos de compilación posibles: `Colors.kt`, `AccountScreen.kt`, `HomeFragment.kt` y `ExtractorApi.kt` se editaron sin compilar.

### Archivos
En `modules/cloudstream/`: `shared/.../compose/Colors.kt`, `app/src/main/res/values/{attrs,styles}.xml`, `res/layout/{fragment_home,fragment_home_tv,home_scroll_view}.xml`, `res/drawable/hero_fade_{bottom,top}.xml`, `ui/StreamSkin.kt`, `utils/DataStoreHelper.kt`, `ui/account/AccountScreen.kt`, `ui/home/{HomeFragment,HomeParentItemAdapterPreview}.kt`, `ui/player/{GeneratorPlayer,PlayerGeneratorViewModel}.kt`, `ui/player/source_priority/{QualityDataHelper,SourceSpeedStats}.kt`, `library/.../ExtractorApi.kt`. En la app: `app/src/main/kotlin/com/mochyy/mochymusic/movies/MoviesAppearance.kt`.

- **Página de película/serie (CS).** La imagen de fondo ya no termina en un borde duro: en `fragment_result.xml` el difuminado de abajo pasó de 60 a 160 dp con `hero_fade_bottom`, y el fondo de la página usa el mismo tinte que el inicio. Solo layout de teléfono; TV no se tocó. Sin compilar.
