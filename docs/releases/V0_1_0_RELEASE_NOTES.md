# INFINILECT v0.1.0

First public release. Downloads and checksums are on [GitHub Releases](https://github.com/SirOtter0/INFINILECT/releases/tag/v0.1.0).

INFINILECT is an open-source Android and Desktop reader for books, comics and documents. Bring your own files or discover eligible works through supported catalogs.

## In this release

- Import UTF-8 TXT, compatible EPUB, image-based CBZ and bounded PDF files. Resume reading from the local library or history.
- Organize entries with favorites, tags and reading status. Keep eligible downloads for offline reading.
- Search the supported Internet Archive CC0 subset, Spanish, Catalan and English Wikisource editions, and the optional experimental Gutenberg catalog. Gutenberg entries are metadata-only. Rights and readable formats vary by source.
- Use the interface in English, Spanish or Catalan.

## Reliability and verification

- Local storage checks exercise atomic writes, recovery, platform-specific access controls and offline reopening. Readers enforce separate limits for file size and supported content.
- Automated suites exercise a 5,000-entry library, atomic organization updates and real offline PDF rendering. Performance varies by machine. Windows Server showed a substantially slower cold first-page PDF render than Ubuntu during CI.
- GitHub Actions covers Ubuntu 24.04 and Windows Server 2022, including Android host tests and lint. The portable Windows x64 build was tested by hand on Windows 11: importing and reading the four formats, shortcuts, scrollbars, resizing, closing and reopening. Linux desktop acceptance is pending. macOS remains unvalidated. [Acceptance checklist](PHYSICAL_ACCEPTANCE_CHECKLIST.md)

## Downloads and installation

Android requires Android 8.0 (API 26) or later. Download the signed APK or the Windows portable ZIP from the release and verify its SHA-256 value. On Android, verify the signing certificate too. A debug install may need to stay separate when its signing identity differs. The Ubuntu distribution is built in CI. A downloadable Linux package is pending. [GitHub Releases](https://github.com/SirOtter0/INFINILECT/releases) · [Install and update](../INSTALLATION.md)

## Known issues and limits

- On the tested Android build, a Wikisource work can stay under **Pending verification** on the first search in **Readable**. Submit the same search again or open its details and choose **Check EPUB**. The C55 symptom remains open. The automated timeout fix in PR #39 addressed a separate, reproducible cause. [Issue #40](https://github.com/SirOtter0/INFINILECT/issues/40)
- EPUB and PDF compatibility is bounded. On Desktop, PDFs are processed in a separate process limited to 1 GB of memory and two minutes per page, so a damaged or hostile file fails without closing the application. On Android, processing is in-process. A large file can take longer to render. [EPUB limits](../EPUB_READER.md) · [PDF limits](../PDF_READER.md)
- On Windows, the portable application does not start from a folder whose path has characters outside the system language, such as Chinese characters on a Western European system. Extract it to another folder.

Report bugs with the version, platform and steps to reproduce. Use the private channel for vulnerabilities. [Bug reports](https://github.com/SirOtter0/INFINILECT/issues/new/choose) · [Security reporting](../../SECURITY.md)

## Maintainer checklist before publication

- [ ] Complete physical Android acceptance and verify a restorable backup and signing compatibility before attempting an update over existing data.
- [x] Test the portable build by hand on Windows 11, including the library grid. A 300-page PDF took between 3 and 10 seconds to open on the same laptop.
- [x] Keep the Desktop version in Settings and update checks equal to the packaged one. `ProjectVersionTest` fails when they differ.
- [ ] Capture the ten real screenshots and review rights, framing and privacy. [Screenshot checklist](../screenshots/README.md)
- [ ] Confirm the Linux archive and desktop acceptance before including a Linux download. Record any platform excluded from this release.
- [ ] After authorization, sign the Android APK locally, verify signer identity, signature schemes and alignment, then generate checksums for the exact published bytes.
- [ ] Confirm green CI for the publishing commit, the final notes, actual assets, license notices and source availability. Create the tag and publish only after approval.
