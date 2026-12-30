# Distribution decisions for 0.1.1

Engineering assessment for maintainer review. No legal certification. Keep
[the build record](BUILD.md), the actual packages and the applicable licenses
together. Reopen this review when changing the toolchain or sales channel.

## Windows x64

The complete Temurin ZIP and reduced build image are inputs only. The
[allowlist](../../packaging/windows-runtime.tsv) binds 68 DLL names and hashes
to Temurin 21.0.13.1+2. Verify the complete image against an independent jlink
run first. Retain the 19 Temurin DLLs and obtain the other 49 at runtime
from Windows and Microsoft's separate x64 redistributable. Do not copy
Microsoft binaries from another installation or bundle the installer.

* The launcher imports KERNEL32, SHELL32 and USER32. It loads the JVM through
  the packaged launcher infrastructure. JLI imports VCRUNTIME140. The JVM
  also imports VCRUNTIME140_1. AWT needs both and MSVCP140. API sets under
  api-ms-win-crt-* resolve through the system. The Skiko x64 DLL has no
  direct MSVC v14 import. SQLite JDBC's nested Windows x64 library imports
  KERNEL32 and MSVCRT. The latter is a Windows component distinct from
  MSVCP140. Import tables alone cannot prove dynamic loading or startup.
* [Microsoft on UCRT](https://learn.microsoft.com/en-us/cpp/windows/universal-crt-deployment)
  says Windows 10 and 11 always use the system UCRT. The
  [SDK terms](https://learn.microsoft.com/en-us/legal/windows-sdk/license)
  address downstream terms, copyright and indemnity. The
  [SDK list](https://learn.microsoft.com/en-us/legal/windows-sdk/redist)
  consulted names 41 of the 46 input files under the x64 UCRT directory.
  The list does not explicitly identify these five api-ms-win-core variants
  in that directory, including console-l1-2-0, fibers-l1-1-0, fibers-l1-1-1,
  kernel32-legacy-l1-1-1 and sysinfo-l1-2-0. That comparison alone
  cannot establish authorization for the whole set.
* [Visual Studio REDIST](https://learn.microsoft.com/en-us/visualstudio/releases/2022/redistribution)
  and [the VC++ guidance](https://learn.microsoft.com/en-us/cpp/windows/redistributing-visual-cpp-files)
  condition redistribution on licensing. [Community §4](https://visualstudio.microsoft.com/wp-content/uploads/2026/07/Visual-Studio-2022-Community-License-EN-3-1.docx)
  addresses application distributors and protective downstream terms.
  The [runtime agreement](https://visualstudio.microsoft.com/wp-content/uploads/2026/07/Visual-C-Runtime-2015-2022-License-1-2-1.docx)
  for installation and use restricts onward provision with applications.
  [Adoptium #1547](https://github.com/adoptium/adoptium-support/issues/1547)
  refers to Microsoft's terms. [#1603](https://github.com/adoptium/adoptium-support/issues/1603)
  concerns a comparable Temurin 17 package. At review time the request for
  maintainer confirmation was still pending. Neither establishes a specific
  grant for this distribution.
* The [FSF FAQ](https://www.gnu.org/licenses/gpl-faq.html#WindowsRuntimeAndGPL)
  interprets the system-library exception as excluding delivery of the
  compiled DLLs with the program. Consider [GPLv2 §3](https://www.gnu.org/licenses/old-licenses/gpl-2.0.en.html),
  [GPLv3 §§1, 5, 6, 7](../../LICENSE), the JDK's Classpath Exception where
  stated and its assembly terms independently. Aggregation, JVM linkage and
  the identity of the rights holders matter. This interpretation is material
  to risk. It does not adjudicate this particular combination. No additional
  permission is assumed. The ZIP avoids passing these DLLs on.
* Use the [current Microsoft v14 x64 installer](https://learn.microsoft.com/en-us/cpp/windows/latest-supported-vc-redist).
  The shipped input DLLs are 14.40.33810.0. The vendor Windows SBOM identifies
  Visual Studio 2022 compiler 19.42.34444. Microsoft's deployment guidance
  calls for a runtime at least as recent as the build tools. Require the
  current supported x64 version covering toolset 14.42. An absent dependency
  can prevent loading JLI, JVM or AWT before any application code runs.

### Future MSIX assessment only

Evaluate the Store framework dependency
[Microsoft.VCLibs.140.00.UWPDesktop](https://learn.microsoft.com/en-us/troubleshoot/developer/visualstudio/cpp/libraries/c-runtime-packages-desktop-bridge).
Confirm its supported version, architecture and actual DLL exports for the
selected JDK. Avoid application-local UCRT. Test offline deployment, updates
and repair on clean devices. The install tree is read-only. Plan for Store
updates and review GPL rights, source access, terms and signing separately.
For virtualized apps [AppData behavior](https://learn.microsoft.com/en-us/windows/msix/desktop/desktop-to-uwp-behind-the-scenes)
can separate newly created files from existing ones. Verify SQLite, WAL,
SHM, imports, settings and downloads as one profile across upgrades, rollback
and uninstall in a disposable account. No MSIX or migration is implemented.

## Java, Android and corresponding source

Use [the co-located files](BUILD.md#source-assets). GPLv2 §3 permits equivalent
access to source from the same designated place for download distribution.
GPLv3 §6(d) permits another server subject to conditions including clear
directions and ongoing availability. Use the same release for both. The
[MPL 2.0](https://www.mozilla.org/MPL/2.0/) source and notice obligations
also matter for the two different Public Suffix Lists and Foxlet's modified
engine. Preserve the full build scripts, patches already in the pinned source
trees, notices and SDK sources. Record the availability of all remaining build
inputs. Reassess the scope of corresponding source if linkage or dependencies
change. A repository URL or a one-day CI artifact alone is insufficient.

## Adobe DNG in Linux Skiko

[Skiko 0.150.1](https://github.com/JetBrains/skiko/blob/3956e988e6e93eaf1ee985d725049443e7845807/skiko/gradle.properties)
selects JetBrains Skia m150-1f14f1166a.
[DEPS](https://github.com/JetBrains/skia/blob/1f14f1166a847cb0e148f981600bf1e3e6ca6e46/DEPS)
pins Android's [patched SDK](https://android.googlesource.com/platform/external/dng_sdk/+/dbe0a676450d9b8c71bf00688bb306409b779e90/).
Its [NOTICE](../../third-party/dng_sdk-NOTICE.txt) identifies version 1.4
and Google security changes. The [history](https://android.googlesource.com/platform/external/dng_sdk/+log/dbe0a676450d9b8c71bf00688bb306409b779e90)
also records later maintenance. Skia's [build target](https://github.com/JetBrains/skia/blob/1f14f1166a847cb0e148f981600bf1e3e6ca6e46/third_party/dng_sdk/BUILD.gn)
sets qDNGUseXMP=0. Linux symbols support actual inclusion. No equivalent
evidence was found for this Windows Skiko DLL.

Use Adobe's [license at that revision](https://android.googlesource.com/platform/external/dng_sdk/+/dbe0a676450d9b8c71bf00688bb306409b779e90/LICENSE)
and [verbatim packaged copy](../../third-party/dng_sdk-LICENSE.txt).
[Adobe's current SDK page](https://helpx.adobe.com/camera-raw/digital-negative.html)
offers a later version. The [original Adobe 1.4 archive](https://download.adobe.com/pub/adobe/dng/dng_sdk_1_4.zip)
has SHA-256 `4c850e576ba6acdcb63085c806476bc092adfcc126bb6bbc172ad6e4499331fa`.
Its dng_negative.cpp, dng_read_image.cpp and dng_ifd.cpp carry the same
opening Adobe copyright and license reference as the three corresponding
Android files. Their full contents differ. The agreement text used here is
the one carried in the exact Android source revision. The legacy Adobe EULA
link in Debian now redirects to Adobe's DNG product page.

Sections 1–2 permit modification, distribution and
sublicensing of software for any purpose subject to the terms, and require
preserving notices. Retain the attribution in the Linux index, LICENSE and
NOTICE. Exclude separate documentation, with its narrower terms. Avoid
trademark endorsement (§6). Reassess commercial indemnity (§5) before any
commercial distribution and review California law and jurisdiction (§8).

[Debian's digiKam copyright file](https://metadata.ftp-master.debian.org/changelogs/main/d/digikam/unstable_copyright)
describes the software license as GPL-compatible and expressly distinguishes
documentation. That is relevant packaging precedent. It cannot certify this
binary, its exact revision, or the legal status of this distribution. With
these notices and no separate documentation, the evidence to date supports
retaining this component for review. Physical acceptance remains outstanding.
