# Encargo para `escritor`: tarjeta del DJ en Inicio ("el aura del DJ")

Boceto APROBADO (2026-12-04): `design/dj-inicio-boceto.png` pantallas 1-10 (medidas en `design/dj-inicio-hacer.py`, estilo `design/estilo-dezzy.md`). Hoy la tarjeta usa la portada de lo que suena; el nuevo diseño NO depende de la canción.
K = `app/src/main/kotlin/com/mochyy/mochymusic`. Archivos principales: `DjHeroItem` en `K/ui/component/HeroCarousel.kt` (cerca de L478 y L645) y `DjHomeCard` en `K/ui/screens/dj/DjHomeCard.kt`; la chica se dibuja con `K/ui/screens/dj/DjGirl.kt` (reutilízalo, no cambies sus imágenes). Reglas: sin Gradle ni git; sin dependencias nuevas; sin cambiar esquema de Room; sin tocar versión, firma, app ID, CI ni `values-*` existentes (strings nuevos en `dj_home_strings.xml` en `values/` y `values-es/`, mismas claves, "tú"); firmas e imports con Grep. No toques `design/`, `ui/screens/timemachine/*`, `ui/screens/songdna/*`, `NavCollapse.kt`.

## Decisiones aprobadas por el usuario
- `DjSession.DEFAULT_NAME` pasa de "DJ Mochy" a **"DJ Dezzy"** (solo el nombre por defecto; si el usuario puso otro nombre en `DjNameKey`, se respeta).
- Primer uso: "Ahora no" oculta la tarjeta de presentación 7 días (preferencia nueva en `PreferenceKeys.kt`).
- Sin conexión: "Empezar con lo guardado" solo si hay descargas; si no, texto "Conéctate para que el DJ arme tu sesión" y botón apagado.
- Ánimo por defecto según la hora: mañana 6:00-11:59 "Con energía", tarde 12:00-19:59 "Elige tú", noche "Tranquilo". Colores de cada hora como el boceto (5-7), gris por `OfflineSaturation 0.12` sin red.

## Qué hacer
1. Héroe (1-4, 8): fondo del color de la hora, la chica con anillo de 72 barras que respira (4,2 s, escala 1→1,06) + anillo exterior de marcas que gira 1 vuelta/min; saludo como título (Inter 800); "Hoy te pongo a {3 artistas más escuchados a esa hora}" de `TasteProfile`; botón "Empezar" + chip de ánimo (48 dp).
2. Hablando (2): las barras siguen `DjSession.voiceLevel()`, la boca de la chica igual que hoy, palabras que se encienden, etiqueta "Al aire" con punto que late, "Abrir cabina" + saltar voz (`skipVoice()`); transición de reposo a hablando de 600 ms como la pantalla 9B.
3. Sesión (3): "4 de 12" con `OdometerText`, "Vuelvo a hablar en N canciones" de `DjState.upcoming`/`talksBefore`, marca de micrófono, botón cerrar con confirmación.
4. Versión compacta (10) para Escuchar ahora y Hop in: misma idea en pequeño, mismo alto que hoy.
5. Todo en un solo `Canvas` para anillos y barras, sin imágenes nuevas, solo `graphicsLayer`, sin desenfoque animado; pausa fuera de pantalla; reducir movimiento → quieto. ≥12 sp, 48 dp, TalkBack (toda la tarjeta es un botón que abre la cabina, ruta "dj").
Comprueba con Grep que `DjSession.voiceLevel`, `skipVoice`, `DjState`, `TasteProfile`, `hasBrain`, `DjNameKey` existen; si algo no existe, dilo en vez de inventarlo.

## Pruebas
Funciones puras en un `DjHomeRules.kt` + `DjHomeTest.kt`: franja horaria → saludo/ánimo/colores, regla de "Ahora no" 7 días, qué pantalla toca (primer uso / reposo / hablando / sesión / sin conexión).

## Informe
Corto: archivos nuevos/cambiados, diferencias con el boceto, lo no verificado.
