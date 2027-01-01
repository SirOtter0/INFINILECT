// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 SirOtter0 and INFINILECT contributors.
package org.infinilect.app.gutenberg

import io.ktor.http.Url
import kotlin.test.*

/** Routes observed on the production service on 2027-01-01. No request is made here. */
class GutenbergUrlsTest {
    private val service = "https://www.gutenberg.org/opds/"
    private fun parameters(url: String) = Url(url).parameters.entries().associate { it.key to it.value.single() }

    @Test fun theProductionServiceIsTheOnlyCatalog() {
        assertEquals(service, GUTENBERG_ROOT)
        assertEquals("${service}publications?id=84", GutenbergUrls.publication("84"))
        assertEquals("https://www.gutenberg.org/ebooks/84", GutenbergUrls.canonical("84"))
    }
    @Test fun filesAreAddressedOnlyThroughTheEbookNumber() {
        assertEquals("https://www.gutenberg.org/cache/epub/84/pg84-images-3.epub", GutenbergUrls.epub("84"))
        assertEquals("pg84-images-3.epub", GutenbergUrls.epubKey("84"))
        assertEquals("https://www.gutenberg.org/cache/epub/84/pg84.rdf", GutenbergUrls.record("84"))
        for (id in listOf("", "0", "01", "-1", "2147483648", "84/../11", "８４")) {
            assertFailsWith<IllegalArgumentException>(id) { GutenbergUrls.epub(id) }
            assertFailsWith<IllegalArgumentException>(id) { GutenbergUrls.record(id) }
            assertFailsWith<IllegalArgumentException>(id) { GutenbergUrls.publication(id) }
        }
    }
    @Test fun canonicalPagesIdentifyWorksAndNothingElseDoes() {
        assertEquals("84", GutenbergUrls.localId("https://www.gutenberg.org/ebooks/84"))
        for (url in listOf("http://www.gutenberg.org/ebooks/84", "https://www.gutenberg.org/ebooks/84?x=1", "https://www.gutenberg.org/ebooks/084",
            "https://www.gutenberg.org.evil/ebooks/84", "https://gutenberg.org/ebooks/84", "https://www.gutenberg.org/ebooks/author/84")) assertNull(GutenbergUrls.localId(url), url)
    }
    @Test fun theFirstSearchPageIsTheAdvertisedRouteAndLaterPagesFollowTheServicesOwnLinks() {
        val feed = GutenbergFeed.search("  cervantes ", null)
        assertEquals("${service}search?query=cervantes", feed.url(1))
        assertEquals("${service}search?limit=25&query=cervantes&page=2", feed.url(2))
        assertEquals("${service}search?limit=25&lang=es&query=cervantes&page=3", GutenbergFeed.search("cervantes", "es").url(3))
    }
    @Test fun aQueryStaysOneParameterWhateverItContains() {
        val query = "Cervantes & page=9 / título=\"ñ\" + 100% ? 🦦"
        assertEquals(mapOf("query" to query, "lang" to "es"), parameters(GutenbergFeed.search(query, "es").url(1)))
        assertEquals(mapOf("query" to query, "limit" to "25", "page" to "2"), parameters(GutenbergFeed.search(query, null).url(2)))
    }
    @Test fun queriesEndAtTheServicesLimitWithoutSplittingCharacters() {
        val sent = parameters(GutenbergFeed.search("🦦".repeat(250), null).url(1)).getValue("query")
        assertEquals("🦦".repeat(200), sent)
        assertEquals("a".repeat(199), parameters(GutenbergFeed.search("a".repeat(199) + "  b", null).url(1)).getValue("query"))
    }
    @Test fun queriesTheServiceCannotAnswerNeverBecomeRequests() {
        // An empty search would redirect to the root. Unpaired surrogates have no UTF-8 form.
        for (query in listOf("", "   ", "one\ntwo", "\u0000", "\uD83E")) assertFailsWith<IllegalArgumentException> { GutenbergFeed.search(query, null) }
        for (language in listOf("", "ES", "es-MX", "e&page=2")) assertFailsWith<IllegalArgumentException> { GutenbergFeed.search("books", language) }
    }
    @Test fun advertisedListsBecomeStableKeys() {
        for ((link, key) in listOf(
            "${service}bookshelves" to "bookshelves",
            "${service}bookshelves?category=ARTS_MUSIC" to "bookshelves?category=ARTS_MUSIC",
            "${service}bookshelves?id=68" to "bookshelves?id=68",
            "${service}bookshelves?id=68&limit=25&page=1" to "bookshelves?id=68",
            "${service}loccs" to "loccs",
            "${service}loccs?parent=PS" to "loccs?parent=PS",
            "${service}loccs?general=1&parent=P" to "loccs?parent=P&general=1",
            "${service}search?sort=downloads&sort_order=desc" to "search?sort=downloads&sort_order=desc",
            "${service}search?sort_order=desc&sort=release_date" to "search?sort=release_date&sort_order=desc",
        )) {
            assertEquals(key, GutenbergUrls.sectionKey(link), link)
            assertEquals(service + key, GutenbergFeed.section(key, null).url(1))
        }
        assertEquals("${service}bookshelves?id=68&limit=25&lang=es&page=2", GutenbergFeed.section("bookshelves?id=68", "es").url(2))
        assertEquals("${service}loccs?parent=P&general=1&limit=25&page=2", GutenbergFeed.section("loccs?parent=P&general=1", null).url(2))
        assertEquals("${service}search?limit=25&sort=downloads&sort_order=desc&page=2", GutenbergFeed.section("search?sort=downloads&sort_order=desc", null).url(2))
    }
    @Test fun anythingThatIsNotAKnownListIsNotASection() {
        for (link in listOf("", service, "/opds/bookshelves", "bookshelves", "http://www.gutenberg.org/opds/bookshelves", "https://outside.invalid/opds/bookshelves",
            "https://www.gutenberg.org.evil/opds/bookshelves", "https://user@www.gutenberg.org/opds/bookshelves", "https://www.gutenberg.org:444/opds/bookshelves",
            "${service}bookshelves#top", "${service}../opds/bookshelves", "${service}%62ookshelves", "${service}bookshelves/", "${service}publications?id=84",
            "${service}subjects?id=1", "${service}bookshelves?id=0", "${service}bookshelves?id=68&id=69", "${service}bookshelves?id=68&category=ARTS_MUSIC",
            "${service}bookshelves?category=arts", "${service}bookshelves?id=68&audience=x", "${service}bookshelves?id=68&page=2",
            "${service}loccs?general=1", "${service}loccs?parent=P&general=0", "${service}loccs?parent=p", "${service}loccs?parent=${"P".repeat(11)}",
            "${service}search", "${service}search?query=books", "${service}search?sort=downloads", "${service}search?sort=title&sort_order=asc", "${service}bookshelves?id=%zz")) assertNull(GutenbergUrls.sectionKey(link), link)
        for (key in listOf("", "bookshelves?id=068", "loccs?general=1&parent=P", "search?query=books", "../ebooks", "bookshelves?id=68&limit=25")) assertFailsWith<IllegalArgumentException>(key) { GutenbergFeed.section(key, null) }
    }
    @Test fun aContinuationBelongsToOneListingAndOnePage() {
        val feed = GutenbergFeed.search("cervantes", "es"); val token = feed.token(2)
        assertEquals(2, feed.page(token))
        assertTrue(GutenbergFeed.search("漢".repeat(200), "es").token(400).length <= 2048)
        for (other in listOf(GutenbergFeed.search("cervantes", null), GutenbergFeed.search("cervantes", "en"), GutenbergFeed.search("lope", "es"),
            GutenbergFeed.section("bookshelves?id=68", "es"))) assertFailsWith<IllegalArgumentException> { other.page(token) }
        for (value in listOf("", "gutenberg-opds2-preview-1:x", "https://www.gutenberg.org/opds/search?limit=25&lang=es&query=cervantes&page=2",
            token.replace(":2:", ":3"), token.replace(":2:", ":02:"), token.replace(":2:", ":1:"), token.replace(":2:", ":401:"), token.replace(":2:", ":99999999999:"), token + "x")) assertFailsWith<IllegalArgumentException>(value) { feed.page(value) }
        for (page in listOf(0, 1, 401)) assertFailsWith<IllegalArgumentException> { feed.token(page) }
    }
    @Test fun aLinkDescribesTheListingEvenWhenTheServiceAddsParameters() {
        val feed = GutenbergFeed.search("Don  Quijote", null)
        for (link in listOf("${service}search?limit=25&query=Don++Quijote&page=2", "${service}search?query=don+quijote&page=2&source=opds", "${service}search?limit=20&page=2&query=Don%20Quijote"))
            assertTrue(feed.describes(link, 2), link)
        assertTrue(feed.describes("${service}search?query=Don++Quijote", 1))
        assertTrue(GutenbergFeed.section("bookshelves?id=68", "es").describes("${service}bookshelves?id=68", 1))
        for (link in listOf("${service}search?limit=25&query=Don++Quijote&page=3", "${service}search?query=Sancho&page=2", "${service}search?page=2", "${service}bookshelves?query=Don++Quijote&page=2",
            "http://www.gutenberg.org/opds/search?query=Don++Quijote&page=2", "https://outside.invalid/opds/search?query=Don++Quijote&page=2", "${service}search?query=Don++Quijote&query=x&page=2",
            "${service}search?query=Don++Quijote&page=2&page=3", "search?query=Don++Quijote&page=2", "${service}search?query=%zz&page=2", "")) assertFalse(feed.describes(link, 2), link)
        assertFalse(GutenbergFeed.section("bookshelves?id=68", null).describes("${service}bookshelves?id=6", 1))
        assertFalse(GutenbergFeed.section("loccs?parent=P&general=1", null).describes("${service}loccs?parent=P", 1))
    }
    @Test fun aLinkSaysWhetherTheServiceAppliedTheLanguage() {
        val feed = GutenbergFeed.search("cervantes", "es")
        assertTrue(feed.languageApplied("${service}search?limit=25&lang=es&query=cervantes&page=1"))
        assertFalse(feed.languageApplied("${service}search?limit=25&query=cervantes&page=1"))
        assertFalse(feed.languageApplied("${service}search?limit=25&lang=en&query=cervantes&page=1"))
        assertFalse(GutenbergFeed.search("cervantes", null).languageApplied("${service}search?query=cervantes&page=1"))
    }
}
