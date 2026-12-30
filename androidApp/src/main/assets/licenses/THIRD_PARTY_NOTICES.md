# INFINILECT for Android

Copyright © 2026 SirOtter0 and INFINILECT contributors. INFINILECT is
licensed under GPL-3.0-or-later. See LICENSE. Source and build scripts
are available from https://github.com/SirOtter0/INFINILECT. See SOURCE
for this build. Obtain the matching INFINILECT source archive,
foxlet-translate-0eff2a150323.tar.gz, source-details.zip (including
OkHttp Public Suffix List sources), SOURCES.md and SHA256SUMS-sources.txt
beside the APK. Upstream components retain their own terms.

## Runtime inputs

android-runtime.tsv lists the external release inputs before Android
merges resources and converts bytecode to DEX. A row marked no-classes
has no Java/Kotlin classes. It can still contribute metadata. Versions
and hashes identify the input files, not individual DEX files.

* AndroidX (including Graphics Path), Compose, Kotlin, kotlinx, JetBrains
  annotations, JSpecify, ListenableFuture, SQLDelight and the Ktor, OkHttp
  and Okio code use Apache-2.0. See Apache-2.0.txt and the retained
  META-INF notices. SLF4J uses MIT. See slf4j-license.txt.
* network-transport-NOTICE.txt includes the HTTP stack credits and the
  Mozilla Public Suffix List data notice, corresponding source and MPL-2.0
  terms for assets/PublicSuffixDatabase.list.
* Ibarra Real Nova and Sofia Sans Condensed are distributed under SIL OFL
  1.1. See IbarraRealNova-OFL-1.1.txt and SofiaSans-OFL-1.1.txt.
* Foxlet 0.5.0 is the Android translation engine. See the APK entries
  io/github/yinvoker/foxlet/licenses/NOTICE.txt, THIRD_PARTY_NOTICES.txt
  and SOURCE.txt for the MIT wrapper, Bergamot (MPL-2.0), Marian (MIT),
  other upstream credits and the NDK r29 libc++ runtime with LLVM
  exceptions. Source including MPL-covered modifications is available at
  https://github.com/yinvoke/foxlet-translate/tree/0eff2a15032362115848a496ce1df8ed9fc68650.
  The SDK index is metadata. Translation model weights are separate,
  optional downloads and are not in this APK.
* AndroidX Emoji2 1.4.0 embeds relocated FlatBuffers Java code with
  the 1.12.0 version marker (Copyright 2014 Google Inc. All rights
  reserved) and metadata readers under Apache-2.0.
  https://android.googlesource.com/platform/frameworks/support/+/2d25c5e925564cf1f52fb6d2f88088d2dd5becfe/emoji2/emoji2/build.gradle
* Native AndroidX Graphics Path 1.0.1 is present for arm64-v8a, armeabi-v7a,
  x86 and x86_64. The path code and Filament math headers are under
  Apache-2.0. Copyright 2006, 2013, 2017, 2022 The Android Open Source Project.
  https://android.googlesource.com/platform/frameworks/support/+/8a05a22af450d589ef911d772a001a49dcb05b71/graphics/graphics-path/src/main/cpp/
* Foxlet and its libc++ are arm64-v8a only. Android provides SQLite,
  PdfRenderer, XML parsing and the system graphics stack.
