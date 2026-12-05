<div align="center">
  <img src="desktopApp/src/main/resources/icons/book.png" width="112" height="112" alt="INFINILECT open-book logo">
  <h1>INFINILECT</h1>
</div>

[English](README.md) · [Español](README.es.md) · [Català](README.ca.md)

INFINILECT is an open-source reader for books, comics and documents on Android and Desktop. Import files you own or search supported catalogs for legally available publications.

**v0.1.0 is a release candidate.** Android requires API 26 (Android 8.0) or later. A portable Windows x64 build has opened successfully on Windows 11. Ubuntu and Windows Server have passed automated tests and packaging. Physical Android acceptance, the full Windows checklist and Linux desktop acceptance are pending. macOS remains unvalidated.

## Read and organize

- Import UTF-8 TXT, compatible EPUB, image-based CBZ and supported PDF files.
- Keep a local library, history and reading positions. Organize entries with favorites, tags and reading status.
- Download eligible works for offline reading. A library entry alone saves metadata, while an explicit download retains a reading copy.
- Use the interface in English, Spanish or Catalan.

## Content sources

| Source | Available in INFINILECT |
| --- | --- |
| Local files | Import TXT, EPUB, CBZ and PDF within the reader limits. |
| Internet Archive | Search the supported CC0 subset. Open or retain eligible TXT and PDF resources. |
| Wikisource | Search Spanish, Catalan and English editions. EPUB reading and downloads depend on rights and export verification. An Android discovery issue can require retrying. [Issue #40](https://github.com/SirOtter0/INFINILECT/issues/40) |
| Project Gutenberg | Experimental catalog search and metadata-only library entries. Enable catalog-only sources in Settings to see it. |

INFINILECT stores your local library on your device and does not host a publication catalog. Content providers receive the requests needed for online searches and acquisitions. Check the rights applicable to each work and your location before acquiring or redistributing it. [Source policies](docs/SOURCES.md) · [Offline copies](docs/OFFLINE_DOWNLOADS.md)

## Install or build

Check [GitHub Releases](https://github.com/SirOtter0/INFINILECT/releases) for published assets. The [installation guide](docs/INSTALLATION.md) covers what is available, verification and update compatibility. Developers can build from source with JDK 21, the checked-in Gradle wrapper, and Android SDK platform 37 with Build Tools 37.0.0 for Android targets.

## Project

INFINILECT is licensed under GPL-3.0-or-later. [License](LICENSE) · [Third-party notices](THIRD_PARTY_NOTICES.md)

[Architecture](docs/ARCHITECTURE.md) · [Roadmap](ROADMAP.md) · [Issues](https://github.com/SirOtter0/INFINILECT/issues) · [Contributing](CONTRIBUTING.md) · [Security reporting](SECURITY.md) · [Screenshot checklist](docs/screenshots/README.md)
