# 0.1.1 distribution review

This is an engineering review of an unpublished maintenance candidate. It
does not certify legal compliance. See the [draft notes](V0_1_1_RELEASE_NOTES.md),
[installation guide](../INSTALLATION.md), [notice index and upstream pins](../../THIRD_PARTY_NOTICES.md)
and [physical acceptance record](PHYSICAL_ACCEPTANCE_CHECKLIST.md).

## Scope and evidence

The comparison starts at [v0.1.0](https://github.com/SirOtter0/INFINILECT/releases/tag/v0.1.0)
and incorporates [#49](https://github.com/SirOtter0/INFINILECT/pull/49).
Verify both old files against the published check list and release digests
before examining them. Neither old asset is replaced.

| Public asset | SHA-256 | Observations |
| --- | --- | --- |
| `INFINILECT-0.1.0-windows-x64.zip` | `7b9702abd382cb63dcaa793dbb0b34a239d733c17f7a99e1544daeb318e52d0c` | 252 files. Included the project license, both application font licenses, Skia license, JAR and runtime notices. Missing native credits included HarfBuzz and ICU. The separate PDFBox copies omitted upstream details. The loose texts also covered test libraries, Android translation and separately downloaded models. |
| `INFINILECT-0.1.0-android.apk` | `015d7c7b3ce3be49e0f4d9a2e01afd9db0fc88f4dbd09c01002fbb2d4f71f26e` | 144 entries. Signed code 2 with the [documented certificate](ANDROID_SIGNING_AND_UPGRADE_TEST.md#identidad-oficial-para-verificar-futuras-apk). Includes HTTP and Foxlet notices. Both application fonts and SLF4J code are present without the corresponding OFL and MIT texts. The APK lacks the project license and an exact source revision. |

A Desktop-only release or a separate erratum would leave those omissions
inside the APK. Prepare `org.infinilect.app` 0.1.1, code **3**, unsigned.
The existing package, API levels, permissions and storage schema stay in
place. The procedure stops before owner-controlled signing and the
[in-place upgrade trial](ANDROID_SIGNING_AND_UPGRADE_TEST.md). Linux is
**NO-GO** pending physical acceptance. See the [earlier findings](LINUX_0_1_0.md).

### Desktop

[desktop-runtime.tsv](../../packaging/desktop-runtime.tsv) lists 72 external
JARs common to both ports and one Skiko native input per port. Each archive
ships those 72 unmodified JARs, three project JARs and the native payload.
The Compose-generated manifest-only stub and its classpath line are omitted.
`COMPONENTS.tsv` maps input hashes to app files, including extracted Skiko
files. The external `.files.sha256` covers **every file**, including the Java
image, launchers, generated texts and inventory. The JDK's `jrt-fs.jar` is
part of the runtime, outside the application classpath.
Existing shared application classes include dormant demonstration sources
and OAPEN probes. Production defaults keep these out of the active catalog
list. Test classes, credentials and development directories have no place
in the portable image.

* The Skiko 0.150.1 [build inputs](https://github.com/JetBrains/skiko/blob/3956e988e6e93eaf1ee985d725049443e7845807/skiko/gradle.properties)
  select JetBrains Skia m150-1f14f1166a. Compare its
  [release flags](https://github.com/JetBrains/skia/blob/1f14f1166a847cb0e148f981600bf1e3e6ca6e46/tools/skia_release/build.py),
  [GN targets](https://github.com/JetBrains/skia/blob/1f14f1166a847cb0e148f981600bf1e3e6ca6e46/BUILD.gn)
  and source pins with binary strings, symbols and extracted data.
  `DEPS` alone includes optional backends, test resources and tools. These
  checks establish evidence for the credited build inputs. Neither symbol
  absence nor a header version proves which functions survived linking.
* [Common texts](../../packaging/desktop.md) cover HarfBuzz, ICU, libpng,
  libjpeg-turbo with the IJG acknowledgment, libwebp, Expat, Wuffs GIF
  decoding, Chromium zlib and associated credits. The ICU data file from
  the Windows input (SHA-256 `9ae98c06cbb0ea43c5cd6b5725310c008c65e46072421a1118cb88e1de9a8b92`)
  matches Chromium's pinned data. The Linux library contains that complete
  byte sequence.
* [Windows](../../packaging/windows.md) uses DirectWrite and includes
  Direct3D, SPIRV-Cross and D3D12 Memory Allocator. Check `SPIRV_Cross_VertexInfo`
  and UTF-16 strings such as `DefaultPools` against the pinned sources.
  [Linux](../../packaging/linux.md) includes Skia's FreeType build, the
  hash functions derived from the BDF driver, FreeType's own gzip module,
  the patched Adobe DNG SDK and PIEX. The BDF and PCF driver README files
  in this repository are references. Check the actual source lists and
  `ft_hash_num_init`, `FT_Gzip_Uncompress`, `dng_` and `piex` symbols.
  Review the Adobe terms separately before a public Linux release.
* PDFBox 3.0.8 includes Liberation Sans Regular 2.1.5. Retain the complete
  JAR licenses and notices, including incorporated material. The separate
  copies follow the actual PDFBox JAR. Xerial 3.53.4.0 retains all 20
  native SQLite 3.53.4 libraries, including other architectures. The
  application fonts are Ibarra Real Nova 2.000 and Sofia Sans Condensed
  ExtraBold 4.101, also shipped on Android.

### Bundled Java

The launcher and reduced image come from Eclipse Temurin 21.0.13.1+2.
`jlink` resolves java.base, java.datatransfer, java.desktop, java.logging,
java.net.http, java.prefs, java.sql, java.transaction.xa, java.xml and
jdk.crypto.ec. Keep the module legal directories, including references
back to java.base. Review [the runtime terms](../../THIRD_PARTY_NOTICES.md#release-inputs-for-011)
independently of the application's GPLv3-or-later license. Java's own
FreeType 2.15.0, HarfBuzz 14.2.0, ICU4J 72.1, libpng 1.6.59, JPEG 6b and
zlib 1.3.2 notices remain applicable to the runtime. Its MPL-2.0
[Public Suffix List source](https://github.com/publicsuffix/list/blob/823beb1425def931c8b0b170a6bc33b424c3f9b0/public_suffix_list.dat)
is identified in `legal/java.base/public_suffix.md`. It differs from Android's list.

Use the [official JDK archives and checksums](https://github.com/adoptium/temurin21-binaries/releases/tag/jdk-21.0.13.1%2B2).
For the Windows JDK ZIP, the published file and release digest agree
(`bbebea1469996b276683c9299c227b294f85c847039c82633218186a4ad4fbf2`).
The vendor SBOM component hash differs. See
[Adoptium's report on pre-signing hashes](https://github.com/adoptium/ci-jenkins-pipelines/issues/1541).
Do not use the SBOM hash as a substitute for the downloaded file's digest.
On Linux, record which vendor package supplied the JDK. The same build
distributed as a tarball and Ubuntu package has different internal dates
in `jrt-fs.jar`. See the [earlier comparison](LINUX_0_1_0.md).

Windows also contains the vendor's C/C++ runtime DLLs. The 45 `api-ms-`
files and `ucrtbase.dll` are version 10.0.26100.1742. `msvcp140.dll`,
`vcruntime140.dll` and `vcruntime140_1.dll` are version 14.40.33810.0.
Before distribution, the maintainer must resolve the applicable terms
for passing these binaries on with the reduced runtime. Binary provenance
alone does not establish that authorization. See
[Temurin's build toolsets](https://github.com/adoptium/temurin-build/wiki/Eclipse-Temurin-Windows-Visual-Studio%2C-Toolset%2C-SDK-and-ReDist-versions),
[Microsoft's list](https://learn.microsoft.com/en-us/visualstudio/releases/2022/redistribution),
[Visual C++](https://learn.microsoft.com/en-us/cpp/windows/redistributing-visual-cpp-files?view=msvc-170)
and [UCRT deployment](https://learn.microsoft.com/en-us/cpp/windows/universal-crt-deployment?view=msvc-170).

After checking the entire Windows image, the packager omits `jvm.lib` and
`jawt.lib`. These are import libraries used when linking native programs.
The DLLs, the editable `fontconfig.properties.src` font mappings, their
compiled `fontconfig.bfc` file and all module legal files are retained.

### Android

[android-runtime.tsv](../../packaging/android-runtime.tsv) identifies 100
distinct release inputs including the locally verified Foxlet AAR. Of
these, 81 supply program classes and 19 contain no program classes. The
latter can include metadata and platform redirects. AARs, JARs and DEX
files have different boundaries. Cross-check raw class names with DEX
definitions separately from compiler-generated classes, resource IDs
and project classes. Name matches cannot prove the historical compiler
inputs or byte identity of transformed code.

* [The APK index](../../androidApp/src/main/assets/licenses/THIRD_PARTY_NOTICES.md)
  covers nested AndroidX and FlatBuffers code, HTTP transport and the
  separate MPL-2.0 Public Suffix List. Its pinned source yields 9,764
  regular rules and eight exceptions in the OkHttp binary.
* Six native libraries come from the release AARs. AndroidX Graphics Path
  1.0.1 supplies four ABIs. Foxlet 0.5.0 and its NDK r29 libc++ runtime
  supply two arm64-v8a files. Keep the SDK's original
  [notices](../../third-party/foxlet-THIRD_PARTY_NOTICES.txt) and
  [source information](../../third-party/foxlet-SOURCE.txt). The SDK's
  demo dependency versions are distinct from the app's resolved Kotlin
  2.4.20 and coroutines 1.11.0. The model index is metadata.
  [Optional model weights](../EPUB_TRANSLATION.md) are downloaded separately.
* Android provides SQLite and PDF rendering. Desktop's Skiko, PDFBox and
  SQLite JDBC are absent. The coroutines `DebugProbesKt.bin` resource
  in the release inputs does not set Android's debuggable flag.

## Reviewing changes

1. Start with a clean checkout and build using the exact
   [verification workflow](../../.github/workflows/verification.yml).
   Keep strict Gradle verification enabled. Review changes in
   `:desktopApp:runtimeClasspath` and `:androidApp:releaseRuntimeClasspath`,
   including file dependencies. Compare with test and build configurations.
   JUnit, Hamcrest, Ktor Mock, the legacy Ktor Android test engine and
   kxml2 tooling do not belong in the delivered lists. The historical
   development SBOM is not a release manifest.
2. Check the origin, terms, source revisions, nested assets and native code of
   any change before editing either runtime TSV. Keep the exact coordinate,
   filename and SHA-256. Review [static APK entries](../../packaging/android-payload.sha256)
   against their upstream inputs. DEX, manifest, compiled resources, profiles,
   VCS data, localizations and generated notices are checked against the
   release build separately. Revisit the intermediate paths on AGP changes.
3. Classify every notice in [notices.tsv](../../packaging/notices.tsv).
   `all`, `desktop` and platform rows control redistribution. `embedded`
   denotes SDK texts already supplied inside the APK. `reference` denotes
   supporting repository files. Verify any upstream whitespace normalization.
   Review the target indexes, hashes, Android generated assets and test
   expectations together. Re-audit both native builds on Skiko or JDK changes.
   Never auto-accept every file in a build directory or Gradle's entire cache.
4. Use the [platform commands](../INSTALLATION.md) and run
   `python3 -B tools/test_distribution.py --artifacts -v` with both local
   release outputs. Run `python3 -B tools/test_profile_upgrade.py PATH_TO_OLD_ZIP`
   after the Desktop tests and packaging. This exercises the old and new
   storage classes in isolated JVMs, including a separate restored backup.
   It does not exercise Android's package manager or a physical desktop.
5. Keep the archive SHA-256 and per-file list with the build record. Recreate
   and verify the archive with the same image, JDK and compression tools.
   A hash from an untrusted download cannot authenticate itself. A compromised
   build that changes both outputs and comparison inputs is outside these checks.
   Recheck the delivered application and runtime source links and arrange
   continued access to corresponding source and build scripts alongside any
   eventual binary download. Record any rebuild or signing as a new artifact.
   Retest it before requesting approval.
