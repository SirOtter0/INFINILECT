# INFINILECT 0.1.0 en Void Linux x86_64

Ensayo local del 26 de diciembre de 2026. **NO-GO para publicación general.** El candidato permite evaluar la lectura local y la actualización manual del directorio en este equipo. La auditoría de `f3ef89d` reprodujo un bloqueo al cerrar. La corrección superó los ensayos virtuales descritos abajo. Quedan pendientes la cobertura física detallada, las incidencias de catálogo y la validación en otros equipos. No se creó una release ni se adjuntó el binario.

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

Se inspeccionaron los ELF con readelf y ldd, incluyendo SQLite extraído del JAR y las rutas internas del runtime. Sin bibliotecas sin resolver en ese conjunto. La referencia GLIBC más alta observada fue 2.17. Esto no establece una versión mínima soportada. No se ensayaron musl, Wayland nativo, una sesión Xorg independiente, otras arquitecturas ni instalaciones físicas de otras distribuciones. La auditoría ejecutó el candidato en un entorno de usuario de Ubuntu 24.04 sobre el kernel y XWayland del anfitrión. Arrancó y dibujó la ventana. Faltaba libasound para libjsound. La CI Ubuntu aporta evidencia de compilación y pruebas automatizadas.

## Qué falló y qué cambia

1. El test de restauración esperaba siempre el tema claro. Con SYSTEM oscuro falló en ApplicationInterfaceTest.kt, también al ejecutar ese método aislado. App.kt utiliza la apariencia de la aplicación para el lector de texto. Ahora se compara el objeto completo observado antes de abrir y se comprueban LIGHT y DARK por separado. Los dos métodos pasaron con el mismo escritorio. Se mantienen los controles de navegación, progreso y posición de la cuadrícula.
2. En la aplicación original, un área negra persistía al cambiar de tamaño. El usuario lo reprodujo en su sesión y el robot observó contenido limitado a una esquina en una ventana de 1280 × 720. El lanzador `INFINILECT` indica a AWT que el gestor de Wayland no vuelve a emparentar la ventana. OpenJDK 21 consulta `_JAVA_AWT_WM_NONREPARENTING` en XWM.isNonReparentingWM. El ajuste solo afecta al proceso lanzado en Wayland y sus hijos. El usuario confirmó después que se adapta. Se observó el contenido a tamaño completo en Cage. AWT comprueba la presencia de la variable, por lo que darle valor 0 mantiene el ajuste. Para comparar sin él, ejecutar el binario interno con la variable eliminada del entorno. La tarea Gradle run tampoco pasa por el script. Queda por probar el comportamiento de bordes y menús en GNOME y KDE.
3. Dos imágenes diferían en un JAR residual de Skiko que solo contenía el manifiesto con fecha variable, y en su referencia en desktopApp.cfg. El empaquetador omite ambos tras comprobar la estructura y el contenido. Conserva la biblioteca nativa y verifica su hash. Un contenido nuevo bloquea el empaquetado. Orden, fechas, permisos e identificadores del tar y cabecera gzip se normalizan. Dos compilaciones originales en este host produjeron archivos idénticos. La auditoría reprodujo el resultado con cachés vacías, otra ruta, zona horaria y umask. En Ubuntu 24.04 coincidieron los archivos del runtime y la compresión, sin repetir allí la compilación completa.

## Distribución

| Opción | Decisión |
|---|---|
| tar.gz | Elegida. Conserva permisos, lleva su runtime y admite extracción paralela sin privilegios. El usuario inicia el script. No registra accesos en el menú. |
| AppImage | Aplazada. Requiere construir y revisar otra imagen y su lanzador, y validar FUSE o extracción. |
| deb y rpm | Aplazados. Requieren herramientas, metadatos de dependencias y pruebas de instalación, actualización y desinstalación específicas. |
| XBPS | Interesante para Void después de estabilizar dependencias y decidir la política de runtime. Faltan plantilla, pruebas de paquete y mantenimiento. |

Archivo local `INFINILECT-0.1.0-linux-x86_64.tar.gz`, sin firma. Para `c93fd8f` se compiló con Temurin 21.0.13.1+2 en dos clones del mismo equipo con rutas distintas. Uno usó `TZ=Asia/Tokyo` y umask `077`, el otro `TZ=America/Lima` y umask `022`. Coincidieron los dos SHA-256 y `cmp` confirmó la igualdad byte a byte (`evidencias/build/reproducibilidad-c93fd8f.txt`). Cada commit cambia `SOURCE`. La suma del archivo final se registra en la PR.

El candidato anterior a la remediación tenía 208 archivos regulares y 75 JAR tras excluir el manifiesto residual. Se comprobaron classpath, runtime, metadatos del tar, licencias, rutas de desarrollo, perfiles, bases de datos, claves y patrones de secretos, también dentro de los JAR. Sin coincidencias sospechosas en ese análisis. Estas cifras y las mediciones de ejecución describen aquel candidato. El archivo cambia al incorporar los nuevos avisos y `SOURCE`.

### Controles del empaquetado

- El empaquetador rechaza cambios en archivos bajo control de Git, incluidos los preparados para commit, y archivos sin seguimiento que Git no ignore. `SOURCE` identifica el commit, el repositorio y la forma de obtener el código. Para reproducir el archivo hay que compilar ese commit exacto en un checkout nuevo.
- `desktopApp.cfg` debe coincidir con la configuración prevista, incluida la posición de `app.mainclass=org.infinilect.app.MainKt` y el orden de las opciones de la JVM. Solo pueden variar las entradas del classpath y la versión numérica de la aplicación.
- La lista revisada `DEPENDENCIES` de `tools/package_linux.py` exige el conjunto completo de dependencias de Linux por grupo y nombre de artefacto, incluido el JAR original de Skiko. Se rechazan ausencias, duplicados y añadidos aunque el classpath coincida con los archivos de la imagen. De los 75 JAR del classpath, 72 se verifican con el SHA-256 del artefacto de su grupo en `gradle/verification-metadata.xml`. Los otros tres se comparan con los JAR recién generados en `app`, `core` y `desktopApp`. Se confía en el checkout, el JDK y la compilación local. La comprobación de las copias propias no protege frente a una compilación comprometida.
- El JAR original de Skiko 0.150.1 en la caché debe coincidir con los metadatos de Gradle. Se contrasta su biblioteca con la de la imagen y con la suma adjunta. SHA-256 de la biblioteca auditada `10674295a4eb78232b97fb94c20a66687b8af8e4b512b1224dcf75f8e16cc030`.
- Se repite `jlink` desde `JAVA_HOME` con los módulos y opciones de `createRuntimeImage` en un directorio temporal. Se comparan el resultado, el runtime intermedio y la imagen. Se cotejan ambos lanzadores con `jdk.jpackage.jmod`. El tar materializa los enlaces duros como archivos regulares independientes.
- La CI de Ubuntu ejecuta las pruebas del empaquetador después de Gradle, genera el tar y comprueba su SHA-256. Usa Temurin 21 con actualizaciones de mantenimiento. Para comparar archivos completos se requiere el mismo commit y las mismas herramientas, incluido el JDK.
- El inventario de `third-party/` debe coincidir en ambos sentidos con la lista revisada. Se incluyen `LICENSE`, `THIRD_PARTY_NOTICES.md`, los textos de terceros y `lib/runtime/legal/`. Los [avisos de renderizado](../../THIRD_PARTY_NOTICES.md#native-rendering) identifican las revisiones de Skia y de sus componentes. En el binario Linux, `strings` mostró referencias genéricas a Vulkan, sin coincidencias con `VmaAllocator`, `vmaCreate`, `vk_mem_alloc` o `VulkanMemoryAllocator`. Tampoco se identificaron Brotli ni libgrapheme. Esta inspección tiene cobertura limitada.
- En el ZIP de Windows v0.1.0 publicado, `strings` sobre `skiko-windows-x64.dll` encontró referencias a HarfBuzz, ICU 74, libpng 1.6.56, libjpeg-turbo 3.1.0, libwebp, zlib, Expat y Wuffs. Esta compilación usa DirectWrite. La búsqueda no encontró coincidencias para FreeType, DNG SDK ni PIEX. El análisis de cadenas no permite establecer un inventario completo ni demostrar ausencias. El ZIP carece de los avisos adicionales de los componentes identificados.
- El APK de Android v0.1.0 publicado no contiene ninguna biblioteca Skiko. Su `libc++_shared.so` figura en los [avisos de Foxlet](../../third-party/foxlet-THIRD_PARTY_NOTICES.txt), en el apartado «LLVM libc++ runtime (Android NDK r29)».

Los artefactos publicados se mantienen intactos. Antes de redistribuir, revisar los avisos y la disponibilidad de las fuentes correspondientes al commit y al JDK. No se ha certificado el cumplimiento jurídico.

El PNG del lanzador y el recurso del JAR coinciden con el icono oficial, SHA-256 `f2e7966210f18c555c1f5a62bee4f6354bb35ae51a86a7a4183a80d89c614d65`. Título X11 observado INFINILECT. No se instaló un archivo .desktop. No se garantiza el icono que decida mostrar cada gestor.

### Comparación con la CI de Ubuntu

En una PR, `actions/checkout` usa el commit de fusión temporal. Aunque el resto del paquete coincida con una compilación local de la rama, ese commit cambia `SOURCE` y el SHA-256 del archivo. El paso de empaquetado incorpora un aviso de GitHub Actions llamado `Linux portable archive` con la versión exacta de Temurin, el commit empaquetado y dos sumas. Desde la raíz del repositorio, este comando muestra los mismos datos para un archivo ya generado.

```sh
python3 -B tools/package_linux.py --report desktopApp/build/distributions/INFINILECT-0.1.0-linux-x86_64.tar.gz
```

`archive_sha256` identifica el tar.gz completo. Para comparar el contenido entre la rama y la fusión, comprobar la versión del JDK y contrastar `content_sha256_without_SOURCE`. Esta suma recorre el tar en orden y omite únicamente el `SOURCE` de la raíz del paquete. Incluye la cabecera GNU de cada entrada restante (nombre, tipo, permisos y tamaño, entre otros campos) y los bytes de cada archivo. La ejecución de `c93fd8f` es anterior al aviso.

El JDK debe ser el mismo paquete, no solo la misma versión. El runner usa el `.deb` de Temurin de Adoptium y las compilaciones locales, su `tar.gz`. En 21.0.13.1+2, los runtimes generados con ambos solo difieren en las fechas internas de `lib/jrt-fs.jar`, cuyas clases coinciden. Con el `tar.gz`, el contenido sin `SOURCE` suma `1d5ac629d6852c95a3e82287313c9ac1c4873ee904d24076995cad7b531a9b0f`. Con el `.deb`, `f9f062bd57bdaaf2a2fa4edaa1a5e3b7651be5add41ce2f1ba42210b63bd48cb`.

La auditoría compiló en el equipo local el commit de fusión `7bdc56150afe992059c7fa9495d4dceca57a2d1e` con el JDK del `.deb`. El archivo completo tuvo el mismo SHA-256 que publicó la [ejecución 52037137663 de la CI](https://github.com/SirOtter0/INFINILECT/actions/runs/52037137663), `d6e6830ced2bc70a93afdccebecdcb80a95b86bba7d10e5e6669e4148f6c04a5` (`evidencias/build/reproducibilidad-entre-equipos.txt`). El archivo de referencia se genera con el `tar.gz` oficial.

## Matriz de aceptación

La sesión física y el robot se mantuvieron separados. En la primera prueba el usuario indicó que todo funcionaba salvo el tamaño de la ventana. La confirmación posterior fue específica para el redimensionado. Para el resto de casos se indica la evidencia disponible sin inferir una pasada física por cada casilla.

| Caso | Resultado y método |
|---|---|
| Pantalla y cierre | Corrección de tamaño confirmada por el usuario. En la pantalla virtual se capturó la ventana X11 del programa real en Cage, 1280 × 720, con Java Robot y XGetImage. Diez aperturas y cierres consecutivos por WM_DELETE_WINDOW terminaron. En ensayos separados se confirmaron bloqueos permanentes al cerrar. Repetir la importación y el cierre en escritorio físico observando el PID. |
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

En otra sesión se abrieron y cerraron 20 veces el mismo documento de ocho páginas, observando la primera en cada apertura. De 409 880 KiB y 92 descriptores en la biblioteca se pasó a 687 188 KiB unos 980 ms después del último cierre. A los 6985 ms bajó a 453 112 KiB sin forzar GC. Tras cada retorno se observaron 93 descriptores y ningún descendiente PDF. El proceso de la aplicación ya había salido al comprobarlo 1,9 s después del cierre, tanto en esta repetición como en la de una sola importación.

## Bloqueo al cerrar

La auditoría independiente de `f3ef89d` identificó un interbloqueo durante la salida inmediata de Compose con `exitProcessOnExit = true`. Tras destruir la ventana, AWT-XAWT recibe un `PropertyNotify` tardío. `XGetWindowProperty` devuelve `BadWindow`. Xlib mantiene el cerrojo del Display mientras el manejador de errores entra por JNI en la JVM que ya está saliendo. El finalizador de libGLX ejecutado por el hilo de la máquina virtual espera ese mismo cerrojo en `XESetCloseDisplay`. Skiko usa GLX incluso si falla la creación del contexto. Las mediciones de 7034 y 7029 ms correspondían a procesos bloqueados que GDB interrumpió y terminó.

Con GL por defecto hubo 4 bloqueos en 23 cierres en Cage/Pixman, 3 en 39 sin el lanzador y 4 en 28 en el entorno de usuario de Ubuntu. En NVIDIA sin monitor hubo 0 en 24 cierres naturales y 4 en 4 al sincronizar la carrera con retrasos controlados. En modo software se observaron 0 en 28 cierres naturales. Es una mitigación. La variante experimental con `exitProcessOnExit = false` tuvo 0 en 42 cierres naturales y 0 en 4 con el mismo instrumento, que ya no fuerza la misma ruta de salida. Son resultados de la auditoría, previos a la validación del paquete final.

El lanzador de escritorio usa ahora `application(exitProcessOnExit = false)`. Al cerrar, INFINILECT libera los recursos de la sesión, espera las preferencias y concede hasta tres segundos al resto de la persistencia antes de pedir a Compose que salga. AWT puede terminar de procesar los eventos pendientes antes de que la JVM salga de forma natural. Un hilo no daemon superviviente podría impedir la salida. Se conserva la selección normal del motor gráfico.

Con el selector nativo de archivos abierto, tanto la versión anterior como la corregida ignoran la petición de cierre de la ventana principal porque el diálogo es modal. Tras descartar el selector, la ventana principal vuelve a aceptar el cierre.

La prueba de ciclo de vida usa un perfil temporal, SQLite, preferencias, progreso, HTTP local con cancelación y el proceso PDF aislado. Comprueba los hilos no daemon y los procesos descendientes después de cerrar. La prueba de ventana en CI arranca diez perfiles independientes por plataforma, identifica la ventana visible por título y PID, envía `WM_DELETE_WINDOW` en X11 o `WM_CLOSE` en Windows y exige salida 0 sin hijos en un máximo de 15 s por cierre.

En Linux sin `DBUS_SESSION_BUS_ADDRESS`, libdbus puede iniciar un monitor `dbus-launch` que sobrevive al cierre de la ventana. Tras la salida 0 del lanzador, la prueba comprueba el ejecutable y los argumentos de autoarranque antes de solicitar la terminación de ese auxiliar. La sesión privada debe quedar vacía dentro del mismo plazo.

### Mediciones de cierre del candidato

La auditoría local extrajo cada archivo y ejecutó la aplicación con su lanzador. La fila de cierre durante una descarga corresponde a `66e0ec7` y las demás filas locales a `09aea24`. La aplicación no cambió entre ambas revisiones. En Linux se pidió el cierre con `WM_DELETE_WINDOW`. Los escenarios con XTest ejercitaron la interfaz real. La tabla mide el cierre, sin certificar el resultado de cada operación previa.

La [ejecución 52021560154 de la CI](https://github.com/SirOtter0/INFINILECT/actions/runs/52021560154) de la PR en `c93fd8f` y la [52037137663](https://github.com/SirOtter0/INFINILECT/actions/runs/52037137663) en `66e0ec7` superaron las pruebas y el empaquetado en Ubuntu y diez cierres reales en cada plataforma. No se recopilaron tiempos individuales de la CI.

| Entorno y operación previa | Intentos | Salidas 0 | Tiempo de cierre (s) | Bloqueos | Hijos supervivientes |
|---|---:|---:|---:|---:|---:|
| XWayland virtual, lectura e importación de TXT, EPUB, CBZ y PDF | 24 | 24 | 1,12–1,32 | 0 | 0 |
| XWayland virtual, 8 aperturas de PDF por sesión (64 procesos PDF distintos) | 8 | 8 | 1,17–1,37 | 0 | 0 |
| XWayland virtual, búsquedas, cancelación, lectura en red y descargas | 18 | 18 | 1,17–1,52 | 0 | 0 |
| XWayland virtual, cierre durante una descarga (`66e0ec7`) | 6 | 6 | 1,42–1,52 | 0 | 0 |
| XWayland virtual, cambios de tema y edición de biblioteca | 10 | 10 | 1,12–1,37 | 0 | 0 |
| XWayland virtual, sin operación previa | 20 | 20 | 1,17–1,37 | 0 | 0 |
| Servidor X11 sin gestor de ventanas (Xwayland rootful), incluida la salida del auxiliar `dbus-launch` | 15 | 15 | 4,20–4,39 | 0 | 0 |
| GPU NVIDIA con salida virtual, 10 tras lectura, importación, descarga o tema y 10 sin operación previa | 20 | 20 | 1,07–1,47 | 0 | 0 |
| Entorno de usuario Ubuntu 24.04 sobre el kernel anfitrión, serie inicial (`U1`, `U2`) | 28 | 28 | 1,12–1,37 | 0 | No medido |
| Mismo entorno Ubuntu 24.04, sesión privada (`ubk1.cage.log`, `ubk2.cage.log`) | 24 | 24 | 1,16–1,36 | 0 | 0 |
| CI, Ubuntu 24.04 con Xvfb, dos ejecuciones | 20 | 20 | Sin recopilar | 0 | 0 |
| CI, Windows Server 2022, dos ejecuciones | 20 | 20 | Sin recopilar | 0 | 0 |
| Monitor físico, GNOME, KDE y Xorg | Sin ensayar | | | | |

En XWayland virtual y con la GPU NVIDIA, `drv.py` anotó los PID de los hijos directos justo antes de pedir el cierre y comprobó en `/proc` si seguían presentes 0,2 s después de salir el lanzador. El recuento solo cubre esos PID. En la serie inicial de Ubuntu no se midió la supervivencia de los hijos. En X11 sin gestor, en los 24 cierres posteriores de Ubuntu y en la CI de Linux, `tools/test_desktop_close.py` exigió que no quedara ningún proceso vivo en la sesión privada. En Windows se exigió que el Job Object que agrupa al lanzador y sus descendientes quedara sin procesos activos.

En la serie de red de `09aea24` (`N3.cage.log`), dos descargas habían terminado antes del cierre. Los otros cuatro intentos no acreditan que se iniciara la transferencia. El arnés hacía clic en momentos fijos. En la captura de `dlreal0` seguía abierto el diálogo de confirmación y en las tres de `dlcut` no se veía ni el diálogo ni un indicador de progreso.

En `66e0ec7`, el arnés `arnes/dlmid.py` esperó a que apareciera el diálogo, confirmó la descarga y pidió el cierre en cuanto detectó el archivo `.part`. En ese momento, el archivo tenía 0 bytes en dos ensayos y entre 16 y 32 KiB en los otros cuatro. Tras cada cierre solo quedó un `.record` de 400 bytes, sin `.part` ni `.payload` (`cierres/descargas/M1.jsonl` y `M2.jsonl`).

En una serie adicional de confirmación con el archivo de `66e0ec7`, se registraron salidas 0 sin hijos supervivientes en 8 de 8 cierres en XWayland virtual (`cierres/Z1.cage.log`), 8 de 8 en el servidor X11 sin gestor de ventanas (`cierres/Z2.cage.log`) y 3 de 3 tras intentos de lectura de PDF, importación y descarga (`cierres/Z3.jsonl`).

El progreso de un EPUB y el tema cambiados justo antes de cerrar se conservaron al reabrir en 2 de 2 ensayos. En los volcados previos al cierre no se detectaron otros hilos no daemon aparte de los habituales `main`, `AWT-Shutdown` y `AWT-EventQueue-0`. En el servidor X11 sin gestor, el candidato original se bloqueó en 2 de 10 cierres.

El cierre tarda alrededor de 1,2 s porque AWT espera un segundo de inactividad desde que desaparece la última ventana. La ventana ya no es visible durante ese tiempo. En ese intervalo se procesan los eventos X11 tardíos. Con esos eventos retrasados y el manejador de errores retenido unos 3,2 s por invocación, la variante corregida terminó en 16 de 16 ensayos. También en 24 de 24 bajo carga de CPU. La corrección amplía el margen y no elimina el defecto de AWT y libGLX. Queda un riesgo teórico, no reproducido, si el hilo X11 permanece más de un segundo sin ejecutarse justo antes de la salida.

## Revisión antes de publicar

- Revisar la matriz física pendiente en el mismo SHA-256. Probar cambios de tamaño con el lector abierto, pantalla completa, regreso al escritorio, teclado e icono. Repetir al menos 100 cierres con GPU y monitor físicos, observando la terminación del PID tras usar red, selector GTK y PDF. Incluir GNOME, KDE y Xorg.
- Revisar el catálogo experimental de Gutenberg y repetir Wikisource cuando el proveedor permita las peticiones. Mantener los límites de URL, licencia, red y exportación.
- Probar una actualización entre versiones con copia recuperable del perfil, una biblioteca grande en la interfaz y documentos más pesados. Validar por separado cada entorno que se vaya a anunciar.
- Revisar el diff contra la etiqueta. El cambio de cierre afecta al lanzador de escritorio en todas sus plataformas. Se mantienen el código compartido, las claves, las pruebas Android y las políticas de confianza. Los logs, capturas y archivos de prueba se conservan localmente y no forman parte del tar.
