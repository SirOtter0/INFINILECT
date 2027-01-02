# Project Gutenberg

INFINILECT searches and explores the Project Gutenberg catalog, opens its books
and keeps offline copies through the provider's official OPDS 2 service. This is
part of v0.2.0 development. Releases 0.1.x only have the earlier catalog preview,
described in [ADR 0018](adr/0018-gutenberg-catalog-acquisition.md) and replaced by
[ADR 0026](adr/0026-gutenberg-opds2-reading.md).

INFINILECT is not affiliated with Project Gutenberg or endorsed by it. The name is
used only to say where a book comes from. "Project Gutenberg" is a registered
trademark of the Project Gutenberg Literary Archive Foundation.

## What works and what does not

| Function | State |
| --- | --- |
| Search by title, author or keyword, with accents, quotes and non-Latin scripts | Works. The service searches the full text of its catalog records and orders by downloads. It has no separate title or author field. |
| Filter by language | Works in searches, reading lists and final classification lists. The service applies it. Lists of lists ignore it. |
| Explore most popular, recently added, seasonal, reading lists and library classifications | Works. Lists appear with the names the service publishes, in English, except for the four main ones. |
| Next pages | Works on request, 25 works at a time, up to the 100 results per source that Search shows. |
| Title, authors, languages, subjects, description, cover | Works when published. Lists carry neither subjects nor descriptions, so they appear in the details. |
| Show which works can be read | Works. Works with no EPUB, or with one above 32 MiB, are hidden unless **All** is selected. |
| Read and download EPUB | Works for books that the official record declares in the public domain in the USA. |
| Read without a connection, keep the position, delete the copy | Works, with the existing reader and download manager. |
| Plain text | Not available. OPDS 2 does not offer it (see [Formats](#formats)). |
| Books protected by copyright | Not acquired. INFINILECT shows the statement and links to the official page. |
| Genres in **Sources & filters** | Internet Archive only. The reading lists are the equivalent here. |
| Number of books in the catalog | Not shown. Some totals are missing and results stop at 10,000. |

## Official service

| | |
| --- | --- |
| Address | `https://www.gutenberg.org/opds/` |
| Announcement | [General use, pg-opds list, 29 December 2026](https://lists.pglaf.org/archives/list/pg-opds@lists.pglaf.org/message/WJMB44VRC5Z6K3OBUWITTWVLVLLSHFW5/) |
| Conditions | [Terms of use](https://www.gutenberg.org/policy/terms_of_use.html), [robot access](https://www.gutenberg.org/policy/robot_access.html), [license](https://www.gutenberg.org/policy/license.html) |
| Provider source | [gutenbergtools/autocat3](https://github.com/gutenbergtools/autocat3) |

The announcement opens the service for general use and describes a soft launch of a
week or two before any publicity. It asks applications to hold off on big
announcements and says that limits, if they become necessary, will be announced on
the list. [Offline catalogs](https://www.gutenberg.org/ebooks/offline_catalogs.html)
still said on 1 January 2027 that OPDS 2 was available for testing. The
announcement is newer and more specific, so INFINILECT follows it. The old XML
feed (OPDS 0.9) is not used anywhere and is due to close in 2027.

## How the service behaves

The facts below come from 13 GET and 2 HEAD requests to the production catalog on
1 January 2027, and from four books (84, 2000, 2701 and 10643), unless they are
marked **(source)**. Those were read in the provider's public code at commit
`b971f6bd32b0b8b99d901deb9b883932a6bd84fa`, which may differ from what is deployed.
The test server used until now behaves differently in several of these points.

### Structure

| Route | Content |
| --- | --- |
| `/opds/` | Links, a templated search and five groups: navigation, recently added, most popular and two seasonal selections that rotate. The last four have 15 works each. |
| `/opds/search{?query}` | Results. Also the complete lists behind "most popular" and "recently added" through `sort`. |
| `/opds/bookshelves` | 12 categories with their reading lists. `?id=` opens one. |
| `/opds/loccs` | 21 classes of the Library of Congress. `?parent=` goes down a level or, at the end, lists works. |
| `/opds/publications?id=` | One work. |

- Responses are JSON with `application/opds+json`, or
  `application/opds-publication+json` for one work.
- A page has 25 works by default and 100 at most. `next` appears only while there
  are more. The service never goes beyond 10,000 results **(source)**.
- A search without results is not an empty list. It has `numberOfItems` 0 and a
  `navigation` with a link to the start.
- Searches cut the query to 200 characters **(source)**. An empty one redirects to
  the start.
- Navigation pages are not divided. Class Z has 628 entries **(source)**.
- Errors are OPDS JSON with an HTTP status. An unknown number answers 404. Slow
  database queries end in 503 after five seconds **(source)**.
- Start, reading lists and classes may be cached for 24 hours. Searches are
  `no-store`.

### Works

- `identifier` is `https://www.gutenberg.org/ebooks/<number>`. The number is the
  permanent identity of a work.
- `author` can be one object, a list or missing. `language` is a single code even
  when a book has several, and the service writes `en` when it has none
  **(source)**. Eight of the 128 works seen had line breaks in the title.
- Every work has exactly one open access link. 127 of the 128 pointed to an EPUB
  and one to a web page. None offered plain text.
- The published `length` is close to the size of the file but not equal to it:
  440,208 against 440,216 real bytes for book 84. Sizes went from 69 KB to
  84.6 MB and three EPUBs were above 32 MiB.
- Files have no `ETag` and the service publishes no revision that changes with
  them. They are regenerated monthly, according to its documentation.
- Covers are JPEG. The service announces widths of 200 pixels (medium) and 66
  (small), but the file can differ: the medium cover of book 84 is 187 × 288.

### Rights

**OPDS 2 does not say whether a work is protected.** Book 8086, which is
copyrighted, looks the same as book 84, which is in the public domain in the USA:
same relation, same kind of file, no rights field. The difference is in the
official catalog record of each book, `/cache/epub/<n>/pg<n>.rdf`:

| Book | `dcterms:rights` |
| --- | --- |
| 84 | `Public domain in the USA.` |
| 8086 | `Copyrighted. Read the copyright notice inside this book for details.` |

## Rights and availability

INFINILECT keeps four questions apart. An answer to one never answers another.

| Question | What is used | What the application does |
| --- | --- | --- |
| Is there a file it can open? | The EPUB link and its size | Otherwise says so and links to the official page |
| May it be obtained from this service? | The service offers it as open access to applications | Uses only that address |
| What is its copyright status? | The record's `dcterms:rights` and the `dc:rights` inside the EPUB | Requires the exact statement `Public domain in the USA.` |
| Is it free in the user's country? | Nothing in the service answers this | Warns before reading or downloading |

- A missing record, an unknown wording, two different statements or the word
  `Copyrighted` mean that the book is not acquired.
- Project Gutenberg warns that its catalog is sometimes wrong and that the notice
  inside the book decides. The EPUB is checked when it is downloaded and every
  time it is opened, including without a connection. If its own statement differs,
  or it identifies itself as another book, it is not opened.
- **Public domain in the USA is not public domain everywhere.** In the European
  Union protection usually lasts 70 years after the death of the author. In Spain
  it is 80 for authors who died before 7 December 1987. Translators, illustrators
  and editors have rights of their own. INFINILECT does not calculate any of this,
  because the catalog lacks the data to do it reliably, and never describes a book
  as free in general.
- The provider advises people outside the USA to check their own law before
  accessing a book. That responsibility stays with each person, and the details
  say so next to the actions.
- No block, captcha or limit is worked around.

Copyrighted books are distributed with permission of their authors, each under its
own terms. Reading them in the application might be possible in some cases, but it
needs a decision by the maintainer and terms that an application can show before
the download. Until then they stay out.

## Formats

- **EPUB**, from the address `/cache/epub/<n>/pg<n>-images-3.epub` that the service
  publishes. The existing preparer validates structure, sizes, encryption and
  external references, as for any other EPUB. The file is never modified: it keeps
  the Project Gutenberg license and header.
- **Plain text** is not used. The service does not publish it as an acquisition, and
  building its address by hand would be guessing a route that the provider has not
  offered to applications. The reader and the download manager already support TXT
  if that changes.
- **Web pages** are not read in the application.

The 32 MiB limit is the one of the EPUB reader. Larger books are announced as such
before any transfer.

## Requests

Every request follows something the user does. Nothing is requested at startup,
on a timer or in advance, and nothing is retried automatically.

| Action | Requests |
| --- | --- |
| Start the application, open Search, go back in the lists | None |
| First search of a session | The start page and one page of results |
| Another search, a list or the next page | One, and the start page again after an hour |
| Open the details | The work and, if it has a usable file, its official record |
| Read or download | The EPUB |
| A cover that becomes visible | One image |
| Turn on discovery in Home (off by default) | The start page |

| Limit | Value |
| --- | --- |
| Catalog requests at the same time | 1 |
| Covers / files at the same time | 1 / 2 (one being read, one being downloaded) |
| Wait after typing before searching | About 1.5 s, none when Search is pressed |
| Time for a catalog request | 5 s to connect, 15 s in total |
| Time for a file | 10 min in total, 30 s without receiving data |
| Catalog response / record / cover / EPUB | 1 MiB / 512 KiB / 512 KiB / 32 MiB |
| Start page kept in memory | 1 hour |
| Lists and searches kept in memory | 8 pages for 5 minutes, shared by all sources |
| Works kept in memory | 16 for 5 minutes |

- With `429`, or `503` with `Retry-After`, the source sends nothing until the time the
  service asks for has passed: one minute if it gives none, one day at most. The
  message says that the source limits requests.
- Redirects are never followed. Every address is built from validated parts, and
  the ones received are compared with them or discarded.
- The `User-Agent` is `INFINILECT/<version> (+https://github.com/SirOtter0/INFINILECT/issues)`,
  which identifies the application and gives a contact address as the conditions
  require.
- Lists, details, records and covers are kept in memory only. A book being read uses
  a private temporary copy, and only an explicit download keeps a file. Because files
  have no revision, a book opened online is transferred each time. For repeated
  reading, download it.

The provider asks for no more requests than a person with a browser would make and
blocks by IP address those who exceed that. More than about 100 books a day calls
for a mirror. INFINILECT has no bulk download and must not get one for this source.

## Attribution

- Every result, detail and download shows **Project Gutenberg** as its source.
- **Official page** links to `https://www.gutenberg.org/ebooks/<number>`, the kind of link that
  the conditions ask for. Files are never linked.
- The license inside each EPUB is kept, because the file is not altered.
- Redistributing a book, or using the trademark with it, has its own conditions in
  the [Project Gutenberg License](https://www.gutenberg.org/policy/license.html).
  INFINILECT does not redistribute books.

## Errors

| Situation | What the user sees |
| --- | --- |
| No connection, time limit, security problem | The specific cause, with **Retry** |
| Too many requests | That the source limits requests, without new ones until the pause ends |
| A response that is not valid OPDS 2, or beyond the limits | That the response could not be read. Nothing partial is shown |
| A defective work inside a valid list | The rest of the list |
| A work that no longer exists | That there is no file. The library entry and its progress are kept |
| Interrupted, truncated or altered file | An incomplete download that never counts as finished and can be repeated |
| Lack of space | A message before the transfer and, if the real size is larger, before writing |

One failing source does not affect the results of the others. In Android debug
builds the tag `INFINILECTGutenberg` records the stage, HTTP status, duration and
class of error, never the query, the book or the content.

## Known limitations

- The rights filter relies on the provider's statement and on the one in the book.
  Neither is a legal opinion.
- Result lists cannot show the rights of each work, since finding them out would
  need one more request per book. They appear in the details.
- A book with several languages is listed under the first one.
- Returning to a list starts at its top.
- A downloaded copy is not updated when Project Gutenberg corrects the book. Delete
  it and download it again. The position is kept when the text has not moved.
- A change in the format of the service can disable the source until the
  application is updated. The other sources and the downloaded books keep working.

## Maintenance

1. Follow the [pg-opds list](https://lists.pglaf.org/archives/list/pg-opds@lists.pglaf.org/)
   and the conditions before each release. Announced limits prevail over the ones here.
2. The tests use synthetic documents with the structure of the real ones and a
   simulated server. They never contact Project Gutenberg, and there must be no
   load tests against it.
3. Before a release, and only then, run one real check. It makes two requests, or
   six with a work and its file, and prints no text from the book. `lang=` asks for
   one language:

   ```sh
   ./gradlew :app:gutenbergSearchCheck --args="'Pérez Galdós' 84 epub lang=es"
   ```

4. To check EPUB files already on disk, without network:

   ```sh
   ./gradlew :app:gutenbergEpubCheck --args="/path/pg84-images-3.epub"
   ```

5. If the service changes, compare a real response with
   `GutenbergFixtures.kt`, write the failing test first and then adapt
   `GutenbergOpds2Parser.kt` or `GutenbergUrls.kt`. Do not loosen the routes to make
   a test pass.
6. If the wording of `dcterms:rights` changes, books stop being offered. That is
   intended. Review the new wording before accepting it in `gutenbergRights`.

| File | Responsibility |
| --- | --- |
| `GutenbergUrls.kt` | Addresses, lists and page tokens |
| `GutenbergOpds2Parser.kt` | OPDS 2 documents |
| `GutenbergRights.kt` | Official record |
| `GutenbergEpubPolicy.kt` | Statement inside the book |
| `GutenbergSource.kt` | Requests, memory, limits, files and covers |
| `GutenbergDiagnostics.kt` | Errors and pauses |

## Draft introduction for the provider (not sent)

Nobody has contacted Project Gutenberg about this integration. If the maintainer
decides to do it, after the soft launch, this text can be a start:

> INFINILECT is a free reader for books, comics and documents on Android, Windows
> and Linux, licensed under GPL-3.0-or-later. It has no advertising, accounts or
> tracking. Since version [X] it uses your OPDS 2 service to search, explore and
> read EPUB books.
>
> Each request follows an action of the user. Catalog requests go one at a time,
> with one page of results per search. The application sends
> `INFINILECT/<version> (+https://github.com/SirOtter0/INFINILECT/issues)`, respects
> `429` and `Retry-After` and links to the page of each book. It reads the rights
> in the RDF record because OPDS 2 does not include them, and offers only books
> that the record declares in the public domain in the USA.
>
> Two things would help us: a rights field in OPDS 2, and knowing whether reading
> the RDF record of a book when its details are opened is an appropriate use.
