# Third-party notices

## Release inputs for 0.1.1

The [distribution review](docs/releases/V0_1_1_DISTRIBUTION.md) distinguishes
what is packaged from build tools, host tests, optional downloads and system
services. The [Desktop](packaging/desktop-runtime.tsv) and
[Android](packaging/android-runtime.tsv) tables pin coordinates, filenames,
SHA-256 and terms. [Notice scopes](packaging/notices.tsv) determine which
texts accompany each build. Historical dependency notes follow the current
inventory. They describe the revisions stated in those sections.

* The Windows ZIP and Linux tar contain the common [Desktop index](packaging/desktop.md)
  followed by the matching [Windows](packaging/windows.md) or
  [Linux](packaging/linux.md) section, `COMPONENTS.tsv`, `LICENSE`,
  `SOURCE` and the applicable `third-party/` files. `SOURCE` links the exact
  application and JDK revisions and build instructions. Distribute the
  [matching source assets](docs/releases/BUILD.md) beside the binaries. Keep each runtime's
  `legal/` directory intact.
* Android includes a [separate index](androidApp/src/main/assets/licenses/THIRD_PARTY_NOTICES.md),
  the [transport and data notices](androidApp/src/main/assets/licenses/network-transport-NOTICE.txt),
  both font licenses, SLF4J MIT, Apache-2.0, GPLv3, input inventory and source
  revision in `assets/licenses/`. The original Foxlet notices are inside
  `io/github/yinvoker/foxlet/licenses/`. See the [Foxlet source](third-party/foxlet-SOURCE.txt).
* The JVM libraries include [JetBrains Runtime API](https://github.com/JetBrains/JetBrainsRuntimeApi)
  1.9.0 and [JSpecify](https://github.com/jspecify/jspecify) 1.0.0 on
  Desktop. Their Maven POMs declare [Apache-2.0](third-party/Apache-2.0.txt).
  Keep the original contents of all retained JARs, including individual
  META-INF license and notice files.

The reduced Eclipse Temurin 21.0.13.1+2 runtime includes OpenJDK under GPLv2
with the Classpath Exception where specified, assembly terms and separate
notices for incorporated works. See the [vendor notice](third-party/temurin-NOTICE.txt),
`java.base/LICENSE`, `ADDITIONAL_LICENSE_INFO` and `ASSEMBLY_EXCEPTION`
in `runtime/legal/` on Windows or `lib/runtime/legal/` on Linux.
The full JDK's `release` file identifies
[OpenJDK source](https://github.com/adoptium/jdk21u/tree/8799347eca78943c35c07c3b1842df37f0467f11)
and [build scripts](https://github.com/adoptium/temurin-build/tree/8d9fd6fa96e5066571a13823b07c2934e5958d8b).
The reduced `release` contains its Java version and module list.
The [source archive](https://github.com/adoptium/temurin21-binaries/releases/download/jdk-21.0.13.1%2B2/OpenJDK21U-jdk-sources_21.0.13.1_2.tar.gz)
has SHA-256 `427e3eaec042f61c93258b5a42c86f3ddbad45a2ba95132dd4a3e3c07414bc8c`.

### Native rendering

[Skiko 0.150.1](https://github.com/JetBrains/skiko/tree/3956e988e6e93eaf1ee985d725049443e7845807)
([Apache-2.0](third-party/skiko-LICENSE.txt)) supplies `skiko-windows-x64.dll`
or `libskiko-linux-x64.so`. It includes [Skia m150-1f14f1166a](https://github.com/JetBrains/skia/tree/1f14f1166a847cb0e148f981600bf1e3e6ca6e46)
([license](third-party/skia-license.txt)). The table links texts to pinned
[DEPS](https://github.com/JetBrains/skia/blob/1f14f1166a847cb0e148f981600bf1e3e6ca6e46/DEPS).
See [build.py](https://github.com/JetBrains/skia/blob/1f14f1166a847cb0e148f981600bf1e3e6ca6e46/tools/skia_release/build.py),
[GN defaults](https://github.com/JetBrains/skia/blob/1f14f1166a847cb0e148f981600bf1e3e6ca6e46/gn/skia.gni)
and [compiled targets](https://github.com/JetBrains/skia/blob/1f14f1166a847cb0e148f981600bf1e3e6ca6e46/BUILD.gn).
The JDK's own copies of font, image and Unicode libraries have separate notices.

Portions of this software are copyright © 1996–2026 The FreeType Project (https://freetype.org). All rights reserved.
This software is based in part on the work of the FreeType Team.
Skiko for Linux includes FreeType under the FreeType License (FTL).

This software is based in part on the work of the Independent JPEG Group.

Linux only. This product includes DNG technology under license by Adobe Systems Incorporated.

| Desktop component | Texts in the archive | Upstream files at pinned revisions |
| --- | --- | --- |
| FreeType 2.14.2 (Linux) | [Index](third-party/freetype-LICENSE.txt), [FTL](third-party/freetype-FTL.txt), [hash code](third-party/freetype-fthash.txt), [gzip zlib 1.3.1](third-party/freetype-zlib.txt) | [LICENSE.TXT](https://chromium.googlesource.com/chromium/src/third_party/freetype2.git/+/264b5fbf5b912b39f98d038bf75d39be0a73f21b/LICENSE.TXT), [FTL](https://chromium.googlesource.com/chromium/src/third_party/freetype2.git/+/264b5fbf5b912b39f98d038bf75d39be0a73f21b/docs/FTL.TXT), [fthash.c](https://chromium.googlesource.com/chromium/src/third_party/freetype2.git/+/264b5fbf5b912b39f98d038bf75d39be0a73f21b/src/base/fthash.c), [fthash.h](https://chromium.googlesource.com/chromium/src/third_party/freetype2.git/+/264b5fbf5b912b39f98d038bf75d39be0a73f21b/include/freetype/internal/fthash.h), [gzip/zlib.h](https://chromium.googlesource.com/chromium/src/third_party/freetype2.git/+/264b5fbf5b912b39f98d038bf75d39be0a73f21b/src/gzip/zlib.h) |
| HarfBuzz 13.1.0 | [harfbuzz-COPYING.txt](third-party/harfbuzz-COPYING.txt) | [COPYING](https://chromium.googlesource.com/external/github.com/harfbuzz/harfbuzz.git/+/9cb1fee51069b206effb4736e443b038d230789d/COPYING) |
| ICU 74.2 | [icu-LICENSE.txt](third-party/icu-LICENSE.txt) | [LICENSE](https://chromium.googlesource.com/chromium/deps/icu.git/+/364118a1d9da24bb5b770ac3d762ac144d6da5a4/LICENSE) |
| libpng 1.6.56 | [libpng-LICENSE.txt](third-party/libpng-LICENSE.txt) | [LICENSE](https://skia.googlesource.com/third_party/libpng.git/+/d5515b5b8be3901aac04e5bd8bd5c89f287bcd33/LICENSE) |
| libjpeg-turbo 3.1.0 | [libjpeg-turbo-LICENSE.txt](third-party/libjpeg-turbo-LICENSE.txt), [libjpeg-turbo-README.ijg.txt](third-party/libjpeg-turbo-README.ijg.txt) | [LICENSE.md](https://chromium.googlesource.com/chromium/deps/libjpeg_turbo.git/+/e14cbfaa85529d47f9f55b0f104a579c1061f9ad/LICENSE.md), [README.ijg](https://chromium.googlesource.com/chromium/deps/libjpeg_turbo.git/+/e14cbfaa85529d47f9f55b0f104a579c1061f9ad/README.ijg) |
| libwebp 1.4.0 | [COPYING followed by PATENTS](third-party/libwebp-COPYING-PATENTS.txt) | [COPYING](https://chromium.googlesource.com/webm/libwebp.git/+/845d5476a866141ba35ac133f856fa62f0b7445f/COPYING), [PATENTS](https://chromium.googlesource.com/webm/libwebp.git/+/845d5476a866141ba35ac133f856fa62f0b7445f/PATENTS) |
| Expat 2.7.4 | [expat-COPYING.txt](third-party/expat-COPYING.txt) | [COPYING](https://chromium.googlesource.com/external/github.com/libexpat/libexpat.git/+/6154446fccefbf3ca644894f598969113b0c7bcd/COPYING) |
| Chromium zlib 1.3.0.1-motley | [zlib-LICENSE.txt](third-party/zlib-LICENSE.txt) | [LICENSE](https://chromium.googlesource.com/chromium/src/third_party/zlib/+/646b7f569718921d7d4b5b8e22572ff6c76f2596/LICENSE) |
| Wuffs 0.3.3+3399.20230408 | [wuffs-LICENSE.txt](third-party/wuffs-LICENSE.txt) | [LICENSE](https://skia.googlesource.com/external/github.com/google/wuffs-mirror-release-c.git/+/e3f919ccfe3ef542cfc983a82146070258fb57f8/LICENSE) |
| Adobe DNG SDK 1.4, patched (Linux) | [dng_sdk-LICENSE.txt](third-party/dng_sdk-LICENSE.txt), [dng_sdk-NOTICE.txt](third-party/dng_sdk-NOTICE.txt) | [LICENSE](https://android.googlesource.com/platform/external/dng_sdk.git/+/dbe0a676450d9b8c71bf00688bb306409b779e90/LICENSE), [NOTICE](https://android.googlesource.com/platform/external/dng_sdk.git/+/dbe0a676450d9b8c71bf00688bb306409b779e90/NOTICE) |
| PIEX (Linux) | [piex-LICENSE.txt](third-party/piex-LICENSE.txt) | [LICENSE](https://android.googlesource.com/platform/external/piex.git/+/bb217acdca1cc0c16b704669dd6f91a1b509c406/LICENSE) |
| Chromium optimizations | [BSD](third-party/chromium-LICENSE.txt) | [LICENSE](https://chromium.googlesource.com/chromium/src/+/7636853e2bf04107418813a47acb90c50a6fef34/LICENSE), [SIMD code](https://chromium.googlesource.com/chromium/src/third_party/zlib/+/646b7f569718921d7d4b5b8e22572ff6c76f2596/adler32_simd.c) |
| Skia configuration headers | [BSD](third-party/skia-config-LICENSE.txt) | [HarfBuzz](https://github.com/JetBrains/skia/blob/1f14f1166a847cb0e148f981600bf1e3e6ca6e46/third_party/harfbuzz/LICENSE), [Expat](https://github.com/JetBrains/skia/blob/1f14f1166a847cb0e148f981600bf1e3e6ca6e46/third_party/expat/LICENSE) |
| D3D12 Memory Allocator (Windows) | [AMD MIT](third-party/d3d12ma-LICENSE.txt) | [LICENSE](https://github.com/GPUOpen-LibrariesAndSDKs/D3D12MemoryAllocator/blob/169895d529dfce00390a20e69c2f516066fe7a3b/LICENSE.txt) |
| SPIRV-Cross and HLSL (Windows) | [Apache-2.0](third-party/Apache-2.0.txt) | [Arm](https://github.com/KhronosGroup/SPIRV-Cross/blob/b8fcf307f1f347089e3c46eb4451d27f32ebc8d3/spirv_cross.hpp), [Robert Konrad](https://github.com/KhronosGroup/SPIRV-Cross/blob/b8fcf307f1f347089e3c46eb4451d27f32ebc8d3/spirv_hlsl.cpp) |
| Khronos headers (Windows) | [Notices and MIT terms](third-party/khronos-SPIRV.txt) | [Skia SPIR-V](https://github.com/JetBrains/skia/blob/1f14f1166a847cb0e148f981600bf1e3e6ca6e46/src/sksl/spirv.h), [GLSL](https://github.com/JetBrains/skia/blob/1f14f1166a847cb0e148f981600bf1e3e6ca6e46/src/sksl/GLSL.std.450.h), [SPIRV-Cross SPIR-V](https://github.com/KhronosGroup/SPIRV-Cross/blob/b8fcf307f1f347089e3c46eb4451d27f32ebc8d3/spirv.hpp), [GLSL](https://github.com/KhronosGroup/SPIRV-Cross/blob/b8fcf307f1f347089e3c46eb4451d27f32ebc8d3/GLSL.std.450.h) |

The BDF and PCF README files kept from #49 are references. The pin for
the compiled FreeType hash functions uses their own copyright and permission block.
Windows uses DirectWrite. Its separate [ICU data](https://chromium.googlesource.com/chromium/deps/icu.git/+/364118a1d9da24bb5b770ac3d762ac144d6da5a4/common/icudtl.dat)
is embedded in the Linux library. The earlier public Windows archive lacks
the newly assembled native credits. Its published bytes are unchanged.

## Earlier reviews and supporting references

The historical sections below include build and test dependencies. Use the
0.1.1 input tables and platform notices above for current redistribution.

## Android HTTP body cancellation — PR #33

The production Android engine changes from `ktor-client-android:3.6.0` to
`ktor-client-okhttp:3.6.0` to avoid the Android HttpURLConnection/RawSourceChannel
concurrent read/close failure captured on the C55. The former remains **host-test
only** for its regressions. Desktop retains the Java engine; no reader/model
engine or core dependency changes. This is a transport fix, not a new provider.

The resolved Android runtime selects **OkHttp Android 5.5.0** and **Okio JVM
3.18.2**. All three components declare **Apache-2.0**, compatible with this project's
GPL-3.0-or-later; their upstream licenses remain unchanged. Verified primary sources:
[Ktor POM](https://repo.maven.apache.org/maven2/io/ktor/ktor-client-okhttp-jvm/3.6.0/ktor-client-okhttp-jvm-3.6.0.pom),
[OkHttp POM](https://repo.maven.apache.org/maven2/com/squareup/okhttp3/okhttp-android/5.5.0/okhttp-android-5.5.0.pom),
[OkHttp license](https://github.com/square/okhttp/blob/parent-5.5.0/LICENSE.txt),
[Okio POM](https://repo.maven.apache.org/maven2/com/squareup/okio/okio-jvm/3.18.2/okio-jvm-3.18.2.pom),
[Okio license](https://github.com/square/okio/blob/parent-3.18.2/LICENSE.txt).

The separate **Public Suffix List data** in OkHttp's Android asset is **MPL-2.0**,
not Apache-licensed code. Its [upstream NOTICE](https://github.com/square/okhttp/blob/parent-5.5.0/okhttp/src/jvmTest/resources/okhttp3/internal/publicsuffix/NOTICE)
and [editable source](https://github.com/square/okhttp/blob/parent-5.5.0/okhttp/src/jvmTest/resources/okhttp3/internal/publicsuffix/public_suffix_list.dat)
are pinned to the same tag. The packaged binary matches that tag byte for byte,
SHA-256 `c75ab827afd7ffff59a51b14729c25dbfc3b45237eb40ccf02bec7b7d44304a4`.
Recompiling the tagged editable source (9,764 rules/eight exceptions) reproduces
that exact binary hash. Its notice, source information and full MPL-2.0 text are
included in the APK asset.
Data terms remain MPL-2.0 in the GPLv3 larger work; no data is relabeled Apache.

The Android release and debug APKs ship [attributions and full Apache-2.0/MPL-2.0 texts](https://github.com/SirOtter0/INFINILECT/blob/main/androidApp/src/main/assets/licenses/network-transport-NOTICE.txt).
No upstream source code is copied into the implementation. The existing AndroidX
Startup provider gains OkHttp's platform/context initializer from its AAR; no new
runtime permission is needed (INTERNET already existed). See the
[resolved-dependency update](https://github.com/SirOtter0/INFINILECT/blob/main/docs/ANDROID_DEPENDENCIES.md) and
[crash evidence and limitations](https://github.com/SirOtter0/INFINILECT/blob/main/docs/ANDROID_PERFORMANCE.md#pr-33--causa-profunda-readclose-del-stream-android).


## Local EPUB translation — PR #31

The language/model UX follow-up adds Compose Multiplatform
`org.jetbrains.compose.components:components-resources:1.12.1`, Apache-2.0
([source](https://github.com/JetBrains/compose-multiplatform/tree/v1.12.1/components/resources)).
Static English/Spanish/Catalan UI resources are INFINILECT contributions; model
weights remain separately licensed. English↔Catalan joins the verified Mozilla
English↔Spanish pairs under the same cited MPL-2.0 model boundary.

Android adds the pinned Foxlet 0.5.0 SDK (MIT wrapper, MPL-2.0 Bergamot, MIT Marian).
The complete component graph retains its Apache-2.0, BSD, MIT, zlib, Unicode-3.0
and LLVM runtime terms: [complete notices](third-party/foxlet-THIRD_PARTY_NOTICES.txt),
[NOTICE](third-party/foxlet-NOTICE.txt), [MIT](third-party/foxlet-LICENSE.txt),
[corresponding-source offer](third-party/foxlet-SOURCE.txt). Preserve those Java
resources in APKs. The checked SDK corresponds to source commit
`0eff2a15032362115848a496ce1df8ed9fc68650`; the SDK binary is generated, never tracked.

Models are separately [MPL-2.0](third-party/mozilla-translation-models-LICENSE.txt),
confirmed by [Mozilla](https://github.com/mozilla/translations/issues/1434#issuecomment-4734030816).
Only explicitly requested, hash-pinned English↔Spanish and English↔Catalan models are downloaded into
private storage; no weights, book files or ML Kit are bundled. Model licenses are
not inferred from the wrapper license. INFINILECT stays GPL-3.0-or-later; MPL
source/notice obligations are retained. See [architecture and evidence](https://github.com/SirOtter0/INFINILECT/blob/main/docs/EPUB_TRANSLATION.md).


## Bounded local PDF — PR #20

Desktop adds only the direct `org.apache.pdfbox:pdfbox:3.0.8` dependency, Apache-2.0,
compatible with INFINILECT GPL-3.0-or-later; no commercial license is required.
Its required upstream runtime graph includes `pdfbox-io:3.0.8`, `fontbox:3.0.8`
and `commons-logging:1.4.0` (Apache-2.0). No optional JBIG2/JPEG2000 or Bouncy Castle
modules are requested. Actual resolved graph/build evidence is separate from POM declarations.

The license from the released 3.0.8 JAR, [PDFBox license](third-party/pdfbox-LICENSE.txt) includes
Liberation Sans Regular 2.1.5 (SIL OFL 1.1), legacy PDFBox/FontBox, Adobe font/metrics/CMap terms and Apache-2.0.
[PDFBox NOTICE](third-party/pdfbox-NOTICE.txt) and
[Commons Logging NOTICE](third-party/commons-logging-NOTICE.txt) are retained.
Source copies normalize trailing whitespace only. Distributable JARs must retain
all their embedded upstream notices. No third-party PDF fixtures are copied.

Android adds no PDF dependency or packaged PDF native binary: framework PdfRenderer
is supplied by the device. Existing Android/JDK/Compose/Skiko notices still apply.
There is no PDFium, MuPDF, KitePDF, Readium PDF or WebView viewer dependency.
[Upstream PDFBox 3.0.8 POM](https://github.com/apache/pdfbox/blob/3.0.8/pdfbox/pom.xml),
[parent versions](https://github.com/apache/pdfbox/blob/3.0.8/parent/pom.xml),
[Commons Logging 1.4.0](https://github.com/apache/commons-logging/tree/rel/commons-logging-1.4.0).


## Desktop runtime verification — PR #12, 2026-10-04

The existing Compose `createDistributable` task builds a local Desktop app image
with a reduced JDK 21 runtime. It now explicitly includes `java.net.http` (Ktor
Java engine) and `java.sql` (SQLite JDBC); these are existing JDK components, not
new Maven dependencies. OpenJDK's GPLv2/Classpath Exception and bundled `legal/`
notices still apply. No dependency version or upstream license changes.
This verification artifact is not a release or native installer; perform the
artifact-specific notice audit below before distributing a release.

## PR #11 correction — 2026-10-04

Gutenberg now uses shared OPDS2 JSON via already-declared
kotlinx.serialization-json 1.11.0 (Apache-2.0), on both Android and Desktop.
No dependency/version is added or upgraded. The obsolete Gutenberg XML adapters
and host-only kXML2 2.3.0 declaration are removed. Prior Android/XML graph sections
below describe their historical configuration; retained upstream license copies
are unchanged. JDK/Android licenses and all existing runtime dependencies remain
unchanged. No kXML test jar or parser is newly bundled.


Copyright © 2026 SirOtter0 and INFINILECT contributors.
Original INFINILECT code is GPL-3.0-or-later; upstream components retain their licenses.
No publication files are bundled. Debug APKs and local Desktop app images can be
built; no packaged release or native installer is provided.

## Direct dependencies and build tools

Licenses were checked against upstream license files before the foundation build.
The Gutenberg search slice adds Ktor and directly declares coroutines already
required by Compose/Ktor. Gradle 9.7.1's official tagged
[license](https://github.com/gradle/gradle/blob/v9.7.1/LICENSE) remains Apache-2.0.

| Component | Version | Purpose | License / official source |
| --- | --- | --- | --- |
| Kotlin Gradle plugin, standard library and kotlin-test | 2.4.20 | Compiler, pure core/runtime, tests | [Apache-2.0](https://github.com/JetBrains/kotlin/blob/master/license/LICENSE.txt) |
| Kotlin Compose compiler plugin | 2.4.20 | Compile Compose UI | [Apache-2.0](https://github.com/JetBrains/kotlin/blob/master/license/LICENSE.txt) |
| Compose Multiplatform plugin, runtime, foundation, Material and desktop | 1.12.1 | UI and desktop launcher | [Apache-2.0](https://github.com/JetBrains/compose-multiplatform/blob/master/LICENSE.txt) |
| Gradle / wrapper | 9.7.1 | Build tooling, including checked-in wrapper | [Apache-2.0](https://github.com/gradle/gradle/blob/master/LICENSE) |
| Ktor client core and Java engine | 3.6.0 | Desktop HTTP/OPDS transport | [Apache-2.0](https://github.com/ktorio/ktor/blob/3.6.0/LICENSE) |
| kotlinx.coroutines core | 1.11.0 | Search state, cancellation and request serialization | [Apache-2.0](https://github.com/Kotlin/kotlinx.coroutines/blob/1.11.0/LICENSE.txt) |
| kotlinx.coroutines Swing | 1.11.0 | Desktop UI dispatcher for retained reader-session ownership | Same upstream Apache-2.0 license |
| Ktor MockEngine; kotlinx.coroutines test | 3.6.0; 1.11.0 | Deterministic tests only | Same upstream Apache-2.0 licenses |
| kotlinx.serialization JSON (shared JVM/Android) | 1.11.0 | Bounded Archive/Gutenberg JSON metadata; existing serialization-core reused | [Apache-2.0, exact tag](https://github.com/Kotlin/kotlinx.serialization/blob/v1.11.0/LICENSE.txt) |

Apache-2.0 is compatible with GPLv3; retain the upstream license and notices when
redistributing these components. A copy is in [third-party/Apache-2.0.txt](third-party/Apache-2.0.txt).
Gradle's distribution also contains its own license and third-party notices; the
wrapper downloads that distribution rather than including it in this repository.

## Transitive components

Compose also brings UI support libraries and native rendering components; these
are not optional new product features. Versions and artifact metadata are recorded
in [the resolved dependency inventory](https://github.com/SirOtter0/INFINILECT/blob/main/docs/DEPENDENCIES.md).

- JetBrains AndroidX / AndroidX libraries: Apache-2.0; see the resolved Maven POMs
  and [AndroidX license](https://android.googlesource.com/platform/frameworks/support/+/refs/heads/androidx-main/LICENSE.txt).
- kotlinx.coroutines: [Apache-2.0](https://github.com/Kotlin/kotlinx.coroutines/blob/master/LICENSE.txt).
- Ktor's supporting modules and kotlinx-io: Apache-2.0; see [kotlinx-io 0.9.1 license](https://github.com/Kotlin/kotlinx-io/blob/0.9.1/LICENSE).
- SLF4J API 2.0.19 (no logging backend added): [MIT](https://github.com/qos-ch/slf4j/blob/v_2.0.19/LICENSE.txt),
  copied in [third-party/slf4j-license.txt](third-party/slf4j-license.txt). MIT is GPLv3-compatible.
- JetBrains annotations: [Apache-2.0](https://github.com/JetBrains/java-annotations/blob/master/LICENSE.txt).
- Skiko: [Apache-2.0](https://github.com/JetBrains/skiko/blob/master/LICENSE).
  Its native rendering uses Skia ([BSD-style license](https://skia.googlesource.com/skia/+/main/LICENSE))
  and upstream native components. The Skia license is copied in
  [third-party/skia-license.txt](third-party/skia-license.txt). Preserve the native artifact's included notices
  and audit the native bundle before distributing installers for each OS.
- kotlin-test's JVM test integration uses JUnit 4
  ([EPL-1.0](https://github.com/junit-team/junit4/blob/main/LICENSE-junit.txt)) and
  Hamcrest ([BSD-3-Clause](https://github.com/hamcrest/JavaHamcrest/blob/master/LICENSE)).
  They are test-only, not app runtime dependencies. EPL-1.0 is not GPLv3-compatible
  for a combined distributed program; do not bundle JUnit or test binaries into the
  application. License copies are retained under `third-party/`. Running a separate test harness does not relicense project code.

The historical desktop XML slice used JDK 21's built-in StAX (`java.xml`), not a
Maven library; current Gutenberg parsing uses JSON. OpenJDK uses [GPLv2](https://github.com/openjdk/jdk21u/blob/master/LICENSE)
with the [Classpath Exception](https://github.com/openjdk/jdk21u/blob/master/ADDITIONAL_LICENSE_INFO)
for its library code; this exception permits use by differently licensed applications.
JDK 21 is the external build/Gradle-run prerequisite. The existing Desktop app-image
task bundles a reduced runtime and its module-specific `legal/` directory, which
must be preserved if that runtime is redistributed.

Readium is **not included**. SQLDelight is now used only by the local library/history
metadata store; its licenses and driver notices are recorded below.
Before any packaged release, produce an artifact-specific notice inventory and
include all required upstream license/copyright files, including native components.


## First Android target — 2026-10-03

The original code remains GPL-3.0-or-later. Third-party licenses are unchanged.
The following new direct platform/test/build declarations were checked against
upstream release documentation and published source/POM license declarations:

| Dependency/plugin | Version | License | Module / purpose / official source |
| --- | --- | --- | --- |
| Android Gradle Plugin: application and Android-KMP library plugins | 9.3.1 | Apache-2.0 | androidApp and core/app respectively; build tooling. [Google release](https://developer.android.com/build/releases/agp-9-3-0-release-notes), [published POM](https://dl.google.com/dl/android/maven2/com/android/tools/build/gradle/9.3.1/gradle-9.3.1.pom). |
| Kotlin JVM Gradle plugin | 2.4.20 | Apache-2.0 | desktopApp launcher, same Kotlin toolchain. [Upstream license](https://github.com/JetBrains/kotlin/blob/v2.4.20/license/LICENSE.txt). |
| Ktor Android engine | 3.6.0 | Apache-2.0 | app/androidMain, officially maintained HttpURLConnection transport; no OkHttp dependency. [Tagged source/license](https://github.com/ktorio/ktor/tree/3.6.0/ktor-client/ktor-client-android). |
| AndroidX Activity Compose | 1.13.0 | Apache-2.0 | androidApp, ComponentActivity/setContent/BackHandler. [Official release](https://developer.android.com/jetpack/androidx/releases/activity). |
| AndroidX Compose Foundation | 1.12.1 | Apache-2.0 | androidApp, system/keyboard inset wrapper; same Android Compose version already selected by shared Compose. [Google POM](https://dl.google.com/dl/android/maven2/androidx/compose/foundation/foundation/1.12.1/foundation-1.12.1.pom). |
| AndroidX Startup runtime | 1.2.0 | Apache-2.0 | androidApp, explicit manifest provider dependency (already transitive at 1.1.1); disable EmojiCompat automatic downloadable-font initialization. [Stable release](https://developer.android.com/jetpack/androidx/releases/startup), [POM](https://dl.google.com/dl/android/maven2/androidx/startup/startup-runtime/1.2.0/startup-runtime-1.2.0.pom). |
| kXML2 | 2.3.0 | MIT | app/androidHostTest only, real XML tokenization on the host where Android APIs are stubs; never in the APK. The MIT header is in the [published sources](https://repo.maven.apache.org/maven2/net/sf/kxml/kxml2/2.3.0/kxml2-2.3.0-sources.jar), copied to [kxml2-MIT.txt](third-party/kxml2-MIT.txt). |

AndroidX runtime transitive dependencies (including coroutines-android) keep their
Apache-2.0 licenses. Existing SLF4J stays MIT. AndroidX graphics-path 1.0.1 supplies
a prebuilt native library under Apache-2.0; [official native sources](https://android.googlesource.com/platform/frameworks/support/+/refs/heads/androidx-main/graphics/graphics-path/src/main/cpp/)
carry AOSP notices. Debug packaging retains that upstream library/symbols unchanged.
These runtime licenses are compatible with GPL-3.0-or-later; no analytics/advertising
SDK, charset detector or reader framework is added to app runtime.

Production Android XML parsing uses the OS XmlPull API, not the test kXML jar.
The [current AOSP parser factory](https://android.googlesource.com/platform/libcore/+/refs/heads/main/luni/src/main/java/libcore/util/XmlObjectFactory.java)
identifies the platform KXmlParser. AOSP wrapper code is Apache-2.0; the parser's
[official Android 8 implementation](https://android.googlesource.com/platform/libcore/+/refs/tags/android-8.0.0_r1/xml/src/main/java/org/kxml2/io/KXmlParser.java)
has the MIT attribution to Stefan Haustein. Platform libraries are supplied by
Android, not copied into the APK. Android SDK command-line/build/platform tools
are external prerequisites governed by [SDK terms](https://developer.android.com/studio/terms),
not project libraries or redistributed SDK binaries.

The full [current graph inventory](https://github.com/SirOtter0/INFINILECT/blob/main/docs/ANDROID_DEPENDENCIES.md) distinguishes
runtime, host tests and tooling, including metadata/BOM components. AGP brings
additional separately licensed tooling, including Bouncy Castle (MIT), JDOM's
BSD-style license, JNA's Apache-2.0/LGPL dual option and universalchardet (MPL-1.1).
The latter is **AGP tooling only**, not a reader charset detector. JUnit EPL-1.0
and test kXML are absent from the APK. Do not bundle test/build-tool classes into
product artifacts. Preserve upstream notices if those tools themselves are
redistributed. The future packaged-release/native notice audit remains required;
this task produces only a local debug APK and no release distribution.

## Local library/history SQLDelight — 2026-10-03

SQLDelight Gradle plugin, runtime, JDBC/SQLite driver and Android driver **2.4.0**
are Apache-2.0. [Stable upstream release](https://github.com/sqldelight/sqldelight/releases/tag/2.4.0),
[exact-tag license](https://github.com/sqldelight/sqldelight/blob/2.4.0/LICENSE.txt),
[official multiplatform driver setup](https://sqldelight.github.io/sqldelight/latest/multiplatform_sqlite/).
Existing [Apache license copy](third-party/Apache-2.0.txt) applies. AndroidX SQLite
and SQLite Framework **2.7.1** retain Apache-2.0 (official Google Maven POMs linked
in [DEPENDENCIES](https://github.com/SirOtter0/INFINILECT/blob/main/docs/DEPENDENCIES.md)). Core and ReadingProgress do not use SQLDelight.

Desktop/host-test Xerial SQLite JDBC **3.53.4.0** is Apache-2.0, with inherited
Zentus code under BSD-2-Clause and native SQLite in the public domain. Retain both
upstream [Apache license](third-party/sqlite-jdbc-Apache-2.0.txt) and
[David Crawshaw BSD notice](third-party/sqlite-jdbc-BSD-2-Clause.txt), copied from
the resolved artifact's META-INF/maven/org.xerial/sqlite-jdbc license files (CRLF
line endings normalized to LF, license wording unchanged).
[Official tagged Apache](https://github.com/xerial/sqlite-jdbc/blob/3.53.4.0/LICENSE),
[Zentus](https://github.com/xerial/sqlite-jdbc/blob/3.53.4.0/LICENSE.zentus),
[SQLite public-domain statement](https://www.sqlite.org/copyright.html).
These are GPLv3-compatible upstream licenses/dedication, not relicensed project code.
The JDBC driver/native binaries and host tests are absent from the Android APK;
Android uses its OS SQLite through AndroidX. Redistributors must retain included
native/driver notices. SQL compiler/plugin transitives are build tooling only.
No new permission, telemetry or network behavior is introduced by this database.

## EPUB local media — PR #16

No new library or license. Standard Android BitmapFactory and JDK21 ImageIO decode
bounded original/local PNG/JPEG; the packaged JDK explicitly includes java.desktop
with its existing upstream legal directory. Desktop host image tests reuse existing
Compose Multiplatform 1.12.1 / Skiko/Skia runtime components already used by desktopApp.
Original project geometric artwork is GPL-3.0-or-later, not third-party artwork.

## Interface typeface — Sofia Sans Condensed

`app/src/commonMain/composeResources/font/sofia_sans_condensed_extrabold.ttf` is the
unmodified static ExtraBold font (159,408 bytes, SHA-256
`68688b538caf5a6453d2eeeafd10eac92be9d9a15c6349da778309a92036c2f1`) distributed in the
npm package `@expo-google-fonts/sofia-sans-condensed` 0.4.2,
[upstream project](https://github.com/lettersoup/Sofia-Sans). Copyright 2019 The Sofia
Sans Project Authors. License: SIL Open Font License 1.1, retained in
[third-party/SofiaSans-OFL-1.1.txt](third-party/SofiaSans-OFL-1.1.txt). It sets titles and
the wordmark in Android and Desktop builds; no font is requested over the network and no
library was added.

## Generated cover typeface — Ibarra Real Nova

`app/src/commonMain/composeResources/font/ibarra_real_nova.ttf` is the unmodified
variable font (`IbarraRealNova[wght].ttf`, 114,164 bytes, SHA-256
`c627ab48daf6544099014b4c5c7faa4e3b993ef5ec77709c89dd37efd4107ddd`) from the
[Google Fonts repository](https://github.com/google/fonts/tree/main/ofl/ibarrarealnova),
[upstream project](https://github.com/googlefonts/ibarrareal). Copyright 2007 The Ibarra
Real Nova Project Authors. License: SIL Open Font License 1.1, retained in
[third-party/IbarraRealNova-OFL-1.1.txt](third-party/IbarraRealNova-OFL-1.1.txt) with
line endings and trailing spaces normalized, wording unchanged. It is bundled in Android and Desktop builds; no font is requested over the network and no
library was added.
