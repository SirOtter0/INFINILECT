# Sources

Current retained-download behavior (PR #36): the existing strict explicit-CC0
Internet Archive adapter supports TXT and PDF retained copies, independently of
Library membership. Project Gutenberg supports EPUB copies in v0.2.0 development
([rights, limits and behavior](GUTENBERG.md)). Imports are not duplicated.
PR #39 adds a shared **Wikisource es/en/ca** adapter with general under-demand
search/pagination and a real EPUB acquisition/retained-reading route. Individual
pages have separate content classification, rights evidence and technical EPUB
state. An unknown page is not automatically a complete book or a downloadable
resource. No title/revision allowlist is used. [API, rights, verified samples and
limits](WIKISOURCE.md). The existing capability-based visibility preference stays
off by default; catalog-only providers are hidden without hiding saved books. No
current production source is catalog-only.
The initial acquisition experiments below are historical and do not describe the
new download manager. See [offline acquisition/storage/lifecycle policy](OFFLINE_DOWNLOADS.md).

A source obtains publications and resources; it does not choose how they are read.
The app routes by stable SourceId. Catalog-local IDs are only unique inside that
source. Resource keys are opaque and must be resolved by their owning source.

## Wikisource follow-up: candidate is not permission

The 3 November PR #39 follow-up represents a page's kind, EPUB technical state
and rights state independently. Header-bearing text is not labeled a complete
book; dictionary entries are sections. A candidate EPUB reference can exist with
unknown rights and cannot be acquired until the source independently authorizes
it. An explicit user check uses the existing preparer only for authorized pages;
ordinary search/details never export. See the [ten-page comparison](WIKISOURCE.md)
and [reviewed rights rules](WIKISOURCE_RIGHTS.md). Neither source-wide integrated
reading nor a successful file validation promises that all its pages are readable.
The majority of the mixed audit cohort remains blocked for documented auxiliary
or insufficient-evidence reasons. Other providers and visibility behavior are
unchanged.

## Project Gutenberg

`GutenbergSource` uses the provider's production OPDS 2 service,
`https://www.gutenberg.org/opds/`, opened for general use on 29 December 2026. It
searches, lists, shows covers and details, and transfers the EPUB of one book when
someone reads or downloads it. [Behavior, limits, rights policy and maintenance](GUTENBERG.md),
[ADR 0026](adr/0026-gutenberg-opds2-reading.md).

| Route | Use |
| --- | --- |
| `/opds/` | Start page with the search template and the lists. Kept in memory for one hour |
| `/opds/search`, `/opds/bookshelves`, `/opds/loccs` | One page of up to 25 works, or a list of lists |
| `/opds/publications?id=<number>` | Details of one book |
| `/cache/epub/<number>/pg<number>.rdf` | Official record, the only one with the rights of each book |
| `/cache/epub/<number>/pg<number>-images-3.epub` | The file published by OPDS 2 |
| `/cache/epub/<number>/pg<number>.cover.{medium,small}.jpg` | Cover, only if OPDS 2 publishes it |

Identity is `PublicationId(SourceId("gutenberg"), <ebook number>)`, the same as in the
earlier preview. A book is acquired only if its record states `Public domain in the
USA.`, which says nothing about other countries. Addresses are built from validated
parts, redirects are not followed and there are no retries, mirrors, XML feed or
plain text addresses made by hand.

## OAPEN alternate access and first acquisition source

Historical REST requests returned HTTP403. Official OAI-PMH GetRecord instead
returned metadata with a direct PDF link; its HEAD was blocked, and the opt-in
alternate Ktor diagnostic timed out once. REST blocked does not mean OAPEN
unusable. No OapenSource or challenge bypass. See [OAPEN](OAPEN.md).

InternetArchiveSource is the second concrete PublicationSource and first actual
resource-acquisition experiment. It uses official advanced search/item JSON APIs
and documented individual download permalinks, supporting only public CC0 text
items with validated TEXT/PDF files. It was the first source with reading on both platforms.
The source-neutral TextReader requires full strict UTF-8 with known size ≤16 MiB;
PDF/EPUB are not opened. Archive's existing opt-in prefix demo still reads at most
512 bytes; its new full-text check uses the same session/controller as the UI.
No arbitrary metadata URL is acquired. Fresh item-scoped delivery locations, permission
refresh, bounded parsing/streaming and deterministic offline tests enforce limits.
See [Archive endpoints/rights/hosts](INTERNET_ARCHIVE.md),
[comparison](ACQUISITION_COMPARISON.md), and
[ADR 0011](adr/0011-verified-source-acquisition.md), and
[ADR 0012](adr/0012-bounded-text-reading.md). The later disk-cache loader bypasses
these null-revision resources; fresh Archive acquisition is unchanged. No downloads. Persistent progress remains independent. See [cache policy](CACHE.md).

## Future declarative definitions

An external definition may describe a source ID, catalog URLs, approved engine
kind and engine-supported mappings/options. A versioned schema and validation
must precede importing external definitions. Trusted engines implement protocol
handling and enforce URL, redirect, size and parsing limits. Definitions must not
contain scripts, bytecode, shell commands, dynamic libraries or unrestricted
expression evaluation. Installing a definition cannot install executable code.

The first adapter can be built in. Do not build a plugin marketplace, universal
scraper or broad engine configuration language for v0.0.1. Authentication and
additional sources should be designed only when a concrete legal source needs them.

## Original EPUB development route (Draft PR #15)

An explicitly labeled development source generates only original project-owned
three-chapter EPUB content: explicitly enabled developer Android/desktop routes. Debug Android alone no longer enables fixtures, and the normal discovery selector hides them. It uses the
same PublicationSource/ResourceLoader boundary and normal saved-ID re-resolution,
without network, imported files or changing production-source policies. It is not
a public catalog or plugin system. Archive EPUB acquisition remains unverified and
disabled. [Exact route and evidence](EPUB_READER.md).

## Unified discovery — PR #29

The current Search/Home presentation reuses these same clients through bounded
application catalog adapters. Optional metadata, exact Archive subject browsing,
local personalization and advertised Gutenberg JPEG thumbnails add no publication
acquisition authority. The earlier
explicit-search-only/no-images UI description is superseded by optional Home
discovery and the strictly bounded thumbnail contract documented in
[DISCOVERY.md](DISCOVERY.md), including the actual capability matrix and privacy limits.
