# Registro de aceptación física

Una hoja por combinación de dispositivo, sistema y SHA-256 del artefacto. Registrar fecha, operador, modelo, compilación del sistema, espacio libre, RAM, estado térmico, batería, red, versión previa y nueva, y tamaño y hash de cada documento sintético. Clasificar cada caso como pendiente, aprobado, fallido o bloqueado. Adjuntar evidencia y pasos de repetición. Estado inicial de todos los casos: pendiente.

| Caso realme C55 | Método y evidencia |
|---|---|
| Actualización | Ejecutar primero el protocolo de respaldo y firma. Comparar biblioteca, historial, etiquetas, favoritos, ajustes, descargas y las cuatro posiciones antes y después. |
| Arranque frío y caliente | Registrar cinco aperturas de cada tipo. En frío cerrar el proceso entre intentos; en caliente volver desde Inicio. Medir hasta interfaz utilizable con grabación o trazas. Registrar cada valor, mediana y máximo. |
| Apertura y primera página | EPUB, PDF, TXT y CBZ pequeños y grandes. Medir desde el toque hasta contenido visible. Registrar separado el primer intento y cuatro repeticiones. Verificar contenido y posición. |
| Interacción | Cambiar diez páginas o tramos, desplazar en ambos sentidos, abrir biblioteca y volver. Registrar respuesta, bloqueos y fotogramas lentos con grabación o gfxinfo. |
| Memoria, rotación y cierre | Tomar adb shell dumpsys meminfo org.infinilect.app antes, durante y después. Rotar cinco veces, cerrar y reabrir; verificar posición, liberación y ausencia de crecimiento sostenido. |
| Recuperación | Con datos sintéticos, enviar a segundo plano y simular muerte del proceso con adb shell am kill org.infinilect.app. Confirmar que murió; reabrir. Repetir después de reiniciar el teléfono. |
| Sin conexión y cancelación | En modo avión abrir cada descarga completa, cancelar aperturas y una descarga en curso; reanudar y verificar ausencia de elementos corruptos o historial ficticio. |
| Reposo | Medir batería y actividad durante un intervalo registrado con pantalla apagada. Repetir en condiciones equivalentes sin lectura activa. Anotar duración, temperatura y procesos ajenos. |
| Interfaz y confianza | Probar navegación atrás, rotación, cambio de tamaño de fuente, diálogos y accesibilidad. Registrar los avisos reales de Play Protect, permisos solicitados y si coinciden con el manifiesto. Mantener activas las protecciones. |

## Windows

Usar una cuenta de Windows dedicada, un directorio de extracción nuevo y datos sintéticos. Registrar versión de Windows, CPU, RAM, antivirus, unidad de almacenamiento y versión del ejecutable. Conservar la distribución validada anterior y copiar con la aplicación cerrada los datos del perfil de prueba antes del ensayo.

| Caso | Evidencia esperada |
|---|---|
| Distribución | Verificar SHA-256 del ZIP y el inventario después de extraerlo. Abrir desktopApp.exe con el runtime incluido. |
| Lectura | Importar los cuatro formatos, reabrirlos tras cerrar completamente y comparar posiciones, historial, favoritos, etiquetas y ajustes. |
| PDF grande | Medir primera página en frío y cuatro aperturas calientes, memoria privada, CPU y capacidad de cancelar. Anotar tamaño y páginas. Comparar con el propio equipo. |
| Navegación y RectList | Alternar biblioteca, cuadrícula, detalles y lector. Repetir con desplazamiento lejano y redimensionado. Registrar secuencia exacta, captura y traza ante excepción o contenido mal colocado. |
| Recursos | Medir CPU y memoria del proceso en reposo, durante importación, lectura y tras cerrar. Confirmar salida del proceso y reapertura de documentos. |
| Retirada | Esta entrega es portátil. Cerrar y retirar únicamente la carpeta extraída en la cuenta de prueba; volver a extraer, iniciar y verificar que los datos del perfil siguen presentes. Un futuro instalador requiere su propia prueba. |

Bloquear publicación ante pérdida de datos, firma incompatible, permiso inesperado, instalación automática o fallo de lectura reproducible. Revisar latencias y riesgos residuales con el responsable antes de autorizar un release.
