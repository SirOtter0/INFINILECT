# INFINILECT v0.1.1 • Maintenance release draft

**Unpublished.** The current public files are still [v0.1.0](https://github.com/SirOtter0/INFINILECT/releases/tag/v0.1.0). Their bytes and checksums remain unchanged.

## Changes since v0.1.0

- The Windows x64 ZIP includes the rendering library credits, ICU data attribution, font licenses and Java notices alongside a file-to-component inventory and links to the matching sources. Extract the entire folder.
- Desktop now lets the JVM exit normally when the last window closes. This incorporates the shutdown fix from [#49](https://github.com/SirOtter0/INFINILECT/pull/49). The Linux test archive retains the Wayland launcher adjustment.
- Android now includes the font and SLF4J licenses, project license, source revision and release input list in `assets/licenses/`. The existing network, Public Suffix List and Foxlet notices remain in the APK.
- The update checker and catalog requests use 0.1.1. The supported catalogs, reading formats and storage schema stay the same.

## Updating

**Windows x64.** Use Windows 10 or 11 with the current Microsoft Visual C++ v14 x64 Redistributable. See the [installation steps](../INSTALLATION.md#windows). Verify the ZIP hash. Close INFINILECT and confirm that the process has exited. Back up the entire profile and check that it can be restored. Keep the previous directory. Extract to a different directory and run `INFINILECT-0.1.1-windows-x64/desktopApp.exe` under the same account. The executable is unsigned. Keep system protections enabled.

**Android.** A public upgrade requires an officially signed APK for `org.infinilect.app`, version code 3, Android 8 (API 26) or later. The review build is unsigned. Do not install it. Verify the signed file hash and certificate, and test a restorable backup before updating from code 2. Stop on any identity or install error. Preserve the existing installation and its data.

[Installation and recovery](../INSTALLATION.md) · [Android verification](ANDROID_SIGNING_AND_UPGRADE_TEST.md) · [Third-party notices](../../THIRD_PARTY_NOTICES.md)

## Known limits

- Linux remains **NO-GO** for public distribution until physical acceptance. macOS remains unvalidated.
- The older Windows build had trouble starting from paths with characters outside the system code page. Use a short, compatible path. This release makes no claim to fix that issue.
- Android Wikisource results may require a repeat query or an explicit **Check EPUB** action ([#40](https://github.com/SirOtter0/INFINILECT/issues/40)). Large PDFs can be slow on first open. Translation models are separate optional downloads on supported Android devices.
- The [EPUB](../EPUB_READER.md) and [PDF](../PDF_READER.md) limits still apply. Report defects with the platform, exact version and steps, omitting private library data. [Report an issue](https://github.com/SirOtter0/INFINILECT/issues/new/choose) · [Security](../../SECURITY.md)

## Maintainer checks before publication

Keep this document in draft until independent review and maintainer approval. Record each accepted file's source commit, byte size and SHA-256 from the exact final bytes. Attach the [matching source assets](BUILD.md) and check unauthenticated access to each file and its notices. Repeat the [physical checks](PHYSICAL_ACCEPTANCE_CHECKLIST.md) per platform. For Android, local signing requires separate authorization, fresh signature and alignment checks, a new hash and a successful in-place update with retained data. Omit every unapproved platform from the release.
