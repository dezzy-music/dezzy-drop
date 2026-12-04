# Estilo real de Dezzy (sacado del código, para los bocetos)

K = `app/src/main/kotlin/com/mochyy/mochymusic`. Los bocetos nuevos usan `design/dezzy_base.py` (CSS con estos valores) e `design/iconos_dezzy.py` (convierte los vectores reales a SVG).

## Color
- Página: negro `#000` (modo oscuro). Superficies: tarjeta `#1C1C1E`, fila `#26262A`, chip `#232327`, campo `#141416`, divisor `#232326` (`ui/theme/Theme.kt`, `AppPalette.Dark`).
- **Estadísticas** (lo más cercano): tarjeta `#0F0F0F`, chip `#2A2A2A`, barra en reposo `#3A3A3A`, rejilla `#242424` punteada, tooltip `#2C2C2C`, tinta blanca / `#B8B8B8` / `#7A7A7A`. Acento de datos verde limón `#88FF76` (`StatsCharts.kt`). Géneros: `#3987E5 #D95926 #199E70 #C98500 #D55181`.
- Menús y hojas: superficie `#0B0B0C`, fila `#161619` (`menuSurface`, `menuRowSurface`). Texto: primario blanco, secundario `#9A9AA0`, tenue `#5C5C63`.
- Social: vidrio blanco 14 %, texto suave blanco 72 %, durazno `#FFB38F`, peligro `#FF6B7A` (`SocialKit.kt`). La tarjeta "Hace un año" (`TimeMachineHomeCard.kt`) usa degradado `#FFC2A3`@20 % a `#8C2F52`@30 %.
- Botón activo = píldora blanca con texto negro (`pillActiveBg/pillActiveText`); pista de pestañas `#1C1C1E`.

## Tipografía
Inter (regular/medium/semibold/bold/extrabold). Títulos de pantalla 28 sp bold con tracking -1 sp; Inicio 32 sp bold -0.06 em; números grandes de Estadísticas 32 sp bold -1.2 sp; títulos de tarjeta 16 bold; apoyo 13 medium gris; etiquetas de hoja 14 semibold; tarjetas de acción 15 semibold; mínimo 12 sp.

## Radios y tamaños
- Tarjeta de Estadísticas 22 dp (padding 20/18/16/14); tarjeta de Inicio 25 dp (`HomeCardCornerRadius`) y "Hace un año" 26 dp; portada de tarjeta 22 dp.
- Hoja: 30 dp arriba, asa arriba; fila de hoja 16 dp, padding 14, icono 24, texto 14 semibold; **tarjeta de acción 18 dp, alto mínimo 112, icono arriba y etiqueta abajo, dos por fila con 10 dp** (`PlaylistSheetKit.kt`).
- Cabecera de hoja: portada 52 dp r12, título 16 bold, "de Artista en Álbum" 12 gris (`PlayerActionMenu.kt`).
- Botón grande: píldora 54-56 dp (Estadísticas "Listo" 54 dp `#666666`; Reproducir blanco). Botón de icono: 48 dp redondo, vidrio.
- Fila de lista 64 dp, miniatura 48 dp (`Dimensions.kt`). Mini reproductor 64 dp, píldora; barra de navegación píldora `NavBarShape = RoundedCornerShape(50)`, 4 pestañas.
- Chip: píldora, `#2A2A2A`, 13 sp semibold (Estadísticas "Expandir todo"); selector de periodo: **regla** (`StatsRuler.kt`): una marca por día, la del día 1 más alta (34 dp, 90 %) y las demás 22 dp (58 %), nombre del mes grande (30 sp bold) a la izquierda y los demás al 48 %; meses sin datos en gris `#474747`; la marca elegida mide 44 dp, 3 dp de ancho, blanca. Al arrastrar sube al centro (340 ms).

## Vidrio y desenfoque
Cromo (mini reproductor, barra de navegación): `#131313` al 78 % sobre la app desenfocada, borde de 2 px blanco al 5 %, sombra suave (radio 6.3, 12 %), grano 3.5 % (`FrostedGlass.kt`, `GlassKit.kt`). Botones sobre portada: blanco 14 %. Fondos de pantalla: portada desenfocada + degradado a negro.

## Animaciones típicas
- Entrada de piezas: `launchRise` (suben y aparecen, escalonadas por `order`).
- Pulsar: `pressBounce` (escala 0.88 con resorte rígido, rebote 0.38 al soltar).
- Expandir/cerrar: easing Emphasized `cubic-bezier(.2,0,0,1)`, 320-460 ms; chevron gira 180°.
- Texto que cambia: desenfoque de 15 px + fundido (`BlurEffectCache.element`). Números: `OdometerText` (rodillo, 850 ms FastOutSlowIn).
- Reglas/selector: resorte amortiguado 0.82-0.85, rigidez 240-260; haptic en cada marca.

## Iconos reales (res/drawable) y para qué
`arrow_back` atrás · `more_vert` tres puntos · `share` compartir · `history` Máquina del tiempo / reloj · `chevron_right_px` flecha de fila · `play`/`pause`/`skip_next`, `ic_untitled_*` reproductor y mini · `shuffle` mezclar · `playlist_add` guardar/añadir a lista · `playlist_play` reproducir siguiente · `download` descargar · `radio` iniciar radio · `queue_music` cola · `favorite(_border)` me gusta · `library_add` biblioteca · `info` detalles · `album`, `artist` ver álbum/artista · `edit` editar · `explicit` explícita · `similar`, `sparks` parecidas/mágico · `biotech` (el más cercano a "ADN") · `stats` estadísticas · `chat_msg`, `send_chat` chat · `group` amigos · `music_note` canción · `close` cerrar · `tune` ajustes · `expand_more/less`. Navegación: `home`, `search`, `lib` (raw svg) y `nav_d_*` (la D de Dezzy).
