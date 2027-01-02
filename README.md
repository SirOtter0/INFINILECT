<div align="center">
  <img src="desktopApp/src/main/resources/icons/book.png" width="96" height="96" alt="INFINILECT open-book logo">
  <h1>INFINILECT</h1>
  <p>An open-source reader for books, comics and documents on Android and Desktop.</p>
  <p><b>English</b> · <a href="README.es.md">Español</a> · <a href="README.ca.md">Català</a></p>
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/media/home-dark.en.webp">
    <img src="docs/media/home-light.en.webp" width="860" alt="INFINILECT Home on Desktop: a comic to continue at page 11 of 24, followed by covers of recently added books and comics">
  </picture>
</div>

Import files you own or search supported catalogs for legally available publications.

**v0.1.0 is the first public release.** Android requires API 26 (Android 8.0) or later. The portable Windows x64 build has been tested by hand on Windows 11. Ubuntu and Windows Server pass the automated tests and packaging. There is no Linux download yet, and macOS remains unvalidated.

**[v0.1.1 is in preparation](docs/releases/V0_1_1_RELEASE_NOTES.md).** It updates license notices and includes the Desktop shutdown fix. The unsigned Android build and the Linux test archive are for review only. Later changes, such as reading Project Gutenberg books, belong to v0.2.0, which is in development. [Versions](docs/releases/VERSIONING.md)

## Read and organize

<picture>
  <source media="(prefers-reduced-motion: reduce)" srcset="docs/media/tour-still.en.webp">
  <img align="right" src="docs/media/tour.en.webp" width="260" alt="Animation of the phone layout: open a comic from the Library, continue at page 11, turn two pages and choose the reading mode">
</picture>

- Import UTF-8 TXT, compatible EPUB, image-based CBZ and supported PDF files.
- Keep a local library, history and reading positions. Organize entries with favorites, tags and reading status.
- Download eligible works for offline reading. A library entry alone saves metadata, while an explicit download retains a reading copy.
- Use the interface in English, Spanish or Catalan.

### Comics

CBZ from right to left, left to right, vertical or webtoon, with single or double pages.

### Books

EPUB with adjustable text size, line spacing, margins and theme.

### Documents

PDF page by page, and TXT as continuous text.

<br clear="all">
<br>

<p align="center">
  <img src="docs/media/comic.en.webp" width="31%" alt="Comic page in the phone layout with the page slider and reading controls">
  <img src="docs/media/epub.en.webp" width="31%" alt="EPUB chapter in the dark theme with contents, text settings and chapter controls">
  <img src="docs/media/pdf.en.webp" width="31%" alt="First page of an illustrated PDF in the phone layout">
</p>

These images are rendered from the application interface with original artwork and public-domain titles. They are not device captures. [How they are made](docs/media/README.md)

## Content sources

| Source | Available in INFINILECT |
| --- | --- |
| Local files | Import TXT, EPUB, CBZ and PDF within the reader limits. |
| Internet Archive | Search the supported CC0 subset. Open or retain eligible TXT and PDF resources. |
| Wikisource | Search Spanish, Catalan and English editions. EPUB reading and downloads depend on rights and export verification. An Android discovery issue can require retrying. [Issue #40](https://github.com/SirOtter0/INFINILECT/issues/40) |
| Project Gutenberg | In v0.1.0, experimental catalog search and metadata-only library entries. In development for v0.2.0: search, explore, read and download EPUB books in the public domain in the USA. They may still be protected in other countries. [Details](docs/GUTENBERG.md) |

INFINILECT stores your local library on your device and does not host a publication catalog. Content providers receive the requests needed for online searches and acquisitions. Check the rights applicable to each work and your location before acquiring or redistributing it. [Source policies](docs/SOURCES.md) · [Offline copies](docs/OFFLINE_DOWNLOADS.md)

## Install or build

Check [GitHub Releases](https://github.com/SirOtter0/INFINILECT/releases) for published assets. The [installation guide](docs/INSTALLATION.md) covers what is available, verification and update compatibility. Developers can build from source with JDK 21, the checked-in Gradle wrapper, and Android SDK platform 37.0 with Build Tools 36.0.0 and 37.0.0 for Android targets. The portable builds require the specific Temurin JDK listed in the guide.

## Project

INFINILECT is licensed under GPL-3.0-or-later. [License](LICENSE) · [Third-party notices](THIRD_PARTY_NOTICES.md)

[Architecture](docs/ARCHITECTURE.md) · [Roadmap](ROADMAP.md) · [Issues](https://github.com/SirOtter0/INFINILECT/issues) · [Contributing](CONTRIBUTING.md) · [Security reporting](SECURITY.md) · [Screenshot checklist](docs/screenshots/README.md)
