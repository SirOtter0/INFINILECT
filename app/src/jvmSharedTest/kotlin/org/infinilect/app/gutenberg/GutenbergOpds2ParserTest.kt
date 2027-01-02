// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 SirOtter0 and INFINILECT contributors.
package org.infinilect.app.gutenberg

import kotlinx.coroutines.CancellationException
import kotlin.test.*
import org.infinilect.app.discovery.*
import org.infinilect.core.*

class GutenbergOpds2ParserTest {
    private val service = "https://www.gutenberg.org/opds/"
    private val id = PublicationId(GUTENBERG_ID, "84")
    private val search = GutenbergFeed.search("books", null)
    private fun page(document: String, feed: GutenbergFeed = search, page: Int = 1) = GutenbergOpds2Parser.feed(bytes(document), feed, page)
    private fun listed(vararg items: String) = page(searchPage(items = items)).entries
    private fun work(document: String) = GutenbergOpds2Parser.work(bytes(document), id)
    private fun rejected(kind: CatalogErrorKind = CatalogErrorKind.INVALID_OPDS, block: () -> Unit) = assertEquals(kind, assertFailsWith<InvalidOpdsException> { block() }.kind)
    private fun section(key: String, title: String, kind: CatalogSectionKind = CatalogSectionKind.PUBLISHED) = CatalogSection(GUTENBERG_ID, key, title, kind)

    // Root
    @Test fun theRootOffersTheListsTheServiceAdvertises() {
        val root = GutenbergOpds2Parser.root(bytes(rootDocument()))
        assertTrue(root.searchable)
        assertEquals(listOf(section("search?sort=downloads&sort_order=desc", "Most Popular", CatalogSectionKind.POPULAR),
            section("search?sort=release_date&sort_order=desc", "Recently Added", CatalogSectionKind.RECENT),
            section("bookshelves", "Browse all Reading Lists", CatalogSectionKind.SHELVES), section("loccs", "Browse Library Classifications", CatalogSectionKind.CLASSES),
            section("bookshelves?id=68", "Seasonal: Science Fiction")), root.sections)
        assertEquals(listOf(id), root.popular.map { it.publication.id })
    }
    @Test fun theRootCanStillBeExploredWithoutASearchThisAdapterUnderstands() {
        assertTrue(GutenbergOpds2Parser.root(bytes(rootDocument(SEARCH_LINK.replace("{?query}", "{?title,query,author}")))).searchable)
        for (link in listOf("", SEARCH_LINK.replace("{?query}", "{?q}"), SEARCH_LINK.replace("{?query}", ""), SEARCH_LINK.replace("www.gutenberg.org", "outside.invalid"),
            SEARCH_LINK.replace("https:", "http:"), SEARCH_LINK.replace("/opds/search", "/opds/find"), SEARCH_LINK.replace("true", "\"true\""), SEARCH_LINK.replace("\"templated\":true", "\"templated\":false"))) {
            val root = GutenbergOpds2Parser.root(bytes(rootDocument(link)))
            assertFalse(root.searchable, link); assertEquals(5, root.sections.size)
        }
    }
    @Test fun unknownListsAreLeftOutOfTheRoot() {
        val root = GutenbergOpds2Parser.root(bytes(rootDocument().replace("bookshelves\"", "collections\"").replace("sort=downloads", "sort=random")))
        assertEquals(listOf("search?sort=release_date&sort_order=desc", "loccs", "bookshelves?id=68"), root.sections.map { it.key })
        assertTrue(root.popular.isEmpty())
    }
    @Test fun aDocumentThatIsNotACatalogIsRejected() {
        for (document in listOf("{}", "{\"metadata\":{\"title\":\"x\"}}", "{\"links\":{}}")) rejected { GutenbergOpds2Parser.root(bytes(document)) }
        for (document in listOf("{}", "{\"metadata\":{},\"links\":[${feedLink("self", searchLink("books"))}]}")) rejected { page(document) }
    }

    // Works
    @Test fun aListedWorkKeepsThePublishedMetadataAndGrantsNothing() {
        val entry = listed(book(metadata = "\"title\":\"Don Quijote\",\"language\":\"es\",\"author\":[{\"name\":\"Cervantes Saavedra, Miguel de\"},{\"name\":\"Autor 二\"}],\"translator\":{\"name\":\"Someone\"}")).single()
        assertEquals(Publication(id, "Don Quijote", PublicationType.BOOK, listOf("Cervantes Saavedra, Miguel de", "Autor 二"), languages = listOf("es"), sourceUrl = "https://www.gutenberg.org/ebooks/84"), entry.publication)
        assertEquals("https://www.gutenberg.org/cache/epub/84/pg84.cover.medium.jpg", entry.thumbnail)
        assertNull(entry.readability); assertNull(entry.description); assertTrue(entry.subjects.isEmpty())
    }
    @Test fun missingOrUnusableMetadataDoesNotHideAWork() {
        val bare = listed(book(metadata = "", images = "")).single()
        assertEquals("Project Gutenberg #84", bare.publication.title)
        assertTrue(bare.publication.authors.isEmpty()); assertTrue(bare.publication.languages.isEmpty()); assertNull(bare.thumbnail)
        val odd = listed(book(metadata = "\"title\":null,\"language\":{},\"author\":[5,{\"name\":\" \"},\"Plain, Name\",{\"name\":{\"en\":\"Localized\"}}],\"subject\":7,\"description\":[]")).single()
        assertEquals("Project Gutenberg #84", odd.publication.title); assertEquals(listOf("Plain, Name"), odd.publication.authors); assertTrue(odd.publication.languages.isEmpty())
    }
    @Test fun publishedLineBreaksBecomeOneLineAndLongTitlesFitTheLibrary() {
        assertEquals("I Love You, California March Song", listed(book(title = "I Love You, California\r\nMarch Song")).single().publication.title)
        PublicationSnapshot.from(listed(book(title = "x".repeat(5000))).single().publication)
    }
    @Test fun rightsAreNeverInferredFromTheFeed() {
        val entry = listed(book(metadata = "\"title\":\"A\",\"description\":\"Public domain in the USA.\",\"rights\":\"Public domain in the USA.\",\"license\":\"CC0\"")).single()
        assertNull(entry.publication.rights); assertTrue(entry.publication.resources.isEmpty())
    }
    @Test fun aDefectiveWorkIsSkippedAndTheRestRemain() {
        val broken = listOf("5", "{}", "{\"metadata\":{\"title\":\"No number\"}}", book("84").replace("ebooks/84", "ebooks/084"), book("84").replace("https://www.gutenberg.org/ebooks/84", "https://outside.invalid/ebooks/84"))
        assertEquals(listOf("11"), listed(*broken.toTypedArray(), book("11")).map { it.publication.id.localId })
        rejected { listed(*broken.toTypedArray()) }
    }
    @Test fun aRepeatedWorkAppearsOnce() = assertEquals(listOf("84", "11"), listed(book(), book("11"), book()).map { it.publication.id.localId })

    // Availability
    @Test fun worksWithoutAnEpubThisReaderCanOpenAreMarked() {
        assertEquals(CatalogReadability.WEB_ONLY, listed(book(acquisition = pageLink("84"))).single().readability)
        assertEquals(CatalogReadability.UNAVAILABLE, listed(book(acquisition = epubLink("84", "46093367"))).single().readability)
        assertNull(listed(book(acquisition = epubLink("84", "${32L * 1024 * 1024}"))).single().readability)
    }
    @Test fun onlyTheOfficialEpubOfTheSameWorkCounts() {
        val epub = epubLink("84")
        assertEquals(CatalogEpubState.ADVERTISED, work(book()).epubState)
        assertEquals(CatalogEpubState.ADVERTISED, work(book(acquisition = pageLink("84") + "," + epub.replace("\"http://opds-spec.org/acquisition/open-access\"", "[\"http://opds-spec.org/acquisition/open-access\"]"))).epubState)
        for (link in listOf(epub.replace("/open-access", "/borrow"), epub.replace("/open-access", ""), epub.replace("https:", "http:"), epub.replace("www.gutenberg.org", "outside.invalid"),
            epub.replace("84/pg84", "11/pg11"), epub.replace(".epub", ".epub?x=1"), epub.replace("-images-3", ""), epub.replace("application/epub+zip", "application/octet-stream"),
            epub.replace("\"application/epub+zip\"", "null"), epub.replace("\"http://opds-spec.org/acquisition/open-access\"", "7"), "5"))
            assertEquals(CatalogEpubState.WEB_ONLY, work(book(acquisition = link)).epubState, link)
    }
    @Test fun theAdvertisedLengthIsOnlyAnEstimate() {
        assertEquals(440208, work(book()).length)
        for (value in listOf(null, "null", "0", "-1", "1.5", "\"440208\"", "true", "{}", "[1]", "9223372036854775808", "1e999")) {
            val work = work(book(acquisition = epubLink("84", value)))
            assertNull(work.length, value); assertEquals(CatalogEpubState.ADVERTISED, work.epubState)
        }
    }
    @Test fun onlyAdvertisedOfficialCoversAreUsed() {
        val medium = "https://www.gutenberg.org/cache/epub/84/pg84.cover.medium.jpg"; val small = medium.replace("medium", "small")
        fun cover(images: String) = listed(book(images = images)).single().thumbnail
        assertEquals(small, cover(",\"images\":[{\"href\":\"$small\",\"type\":\"image/jpeg\"}]"))
        for (image in listOf("$medium?secret=1", "$medium#x", medium.replace("https:", "http:"), medium.replace("www.gutenberg.org", "outside.invalid"), medium.replace("/84/", "/85/"), medium.replace("/84/", "/%38%34/")))
            assertNull(cover(",\"images\":[5,{\"href\":\"$image\",\"type\":\"image/jpeg\"}]"), image)
        assertNull(cover(",\"images\":[{\"href\":\"$medium\",\"type\":\"image/png\"}]"))
    }

    // Lists and pages
    @Test fun aPageContinuesOnlyThroughTheServicesNextLink() {
        assertTrue(page(searchPage(next = true)).next); assertFalse(page(searchPage()).next)
        assertTrue(page(searchPage(page = 2, next = true), page = 2).next)
        for (other in listOf(searchLink("other", 2), searchLink("books", 3), searchLink("books", 1), "https://outside.invalid/opds/search?query=books&page=2"))
            page(feed(searchLink("books"), books(book()), other)).let { assertFalse(it.next, other); assertEquals(1, it.entries.size) }
        assertFalse(page(searchPage(page = GUTENBERG_LAST_PAGE, next = true), page = GUTENBERG_LAST_PAGE).next)
        // Pages of another size would leave a gap between what was shown and what is asked next.
        assertFalse(page(feed(searchLink("books"), books(book()), searchLink("books", 2).replace("limit=25", "limit=10"))).next)
        assertTrue(page(feed(searchLink("books"), books(book()), searchLink("books", 2).replace("limit=25&", "") + "&extra=1")).next)
        assertFalse(page(feed(searchLink("books"), books(), searchLink("books", 2))).next)
    }
    @Test fun aLongerFirstPageIsContinuedWithoutGaps() {
        val page = page(searchPage(items = Array(30) { book("${it + 1}") }))
        assertEquals((1..25).map { "$it" }, page.entries.map { it.publication.id.localId }); assertTrue(page.next)
    }
    @Test fun totalsAreNeitherRequiredNorTrusted() {
        for (total in listOf("null", "0", "-5", "\"many\"")) assertEquals(1, page(feed(searchLink("books"), books(book()), total = total)).entries.size)
    }
    @Test fun aPageOfAnotherListIsRejected() {
        for (self in listOf(searchLink("other"), searchLink("books", 2), service, "https://outside.invalid/opds/search?query=books")) rejected { page(feed(self, books(book()))) }
        rejected { page(searchPage().replace("\"self\"", "\"other\"")) }
    }
    @Test fun theServicesAnswerForNoResultsIsAnEmptyPage() {
        val page = page(emptySearch())
        assertTrue(page.entries.isEmpty()); assertTrue(page.sections.isEmpty()); assertFalse(page.next)
    }
    @Test fun navigationBecomesPublishedLists() {
        val shelves = page(feed("${service}bookshelves", navigation("${service}bookshelves?category=ARTS_MUSIC" to "Arts & Music Shelves", "${service}bookshelves?category=ARTS_MUSIC" to "Repeated",
            "https://outside.invalid/opds/bookshelves?id=1" to "Elsewhere", "${service}bookshelves?id=68" to " ", "${service}bookshelves?id=6" to "African\nAmerican Writers")), GutenbergFeed.section("bookshelves", null))
        assertEquals(listOf(section("bookshelves?category=ARTS_MUSIC", "Arts & Music Shelves"), section("bookshelves?id=6", "African American Writers")), shelves.sections)
        assertTrue(shelves.entries.isEmpty())
    }
    @Test fun listsOfAnUnknownKindAreNotAnEmptyResult() = rejected {
        page(feed("${service}bookshelves", navigation("${service}collections?id=1" to "New kind of list")), GutenbergFeed.section("bookshelves", null))
    }
    @Test fun theLargestPublishedClassificationFits() {
        val items = Array(628) { "${service}loccs?parent=Z$it" to "Bibliography. Library science. Information resources $it" }
        assertEquals(628, page(feed("${service}loccs?parent=Z", navigation(*items)), GutenbergFeed.section("loccs?parent=Z", null)).sections.size)
    }
    @Test fun aPageSaysWhetherTheLanguageWasApplied() {
        val spanish = GutenbergFeed.search("books", "es")
        assertTrue(page(searchPage(language = "es"), spanish).languageApplied); assertFalse(page(searchPage(), spanish).languageApplied)
    }

    // One work
    @Test fun theDetailAddsDescriptionAndSubjects() {
        val work = work(book(metadata = "\"title\":\"A\",\"description\":\"First &amp; <b>last</b>.\",\"subject\":[{\"name\":\"Gothic Fiction\",\"scheme\":\"https://www.gutenberg.org/ebooks/bookshelf/\",\"code\":\"39\"},\"Plain\",{\"name\":\"Gothic Fiction\"},{\"code\":\"1\"}]"))
        assertEquals("First & last .", work.entry.description); assertEquals(listOf("Gothic Fiction", "Plain"), work.entry.subjects)
    }
    @Test fun aVeryLongDescriptionIsShortenedAndNeverHidesTheBook() {
        val work = work(book(metadata = "\"title\":\"A\",\"description\":\"${"Words ".repeat(8_000)}\""))
        assertEquals("A", work.entry.publication.title); assertTrue(assertNotNull(work.entry.description).length in 4_000..4_096)
        assertEquals("Project Gutenberg #84", work(book(title = "x".repeat(40_000))).entry.publication.title)
    }
    @Test fun aDetailForAnotherWorkIsRejected() {
        rejected { work(book("11")) }
        rejected { work("{\"metadata\":{\"title\":\"404 Not Found\",\"description\":\"No ebook by that number.\"},\"links\":[]}") }
    }

    // Hostile or damaged documents
    @Test fun damagedJsonIsDistinguishedFromAnUnexpectedCatalog() {
        rejected(CatalogErrorKind.INVALID_JSON) { GutenbergOpds2Parser.root(bytes("{invalid}")) }
        for (document in listOf("<feed/>", "{", "[]", "")) assertFailsWith<InvalidOpdsException>(document) { work(document) }
        assertFailsWith<InvalidOpdsException> { GutenbergOpds2Parser.root(byteArrayOf(0xc0.toByte(), 0xaf.toByte())) }
    }
    @Test fun repeatedKeysAreRejectedEvenWhenEscaped() {
        for (alias in listOf("title", "t\\u0069tle")) rejected { work(book().replace("\"title\":\"A", "\"$alias\":\"Fake\",\"title\":\"A")) }
    }
    @Test fun documentsStayWithinFixedBounds() {
        for (document in listOf("[".repeat(33) + "0" + "]".repeat(33), book(title = "x".repeat(65_536)), "{\"a\":[${List(1_025) { "0" }.joinToString()}]}",
            "x".repeat(MAX_FEED_BYTES + 1), "{\"a\":[${List(101) { "[${List(200) { "0" }.joinToString()}]" }.joinToString()}]}")) rejected { GutenbergOpds2Parser.root(bytes(document)) }
    }
    @Test fun cancellationStopsReading() {
        assertFailsWith<CancellationException> { GutenbergOpds2Parser.root(bytes(rootDocument())) { throw CancellationException() } }
        var checks = 0
        assertFailsWith<CancellationException> { GutenbergOpds2Parser.feed(bytes(searchPage()), search, 1) { if (++checks >= 3) throw CancellationException() } }
    }
}
