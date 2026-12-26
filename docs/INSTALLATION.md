# Install INFINILECT

Start at [GitHub Releases](https://github.com/SirOtter0/INFINILECT/releases). Use the assets attached to a published release and the checksum list from that same release. v0.1.0 provides `INFINILECT-0.1.0-android.apk` and `INFINILECT-0.1.0-windows-x64.zip`, with their checksums in `SHA256SUMS.txt`.

| Platform | Requirements and availability |
| --- | --- |
| Android | Android 8.0 (API 26) or later and a CPU architecture included in the APK. The published APK is signed with the official certificate. |
| Windows | The portable build includes its Java runtime and targets Windows x64. It was tested by hand on Windows 11, and packaging passed on Windows Server 2022. The executable is not code-signed, so Windows may show a warning. The oldest Windows desktop version supported has yet to be verified. |
| Linux | Ubuntu 24.04 x64 CI builds a distribution with a bundled runtime. No Linux archive is currently available. A graphical session and a native build for the host architecture are needed to run from source. |
| macOS | Packaging and runtime acceptance are pending. |

## Verify the download

Compare the SHA-256 printed by your system with the checksum listed for the exact asset. Stop if it differs.

~~~powershell
Get-FileHash -Algorithm SHA256 .\downloaded-file
~~~

~~~sh
sha256sum ./downloaded-file
~~~

Before installing Android, also verify the app signature and the official certificate fingerprint using Android SDK Build Tools.

~~~sh
apksigner verify --verbose --print-certs ./INFINILECT-0.1.0-android.apk
~~~

Use the fingerprint and exact verification steps in the signing guide. The APK signature verifies the publisher while the file hash identifies the specific download. [Official fingerprint and signing guide](releases/ANDROID_SIGNING_AND_UPGRADE_TEST.md#identidad-oficial-para-verificar-futuras-apk) · [Android apksigner](https://developer.android.com/tools/apksigner)

## Android

Open the verified APK with Android's package installer and review the prompt. If Android asks for permission to install through the browser or file manager you used, grant it only to that app for this installation and revoke it afterward if it is no longer needed. Keep Play Protect active. If Android blocks the install, check the file, the signing certificate, your Android version and the device's policy.

For an update, use the same package and a higher version code with a compatible signing identity. A prior debug APK may carry a different certificate even with the same package ID. If the certificate differs or Android rejects the update, stop and preserve the existing installation. Avoid uninstalling or clearing data to force an update. Confirm a restorable backup before updating a device with important reading data. INFINILECT disables Android app backups in its manifest. The physical upgrade procedure covers validation when a separate backup route is available. [Upgrade protocol](releases/ANDROID_SIGNING_AND_UPGRADE_TEST.md)

## Windows

Extract the entire portable ZIP into a new folder. Run desktopApp.exe from that folder. Keep its app and runtime directories alongside the executable. If the executable fails from inside the ZIP or after being copied individually, extract the complete archive again. Review Windows warnings and verify the source and hash with protections active.

For an update, close INFINILECT, keep the old distribution and extract the new one separately. Use the same Windows account. The application stores reading data in its user profile. Preserve a verified copy of that data before testing an update. Keep the existing profile if the new version fails to start.

## Linux

If a compatible archive is attached to a future release, extract it using tar so executable bits are preserved, then start the launcher in its bin directory from a graphical session. Confirm its architecture and packaging instructions against the release. Currently developers can use the checked-in wrapper on a Linux host with JDK 21.

~~~sh
./gradlew --dependency-verification strict :desktopApp:createDistributable
./gradlew --dependency-verification strict :desktopApp:run
~~~

For an update, keep the existing profile and use a separate extraction directory. If no compatible archive is listed, use the source build or wait for an artifact.

## First use and common problems

Start by importing a small, known-good file or searching a supported catalog. Local files and complete retained downloads can be read offline. Some catalog results are metadata-only or need a rights and format check before reading. In Wikisource on Android, repeat the query or open the work details and choose **Check EPUB** when a result remains pending. [Issue #40](https://github.com/SirOtter0/INFINILECT/issues/40)

When reporting a problem, include the app version, platform and the action that failed. Share logs after removing personal data and publication contents. [File an issue](https://github.com/SirOtter0/INFINILECT/issues/new/choose)
