# Candidato de pruebas INFINILECT 0.1.0

Uso interno para la aceptación de Android físico y Windows. El punto de partida fue 848f806c4dc36028b41ca1d7fb53a7a88da2e0a2. [Verificación previa en Ubuntu y Windows](https://github.com/SirOtter0/INFINILECT/actions/runs/47396628065).

| Identidad | Desarrollo anterior | Candidato |
|---|---|---|
| Android | org.infinilect.app, 0.0.1-SNAPSHOT, código 1 | org.infinilect.app, 0.1.0, código 2 |
| Desktop | proyecto 0.0.1-SNAPSHOT, Windows 0.0.1 | proyecto y Windows 0.1.0 |
| Distribución | compilaciones de desarrollo | copia de pruebas local, APK release sin firmar |

La consulta del repositorio durante la preparación devolvió cero tags remotos y cero Releases públicos. El historial de Android conserva el código 1 desde la incorporación del módulo. La versión real de cada instalación previa debe leerse del dispositivo. El nombre reservado para un futuro tag es v0.1.0.

## Reproducción

Partir del SHA del candidato indicado en la PR #41, con árbol limpio, JDK 21, Android SDK 37 y Build Tools 37.0.0. Registrar el SHA con git rev-parse HEAD. Desde la raíz en Windows:

~~~powershell
.\gradlew.bat --dependency-verification strict :androidApp:assembleRelease :desktopApp:createDistributable
~~~

La APK está en androidApp/build/outputs/apk/release/androidApp-release-unsigned.apk. Mantener el sufijo UNSIGNED en la copia de prueba. Solo la copia firmada y verificada por el custodio será apta para ensayar una instalación. Los hashes identifican los bytes obtenidos en cada compilación. La etiqueta de versión por sí sola no identifica un binario aprobado.

La distribución Windows está en desktopApp/build/compose/binaries/main/app/desktopApp. Archivar el directorio completo, incluido el runtime, y abrir desktopApp.exe desde una copia extraída. El ZIP de estabilización de la versión anterior se conserva aparte. En un host Linux con los mismos requisitos ejecutar ./gradlew --dependency-verification strict :desktopApp:createDistributable y archivar el directorio producido con tar para conservar permisos y enlaces. El job Ubuntu compila ese destino. El flujo actual no conserva un archivo Linux descargable.

## Notas de publicación propuestas

INFINILECT 0.1.0 reúne la biblioteca local, el historial y la lectura de EPUB, PDF, TXT y CBZ. Esta revisión prepara la validación de persistencia, lectura sin conexión y compatibilidad de actualización antes de distribuir la versión.

El primer renderizado de PDF en frío alcanzó 42,87 s en Windows Server durante la auditoría. Falta medirlo en el hardware objetivo. El fallo intermitente RectList de la cuadrícula se debía a que las pruebas dibujaban fuera del hilo de interfaz; está corregido en las pruebas y no afecta a la aplicación de escritorio. En Windows sin permiso para crear enlaces simbólicos, 31 pruebas locales fallan al preparar sus fixtures. Las pruebas de enlaces pasan en los dos sistemas de CI de referencia.

La autorización para publicar requiere aceptación física documentada y decisión posterior del responsable. [Firma y actualización](ANDROID_SIGNING_AND_UPGRADE_TEST.md) · [Aceptación física](PHYSICAL_ACCEPTANCE_CHECKLIST.md)

## Inventario de la compilación local

| Archivo de prueba | SHA-256 |
|---|---|
| INFINILECT-0.1.0-code2-UNSIGNED.apk | db8176df3eb58633707d659b9467a82b6a29f3ae1773b084eecbcb836aa55886 |
| INFINILECT-0.1.0-Windows-TEST.zip | 931b71192aa0745154a372ab6af7a401437e9636e2891099c02f44cfc4bec84f |

El APK empaquetado identifica el paquete y la versión de la tabla anterior, con minSdk 26 y targetSdk 37. Declara INTERNET, ACCESS_NETWORK_STATE y el permiso privado DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION del paquete. El manifiesto desactiva el respaldo y carece de permiso de instalación. Se confirmó ausencia de firma, verificación ZIP de 16 KiB satisfactoria y alineación de los 19 segmentos ELF LOAD inspeccionados. El SHA-256 firmado queda pendiente hasta que el custodio firme y verifique su copia. La ejecución en un dispositivo de páginas de 16 KiB queda pendiente.

Los 232 archivos del ZIP Windows coinciden con el inventario de la distribución; el ejecutable declara FileVersion y ProductVersion 0.1.0. Linux se valida mediante el job Ubuntu. El equipo local carece de entorno Linux para conservar otro paquete. En la entrega local, SHA256SUMS.txt identifica los archivos, Windows-SHA256.txt detalla el contenido del ZIP y elf-16k.csv contiene los resultados por segmento.

El candidato Desktop utiliza el mismo libro blanco y fondo #203440 del icono adaptativo Android. Windows incluye nueve tamaños ICO (16–256 px), Linux un PNG RGBA de 1024 px y macOS un ICNS de hasta 1024 px. La ventana carga el PNG desde los recursos del JAR. En Windows se verificó el libro en el ejecutable, el título de la ventana, el botón de la barra de tareas y un acceso directo que hereda el icono del ejecutable.
