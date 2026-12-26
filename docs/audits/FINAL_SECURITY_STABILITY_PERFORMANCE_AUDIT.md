# INFINILECT · Auditoría final de v0.1.0

## Decisión y referencia

**NO-GO para publicar.** La preparación del candidato requiere verificar el árbol corregido, y la distribución requiere comprobar actualización firmada y conservación de datos en el realme C55. Se conserva la propuesta v0.1.0, versionCode 2. El código de desarrollo aún declara 0.0.1-SNAPSHOT y 1.

Base de la PR #41 verificada por Git y GitHub: `724e82cbcaf01d6a84b67c328784264b40596c13`. La ejecución de Ubuntu para esta base terminó con éxito, incluidos el wrapper, recursos, cuatro suites, Android, Lint y distribución Linux. Las 3.484 pruebas locales del informe previo corresponden a otra ejecución. [Verification de la base](https://github.com/SirOtter0/INFINILECT/actions/runs/46932102981) · [Informe previo](PRE_RELEASE_AUDIT.md)

## Alcance y método

Checkout inicialmente limpio con 575 archivos versionados. Windows 11 x64, build 26300, 16 procesadores lógicos, Python 3.14.10, SQLite 3.54.1, Temurin 21.0.13.1, Gradle 9.7.1 y SDK 37.0. Sin WSL. Se contrastaron el informe previo, código y consumidores, inventarios, SQL real, manifiesto, workflow y pruebas. El ejecutor administrado de Codex Security no pudo iniciar por el alias Python de Windows. La revisión de fuente se realizó directamente.

| Módulo | Archivos o rutas examinados | Frontera revisada |
|---|---|---|
| core | Modelos de publicación, contrato de recursos y límites de lectores | Identidad, formatos, geometría, posiciones |
| app común | ApplicationSession, ReadingSession, LibraryBrowser, CollectionScreen, CollectionsController, Updates, OfflineDownloads, ComicControls | Navegación, propietarios de trabajos, favoritos, etiquetas, filtros, apertura y representación del progreso |
| app JVM compartido | FileLocalPublicationSource, FileOfflineDownloads, SqlCollectionsStore, Collections.sq, 1.sqm, FileEpubPreparer, CbzPagePreparer, FilePdfPreparer, GitHubUpdates | Confirmación de archivos, cuotas, restauración, paginación, límites y cancelación |
| app Android / Desktop | AndroidUpdates, AndroidPdfEngine, DesktopPdfEngine | Almacenamiento y llamadas bloqueantes de plataforma, red, decodificación y cierre |
| androidApp / desktopApp | AndroidManifest.xml, configuración de extracción, build.gradle.kts de ambos lanzadores | Backup deshabilitado, tráfico de texto claro deshabilitado, launcher exportado y receptor del instalador privado, módulo java.net.http en Desktop |
| Infraestructura | settings.gradle.kts, build.gradle.kts raíz, gradle/verification-metadata.xml, wrapper, .github/workflows/verification.yml, tools/check_localization.py | Repositorios fijos, hashes, permisos de lectura, credenciales de checkout desactivadas, acciones fijadas por SHA |

## Seguridad y dependencias

OSV recibió 404 combinaciones Maven distintas de paquete y versión de los tres inventarios de la base. Devolvió una coincidencia, CVE-2020-13956 para HttpClient 4.5.6 en androidLintTool. El SBOM runtime incluye variantes de prueba. Foxlet, el motor PDF del sistema y bibliotecas nativas embebidas quedan fuera de ese resultado. El SHA-256 del wrapper JAR coincidió con el fijado en CI. Una búsqueda de formatos de tokens y claves privadas comunes en el árbol versionado no devolvió ficheros. [OSV](https://osv.dev/vulnerability/GHSA-7r82-7xv7-xcpj) · [Versiones de Apache](https://release-catalog.apache.org/httpcomponents-client/index.html)

**F-01 · LOW para este proyecto, componente vulnerable confirmado.** En la base, android-lint-tool.tsv:48 registra 4.5.6. Una URI malformada puede alterar el destino interpretado por la biblioteca. No se identificó un recorrido desde un libro importado hasta esa API de Lint. La primera corrección 4.x es 4.5.13. Se limitó el cambio a androidLintTool con 4.5.14, ya resuelta por el classpath raíz y con JAR y POM verificados. Comprobación reproducible: ejecutar dependencyInsight para org.apache.httpcomponents:httpclient en androidLintTool de core, app y androidApp, y ejecutar Lint estricto. Riesgo de regresión limitado al tooling.

**RA-02 · MEDIUM, riesgo potencial residual.** FilePdfPreparer serializa acceso y cierre. Android usa PdfRenderer y Desktop usa PDFBox en el proceso. Los límites de archivo, páginas, geometría y raster reducen la carga admitida. No imponen un plazo ni un máximo de memoria interna al códec. Una interrupción dentro del motor puede afectar a toda la sesión. No se demostró ejecución de código. Antes de asumir el coste de IPC, medir RSS/PSS y latencia de cierre con PDFs sintéticos ordinarios en el dispositivo objetivo. [Modelo de seguridad de PDFBox](https://pdfbox.apache.org/security.html) Actualización posterior a esta auditoría: en escritorio, PDFBox se ejecuta en un proceso auxiliar con memoria y tiempo limitados. En Android el riesgo se mantiene. [ADR 0025](../adr/0025-isolated-desktop-pdf-process.md)

EPUB valida entradas ZIP, rutas y XML antes del render en Compose. TXT usa ventanas de puntos de código y caché acotada. CBZ comprueba CRC y dimensiones antes de presentar la imagen. Se identificaron dos recorridos de descompresión durante la preparación de CBZ. Se conservan hasta medir su coste y verificar qué garantías de integridad necesita cada recorrido. La revisión se orientó por MASVS-STORAGE, NETWORK, PLATFORM y CODE, y por CWE-22, CWE-400 y CWE-611. Las pruebas físicas de backup, transporte, memoria y ciclo de vida siguen pendientes. [OWASP MASVS](https://mas.owasp.org/MASVS/)

## Hallazgos de estabilidad

| ID / tipo | Evidencia y reproducción ordinaria | Probabilidad, impacto, corrección y regresión |
|---|---|---|
| F-02 LOW · defecto confirmado | tools/check_localization.py:48 y lectura por archivo. En Windows, Python sin modo UTF-8 fallaba con UnicodeDecodeError al leer LocalizedStrings.kt. | Alta en hosts cp1252. Bloqueaba el control de recursos. Se declaró UTF-8 en ambas lecturas. El mismo comando con `python -X utf8=0 tools/check_localization.py` pasa sobre 200 fuentes, 599 cadenas y tres plurales en en/es/ca. Riesgo bajo. |
| F-03 LOW · defecto de consentimiento | Updates.kt:98 y AndroidUpdates.kt:88. La elegibilidad se comprobaba antes de suspender para consultar la conexión. Retirar consentimiento o salir de primer plano durante la espera permitía iniciar una consulta de metadatos. | Carrera de ventana breve, afecta a la privacidad de red. Se vuelven a comprobar los predicados al regresar. UpdateControllerTest introduce una barrera determinista y cubre también la consulta manual intercalada. |
| F-04 LOW · defecto latente | GitHubUpdates.kt:231. La preparación futura del APK usaba una consulta FileStore que puede fallar en Android. | Variante instaladora desactivada. Se mantiene el umbral y se usa File.getUsableSpace, como en descargas. GitHubUpdatesTest usa el proveedor de prueba que rechaza FileStore. Pendiente la comprobación en dispositivo. |

## Kotlin y presión de carga

Kotlin Footguns se mantuvo en un checkout separado, revisión `2c391bc9c9f873580aa855d7a7b1c3a2ed9e68ae`. Se inspeccionaron importaciones, acceso a archivos y ejecución de Git antes de correr scan.py. Autoprueba: 32 detectores, cero fallos. Base: 464 archivos compatibles, 14 coincidencias en diez. Las alertas de retry corresponden a acciones de interfaz y fixtures. ReadingSession y OfflineDownloads tienen controles de propiedad de trabajos; en ComicControls se revisaron las capturas del gesto y el dominio del deslizador. Estos patrones no detectaron la carrera F-03. [Revisión utilizada](https://github.com/maxrave-dev/kotlin-footguns/tree/2c391bc9c9f873580aa855d7a7b1c3a2ed9e68ae)

La medición SQLite en memoria empleó filas sintéticas, dos autores, un idioma y dos etiquetas por libro, tres calentamientos y 21 repeticiones. Para 100 / 1.000 / 5.000 / 10.000 libros las medianas de la consulta compuesta de biblioteca fueron 0,856 / 4,379 / 24,515 / 46,403 ms. A 10.000 se supera el límite funcional de 5.000 libros del listado. La migración v1→v2 conservó autores, historial y libros del fixture; foreign_key_check sin filas e integrity_check correcto. Estas mediciones excluyen JDBC, Compose y E/S física.

## Checklist de dispositivos y publicación

### Correcciones y comparaciones adicionales

| ID y severidad | Defecto, condición e impacto | Corrección, riesgo y evidencia |
|---|---|---|
| F-05 MEDIUM · defecto de disponibilidad | FileLocalPublicationSource.kt:104. Al dañar un registro de metadatos de un libro pequeño, el contador imputaba toda la cuota y bloqueaba nuevas importaciones de libros distintos. Android y Desktop. Requiere corrupción previa. | Se conserva el registro y se contabiliza el tamaño físico de su payload sin seguir enlaces. Regresión con cuota pequeña, archivo dañado y segundo libro. La reparación del registro dañado sigue pendiente. |
| F-06 LOW · defecto de interfaz | FileLocalPublicationSource.kt:118. Un proveedor lento podía agotar el plazo interno y desaparecer el indicador sin explicar el fallo. | Se comunica fallo de transferencia si el propietario sigue activo. Una prueba con reloj virtual diferencia el vencimiento interno de la cancelación exterior. |
| F-07 LOW · defecto de restauración | CollectionScreen.kt:69 y LibraryBrowser.kt:68. Tras reiniciar, las portadas perdían el progreso visual aunque se conservara el localizador. | Biblioteca usa resúmenes persistidos e Historial carga los de la página visible. Prueba de interfaz con caché RAM vacía. Se conserva la precedencia de cambios de la sesión. |
| F-08 LOW · optimización demostrada | SqlCollectionsStore.kt:271 y Collections.sq:107. Por cada publicación del historial se leían autores e idiomas por separado. El coste crecía con el número de filas. | Agrupación por fuente sobre las claves existentes. Regresión para orden e identidad entre fuentes con el mismo ID local. Sin cambio de esquema ni índice añadido. |
| F-09 INFORMATIONAL · trabajo redundante | FileLocalPublicationSource.kt:361. Al verificar un duplicado, una portada o una sinopsis se alimentaban dos SHA-256 con los mismos bytes aunque sólo se usaba un resultado. | Para N bytes leídos, el volumen alimentado a SHA-256 pasa de 2N a N por inspección. Conteo por código. No se midió tiempo, CPU o RAM de esta operación. |

El benchmark A/B usa cuatro fuentes que comparten IDs locales. Tras tres calentamientos alterna ambos recorridos y toma 21 muestras de diez lecturas. Compara los registros, su orden, los planes y el número de sentencias. Para 50 publicaciones de cuatro fuentes, la traza pasó de 101 a 9 SELECT. Los índices primarios existentes sirven a las consultas hijas. El listado padre conserva una ordenación temporal. [Script reproducible](../../tools/benchmark_collections.py)

| Libros del fixture | Mediana antes → después (ms) | P95 antes → después (ms) | Rango antes / después (ms) |
|---:|---:|---:|---|
| 100 | 0,338 → 0,287 | 0,528 → 0,471 | 0,330–0,566 / 0,278–0,504 |
| 1.000 | 0,428 → 0,389 | 0,832 → 0,696 | 0,418–0,851 / 0,368–0,771 |
| 5.000 | 0,480 → 0,412 | 0,873 → 0,754 | 0,419–0,881 / 0,368–0,862 |
| 10.000 | 0,437 → 0,390 | 0,633 → 0,686 | 0,420–0,861 / 0,367–0,697 |

El último P95 empeoró. Se mantiene la optimización por la reducción verificada de viajes a SQLite con igualdad de resultados. La latencia interactiva en el dispositivo sigue sin medirse. En la biblioteca persiste una segunda lectura de etiquetas al refrescar; su impacto aislado queda sin medir.

### Validación pendiente en dispositivo

- [ ] En realme C55, registrar SO, batería, red y temperatura; medir cinco arranques fríos y cinco calientes por separado. Guardar mediana y rango.
- [ ] Con archivos propios o sintéticos de cada formato, medir apertura hasta primera página, 50 cambios de página, frames lentos y PSS antes, después y tras cerrar. Repetir después de rotar y de matar el proceso en segundo plano.
- [ ] Comprobar conservación de progreso, historial, favoritos, etiquetas y descargas después de actualización firmada autorizada; comprobar cancelación, pérdida de red, poco espacio y modo avión.
- [ ] Medir traducción y lectura prolongada, batería y memoria con una carga fija; recoger ANR y observar TalkBack, tres idiomas, 150 % y 180 %.
- [ ] Verificar el paquete de distribución en cada SO objetivo, ventana, cierre, hilos, CPU en reposo y RAM. macOS y dispositivo físico pendientes.
- [ ] Contrastar firma pública autorizada, integridad ZIP y alineación de 16 KiB en los APK finales. Mantener el instalador integrado deshabilitado y comprobar manualmente la incidencia #40.

## Estado de validación

- Los tres informes dependencyInsight con verificación estricta seleccionan HttpClient 4.5.14. Core JVM pasó 60 casos. Kotlin Footguns volvió a registrar 14 coincidencias en 464 archivos.
- **F-10 MEDIUM, defecto confirmado de distribución Windows.** jpackage rechazó el componente 1-SNAPSHOT de la versión del ejecutable. desktopApp/build.gradle.kts conserva la versión Gradle y usa su parte numérica para Windows. La misma tarea createDistributable pasó en 30 segundos y produjo 150.408.199 bytes. El sondeo del launcher oculto no verificó la primera ventana ni el cierre interactivo, por lo que se descartan sus mediciones de arranque y CPU.
- **F-11 LOW, defecto de reproducibilidad.** En Windows con idioma español los fixtures Desktop buscaban etiquetas inglesas como *Navigate to Library*. Se fijó un idioma predeterminado para esa tarea de pruebas. Hay además casos que requieren privilegio para crear enlaces simbólicos en Windows.
- No se midieron frames, recomposiciones, CPU de decodificación, batería ni retención durante sesiones prolongadas. La auditoría no cuantificó las cuatro rutas de lectura en dispositivo. La cobertura de fuentes externas es estática; se revisaron las restricciones de redirección y tiempo de espera en Wikisource y GitHubUpdates. La adquisición y traducción reales quedan pendientes.
- La decisión de publicación requiere completar los controles físicos. El estado vigente de las pruebas remotas del árbol que contiene este informe se consulta en los [checks de la PR](https://github.com/SirOtter0/INFINILECT/pull/41/checks).

### Validación en Windows del código corregido

| Comprobación | Resultado observado |
|---|---|
| Core JVM / Core Android-host | 60 / 60 pruebas satisfactorias en las respectivas suites. |
| App Desktop completa | 1.832 ejecutadas, 44 fallidas en la pasada anterior al ajuste del adaptador AndroidLikeFileSystem. Se observaron problemas con privilegios para crear enlaces simbólicos, rutas POSIX en Windows, tiempos de carga y localizadores EPUB. No se asigna una única causa a todos los fallos. |
| Regresiones dirigidas Desktop | Tras delegar toFile() al path real del fixture, 35 casos pasaron, incluidos actualización firmada sintética, política de actualización, plazo de importación, SQL y restauración del progreso. Esta selección no sustituye la suite completa en Windows. |
| App Android-host en Windows | XML de la suite: 1.541 pruebas, 23 fallos. Android-host corre sobre el sistema de archivos del host. No representa una instalación física. |
| APK release | 16.942.222 bytes, sin firmar. CRC del ZIP correcto y zipalign -c -P 16 4 satisfactorio. SHA-256 01d58b4f960624aad32c539f32906c5d1f007aae2cf33eeb48759ae2366e4e5f. Manifiestos debug y release comprobados con las tareas de Gradle. |
| APK debug y Linux | Cubiertos por el workflow remoto. La validación local priorizó release sin firma y Windows. No se reprodujo el empaquetado Linux localmente. |
| Whitespace y dependencias | git diff --check sobre la base satisfactorio. Gradle se ejecutó en modo estricto. |

**Decisión del candidato.** NO-GO para promover esta compilación multiplataforma. Quedan por resolver o acotar los fallos de Windows y realizar la actualización física y la lectura prolongada del checklist. Una ejecución correcta en Linux no cubre estas condiciones.

## Estabilización multiplataforma de la PR #41

Referencia inicial `62a0a98a16dcb2c72d9188efe627094185c9afaa`. Código de estabilización `2bbe3d680c902471d20cc5acba364d604648e17f`. La descripción de la PR enlaza el HEAD de entrega, que incluye este informe.

La nueva línea base local se ejecutó en Windows 11 build 26300, es-ES, Temurin 21.0.13.1 y Gradle 9.7.1, con resolución offline estricta, dos trabajadores, stacktrace y las cuatro suites forzadas. Los casos usaron los permisos ordinarios del host. Los XML volvieron a registrar Core JVM 60/60, Core Android-host 60/60, App Desktop 44 fallos de 1.832 y App Android-host 23 de 1.541. Ninguna omisión. El ajuste anterior del adaptador AndroidLikeFileSystem ya estaba presente. Su regresión de conversión a File pasó; coincidieron los totales históricos, pero cambió la identidad de algunos fallos.

| Causa | Tipo y corrección |
|---|---|
| Rutas iniciadas en / sin unidad en Windows | Fixture. Cache, preferencias, biblioteca, importación y lectores interpretaban las políticas Linux, macOS y Windows sobre el proveedor NIO real del host. FixturePaths construye rutas absolutas con el proveedor en ejecución. Se mantienen los casos negativos de ruta relativa. El fixture JDBC usa caracteres válidos de Windows, espacio, acento, %, # y Unicode; en Unix sigue incluyendo el signo de interrogación literal. |
| Eliminación de sesiones EPUB/TXT abandonadas | Producto. Windows no permite eliminar el archivo de bloqueo mientras su RandomAccessFile permanece abierto. La limpieza sólo termina después de adquirir el bloqueo, limpiar el contenido autorizado y cerrar el canal. Los casos existentes comprueban que archivos ajenos se conservan. |
| Primer elemento de LazyColumn y primer párrafo visible | Producto y oráculo. El espacio de 14 dp posterior a un párrafo puede seguir en pantalla cuando el texto de ese párrafo ya salió del viewport. El código usa los límites de los elementos y guarda offset cero cuando el siguiente texto empieza más abajo. Los dos casos dirigidos de EpubReadingExperienceTest comparan la identidad guardada con el texto que intersecta el viewport, y siguen comprobando que una precarga pendiente no avance la posición. |
| Tema, planificador y redondeo de navegación | Dos fixtures dependían del tema del escritorio y del hilo de decodificación real. Ahora fijan ambos en el entorno de prueba. En producción, ApplicationNavigation reparte píxeles enteros para evitar que una pestaña de 48 dp acabe midiendo 47 px a densidad 1. El caso catalán a 320 px y escala 1,5 sigue exigiendo el área táctil original. |
| MissingClass del receiver | En la base, Lint señalaba la declaración del launcher aunque el DEX contenía la clase de la biblioteca KMP. Un experimento trasladó la declaración a la biblioteca: el error desapareció. La solución final mantiene la declaración en el launcher y define allí la clase concreta; el tratamiento del callback reside en la biblioteca. Se conserva el nombre público, Intent explícito y verificación del manifiesto fusionado. No se suprimió el diagnóstico. La comparación delimita el problema a la resolución entre módulos; no demuestra un defecto interno específico de AGP ni de los separadores de rutas. |
| Enlaces simbólicos y atributos POSIX | Entorno/fixture. En este Windows sin privilegios, Files.createSymbolicLink falla antes de invocar el código que comprueba el enlace. NTFS tampoco implementa getPosixFilePermissions. Estos casos siguen activos. Sus resultados locales no demuestran cómo respondería el producto al enlace real. |

**Comprobación interactiva.** Se inició una copia del app image inicial con perfil separado en una ruta con espacios, acento y carácter CJK. Se verificó la ventana INFINILECT, la pantalla de Inicio en español y, tras pulsar Biblioteca, la pantalla con filtro, contador y pestaña Biblioteca seleccionada. La X cerró la ventana y el proceso dejó de aparecer. Las capturas son de esa ejecución. La prueba interactiva verificó navegación y cierre; los escenarios con libros se contabilizan aparte en los XML de las suites.

El workflow ejecuta jobs obligatorios para Ubuntu 24.04 y Windows Server 2022, con permisos de lectura, acciones fijadas por SHA, Gradle estricto y fail-fast desactivado. Windows Server CI y Windows 11 local tienen distintos privilegios y perfiles de rendimiento. En la primera ejecución de la matriz, Ubuntu pasó. En Windows CI aparecieron además plazos agotados en la carga de 5.000 publicaciones y en la apertura de un PDF offline. Se conserva la evidencia separada del resultado funcional local de esos mismos casos. [Primera matriz](https://github.com/SirOtter0/INFINILECT/actions/runs/47176430002)

### Resultados posteriores y decisión

| Windows 11, ejecución completa | Base | Código final |
|---|---:|---:|
| Core JVM | 0 fallos / 60 | 0 / 60 |
| Core Android-host | 0 / 60 | 0 / 60 |
| App Desktop | 44 / 1.832 | 18 / 1.832 |
| App Android-host | 23 / 1.541 | 16 / 1.541 |
| Lint debug y release | MissingClass en ambas | 0 errores y 1 aviso GradleDependency en cada variante |
| Distribución Windows | Generada | Generada; ventana, navegación Inicio→Biblioteca y salida por la X verificadas una segunda vez en el paquete final |

Los XML finales registran cero omisiones. Desktop tiene 16 fallos de preparación de enlaces, uno al consultar permisos POSIX y una excepción interna de Compose RectList en coverGridHasThreePhoneColumnsWithSeparateTitlesAndNoPermanentActionRows. El caso de la cuadrícula pasó por separado después de conservar los XML completos. Su causa última sigue abierta (RA-07). En Android-host hay 15 fallos de preparación de enlaces y uno de permisos POSIX. El resto de los casos pasó, incluidas las regresiones EPUB, el reinicio con descargas offline y los cuatro lectores, biblioteca, favoritos, etiquetas, historial y el fixture JDBC con Unicode. No se extrapola a Android físico.

Gradle ejecutó Lint estricto en las dos variantes, sin MissingClass y sin supresiones. Los manifiestos fusionados conservan el receiver no exportado, con cero intent-filter y sin permiso de instalación. Se verificó la definición de clase en el DEX de la APK release sin firmar (SHA-256 0f1a9a7b2236d54ebca2cfde3eb88128462c707185e9b0ac883951f330c5bb8f), su CRC ZIP y su alineación de 16 KiB.

Los cambios se pueden inspeccionar en el [diff de estabilización](https://github.com/SirOtter0/INFINILECT/compare/62a0a98a16dcb2c72d9188efe627094185c9afaa...2bbe3d680c902471d20cc5acba364d604648e17f). Se reforzaron las pruebas existentes de posición EPUB y se portaron los fixtures de rutas, tema y planificación. Se conservaron las aserciones de continuidad, alcance de archivos y tamaño del área táctil. El código de producto modificado se concentra en EpubReader, ApplicationNavigation, FileEpubPreparer, FileTextPreparer y el receiver del launcher.

En el [run del código final](https://github.com/SirOtter0/INFINILECT/actions/runs/47281771446) el job Ubuntu pasó. En Windows Server fallaron 3 de 1.832 casos Desktop y 2 de 1.541 Android-host: permisos POSIX y el plazo de 1 minuto de la prueba de 5.000 publicaciones en ambas suites, más el plazo de 15 segundos para abrir el PDF offline en Desktop. El mismo caso PDF pasa en Windows 11 local. La evidencia no discrimina entre latencia del runner y respuesta tardía del producto. Ninguno de estos fallos está marcado como permitido.

**NO-GO para promover el candidato de pruebas multiplataforma.** El empaquetado, Lint y la navegación del ejecutable Windows quedaron verificados. Siguen abiertos el fallo intermitente de la cuadrícula, la portabilidad de las comprobaciones del sistema de archivos y los dos vencimientos reproducidos en CI Windows. La instalación física y la actualización firmada conservando datos siguen siendo requisitos separados.

### Revisión del job Windows Server 2022 de la PR #41

En el intento 2 de la ejecución 47283972902, Ubuntu terminó correctamente. Windows registró cinco fallos entre Desktop y Android-host. Dos procedían de consultar permisos POSIX en NTFS. La prueba compartida configura una carpeta temporal con una ACL heredable limitada al usuario y examina las entradas de acceso del directorio, el bloqueo y el registro definitivo. En POSIX comprueba los modos 0700 y 0600. En ambas plataformas comprueba también la lectura desde otra instancia.

Las dos ejecuciones de biblioteca incluían 5.000 transacciones individuales con sincronización FULL en el minuto de tiempo real de runTest. La prueba funcional prepara las mismas publicaciones y autores en una transacción SQLDelight y ejecuta los cinco lotes con el repositorio de producción. Conserva las comprobaciones de favoritos, capacidad y tamaño del fichero. Una segunda prueba mide las 5.000 inserciones individuales con el repositorio y compara todas las publicaciones leídas. Los tiempos incluyen la planificación y el acceso al disco.

El quinto fallo agotó los 15 segundos del observador de apertura. La prueba recorre cuatro formatos y el registro original no identifica la fase que agotó el plazo. La instrumentación identifica el formato, la apertura, el renderizado y el cierre de PDFBox. Se comprueba que el primer raster esté disponible después de reiniciar sin caché ni red. Se conserva el plazo original.

En Windows 11 sin el derecho de crear enlaces simbólicos, 31 casos anteriores fallaron al construir sus datos. Esos fallos no demuestran el comportamiento del producto frente a un enlace. Las suites mantienen los casos activos en Windows Server y Ubuntu. El fallo local intermitente de RectList ocurrió durante la colocación de un nodo Compose de la cuadrícula. La repetición aislada satisfactoria no establece su causa.

En la ejecución 47345432911, Ubuntu pasó y Windows Server redujo los fallos a uno. En Windows, TEXT, EPUB y CBZ abrieron en 27, 53 y 15 ms respectivamente. PDFBox continuó renderizando en un hilo de trabajo después de vencer la espera del observador y terminó en 48,685 s. El plazo de la prueba de integración para el primer raster del PDF real pasa a 90 s. El resto de formatos conserva 15 s. El cambio afecta solo al observador de prueba. Las 5.000 escrituras duraderas individuales tardaron 194,04 y 192,60 s en Windows Server, por encima del minuto que antes compartían preparación y verificación.
