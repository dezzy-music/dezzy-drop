# Informe 34: los módulos aceptan cualquier enlace JSON

No se compiló ni se ejecutó nada (así lo pedía el encargo). Hay que compilar al final.

## Qué cambia para la persona
- Pegar `https://sitio.com/carpeta/lrclib.json` ahora lee **ese archivo**, no `carpeta/manifest.json`.
- Un enlace de GitHub "blob" (`github.com/u/r/blob/main/letras.json`) se convierte solo en el enlace raw.
- Un gist (`gist.github.com/usuario/id`) se convierte en `gist.githubusercontent.com/usuario/id/raw`.
- Los `?raw=1` y `?dl=1` se respetan.
- Si el JSON es una lista de enlaces (un arreglo, o `{"sources"|"modules"|"links": [...]}`), sale la lista de varios módulos con un solo "añadir" (la misma de pegar varios enlaces). Máximo 20.
- Si el JSON no dice qué hace, sale un mensaje claro (nuevo). Si es el manifiesto de una web, sale "eso es una web".
- Un `.json` elegido del teléfono (no zip) también entra: look o audio como módulo local, o con `url` como servicio.
- Si no es un módulo, se prueba `carpeta/manifest.json` como antes.

## Archivos
- `modules/web/ModuleLinks.kt` (nuevo): funciones puras: arreglar enlaces, detectar el archivo exacto y clasificar el JSON.
- `modules/ModuleRegistry.kt`: `check()` lee primero el archivo exacto; `checkZip()` acepta `.json`; dos resultados nuevos (`NoPurpose`, `LinkList`); un trozo de `checkZip` pasó a `readyFromManifest` para reutilizarlo.
- `modules/ModuleUpdates.kt`: `ModuleSource.Link` guarda además `file` (enlace exacto). `checkUpdates` y "actualizar" lo releen. Los módulos viejos siguen igual (file vacío).
- `ui/screens/settings/modules/FindModulesSheet.kt`: dos mensajes nuevos y `LinkList` abre la lista de varios.
- `res/values/` y `res/values-es/module_link_strings.xml` (nuevos): 2 textos.
- Pruebas: `app/src/test/kotlin/.../modules/web/ModuleLinksTest.kt` y JSON de ejemplo en `app/src/test/resources/modules/`.

## Seguridad
Igual que antes: mismos `ModuleUrlGuard` (red local, http, tamaño 256 KB) para el archivo exacto. Si el JSON trae una `url` de otro sitio, esa `url` debe ser pública y segura; si no, se rechaza.

## No hecho / dudas
- Packs: solo existen como `.mochypck` binario (zip), no hay lector de índice por texto. No se hizo.
- Gist: se usa el raw sin nombre (el primer archivo del gist), no la API.
- `sources.json` del catálogo (lista de repos): los que traen `repo` se convierten en `https://github.com/usuario/repo` (flujo de releases).
- Dos `.json` distintos en la misma carpeta sin `url` comparten base y se pisarían al instalar (el guardado es por base). No se tocó.
- El mensaje `NeedsUrl` habla de ".zip" aunque sea un .json: no se cambió (textos viejos).
- Si el enlace trae query (`?dl=1`) y falla el JSON, el intento de `manifest.json` de la carpeta ya era raro antes; no se tocó.
