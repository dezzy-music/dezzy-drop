# 37 - Busqueda de Dezzy Stream

## Causa del bug (pantalla en blanco)
Los archivos de busqueda (SearchFragment, SearchViewModel, layouts) NO tenian cambios del fork: el
codigo es el de CloudStream original. La pantalla en blanco sale de esta logica:
- Con un solo proveedor elegido (HBO Max), si ese proveedor devuelve null, APIRepository.search lanza
  ErrorLoadingException (es el error del logcat; se captura y solo se registra).
- Ese proveedor se descarta, la lista queda vacia y la pantalla no dice nada: ni resultados, ni error,
  ni "sin resultados". Los chips/cabecera quedan tapados por la lista vacia con fondo transparente
  de la piel Dezzy (primaryBlackBackground es transparente en DezzyStream*), asi que se ve todo vacio.
- No pude confirmar en el telefono por que HBO Max devuelve null con "Obsession"; es un fallo de la
  extension/consulta, no de la piel. Lo que se corrige es que un fallo deje la pantalla muerta.

## Cambios
- ui/search/SearchViewModel.kt: nuevo parametro `otherProviders` (L~66-76), propiedad
  `primaryProviders` (L~52), el filtro de busqueda incluye tambien los otros proveedores (L~246),
  `bundleSearch` pone primero los del proveedor elegido (L~165).
- ui/search/SearchFragment.kt: `search()` calcula los otros proveedores habilitados y los pasa
  (L~172-185); el orden de grupos pone primero los elegidos (L~518); texto "Sin resultados" cuando
  todo termina vacio, se oculta al cargar/escribir; activa la insignia en onResume y la quita en onStop.
- ui/search/SearchResultBuilder.kt: `showProviderBadge` y una insignia pequena con el nombre del
  proveedor (reusa la caja de la bandera `text_flag`) solo en la busqueda.
- res/layout/fragment_search.xml y fragment_search_tv.xml: TextView `search_no_results`.
- res/values/strings.xml y res/values-b+es/strings.xml: texto `search_no_results` (nuevo).

## Funcion nueva
Siempre se busca en todos los proveedores habilitados; el grupo del proveedor elegido va primero,
los demas debajo (los resultados aparecen segun llegan, con los timeouts de siempre) y cada tarjeta
lleva el nombre de su proveedor. No hay cabecera "En otros catalogos": las cabeceras de grupo ya
muestran el nombre del proveedor y cambiarlas rompe el boton de "ver mas" (usa ese nombre).

## Que podria romperse
- Mas peticiones por busqueda (todos los proveedores): mas lenta/mas datos en moviles con muchos plugins.
- La insignia reutiliza la bandera de las tarjetas "live": en busqueda esas tarjetas muestran el nombre en vez de la bandera.
- La insignia se controla con una variable global; si Inicio se dibuja mientras Busqueda esta activa podria mostrarla.
- No compile ni probe en el telefono.
