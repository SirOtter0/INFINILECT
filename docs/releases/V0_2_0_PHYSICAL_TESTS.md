# Pruebas físicas de v0.2.0 en desarrollo

Estado de todos los casos: **pendiente**. Ninguna prueba automática sustituye a esta guía. Cubre Project Gutenberg en Android, Windows y Linux. Antes de publicar v0.2.0 hay que repetir además el [registro de aceptación física](PHYSICAL_ACCEPTANCE_CHECKLIST.md) completo con sus archivos definitivos.

## Antes de empezar

1. **Termina primero la aceptación de v0.1.1 en cada equipo.** Esta versión usa el código 10 de Android y v0.1.1 usa el 3. Android no permite volver a un código menor sin desinstalar, y desinstalar borra la biblioteca y las descargas.
2. **Usa un perfil de prueba.** En Android, otro teléfono o uno sin datos valiosos. En Windows, otra cuenta. En Linux, dos carpetas nuevas en `XDG_DATA_HOME` y `XDG_CACHE_HOME`.
3. **Comprueba el archivo.** Compara el SHA-256 con el inventario del mismo commit y anótalo. El nombre contiene `0.2.0-SNAPSHOT`.
4. **APK.** El candidato está sin firmar y Android no lo instala. Hay dos opciones:
   - el responsable firma ese mismo archivo con el [procedimiento oficial](ANDROID_SIGNING_AND_UPGRADE_TEST.md), fuera de esta PR;
   - una compilación `debug` en un dispositivo que no tenga INFINILECT instalado. Su certificado es otro, así que no sirve para probar una actualización.
5. **Cuida el servicio.** Estas pruebas hacen peticiones reales a Project Gutenberg, unas 60 por equipo. Hazlas a mano y una vez. No repitas búsquedas en bucle ni intentes provocar un bloqueo: los límites ya se prueban con un servidor simulado.

## Libros de ejemplo

| Libro | Número | Para qué sirve |
| --- | --- | --- |
| Frankenstein | 84 | EPUB pequeño con imágenes, dominio público en EE. UU. |
| Don Quijote | 2000 | EPUB en español, más largo |
| Down and Out in the Magic Kingdom | 8086 | Con derechos de autor. No se debe poder leer ni descargar |
| The Count of Monte Cristo | 1184 | Su EPUB ocupa unos 81 MiB y supera el límite del lector |
| I Love You, California | 10414 | Solo tiene página web. Sale al buscar `Frankenstein` |

## Casos comunes

| N.º | Qué hacer | Qué debe pasar |
| --- | --- | --- |
| 1 | Abrir la aplicación y entrar en Búsqueda sin escribir | Aparece **Explorar Project Gutenberg**. No hay resultados ni indicadores de carga |
| 2 | Buscar `Frankenstein` | Resultados con portada, título y autor, y Project Gutenberg como fuente |
| 3 | Cambiar entre **Legibles** y **Todos** | En Todos aparece también *I Love You, California*, marcado como solo página web. El cambio es inmediato |
| 4 | Buscar `Pérez Galdós` y después `Les misérables` | Resultados correctos con acentos |
| 5 | En **Fuentes y filtros**, elegir Español y buscar `quijote` | Solo obras en español. Restablecer los filtros al acabar |
| 6 | Buscar `zzqxjkvbnm` | Mensaje claro de que no hay resultados, sin error |
| 7 | Escribir `moby dick` y cambiarlo enseguida por `dracula` | Nunca aparecen los resultados de la primera búsqueda bajo la segunda |
| 8 | En una búsqueda amplia, pulsar **Más de Project Gutenberg** | Se añaden resultados sin repetir ninguno y la posición de la lista se mantiene |
| 9 | Explorar Project Gutenberg → **Listas de lectura** → una categoría → una lista | Las listas se abren una dentro de otra y al final hay libros |
| 10 | Volver paso a paso hasta el principio. En Android, también con el gesto del sistema | Sube un nivel cada vez y no sale de la aplicación antes de tiempo |
| 11 | Explorar → **Más populares** → **Todos** → *The Count of Monte Cristo* | Explica que supera los 32 MiB y enlaza con la página oficial |
| 12 | Abrir los detalles de *Frankenstein* | Descripción, temas, idioma, y el aviso de que el dominio público es el de EE. UU. |
| 13 | Buscar `Down and Out in the Magic Kingdom` y abrir los detalles | Indica que tiene derechos de autor. No hay **Empezar a leer** ni **Descargar** |
| 14 | Pulsar **Abrir página oficial** | El navegador abre `https://www.gutenberg.org/ebooks/8086` |
| 15 | Leer *Frankenstein*, cambiar de capítulo, avanzar y cerrar el lector | Se ven el texto y las imágenes. Aparece en Historial |
| 16 | Añadirlo a la biblioteca, cerrar la aplicación del todo y abrirlo otra vez | Continúa en la misma posición |
| 17 | Descargar *Don Quijote* | Antes de empezar pide confirmación y muestra el tamaño aproximado con ≈ |
| 18 | Cancelar esa descarga y pulsar **Reintentar descarga** | La cancelada no figura como disponible. La repetida termina en **Disponible sin conexión** |
| 19 | Activar el modo avión, cerrar del todo, abrir y leer desde Descargas | El libro se abre sin red. Leer un poco, cerrar y abrir: conserva la posición |
| 20 | En modo avión, buscar cualquier cosa | Un solo mensaje por fuente, con **Reintentar**. Al recuperar la red, Reintentar funciona |
| 21 | Empezar a descargar *Moby Dick* y cortar la red a la mitad | Queda como interrumpida. Nunca como disponible |
| 22 | Eliminar la descarga de *Don Quijote* | Siguen la entrada de biblioteca, el historial y la posición |
| 23 | Repetir 1, 9, 12 y 13 en inglés y en catalán | Textos completos y traducidos, salvo los nombres de las listas, que publica el servicio |

## Android

| N.º | Qué hacer | Qué debe pasar |
| --- | --- | --- |
| A1 | Casos 1 a 13 con letra al 150 % y al 180 %, en vertical y horizontal | Ninguna palabra partida ni botón fuera de la pantalla |
| A2 | Girar el teléfono dentro de una lista, en los detalles y en el lector | Conserva el sitio y no repite la búsqueda |
| A3 | Recorrer Búsqueda y los detalles con TalkBack | Lee título, fuente, estado de la obra y botones en un orden lógico |
| A4 | Enviar la aplicación a segundo plano durante una descarga | La descarga se cancela, lo explica y se puede reintentar |
| A5 | Con poco espacio libre, intentar descargar un libro | Avisa de la falta de espacio antes de transferir. No llenar el teléfono a propósito si tiene datos |
| A6 | `adb shell dumpsys meminfo org.infinilect.app` al abrir, tras cinco listas y tras leer | Sin crecimiento sostenido. Comparar con v0.1.1 en el mismo equipo |
| A7 | Cinco arranques en frío con cada versión | Sin diferencia apreciable. Anotar mediana y máximo |

## Windows y Linux

| N.º | Qué hacer | Qué debe pasar |
| --- | --- | --- |
| D1 | Cambiar el tamaño de la ventana de muy estrecha a pantalla completa con una lista abierta | La cuadrícula se adapta, la lista sigue ahí y no se pide de nuevo |
| D2 | Usar solo el teclado: Tab, Intro y Escape en Búsqueda, listas, detalles y lector | Todo es accesible y el foco se ve |
| D3 | Cerrar la ventana durante una búsqueda y durante una descarga | El proceso termina en unos segundos. Al volver, no hay descargas a medias como disponibles |
| D4 | Memoria del proceso al abrir, tras cinco listas y tras leer | Sin crecimiento sostenido. Comparar con v0.1.1 en el mismo equipo |
| D5 | Cinco arranques en frío con cada versión | Sin diferencia apreciable. Anotar mediana y máximo |
| D6 | Linux: repetir D1 a D3 en Wayland y en X11, con la escala habitual | Mismo resultado |
| D7 | Windows: abrir `desktopApp.exe` desde la carpeta extraída | Los avisos de SmartScreen son los esperables en un ejecutable sin firmar. Mantener activas las protecciones |

## Actualización con datos

Solo con datos sintéticos y una copia que se haya podido restaurar.

1. Con v0.1.0 o v0.1.1, activar **Mostrar fuentes sin lectura integrada**, guardar en la biblioteca un resultado de Project Gutenberg y leer hasta la mitad un libro de otra fuente.
2. Abrir el mismo perfil con esta versión. En Android hace falta la misma firma.
3. Biblioteca, historial, posiciones, etiquetas, descargas y ajustes deben ser iguales. La entrada de Project Gutenberg ahora se puede abrir.

## Registro

Anota para cada caso: equipo, sistema, SHA-256, fecha, resultado (aprobado, fallido o bloqueado) y una captura o los pasos si falla.

**Bloquea la versión** cualquiera de estos resultados: pérdida de datos o de la posición, lectura o descarga de una obra con derechos de autor, una descarga incompleta que aparezca como disponible, una transferencia que empiece sin que nadie la pida, un cierre inesperado o un proceso que no termine.
