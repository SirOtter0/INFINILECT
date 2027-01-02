# ADR 0026: Read Project Gutenberg through its production OPDS 2 service

Date: 2027-01-02 · Status: proposed in PR #52 for v0.2.0. Supersedes
[ADR 0018](0018-gutenberg-catalog-acquisition.md) and the remaining parts of
[ADR 0009](0009-gutenberg-search.md).

## Context

INFINILECT had a catalog-only preview against a test server, because the provider
had not offered a production service or an acquisition route for applications. On
29 December 2026 Project Gutenberg opened `https://www.gutenberg.org/opds/` for
general use. Its OPDS 2 documents publish one open access link per work, normally
an EPUB, but nothing about rights. A copyrighted book looks the same as one in the
public domain in the USA. The official RDF record of each book does say it.

## Decision

- **Use only the production service.** One adapter in `app/jvmSharedMain`, shared by
  Android and Desktop, without new dependencies, modules or contracts in `core`. The
  test server, the XML feed and mirrors are not alternatives.
- **Take the EPUB that OPDS publishes.** The address must be the exact one of that
  book. Plain text is not published there, so its address is not guessed.
- **Require the rights statement of each book.** The adapter reads the official
  record when the details are opened, never for a whole list. Only the exact
  statement `Public domain in the USA.` allows the transfer. The statement inside
  the EPUB is compared after every download and opening.
- **Say what is known and what is not.** The interface separates the file, the
  permission to obtain it, the rights in the USA and the law of each country.
- **Extend the shared discovery instead of adding screens.** A source can publish a
  tree of lists (`CatalogSection`), mark works without a readable file and ask for
  a pause while someone types. Search, details, library, downloads and the EPUB
  reader stay the same.
- **Follow the user.** One catalog request at a time, a page per action, memory only
  in the session, no retries or redirects, and a pause for the whole source after
  `429` or `503` with `Retry-After`.

## Alternatives

| Alternative | Reason against it |
| --- | --- |
| Trust the open access relation | It is the same for protected books |
| Read the record of each result | 25 more requests per page |
| Download the complete catalog, which includes rights | Large, needs updates and storage, and does not fit a reader that searches now and then |
| Identify plain text by its usual address | A route not offered to applications |
| Third-party catalogs such as Gutendex | Another operator between the user and the provider, and another copy to trust |
| Read copyrighted works too | Each has its own terms and the application cannot show them before the transfer |

## Consequences

- Gutenberg is enabled by default with the other reading sources. No production
  source is catalog-only any more. The setting that shows those sources stays for
  future ones.
- Opening the details costs two requests the first time and the official record is
  a second document that can fail or change. In that case the book is not acquired.
- Files have no revision, so they never enter the persistent resource cache
  ([ADR 0014](0014-persistent-resource-cache.md)). An explicit download avoids
  transferring them again.
- There is no schema change or migration. Library entries saved with the preview
  keep their identity and can now be opened.
- A change in the wording of the rights statement stops acquisitions until someone
  reviews it. That is the intended failure.

Behavior, limits, rights policy and maintenance are in [GUTENBERG.md](../GUTENBERG.md).
