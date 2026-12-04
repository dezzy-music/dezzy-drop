# Plan: pestaña de Videos (traída de Flow)

Fuente: https://github.com/Flow-Tube/Flow, de A-EDev. Licencia **GPL-3.0**, la misma que Dezzy,
así que se puede copiar el código si se mantiene su crédito (ver "Crédito" abajo).
Flow está hecho en Kotlin con Jetpack Compose, Material 3 y Media3, igual que Dezzy.
Paquete original: `io.github.aedev.flow`. Paquete en Dezzy: `com.mochyy.mochymusic.video`
(K = `app/src/main/kotlin/com/mochyy/mochymusic`).

## Qué cambia en la barra
- Hoy hay 4 pestañas (`K/ui/screens/Screens.kt`, `MainScreens`): Inicio, Buscar, Biblioteca, **Ajustes**.
- La 4.ª pasa a ser **Videos** (`route = "videos"`) con el ícono elegido: **1, "Pantalla con play"**
  (pantalla redondeada con triángulo; SVG exacto en el encargo 02). No el logo de YouTube.
- Ajustes sigue abriéndose desde el menú del perfil; la ruta `"settings"` queda igual.

## Cómo se trae (decisión del usuario, 2026-12-04: migrar lo más posible de una vez)
Flow mide ~355.000 líneas; la parte de video ~200.000-260.000 (Dezzy hoy ~370.000).
El encargo 02 lo intenta todo en una pasada, por bloques que compilan uno a uno:
A pestaña e ícono · B base e inventario · C datos de video · D reproductor · E interfaz · F créditos.
Si un bloque no compila, se deshace solo ese bloque y se para ahí; lo que falte va en encargos 03+.

Datos de Flow que importan: Kotlin + Compose + Hilt + Room + Media3, igual que Dezzy. Ya **no** usa
NewPipeExtractor (tiene su propio InnerTube). Diferencias: minSdk 26 (Dezzy 24, no se sube),
Kotlin 2.4.10 (Dezzy 2.3.10, no se sube), Media3 1.11.0 (Dezzy 1.7.1, solo se sube si es imposible sin ello).
Su base de datos va aparte (`dezzy_video.db`), sin tocar la de Dezzy.

## Qué NO se trae (Dezzy ya lo tiene o no aplica)
Reproductor de música de Flow, letras, `TvActivity`/TV, Discord, `applock/`, `widget/`,
actualizador, `sync/` y `sync2/`, los 11 temas de Flow (la pestaña usa los colores de Dezzy).

## Riesgos que hay que revisar en el encargo 02
- **Dos clientes de InnerTube.** Dezzy ya tiene el suyo (de Metrolist). El de Flow va en su propio paquete; no se mezclan.
- **Versiones.** Dezzy usa NewPipeExtractor v0.25.2, Media3 1.7.1 y minSdk 24. Si Flow usa otras, no se suben a ciegas.
- **Tamaño de la app.** Cada librería nueva pesa; el inventario debe decir cuánto.
- **Dos reproductores a la vez.** El de video debe pausar la música de Dezzy y al revés.

## Crédito (obligatorio, AGENTS.md regla 1)
- Cada archivo copiado conserva su aviso de copyright y lleva arriba: `// Adapted from Flow by A-EDev (https://github.com/Flow-Tube/Flow), GPL-3.0`.
- `NOTICE`: nueva sección para Flow (y PipePipe, LibreTube, NewPipe, que Flow acredita).
- README: Flow en la lista de créditos (**sin tocar** el bloque `mochy-credit`).
- Pantalla Acerca de: una línea "Videos basados en Flow, de A-EDev".
- `org/tartarus/snowball/` (la carpeta de terceros que trae Flow) mantiene su propia licencia.
