# INFINILECT v0.1.0

Draft release notes. The public release and tag remain pending physical acceptance.

INFINILECT is an open-source Android and Desktop reader for books, comics and documents. Bring your own files or discover eligible works through supported catalogs.

## In this release

- Import UTF-8 TXT, compatible EPUB, image-based CBZ and bounded PDF files. Resume reading from the local library or history.
- Organize entries with favorites, tags and reading status. Keep eligible downloads for offline reading.
- Search the supported Internet Archive CC0 subset, Spanish, Catalan and English Wikisource editions, and the optional experimental Gutenberg catalog. Gutenberg entries are metadata-only. Rights and readable formats vary by source.
- Use the interface in English, Spanish or Catalan.

## Reliability and verification

- Local storage checks exercise atomic writes, recovery, platform-specific access controls and offline reopening. Readers enforce separate limits for file size and supported content.
- Automated suites exercise a 5,000-entry library, atomic organization updates and real offline PDF rendering. Performance varies by machine. Windows Server showed a substantially slower cold first-page PDF render than Ubuntu during CI.
- GitHub Actions covers Ubuntu 24.04 and Windows Server 2022, including Android host tests and lint. The portable Windows x64 candidate has been launched on Windows 11. The physical Android and Windows acceptance protocols and Linux desktop acceptance are pending. macOS remains unvalidated. [Acceptance checklist](PHYSICAL_ACCEPTANCE_CHECKLIST.md)

## Downloads and installation

Android requires Android 8.0 (API 26) or later. Once a signed Android APK and Windows portable ZIP are attached to a published release, download them from that release and verify the accompanying SHA-256 values. On Android, verify the signing certificate too. A debug install may need to stay separate when its signing identity differs. The Ubuntu distribution is built in CI. A downloadable Linux package is pending. [GitHub Releases](https://github.com/SirOtter0/INFINILECT/releases) · [Install and update](../INSTALLATION.md)

## Known issues and limits

- On the tested Android build, a Wikisource work can stay under **Pending verification** on the first search in **Readable**. Submit the same search again or open its details and choose **Check EPUB**. The C55 symptom remains open. The automated timeout fix in PR #39 addressed a separate, reproducible cause. [Issue #40](https://github.com/SirOtter0/INFINILECT/issues/40)
- EPUB and PDF compatibility is bounded. On Desktop, PDFs are processed in a separate process limited to 1 GB of memory and two minutes per page, so a damaged or hostile file fails without closing the application. On Android, processing is in-process. A large file can take longer to render. [EPUB limits](../EPUB_READER.md) · [PDF limits](../PDF_READER.md)
- On Windows, the portable application does not start from a folder whose path has characters outside the system language, such as Chinese characters on a Western European system. Extract it to another folder.

Report bugs with the version, platform and steps to reproduce. Use the private channel for vulnerabilities. [Bug reports](https://github.com/SirOtter0/INFINILECT/issues/new/choose) · [Security reporting](../../SECURITY.md)

## Maintainer checklist before publication

- [ ] Complete physical Android acceptance and verify a restorable backup and signing compatibility before attempting an update over existing data.
- [ ] Complete Windows acceptance on the portable build and measure cold PDF rendering. Exercise the library grid and record any RectList recurrence.
- [ ] Verify the Desktop version displayed in Settings and used by update checks. The binary packaging reports 0.1.0 while the update code still declares 0.0.1-SNAPSHOT.
- [ ] Capture the ten real screenshots and review rights, framing and privacy. [Screenshot checklist](../screenshots/README.md)
- [ ] Confirm the Linux archive and desktop acceptance before including a Linux download. Record any platform excluded from this release.
- [ ] After authorization, sign the Android APK locally, verify signer identity, signature schemes and alignment, then generate checksums for the exact published bytes.
- [ ] Confirm green CI for the publishing commit, the final notes, actual assets, license notices and source availability. Create the tag and publish only after approval.
