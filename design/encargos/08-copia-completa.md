# Encargo 08: copia completa (datos + descargas opcionales a tu servidor)

**Hazlo solo después del encargo 07** (que ya mete `dezzy_video.db` en la copia). Antes de nada lee `AGENTS.md`
completo y cúmplelo. K = `app/src/main/kotlin/com/mochyy/mochymusic`, V = `K/video`.

Boceto aprobado: `design/copia-boceto.png` (hecho por `design/copia-hacer.py`). Cópialo tal cual: mismos estilos que
la pantalla real de Copia de seguridad, nada inventado.

## Reglas
- Sin git en el repo de Dezzy.
- **Sin cambios de esquema** en ninguna base de datos (ni columnas, ni tablas, ni versiones, ni migraciones).
- Créditos intactos: `NOTICE`, README (bloque `mochy-credit`), Acerca de, "Videos basados en Flow, de A-EDev" y cada
  `// Adapted from Flow…`.
- Nada de pago ni "premium": todo esto es gratis para todos.
- No metas la cookie ni ningún secreto en lo que se sube: respeta `TransferArchive.LoginKeys`.
- Textos nuevos solo en `values/` y `values-es/`.
- No cambies la interfaz `BackupCloud` (Dropbox y OneDrive no se tocan); lo nuevo de WebDAV va solo en `WebDavCloud`.
- **Una sola compilación, igual que en el encargo 07:** haz todas las partes seguidas. Al terminar cada una, haz una
  auditoría de código (imports, nombres que existan, etiquetas de Hilt, recursos que existan) y corrige lo que encuentres.
  Solo con todas limpias, lanza una vez `./gradlew :app:assembleArm64FossRelease`. Si falla, arregla ese error y vuelve a
  lanzar solo esa. No lo tapes con funciones vacías.

## Cómo está hoy (compruébalo tú mismo)
- Copia en la nube: `K/backup/CloudBackupManager.kt` → `backUp()` empaqueta con `TransferExporter.exportBackup`
  (`K/importer/transfer/TransferExport.kt`, `pack(withSongs = false)`) y sube un solo zip.
- "Pasar a otro teléfono" usa el mismo `pack` con `withSongs = true`: mete la carpeta de descargas
  (`StoragePlaces.dir(context, StoredKind.Downloads)`) y la base de Media3 `exoplayer_internal.db` (como
  `database/media.db`). **Las canciones descargadas no son archivos de audio sueltos**: son trozos del caché de Media3,
  y solo sirven junto con esa base. Así que se copian las dos cosas juntas, igual que hace la transferencia.
- Restaurar: `K/importer/transfer/TransferImport.kt` deja todo en una carpeta de espera y
  `TransferRestore.applyPending(app)` lo coloca al abrir la app (`restartToFinish`).
- Videos descargados: archivos normales (mp4, etc.), apuntados por `download_items.filePath` en `dezzy_video.db`
  (`V/data/local/dao/DownloadDao.kt`). Ya existe `DownloadRecoveryScanner` y `updateFilePath(...)` para reencontrarlos.
- Copia automática: `K/backup/CloudBackupWorker.kt` (WorkManager, hoy solo pide `NetworkType.CONNECTED`).
- Pantalla: `K/ui/screens/settings/integrations/backup/BackupScreen.kt` y `BackupScheduleCards.kt`.

## Parte 1: pantalla "Qué copiar" y ajustes
- En `K/constants/PreferenceKeys.kt`, junto a `CloudBackupKeepKey`, dos ajustes nuevos:
  `CloudBackupDownloadsKey` (boolean, por defecto `false`) y `CloudBackupWifiChargingKey` (boolean, por defecto `true`).
- En `BackupScreen.kt`, entre el grupo "Copias de seguridad" y la tarjeta "Respaldar automáticamente", una tarjeta
  nueva **"Qué copiar"** con el mismo componente que las tarjetas de `BackupScheduleCards.kt` (cabecera con disco e
  icono, tamaño total a la derecha):
  - Fila **"Tus datos"**, siempre incluida, sin interruptor: dos líneas, "Música: listas, me gusta, estadísticas,
    perfil y ajustes" y "Videos: suscripciones, me gusta, historial, playlists y notas", y a la derecha el tamaño de
    la última copia (`lastBackupBytes` de la cuenta; si no hay, nada).
  - Fila **"Incluir descargas"** con el interruptor de la app (el mismo que usan las demás tarjetas), y debajo
    "Canciones X · Videos Y": tamaño de la carpeta de descargas de canciones y suma de los archivos de
    `download_items` que existan. Calcúlalo fuera del hilo principal.
  - Si la cuenta conectada **no es WebDAV** (o no hay cuenta), la fila sale apagada (semitransparente, sin poder
    tocarla) y debajo el aviso: "Las descargas solo se guardan en WebDAV (tu servidor o NAS): en Dropbox y OneDrive
    gratis no caben."
- En la tarjeta "Respaldar automáticamente", debajo de la frecuencia, fila **"Solo con Wi-Fi y cargando"** con su
  interruptor y la línea "Así no gasta tus datos ni tu batería". En `CloudBackupWorker`, cuando está activa, las
  condiciones pasan a `NetworkType.UNMETERED` + `setRequiresCharging(true)`; si no, quedan como hoy. Al cambiarla,
  vuelve a programar el trabajo (mira cómo se reprograma hoy al cambiar la frecuencia).
- El subtítulo de la página (texto bajo el título) nombra también Videos: "…perfil, ajustes y tus videos en tu nube
  personal." (en los dos idiomas).

## Parte 2: subir las descargas a tu servidor (solo WebDAV)
- En `WebDavCloud.kt` añade solo lo que haga falta: subir un archivo a una ruta dentro de la carpeta de copias
  (creando subcarpetas con `MKCOL`), listar una subcarpeta con nombre y tamaño (`PROPFIND`), y bajar un archivo por
  ruta. Reutiliza `CloudHttp`, `FileSliceBody`, `problemOf` y la cabecera de login que ya hay.
- Clase nueva `K/backup/DownloadMirror.kt`. Después de que `backUp()` suba el zip con éxito, si
  `CloudBackupDownloadsKey` está activo y la cuenta es WebDAV, sube:
  - `descargas/canciones/`: cada archivo de la carpeta de descargas, con la misma ruta relativa, y una foto de
    `exoplayer_internal.db` como `media.db` (hecha igual que en `pack`: con `snapshotDatabase` y descargas en pausa,
    `withDownloadsPaused`). `media.db` se sube siempre al final, para que en el servidor nunca apunte a trozos que
    aún no han subido.
  - `descargas/videos/`: cada archivo de `download_items` que exista en el teléfono, con su `fileName`.
  - **Solo lo nuevo**: antes de subir, lista lo que ya hay en el servidor y salta los archivos con el mismo nombre y
    tamaño. Si se corta a medias, la próxima vez sigue donde se quedó.
  - No borres nada del servidor en este encargo, aunque se borre en el teléfono.
  - Un fallo de las descargas **no** marca la copia de datos como fallida: los datos ya subieron.
- Progreso: un paso nuevo en `CloudBackupStep`, por ejemplo `UploadingDownloads(doneBytes, totalBytes, doneFiles,
  totalFiles)`. En la tarjeta "Qué copiar" se ve como en el boceto (pantalla 3): "Subiendo descargas", "4,1 / 24,6 GB",
  barra, y "312 de 1.204 archivos · sigue aunque cierres la app".
- Que siga con la app cerrada: haz la subida dentro del trabajo de WorkManager como trabajo en primer plano
  (`setForeground` con una notificación de progreso). "Respaldar ahora" encola ese mismo trabajo una vez en vez de
  hacerlo en la pantalla. Mira qué tipo de servicio en primer plano y permisos declara ya el manifiesto; si hace falta
  uno nuevo, explica por qué en el informe antes de añadirlo.

## Parte 3: restaurar las descargas
- Al restaurar una copia desde WebDAV, primero vuelven los datos como hoy (no cambies ese camino). Después, si el
  servidor tiene `descargas/`, la app ofrece (o hace sola, si el ajuste estaba activo en la copia) bajar las
  descargas **en segundo plano**, con el mismo tipo de trabajo y notificación que la subida.
- Videos: cada archivo vuelve a su `filePath` original si se puede escribir ahí; si no, a la carpeta de descargas de
  videos de la app, y actualizas la fila con `updateFilePath(...)` que ya existe.
- Canciones: bájalas a una carpeta de espera con la misma forma que usa la transferencia (`download/…` +
  `database/media.db`) y deja que `TransferRestore.applyPending` las coloque al reabrir la app. Mira primero si
  `applyPending` / `swapIn` aceptan una espera que solo trae descargas y `media.db` (sin `library.db`); si no, añade el
  mínimo para ese caso sin cambiar lo que ya hace. Al terminar de bajar, avisa "Reinicia Dezzy para terminar" con el
  `restartToFinish` que ya existe.

## Parte 4: una sola copia
- La copia de Flow (`V/notification/AutoBackupWorker.kt` y su página en `V/ui/screens/settings/backup/`) queda
  retirada como copia automática: deja de programarse, y su opción de copia automática abre la página de Copia de
  seguridad de Dezzy.
- **Se quedan**: importar y exportar el archivo de Flow a mano (sirve para quien viene de la app Flow) y "traer de la
  cuenta de YouTube" del encargo 04.
- No borres archivos de Flow; desactiva y redirige.

## Al terminar
Informe en `design/informes/08-copia-completa.md`: por cada parte, hecha o no, archivos tocados (archivo:línea),
qué subcarpetas y archivos se suben, cualquier cambio del manifiesto o permisos y por qué, y qué probar en el teléfono:
1. Con Dropbox: "Incluir descargas" sale apagado con su aviso.
2. Con WebDAV: activar "Incluir descargas", "Respaldar ahora", cerrar la app y ver que la notificación sigue hasta el final.
3. Repetir la copia: solo sube lo nuevo (casi instantáneo).
4. Borrar datos de la app, restaurar: vuelven primero los datos; luego bajan las descargas; tras reiniciar, las
   canciones descargadas suenan sin internet y los videos descargados se abren.
5. "Solo con Wi-Fi y cargando": con datos móviles la copia automática no arranca.
6. Restaurar una copia hecha antes de este cambio: funciona igual que antes.
