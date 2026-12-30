# Firma local y ensayo de actualización en realme C55

**Estado de v0.1.1**. Solo se prepara `INFINILECT-0.1.1-code3-UNSIGNED.apk`. El procedimiento se detiene antes de la firma. La firma local y la prueba en el teléfono necesitan autorización expresa del propietario. La referencia de partida es la [APK publicada de v0.1.0](https://github.com/SirOtter0/INFINILECT/releases/tag/v0.1.0), código 2. El [procedimiento anterior](https://github.com/SirOtter0/INFINILECT/blob/a4864ce861a6de46d5bb00fdb0ff6f7fd7e469ce/docs/releases/ANDROID_SIGNING_AND_UPGRADE_TEST.md) se conserva como registro histórico.

Completar este protocolo bajo control del propietario. Usar almacenamiento privado cifrado fuera del checkout para las evidencias del teléfono. Conservar también los documentos originales importados. Una captura permite comparar el estado, pero no restaurar los datos.

## Inspección previa de solo lectura

En PowerShell, seleccionar expresamente el número de serie de adb devices -l y comprobar modelo, usuario Android y paquete. Si hay un perfil de trabajo u otro usuario, identificar la instalación que se va a probar.

~~~powershell
$serial = Read-Host 'Serie del C55'
$bt = Join-Path $env:ANDROID_HOME 'build-tools/37.0.0'
adb -s $serial shell getprop ro.product.model
adb -s $serial shell am get-current-user
adb -s $serial shell dumpsys package org.infinilect.app
adb -s $serial shell pm path org.infinilect.app
~~~

Registrar versionName, versionCode, flags DEBUGGABLE y rutas. Copiar al PC base.apk y, si aparecen, todas las APK split con adb -s $serial pull RUTA_REMOTA RUTA_LOCAL. Guardar cada certificado y SHA-256 de archivo por separado. Repetir para cualquier APK debug histórica conservada. El certificado de una nueva compilación debug no identifica el de una instalación anterior.

~~~powershell
& "$bt/aapt2.exe" dump badging .\base.apk
& "$bt/apksigner.bat" verify --verbose --print-certs .\base.apk
Get-FileHash .\base.apk -Algorithm SHA256
~~~

## Comprobación automática adicional

Cuando exista una copia firmada autorizada, ejecutar desde una copia verificada
`python3 -B tools/check_signed.py ORIGINAL_SIN_FIRMAR.apk COPIA_FIRMADA.apk SHA256_APROBADO_DEL_ORIGINAL`.
El programa utiliza JAVA_HOME y ANDROID_HOME y solo realiza verificaciones.
El original debe ser exactamente el candidato revisado. Se requieren las
mismas entradas y bytes, firma v2 y v3, un solo certificado aprobado,
identidad, versión y alineación válidas. Conservar también las comprobaciones
manuales y la aceptación en el dispositivo.

## Identidad oficial para verificar futuras APK

El certificado de distribución Android tiene como titular CN=INFINILECT, clave RSA de 4096 bits y caducidad el 22 de noviembre de 2076. Su huella SHA-256 (certificado X.509 en DER) es:

~~~text
30:2F:FB:1D:4D:24:8F:07:01:CD:FE:86:65:27:50:64:52:DB:90:C3:DF:13:69:03:48:10:C3:60:45:A9:56:55
~~~

Con Android Build Tools, verificar primero la firma y el certificado del archivo recibido. La herramienta puede mostrar `Signer #1` o `V3.0 Signer:` según la versión. Ante otro formato detener el ensayo y revisar la salida.

~~~powershell
$expected = '302FFB1D4D248F0701CDFE866527506452DB90C3DF1369034810C36045A95655'
$result = & "$bt/apksigner.bat" verify --verbose --print-certs $apk
if ($LASTEXITCODE) { throw 'Firma APK inválida' }
$result
$digests = @($result | ForEach-Object {
    if ($_ -match '^(?:Signer #\d+|V3\.0 Signer:) certificate SHA-256 digest:\s*([0-9a-fA-F:]+)\s*$') {
        $Matches[1].Replace(':','').ToUpperInvariant()
    }
})
if (-not ($result -match '^Number of signers:\s*1\s*$')) { throw 'Se esperaba un solo firmante' }
if (-not ($result -match '^Verified using v2 scheme .*:\s*true\s*$')) { throw 'Falta firma v2' }
if (-not ($result -match '^Verified using v3 scheme .*:\s*true\s*$')) { throw 'Falta firma v3' }
if ($digests.Count -ne 1 -or $digests[0] -ne $expected) { throw 'Firmante inesperado' }
~~~

Asignar $apk al archivo recibido y $bt a las Build Tools. Confirmar v2 y v3 para las APK de esta distribución y revisar paquete y versión antes de instalar. Esta referencia identifica al firmante actual. Cualquier rotación futura exige comprobar el linaje autorizado. El hash SHA-256 de la APK completa se comprueba por separado.

## Comparación previa del candidato

Verificar tamaño y SHA-256 frente a un registro de confianza. La APK de referencia tiene SHA-256 `015d7c7b3ce3be49e0f4d9a2e01afd9db0fc88f4dbd09c01002fbb2d4f71f26e`. Comparar permisos, ABI e identidad de esa APK con el candidato y conservar los resultados. El paquete debe seguir siendo `org.infinilect.app`, con API mínima 26 y objetivo 37, sin `DEBUGGABLE` ni permiso de instalación. El cambio esperado es de `0.1.0` (2) a `0.1.1` (3). La ausencia de firma en el candidato es deliberada y bloquea la instalación.

Desde la revisión exacta y después de [generar y verificar el archivo](../INSTALLATION.md#preparing-the-unsigned-011-review-build), conservar los inventarios de entradas. Una compilación local diferente puede tener otro hash. Antes de probar el teléfono, comparar las entradas del fichero firmado con las de la APK aprobada sin firmar. Solo deben cambiar los datos de firma y el contenedor. Verificar de nuevo el certificado, la versión, los permisos, los avisos, las seis bibliotecas, los segmentos ELF, la alineación ZIP y el hash final. Nunca reutilizar el hash del archivo sin firmar.

## Firma fuera del repositorio

**Detenerse aquí hasta que el propietario autorice la firma local.** No ejecutar este bloque como parte de CI o de la preparación del candidato.

El custodio debe disponer ya de la clave autorizada. Mantener el almacén, las copias de trabajo y el resultado firmado fuera del repositorio. Usar una sesión local interactiva sin transcripción ni registro de secretos. No incluir contraseñas en órdenes, variables ni archivos de configuración. Trabajar con nombres nuevos y preservar el original.

~~~powershell
$unsigned = '.\INFINILECT-0.1.1-code3-UNSIGNED.apk'
$aligned = '.\INFINILECT-0.1.1-code3-aligned.apk'
$signed = '.\INFINILECT-0.1.1-code3-TEST-signed.apk'
if ((Test-Path $aligned) -or (Test-Path $signed)) { throw 'Elegir salidas nuevas' }
& "$bt/zipalign.exe" -P 16 4 $unsigned $aligned
if ($LASTEXITCODE) { throw 'Falló la alineación' }
& "$bt/apksigner.bat" sign --ks $almacenExterno --ks-key-alias $aliasAutorizado --v2-signing-enabled true --v3-signing-enabled true --out $signed $aligned
if ($LASTEXITCODE) { throw 'Falló la firma' }
& "$bt/apksigner.bat" verify --verbose --print-certs $signed
if ($LASTEXITCODE) { throw 'Firma inválida' }
& "$bt/zipalign.exe" -c -P 16 -v 4 $signed
if ($LASTEXITCODE) { throw 'Alineación inválida' }
& "$bt/aapt2.exe" dump badging $signed
& "$bt/aapt2.exe" dump permissions $signed
Get-FileHash $signed -Algorithm SHA256
~~~

Asignar previamente $almacenExterno y $aliasAutorizado a la ruta privada y al alias existentes. Confirmar v2 y v3 en la salida, paquete org.infinilect.app, código 3, nombre 0.1.1, ausencia de DEBUGGABLE y REQUEST_INSTALL_PACKAGES. Comparar permisos con la inspección de la APK sin firmar. Cualquier modificación posterior exige nueva verificación y hash. La alineación ZIP de bibliotecas sin comprimir y la alineación ELF de cada segmento LOAD son controles distintos. Registrar ambas y ensayar en un sistema de 16 KiB si está disponible.

Debug suele usar una clave del entorno de desarrollo y permite depuración. Release usa la identidad elegida por el custodio. Para conservar datos se requiere el mismo paquete, un código de versión compatible y la misma identidad de firma. Una rotación solo es admisible con linaje autorizado verificable y soporte confirmado para la versión Android del C55, con ensayo previo equivalente. Una huella diferente sin esa evidencia obliga a detenerse. No sustituir el certificado previsto para distribución por una clave debug para forzar la actualización.

## Respaldo y puertas de aceptación

1. Registrar el estado de biblioteca, historial, favoritos, etiquetas, ajustes y descargas. Preparar contenido sintético distinguible con posiciones concretas en EPUB, PDF, TXT y CBZ. Tomar capturas del antes y anotar títulos, localizadores, orden y número de elementos.
2. El manifiesto declara allowBackup=false. Verificar una vía real de recuperación antes de tocar una instalación con datos valiosos. En debug, comprobar que adb shell run-as org.infinilect.app id funciona. Con la aplicación en reposo y cerrada por el operador, una vía posible es extraer su directorio privado mediante run-as y tar, por un canal binario, conservando juntos la base y sus ficheros auxiliares. Ejemplo desde cmd.exe en un directorio cifrado: adb -s SERIE exec-out run-as org.infinilect.app tar -cf - . > c55-datos.tar. Comprobar el código de salida, listar el archivo con tar -tf, calcular SHA-256 y ensayar su restauración con el mismo paquete debug y certificado en un dispositivo desechable. Abrir la copia restaurada y comparar biblioteca, posiciones y descargas, incluidos los documentos externos necesarios. Un listado y un hash por sí solos no validan la restauración.
3. Si run-as no está disponible, exigir una exportación o copia del fabricante cuya restauración se haya probado para esta aplicación. Si falta una copia restaurable, detener la prueba sobre los datos existentes. Un dispositivo dedicado con datos sintéticos permite ensayar el flujo sin arriesgar la instalación principal.
4. Comparar package ID, código instalado, certificado SHA-256, usuario y compatibilidad del sistema con los del candidato firmado. Para validar este salto exigir v0.1.0 oficial ya instalada con código 2, certificado verificado y candidata v0.1.1 firmada con código 3. Si hay duda, detenerse. Una instalación paralela exige otro applicationId y una identidad visual explícita de prueba, en un perfil de prueba identificado. Este candidato conserva el paquete original. Una variante paralela solo sirve para aceptación funcional, no prueba migración.
5. Únicamente tras superar los controles y con aprobación física del propietario, ejecutar adb -s SERIE install -r ARCHIVO_FIRMADO.apk. Registrar la respuesta. Ante cualquier fallo, detenerse sin desinstalar, borrar datos ni forzar una bajada de versión.
6. Repetir inspección de versión y firma, comparar cada dato antes/después, abrir los cuatro formatos, reanudar sus posiciones y probar cancelación, reinicio y modo avión. Documentar desviaciones y guardar la evidencia. Si falla la conservación, suspender la distribución y preservar el estado para diagnóstico.

[Documentación de firma](https://developer.android.com/studio/publish/app-signing) · [apksigner](https://developer.android.com/tools/apksigner) · [Compatibilidad con páginas de 16 KiB](https://developer.android.com/guide/practices/page-sizes)
