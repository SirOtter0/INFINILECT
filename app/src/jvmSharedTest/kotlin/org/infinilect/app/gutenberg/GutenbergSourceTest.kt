// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 SirOtter0 and INFINILECT contributors.
package org.infinilect.app.gutenberg

import io.ktor.http.*
import kotlinx.coroutines.test.runTest
import kotlin.test.*
import org.infinilect.app.discovery.*
import org.infinilect.app.downloads.*
import org.infinilect.app.network.PROJECT_USER_AGENT
import org.infinilect.core.*

/** What each user action asks of the service, and what the application may conclude from the answers. */
class GutenbergSourceTest {
    private val root = "https://www.gutenberg.org/opds/"
    private val detail = "${root}publications?id=84"
    private val record = "https://www.gutenberg.org/cache/epub/84/pg84.rdf"
    private val catalog = CatalogSection(GUTENBERG_ID, "catalog", "Project Gutenberg", CatalogSectionKind.ROOT)
    private fun browse(key: String, language: String? = null) = DiscoveryRequest("", language = language, section = CatalogSection(GUTENBERG_ID, key, "Published"))

    // Searching and browsing
    @Test fun theFirstSearchReadsTheRootOnceAndEveryRequestIsIdentified() = runTest {
        val service = GutenbergService()
        GutenbergSource(service.engine).use { source ->
            assertTrue(service.urls.isEmpty())
            val page = source.discover(DiscoveryRequest("books"))
            assertEquals(listOf(root, "${root}search?query=books"), service.urls)
            assertEquals(listOf(WORK), page.entries.map { it.publication.id })
            source.discover(DiscoveryRequest("other"))
            assertEquals(3, service.urls.size)
        }
        for (request in service.requests) {
            assertEquals(HttpMethod.Get, request.method); assertEquals(PROJECT_USER_AGENT, request.headers[HttpHeaders.UserAgent])
            assertEquals("identity", request.headers[HttpHeaders.AcceptEncoding]); assertEquals("application/opds+json, application/opds-publication+json, application/json", request.headers[HttpHeaders.Accept])
            for (name in listOf(HttpHeaders.Cookie, HttpHeaders.Authorization, HttpHeaders.Referrer, HttpHeaders.AcceptLanguage)) assertNull(request.headers[name], name)
        }
    }
    @Test fun languageAndLaterPagesAreAskedOfTheService() = runTest {
        val service = GutenbergService()
        GutenbergSource(service.engine).use { source ->
            val first = source.discover(DiscoveryRequest("books", language = "es")); assertTrue(first.languageFiltered)
            source.discover(DiscoveryRequest("books", language = "es"), assertNotNull(first.nextToken))
            assertEquals(listOf("${root}search?lang=es&query=books", "${root}search?limit=25&lang=es&query=books&page=2"), service.urls.drop(1))
            assertFalse(source.discover(DiscoveryRequest("books")).languageFiltered)
        }
    }
    @Test fun exploringStartsAtTheRootAndFollowsPublishedLists() = runTest {
        val service = GutenbergService()
        GutenbergSource(service.engine).use { source ->
            assertEquals(catalog, source.catalogRoot)
            val start = source.discover(DiscoveryRequest("", section = source.catalogRoot))
            assertEquals(5, start.sections.size); assertEquals(1, start.entries.size); assertNull(start.nextToken)
            val shelves = source.discover(DiscoveryRequest("", section = start.sections[2]))
            assertEquals(listOf("bookshelves?id=68"), shelves.sections.map { it.key }); assertTrue(shelves.entries.isEmpty())
            val shelf = source.discover(browse("bookshelves?id=68", "es")); assertEquals(1, shelf.entries.size)
            assertEquals(listOf(root, "${root}bookshelves", "${root}bookshelves?id=68&lang=es"), service.urls)
        }
    }
    @Test fun theRootIsRememberedForOneHourAndOnlyWhenItWasRead() = runTest {
        var time = 0L; var broken = true
        val service = GutenbergService { if (broken) failing(500) else null }
        GutenbergSource(service.engine, now = { time }).use { source ->
            assertFailsWith<CatalogSourceException> { source.discover(DiscoveryRequest("", section = catalog)) }
            broken = false
            repeat(2) { source.discover(DiscoveryRequest("", section = catalog)) }; assertEquals(2, service.urls.size)
            time = 3_600_000; source.discover(DiscoveryRequest("", section = catalog)); assertEquals(2, service.urls.size)
            time = 3_600_001; source.discover(DiscoveryRequest("", section = catalog)); assertEquals(3, service.urls.size)
        }
    }
    @Test fun withoutASupportedSearchLinkOnlyExploringWorks() = runTest {
        val service = GutenbergService().apply { root = rootDocument(search = "") }
        GutenbergSource(service.engine).use { source ->
            assertEquals(CatalogErrorKind.SEARCH_LINK, assertFailsWith<CatalogSourceException> { source.discover(DiscoveryRequest("books")) }.kind)
            assertEquals(1, source.discover(browse("bookshelves?id=68")).entries.size)
            assertEquals(listOf(root, "${root}bookshelves?id=68"), service.urls)
        }
    }
    @Test fun requestsTheServiceCannotAnswerAreNotSent() = runTest {
        val service = GutenbergService()
        GutenbergSource(service.engine).use { source ->
            val foreign = CatalogSection(SourceId("other"), "bookshelves", "Foreign")
            for (request in listOf(DiscoveryRequest(""), DiscoveryRequest("", genre = Genre.HISTORY), DiscoveryRequest("books", genre = Genre.HISTORY), browse("search?query=books"), browse("../ebooks"), DiscoveryRequest("", section = foreign)))
                assertFailsWith<IllegalArgumentException> { source.discover(request) }
            for (token in listOf("", "https://outside.invalid/", "gutenberg-opds2-1:2:0")) assertFailsWith<IllegalArgumentException> { source.discover(DiscoveryRequest("books"), token) }
            assertFailsWith<IllegalArgumentException> { source.discover(DiscoveryRequest("", section = catalog), "gutenberg-opds2-1:2:0") }
            for (id in listOf(WORK.copy(sourceId = SourceId("other")), WORK.copy(localId = "084"))) {
                assertFailsWith<IllegalArgumentException> { source.getPublication(id) }; assertFailsWith<IllegalArgumentException> { source.catalogInfo(id) }
                assertFailsWith<IllegalArgumentException> { source.downloadOffers(id) }; assertFailsWith<IllegalArgumentException> { source.coverThumbnail(id) }
            }
            assertTrue(service.urls.isEmpty())
        }
    }
    @Test fun theSimpleSearchContractStillPages() = runTest {
        val service = GutenbergService()
        GutenbergSource(service.engine).use { source ->
            val first = source.search(" books "); assertTrue(first.publications.single().resources.isEmpty())
            source.search("books", assertNotNull(first.nextPageToken))
            assertEquals(listOf(root, "${root}search?query=books", "${root}search?limit=25&query=books&page=2"), service.urls)
        }
    }

    // One work: rights and authorization
    @Test fun aUsPublicDomainEpubCanBeReadAndStatesItsRights() = runTest {
        val service = GutenbergService()
        GutenbergSource(service.engine).use { source ->
            val info = source.catalogInfo(WORK)
            assertEquals(listOf(detail, record), service.urls)
            assertEquals("application/rdf+xml", service.requests.last().headers[HttpHeaders.Accept])
            assertNull(info.kind); assertEquals(CatalogEpubState.ADVERTISED, info.epubState); assertEquals(CatalogRightsState.US_PUBLIC_DOMAIN, info.rightsState)
            assertTrue(info.authorized && info.mayRead && info.mayDownload); assertEquals("https://www.gutenberg.org/ebooks/84", info.officialUrl)
            val publication = assertNotNull(info.metadata)
            assertEquals("Public domain in the USA.", publication.rights); assertEquals(listOf(EPUB_RESOURCE), publication.resources)
            assertNull(publication.resources.single().revision)
        }
    }
    @Test fun oneAuthorizationServesDetailsReadingAndDownloadForFiveMinutes() = runTest {
        var time = 0L; val service = GutenbergService()
        GutenbergSource(service.engine, now = { time }).use { source ->
            source.catalogInfo(WORK); val publication = assertNotNull(source.getPublication(WORK))
            assertEquals(DownloadOffer(publication, EPUB_RESOURCE, null, 440208), source.downloadOffers(WORK).single())
            time = 300_000; source.getPublication(WORK); assertEquals(2, service.urls.size)
            time = 300_001; source.getPublication(WORK); assertEquals(4, service.urls.size)
            source.refreshCatalogInfo(WORK); assertEquals(listOf(detail, record), service.urls.drop(4))
        }
    }
    @Test fun theMemoryOfWorksIsBounded() = runTest {
        val ids = (1..17).map { "$it" }
        val service = GutenbergService().apply { works = ids.associateWith { book(it) }; records = ids.associateWith { record(it) } }
        GutenbergSource(service.engine).use { source ->
            for (id in ids) source.getPublication(WORK.copy(localId = id))
            assertEquals(34, service.urls.size)
            source.getPublication(WORK.copy(localId = "17")); assertEquals(34, service.urls.size)
            source.getPublication(WORK.copy(localId = "1")); assertEquals(36, service.urls.size)
        }
    }
    @Test fun worksThatCannotBeAcquiredSayWhyAndAskForNothingElse() = runTest {
        class Case(val work: String, val record: String?, val state: CatalogEpubState, val rights: CatalogRightsState, val statement: String?, val failure: DownloadFailure, val requests: Int)
        for (case in listOf(
            Case(book(acquisition = pageLink("84")), record(), CatalogEpubState.WEB_ONLY, CatalogRightsState.UNKNOWN, null, DownloadFailure.UNSUPPORTED_FORMAT, 1),
            Case(book(acquisition = epubLink("84", "46093367")), record(), CatalogEpubState.TOO_LARGE, CatalogRightsState.UNKNOWN, null, DownloadFailure.UNSUPPORTED_FORMAT, 1),
            Case(book(), record(rights = COPYRIGHTED), CatalogEpubState.ADVERTISED, CatalogRightsState.COPYRIGHTED, COPYRIGHTED, DownloadFailure.RIGHTS_UNVERIFIED, 2),
            Case(book(), record(rights = "Public domain in Canada."), CatalogEpubState.ADVERTISED, CatalogRightsState.UNKNOWN, "Public domain in Canada.", DownloadFailure.RIGHTS_UNVERIFIED, 2),
            Case(book(), record(rights = null), CatalogEpubState.ADVERTISED, CatalogRightsState.UNKNOWN, null, DownloadFailure.RIGHTS_UNVERIFIED, 2),
            Case(book(), null, CatalogEpubState.ADVERTISED, CatalogRightsState.UNKNOWN, null, DownloadFailure.RIGHTS_UNVERIFIED, 2),
        )) {
            val service = GutenbergService().apply { works = mapOf("84" to case.work); records = listOfNotNull(case.record).associateBy { "84" } }
            GutenbergSource(service.engine).use { source ->
                val info = source.catalogInfo(WORK)
                assertEquals(case.state, info.epubState); assertEquals(case.rights, info.rightsState); assertEquals(case.statement, info.metadata?.rights)
                assertFalse(info.authorized || info.mayRead || info.mayDownload); assertEquals("https://www.gutenberg.org/ebooks/84", info.officialUrl)
                assertEquals(CatalogErrorKind.NOT_AUTHORIZED, assertFailsWith<CatalogSourceException> { source.getPublication(WORK) }.kind)
                assertEquals(case.failure, assertFailsWith<DownloadException> { source.downloadOffers(WORK) }.failure)
                assertEquals(CatalogErrorKind.NOT_AUTHORIZED, assertFailsWith<CatalogSourceException> { source.loadResource(EPUB_RESOURCE) }.kind)
                assertEquals(case.requests, service.urls.size)
            }
        }
    }
    @Test fun aRecordThatCannotBeReadIsAFailureToRetryNotAVerdict() = runTest {
        var status = 500
        val service = GutenbergService { if (it.url.encodedPath.endsWith(".rdf") && status != 200) (if (status == 1) typed(record("11"), "application/rdf+xml") else failing(status)) else null }
        GutenbergSource(service.engine).use { source ->
            assertEquals(CatalogErrorKind.HTTP_ERROR, assertFailsWith<CatalogSourceException> { source.catalogInfo(WORK) }.kind)
            status = 1; assertEquals(CatalogErrorKind.RESPONSE_FORMAT, assertFailsWith<CatalogSourceException> { source.catalogInfo(WORK) }.kind)
            status = 200; assertTrue(source.catalogInfo(WORK).mayRead)
        }
    }
    @Test fun aMissingWorkIsNotAnError() = runTest {
        val service = GutenbergService().apply { works = emptyMap() }
        GutenbergSource(service.engine).use { source ->
            assertNull(source.getPublication(WORK)); assertEquals(CatalogEpubState.UNAVAILABLE, source.catalogInfo(WORK).epubState); assertFalse(source.catalogInfo(WORK).mayRead)
            assertEquals(DownloadFailure.UNSUPPORTED_FORMAT, assertFailsWith<DownloadException> { source.downloadOffers(WORK) }.failure)
            assertTrue(service.urls.all { it == detail })
        }
    }
}
