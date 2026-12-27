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

The published v0.1.0 APK contains no Skiko library. Its `libc++_shared.so` runtime is covered by the [Foxlet notices](../third-party/foxlet-THIRD_PARTY_NOTICES.txt) under “LLVM libc++ runtime (Android NDK r29)”.

Open the verified APK with Android's package installer and review the prompt. If Android asks for permission to install through the browser or file manager you used, grant it only to that app for this installation and revoke it afterward if it is no longer needed. Keep Play Protect active. If Android blocks the install, check the file, the signing certificate, your Android version and the device's policy.

For an update, use the same package and a higher version code with a compatible signing identity. A prior debug APK may carry a different certificate even with the same package ID. If the certificate differs or Android rejects the update, stop and preserve the existing installation. Avoid uninstalling or clearing data to force an update. Confirm a restorable backup before updating a device with important reading data. INFINILECT disables Android app backups in its manifest. The physical upgrade procedure covers validation when a separate backup route is available. [Upgrade protocol](releases/ANDROID_SIGNING_AND_UPGRADE_TEST.md)

## Windows

In the published v0.1.0 Windows ZIP, `strings` on `skiko-windows-x64.dll` found references to HarfBuzz, ICU 74, libpng 1.6.56, libjpeg-turbo 3.1.0, libwebp, zlib, Expat and Wuffs. This build uses DirectWrite. The scan found no matches for FreeType, DNG SDK or PIEX. String searches cannot establish a complete component inventory or prove absence. The ZIP lacks the [additional notices](../THIRD_PARTY_NOTICES.md#native-rendering) for the identified components. Published artifacts remain unchanged.

Extract the entire portable ZIP into a new folder. Run desktopApp.exe from that folder. Keep its app and runtime directories alongside the executable. If the executable fails from inside the ZIP or after being copied individually, extract the complete archive again. Review Windows warnings and verify the source and hash with protections active.

For an update, close INFINILECT, keep the old distribution and extract the new one separately. Use the same Windows account. The application stores reading data in its user profile. Preserve a verified copy of that data before testing an update. Keep the existing profile if the new version fails to start.

## Linux

There is no published Linux archive for v0.1.0. The [Linux validation report](releases/LINUX_0_1_0.md) covers a local x86_64 glibc candidate with its own runtime. Run the top-level `INFINILECT` script. Starting the native binary directly skips the Wayland sizing fix.

To build the archive on Linux x86_64 with glibc, use a fresh Git checkout of the intended commit. The packager rejects staged and unstaged changes and untracked files unless Git ignores them. Use Git, Python 3.10+, GNU binutils (`objcopy` must be on `PATH` or `jlink --strip-debug` aborts), `sha256sum` and a full Eclipse Temurin 21 JDK with `jlink` and `jpackage`. Set `JAVA_HOME` to that JDK and put its `bin` on `PATH`. The reference build used the official Temurin 21.0.13.1+2 `tar.gz`. Adoptium's `.deb` of the same version yields a different archive checksum because `jrt-fs.jar` carries other timestamps. The wrapper and dependencies require network access on the first build. Keep the same Gradle cache (`GRADLE_USER_HOME`, default `~/.gradle`) for packaging.

Run from the repository root. The packager checks the image against the fresh project JARs, verified dependencies and a second runtime built in a temporary directory. It records the commit and source instructions in `SOURCE`. Compare archive hashes only for the same commit, JDK build and toolchain.

~~~sh
printf '%s  %s\n' 7a9ce74cff467ca1bf60a4fcd9f05185acceda4d0f382434d393e17864262c5d gradle/wrapper/gradle-wrapper.jar | sha256sum --check &&
python3 tools/check_localization.py &&
python3 -B tools/test_package_linux.py &&
./gradlew --dependency-verification strict :core:jvmTest :app:desktopTest :desktopApp:build :desktopApp:createDistributable &&
python3 tools/package_linux.py &&
cd desktopApp/build/distributions
~~~

Running the extracted application requires an executable filesystem, a POSIX shell, GNU `readlink`, X11 or XWayland, fonts, fontconfig, libGL, libstdc++ and the X11 libraries listed in the [validation report](releases/LINUX_0_1_0.md). The user profile and temporary directory must be writable and SQLite must be able to load its extracted native library. Java is bundled.

Compare the checksum with a trusted copy before extracting. A local checksum alone cannot verify the publisher. From the directory containing the archive and checksum, run as your desktop user in a graphical session.

~~~sh
sha256sum --check INFINILECT-0.1.0-linux-x86_64.tar.gz.sha256 &&
dest=$(mktemp -d "$HOME/INFINILECT.XXXXXXXX") &&
tar -xzf INFINILECT-0.1.0-linux-x86_64.tar.gz -C "$dest" &&
"$dest/INFINILECT-0.1.0-linux-x86_64/INFINILECT"
~~~

Keep the whole extracted directory. For an update, close the application, back up the profile and verify the backup, then extract separately under the same account. Keep the previous folder and the same XDG settings. Persistent files live in `$XDG_DATA_HOME/org.infinilect.app` (default `~/.local/share/org.infinilect.app`). Cache and preparation files live in `$XDG_CACHE_HOME/org.infinilect.app` (default `~/.cache/org.infinilect.app`). Use absolute XDG paths. To test without using an existing library, set both variables to separate private directories under a new `mktemp -d` directory before launching.

## First use and common problems

Start by importing a small, known-good file or searching a supported catalog. Local files and complete retained downloads can be read offline. Some catalog results are metadata-only or need a rights and format check before reading. In Wikisource on Android, repeat the query or open the work details and choose **Check EPUB** when a result remains pending. [Issue #40](https://github.com/SirOtter0/INFINILECT/issues/40)

When reporting a problem, include the app version, platform and the action that failed. Share logs after removing personal data and publication contents. [File an issue](https://github.com/SirOtter0/INFINILECT/issues/new/choose)
