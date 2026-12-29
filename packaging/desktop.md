# INFINILECT Desktop

Copyright © 2026 SirOtter0 and INFINILECT contributors. Original code is
licensed under GPL-3.0-or-later. See [LICENSE](LICENSE). [SOURCE](SOURCE)
identifies the checkout, build instructions and runtime sources.
[COMPONENTS.tsv](COMPONENTS.tsv) maps the external classpath inputs to the
packaged files. Upstream works retain their respective terms.

## JVM libraries and typefaces

* Kotlin, kotlinx, JetBrains annotations and Runtime API, JSpecify,
  AndroidX, Compose, SQLDelight and Ktor use [Apache-2.0](third-party/Apache-2.0.txt).
  SLF4J uses [MIT](third-party/slf4j-license.txt).
* All upstream JAR notices are retained. The Apache PDFBox, FontBox,
  PDFBox IO and Commons Logging JARs contain their individual META-INF
  license and notice files. See also [PDFBox license](third-party/pdfbox-LICENSE.txt),
  [PDFBox notice](third-party/pdfbox-NOTICE.txt) and
  [Commons Logging notice](third-party/commons-logging-NOTICE.txt).
  These cover the legacy, Adobe, Unicode, TwelveMonkeys and ICC credits.
  PDFBox includes Liberation Sans Regular 2.1.5 under SIL OFL 1.1.
  Its upstream license file also describes material outside this JAR.
* [Ibarra Real Nova](third-party/IbarraRealNova-OFL-1.1.txt) and
  [Sofia Sans Condensed](third-party/SofiaSans-OFL-1.1.txt) use SIL OFL 1.1.
* Xerial SQLite JDBC includes [Apache-2.0](third-party/sqlite-jdbc-Apache-2.0.txt)
  and [Zentus BSD](third-party/sqlite-jdbc-BSD-2-Clause.txt) terms. The
  unmodified multi-platform JAR contains native drivers, including those
  for other systems. [SQLite itself is in the public domain](https://www.sqlite.org/copyright.html).

## Native rendering

Skiko 0.150.1 ([Apache-2.0](third-party/skiko-LICENSE.txt)) supplies
[Skia m150-1f14f1166a](https://github.com/JetBrains/skia/tree/1f14f1166a847cb0e148f981600bf1e3e6ca6e46)
under its [BSD-style license](third-party/skia-license.txt).
The revisions are pinned in [DEPS](https://github.com/JetBrains/skia/blob/1f14f1166a847cb0e148f981600bf1e3e6ca6e46/DEPS).

Skia provides [configuration headers](third-party/skia-config-LICENSE.txt)
for HarfBuzz and Expat, Copyright (c) 2021 Google Inc.

This software is based in part on the work of the Independent JPEG Group.

| Component | Texts |
| --- | --- |
| HarfBuzz 13.1.0 | [Old MIT](third-party/harfbuzz-COPYING.txt) |
| ICU 74.2 | [Unicode and incorporated notices](third-party/icu-LICENSE.txt) |
| libpng 1.6.56 | [PNG reference library](third-party/libpng-LICENSE.txt) |
| libjpeg-turbo 3.1.0 | [License](third-party/libjpeg-turbo-LICENSE.txt), [IJG](third-party/libjpeg-turbo-README.ijg.txt) |
| libwebp 1.4.0 | [BSD and patents](third-party/libwebp-COPYING-PATENTS.txt) |
| Expat 2.7.4 | [MIT](third-party/expat-COPYING.txt) |
| Wuffs 0.3.3+3399.20230408 (BASE, GIF, LZW) | [Apache-2.0](third-party/wuffs-LICENSE.txt) |
| Chromium zlib 1.3.0.1-motley | [zlib](third-party/zlib-LICENSE.txt), [Chromium BSD](third-party/chromium-LICENSE.txt) |

The zlib header credits Copyright (C) 1995-2023 Jean-loup Gailly and
Mark Adler. The upstream LICENSE retains its earlier version label.
Accelerated routines include Copyright 2017, 2018, 2019, 2022 and 2023
The Chromium Authors and Copyright (C) 2017 ARM, Inc. The CRC folding code credits
Copyright (C) 2013 Intel Corporation. All rights reserved.

## Java runtime

This distribution includes a reduced Eclipse Temurin 21.0.13.1+2 runtime.
See the [Temurin notice](third-party/temurin-NOTICE.txt) and the bundled
module notices, including GPLv2, the Classpath Exception where stated,
the Assembly Exception and the licenses for code incorporated into OpenJDK.
These cover the JDK's own versions of font and image libraries separately.
The Public Suffix List in the runtime is available under MPL-2.0. The
java.base/public_suffix.md notice identifies its
[editable source](https://github.com/publicsuffix/list/blob/823beb1425def931c8b0b170a6bc33b424c3f9b0/public_suffix_list.dat).

Portions of this software are copyright © 1996–2026 The FreeType Project
(https://freetype.org). All rights reserved.
This software is based in part on the work of the FreeType Team.
