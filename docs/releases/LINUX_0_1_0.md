# INFINILECT 0.1.0 en Void Linux x86_64

Ensayo local del 26 de diciembre de 2026. **NO-GO para publicación general.** El candidato permite evaluar la lectura local y la actualización manual del directorio en este equipo. Quedan pendientes la cobertura física detallada, las incidencias de catálogo y la validación en otros equipos. No se creó una release ni se adjuntó el binario.

## Alcance y reproducción

`main` y `v0.1.0` resolvieron a `ac76a7efb684a621074a44a0b0944a9b71554b9f`. Incluye los ajustes de #48 a través de #41. #38 (OAPEN) seguía abierta y queda fuera de esta prueba. Sin AGENTS.md en ese árbol. Se siguieron CONTRIBUTING, el workflow de verificación, la arquitectura, los límites de lectores, la política de fuentes y la lista de aceptación física del repositorio.

[Compilación, instalación y actualización](../INSTALLATION.md#linux). Para repetir la comprobación de reproducibilidad, usar dos directorios limpios con idénticas fuentes y herramientas, ejecutar la receta en cada uno y comparar los dos tar.gz con `cmp`. Conservar el SHA-256, los informes XML de Gradle y el inventario de archivos por separado. La segunda compilación usó el caché de dependencias verificado y `--offline`. El cambio en las pruebas de Desktop no altera las clases de producción.

| Componente | Evidencia |
|---|---|
| Equipo | Void Linux x86_64, kernel 6.18.71_1, glibc 2.41, i9-11900F, 16 CPU lógicas, 31 GiB visibles, almacenamiento NVMe. Sesión Wayland, escritorio umbriel, gestor identificado como wlroots wm, XWayland 24.1.15_1. |
| Construcción | JRE 11 del equipo insuficiente. Temurin JDK 21.0.13.1+2 x64 privado, SHA-256 del archivo `bb8a93f9ae6e7a693b2b721e85dbeff26ae1a77447985a8d7afcdd9c7cf6222e`. Gradle 9.7.1 del wrapper, checksum verificado, dependencias en modo estricto. Kotlin 2.4.20, Compose 1.12.1, Python 3.14.10, zlib 1.4. Sin SDK Android para estas tareas. |
| Runtime incluido | jlink y jpackage. java.base, java.desktop, java.datatransfer, java.logging, java.net.http, java.prefs, java.sql, java.transaction.xa, java.xml y jdk.crypto.ec. No se requiere Java global. |
| Linux | Shell POSIX y readlink para el lanzador, sistema de archivos ejecutable, sesión X11 accesible (aquí XWayland), fuentes y directorios de usuario y temporales escribibles. AWT enlaza X11, Xext, Xrender, Xtst y Xi. Skiko 0.150.1 incluye Skia y requiere libGL.so.1, libX11, fontconfig, libstdc++ y bibliotecas de glibc. El runtime incluye FreeType. |
| Lectores y almacenamiento | PDFBox, FontBox y pdfbox-io 3.0.8 en Java, con AWT y fuentes. Sin requisito de Poppler o Ghostscript. SQLite JDBC 3.53.4.0 trae el binario Linux x86_64 y necesita poder cargarlo desde su directorio temporal. SQLDelight 2.4.0 y Ktor Java 3.6.0. |
| Opcional | Contexto GL acelerado. En Cage 0.3.1 con Pixman se registró el fallo de creación de GL y Skiko siguió dibujando por software. libGL sigue siendo una dependencia dinámica. GTK intervino en el selector del equipo. ALSA aparece en libjsound. No se demostró que quitar GTK o ALSA sea inocuo. Internet para catálogos, adquisición y actualizador. Cage, Bubblewrap y el robot son instrumentos del ensayo. |

Se inspeccionaron los ELF con readelf y ldd, incluyendo SQLite extraído del JAR y las rutas internas del runtime. Sin bibliotecas sin resolver en ese conjunto. La referencia GLIBC más alta observada fue 2.17. Esto no establece una versión mínima soportada. No se ensayaron musl, Wayland nativo, una sesión Xorg independiente, otras arquitecturas ni otras distribuciones. La CI Ubuntu es evidencia de compilación y pruebas automatizadas.

## Qué falló y qué cambia

1. El test de restauración esperaba siempre el tema claro. Con SYSTEM oscuro falló en ApplicationInterfaceTest.kt, también al ejecutar ese método aislado. App.kt utiliza la apariencia de la aplicación para el lector de texto. Ahora se compara el objeto completo observado antes de abrir y se comprueban LIGHT y DARK por separado. Los dos métodos pasaron con el mismo escritorio. Se mantienen los controles de navegación, progreso y posición de la cuadrícula.
2. En la aplicación original, un área negra persistía al cambiar de tamaño. El usuario lo reprodujo en su sesión y el robot observó contenido limitado a una esquina en una ventana de 1280 × 720. El lanzador `INFINILECT` indica a AWT que el gestor de Wayland no vuelve a emparentar la ventana. OpenJDK 21 consulta `_JAVA_AWT_WM_NONREPARENTING` en XWM.isNonReparentingWM. El ajuste solo afecta al proceso lanzado en Wayland y sus hijos. El usuario confirmó después que se adapta. Se observó el contenido a tamaño completo en Cage. El binario interno y la tarea Gradle run no pasan por el script.
3. Dos imágenes diferían en un JAR residual de Skiko que solo contenía el manifiesto con fecha variable, y en su referencia en desktopApp.cfg. El empaquetador omite ambos tras comprobar la estructura y el contenido. Conserva la biblioteca nativa y verifica su hash. Un contenido nuevo bloquea el empaquetado. Orden, fechas, permisos e identificadores del tar y cabecera gzip se normalizan. Dos compilaciones en este host produjeron archivos idénticos. No se ensayaron otras versiones de JDK o compresor.

## Distribución

| Opción | Decisión |
|---|---|
| tar.gz | Elegida. Conserva permisos, lleva su runtime y admite extracción paralela sin privilegios. El usuario inicia el script. No registra accesos en el menú. |
| AppImage | Aplazada. Requiere construir y revisar otra imagen y su lanzador, y validar FUSE o extracción. |
| deb y rpm | Aplazados. Requieren herramientas, metadatos de dependencias y pruebas de instalación, actualización y desinstalación específicas. |
| XBPS | Interesante para Void después de estabilizar dependencias y decidir la política de runtime. Faltan plantilla, pruebas de paquete y mantenimiento. |

Candidato local `INFINILECT-0.1.0-linux-x86_64.tar.gz`, 86 410 727 bytes. SHA-256 `2653d03b81034c69bbe84e36af509b87d9a1da87efe6074e37944064d7846b0a`. Sin firma. Se compararon 208 archivos regulares extraídos con el archivo, incluidos 75 JAR de aplicación. Se comprobaron classpath, runtime, metadatos del tar, licencias, rutas de desarrollo, perfiles, bases de datos, claves y patrones de secretos, también dentro de los JAR. Sin coincidencias sospechosas en ese análisis. Incluye LICENSE, THIRD_PARTY_NOTICES.md, 18 textos de terceros y los avisos del runtime. Antes de redistribuir, revisar la entrega de las fuentes correspondientes. No se ha certificado el cumplimiento jurídico.

El PNG del lanzador y el recurso del JAR coinciden con el icono oficial, SHA-256 `f2e7966210f18c555c1f5a62bee4f6354bb35ae51a86a7a4183a80d89c614d65`. Título X11 observado INFINILECT. No se instaló un archivo .desktop. No se garantiza el icono que decida mostrar cada gestor.

## Matriz de aceptación

La sesión física y el robot se mantuvieron separados. En la primera prueba el usuario indicó que todo funcionaba salvo el tamaño de la ventana. La confirmación posterior fue específica para el redimensionado. Para el resto de casos se indica la evidencia disponible sin inferir una pasada física por cada casilla.

| Caso | Resultado y método |
|---|---|
| Pantalla y cierre | Corrección de tamaño confirmada por el usuario. En la pantalla virtual se capturó la ventana X11 del programa real en Cage, 1280 × 720, con Java Robot y XGetImage. Diez aperturas y cierres consecutivos por WM_DELETE_WINDOW terminaron. En ensayos separados hubo esperas de cierre de más de 6 s. Repetir la importación y el cierre en escritorio físico observando el PID. |
| Archivos propios | Importación mediante FileDialog de TXT UTF-8 de 500 líneas (34 392 bytes), EPUB de 4 secciones (14 422), CBZ de 8 PNG (19 452), PDF de 8 páginas (2745). El selector aceptó `Pruebas à 雪` y nombres acentuados. El PDF truncado de 16 bytes mostró un error controlado, sin entrada ficticia. |
| Persistencia | La primera imagen sin corrección importó los cuatro documentos. Al extraer el candidato por separado con el mismo perfil se recuperaron TXT en la línea 30, EPUB en 1.15, CBZ en 2/8 y PDF en 3/8. Se observaron cuatro fichas, orden de historial, favorito y etiqueta Linux del PDF en SQLite. Es una sustitución de directorio de la misma versión. Falta una migración entre versiones reales. |
| XDG | Se observaron datos y preparaciones separados con rutas absolutas personalizadas, incluidas rutas con espacios y acentos. Directorio de datos 0700, SQLite y progreso 0600. Se observaron payloads 0644 tras el directorio privado. No moverlos a directorios compartidos. Las preferencias viven en datos, sin árbol específico para XDG_CONFIG_HOME. Las rutas relativas se descartan en favor de los valores por defecto cuando user.home es utilizable. |
| Temas e idiomas | Se capturó la interfaz clara y oscura y el cambio en vivo entre inglés, español y catalán. 599 cadenas, 3 plurales y 213 archivos Kotlin comprobados. |
| Entrada | El robot navegó con Alt+2, Alt+3 y Alt+4 y desplazó TXT, EPUB y Ajustes con la rueda. Se vieron las barras. Falta confirmar por separado el teclado físico español con AltGr+2 y AltGr+3, arrastre de barras, pantalla completa y vuelta, icono del gestor y varios monitores. Las pruebas Compose solo simulan los eventos de teclado. |
| Fuentes | El catálogo CC0 de Internet Archive devolvió resultados de Gersloot. El programa mostró la licencia CC0 de gmb-2015-93040 y se eligió TXT. Se descargaron 2566 bytes. Tras cerrar y abrir el candidato con Bubblewrap y red aislada (solo lo), Descargas permitió leer el aviso. La copia retenida tuvo SHA-256 `539795f30cc52103f6d2885b14afb669f57825201d2dabf1a2fee8f4ebb61e47`. |
| Otras fuentes | La edición española de Wikisource comunicó exceso de peticiones. Se respetó el límite. Las comprobaciones de metadatos de en (Austen 72137) y ca (Verdaguer 3094) dieron 20 + 20 resultados cada una, con un ID repetido en inglés. No se exportaron EPUB. En dos búsquedas Gutenberg experimental no ofreció un enlace aceptado. El feed OPDS devolvió HTTP 200 con `search{?query}`. GutenbergUrls espera `search{?query,title,author}`. El contrato es compartido con Android, independiente del lanzador Linux. Queda para revisión específica sin relajar la validación. |
| Actualizador | Ajustes mostró 0.1.0, código 1. La comprobación manual estable no encontró versión posterior. No hubo instalación. |

## Mediciones locales

Candidata extraída, modo software y otras tareas de compilación en curso. Los tiempos usan reloj monotónico y capturas sucesivas de la ventana del programa. Incluyen el coste de muestreo. Son observaciones de esta combinación de máquina y carga.

* Cinco inicios con proceso y perfil nuevos, hasta el primer fotograma de la interfaz que ocupó la ventana, en ms — 1750, 1385, 1528, 1403, 1347. Mediana 1403 y máximo 1750.
* Cinco relanzamientos con el mismo perfil poblado y cachés del sistema, en ms — 1362, 1334, 1347, 1336, 1363. Mediana 1347 y máximo 1363. Se cerró el proceso entre intentos. No se vació la caché del kernel ni se reinició el equipo. No se midió un arranque con disco frío ni el tiempo hasta la última portada.
* Primer renderizado de PDF desde la confirmación del selector, 1143 ms. Cuatro reaperturas desde el botón de lectura de la ficha, 426, 410, 422 y 419 ms. Se detectaron al menos 700 muestras de rojo puro con paso de 5 px y se guardó la página. Los fallos del robot en los que el selector no se abrió se descartaron antes de medir.
* Biblioteca con 5000 entradas en la prueba de almacenamiento JVM, 1767,21 ms para 5000 transacciones individuales y 24,41 ms para consultar los metadatos. En el ensayo independiente `python3 tools/benchmark_collections.py .` con SQLite en memoria, medianas de 1,031, 6,039 y 37,376 ms para listar 100, 1000 y 5000 libros en cinco consultas, 21 muestras. Estos tiempos no incluyen dibujar 5000 fichas en pantalla.

RSS en KiB de /proc, instantáneas de la misma sesión de relectura. El proceso de automatización queda fuera. La primera columna se midió durante la lectura y la última entre 0,76 y 1,23 s después de volver. El orden fue PDF, TXT, EPUB y CBZ. En Inicio a los 20,5 s se midieron 397 368 KiB y 92 descriptores.

| Documento | Principal | Hijo | Principal tras volver | Descriptores en lectura → tras volver |
|---|---:|---:|---:|---:|
| PDF | 399 688 | 110 012 | 403 120 | 95 → 93 |
| TXT | 412 732 | — | 414 428 | 94 → 94 |
| EPUB | 433 584 | — | 435 420 | 96 → 95 |
| CBZ | 467 824 | — | 471 824 | 97 → 96 |

Las cinco aperturas PDF de la serie de latencia crearon hijos diferentes. Al volver ya no aparecían como descendientes y el proceso principal volvía de 104 a 102 descriptores. El RSS tras volver aumentó de 421 536 a 549 480 KiB durante esa serie. Liberar el documento no implica que la JVM devuelva enseguida toda la memoria al sistema. La muestra por sí sola no determina si existe una fuga.

En otra sesión se abrieron y cerraron 20 veces el mismo documento de ocho páginas, observando la primera en cada apertura. De 409 880 KiB y 92 descriptores en la biblioteca se pasó a 687 188 KiB unos 980 ms después del último cierre. A los 6985 ms bajó a 453 112 KiB sin forzar GC. Tras cada retorno se observaron 93 descriptores y ningún descendiente PDF. El proceso de la aplicación ya había salido al comprobarlo 1,9 s después del cierre, tanto en esta repetición como en la de una sola importación. Los tiempos de espera anteriores coincidieron en parte con interrupciones de la pantalla virtual. No se ha aislado una causa única.

## Revisión antes de publicar

- Revisar la matriz física pendiente en el mismo SHA-256. Probar cambios de tamaño con el lector abierto, pantalla completa, regreso al escritorio, teclado e icono. Repetir con aceleración gráfica y observar la terminación del PID después de usar el selector GTK.
- Revisar el catálogo experimental de Gutenberg y repetir Wikisource cuando el proveedor permita las peticiones. Mantener los límites de URL, licencia, red y exportación.
- Probar una actualización entre versiones con copia recuperable del perfil, una biblioteca grande en la interfaz y documentos más pesados. Validar por separado cada entorno que se vaya a anunciar.
- Revisar el diff contra la etiqueta. No se ha cambiado el código de ejecución compartido, las claves, las pruebas Android ni las políticas de confianza. Los logs, capturas y archivos de prueba se conservan localmente y no forman parte del tar.
