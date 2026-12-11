# Encargo 34: los módulos aceptan cualquier enlace JSON

Antes de nada lee `AGENTS.md` completo y cúmplelo. K = `app/src/main/kotlin/com/mochyy/mochymusic`. Rama `dezzy-novedades`. **No compiles** (se compila todo junto al final); revisa a mano imports, nombres reales (con grep) y llaves. Commit sin push, solo de tus archivos (`git add -p` en archivos con cambios ajenos; nunca `.mochy-28-work/`). Antes del commit enseña `git diff --cached --stat` y espera el sí. Informe en `design/informes/34-modulos-cualquier-json.md`.

## El problema (encontrado en el código)
En Ajustes → Módulos, al pegar un enlace, `ModuleRegistry.check(link)` (`K/modules/ModuleRegistry.kt` ~522) llama a `WebModuleManifest.baseOf(link)` (`K/modules/web/WebModuleManifest.kt` ~217), que **quita el nombre del archivo .json** y luego pide siempre `{carpeta}/manifest.json`. Resultado: solo entran módulos cuyo archivo se llama `manifest.json` (casi siempre temas). Un proveedor de letras en `.../lrclib.json`, `.../letras.json`, un gist o un raw de GitHub con otro nombre sale como "no es un módulo".

## Qué hacer
1. **Leer el JSON exacto del enlace.** Si el enlace termina en `.json` (o el servidor responde JSON), descarga **ese archivo** primero (con `ModuleUrlGuard.fetchCappedText`, mismos límites y reglas de seguridad). Solo si no es un módulo válido, prueba `{carpeta}/manifest.json` como ahora. La base del servicio (`base`) sigue siendo la carpeta, salvo que el JSON traiga `url`, que entonces manda.
2. **Arreglar enlaces comunes:**
   - `github.com/u/r/blob/rama/ruta.json` → `raw.githubusercontent.com/u/r/rama/ruta.json`.
   - `gist.github.com/u/id` → su raw (el primer `.json` del gist).
   - Enlaces con `?raw=1`, `?dl=1` y similares: se respetan.
3. **Reconocer cada tipo de JSON** y mandarlo a lo que ya existe, sin inventar formatos:
   - Manifiesto de módulo Mochy/Dezzy con cualquier recurso: tema/look, audio, `lyrics`, `search`, `stream`, `metadata` → instalar como hoy (`WebModule`).
   - Índice de pack (lo que ya lee `MochyPackManager` / `PreparedPack`) → `LinkCheck.ReadyPack`.
   - Lista de catálogo/fuentes (`sources.json` del catálogo del encargo 29, o un arreglo de enlaces) → ofrecer instalar varios con lo que ya hace `ModuleBatchAdd.kt`.
   - JSON que no es ninguno → mensaje claro que diga qué tipo de archivo es (por ejemplo "esto es la página de una web" o "este JSON no dice qué hace") en lugar de "no es un módulo". Usa los textos existentes si sirven; nuevos en `res/values/` y `res/values-es/`.
4. **Archivo .json elegido del teléfono** (no zip): que también entre. Si trae recursos de servicio (`lyrics`, `search`…) sin `url`, hoy sale `NeedsUrl`: mantenlo, pero con el mensaje claro de que le falta la dirección del servicio.
5. **Actualizaciones:** un módulo instalado desde un `.json` con otro nombre debe guardar **ese enlace exacto** en `ModuleSource.Link`, para que `checkUpdates` lo vuelva a leer bien y no busque `manifest.json`.
6. **Seguridad igual que hoy:** mismas reglas de `ModuleUrlGuard` (red local, http, tamaño máximo), mismo `ModuleSandbox`. Aceptar más enlaces no significa saltarse ninguna revisión.

## Pruebas (escribirlas, no correrlas)
Tests unitarios de `baseOf`/el nuevo lector con: `https://x.com/a/lrclib.json`, `https://x.com/a/manifest.json`, `https://x.com/a/`, `github.com/.../blob/main/letras.json`, un gist, un JSON de web (manifest de PWA), un pack y una lista de fuentes. Pon los JSON de ejemplo en `app/src/test/resources/modules/`.

## Lo que no se toca
Versión, firma, ID de la app, CI, base de datos, traducciones viejas. Nada de pagos ni secretos.
