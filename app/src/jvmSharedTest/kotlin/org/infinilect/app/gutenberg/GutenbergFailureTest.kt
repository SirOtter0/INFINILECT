// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 SirOtter0 and INFINILECT contributors.
package org.infinilect.app.gutenberg

import io.ktor.client.engine.mock.*
import io.ktor.client.plugins.HttpRequestTimeoutException
import io.ktor.http.*
import java.io.IOException
import java.net.*
import java.nio.channels.UnresolvedAddressException
import java.security.cert.CertificateException
import javax.net.ssl.SSLHandshakeException
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlin.test.*
import org.infinilect.app.*
import org.infinilect.app.archive.InternetArchiveSource
import org.infinilect.app.discovery.*

/** Failures keep a useful category, never reveal private text, and are never retried or followed alone. */
class GutenbergFailureTest {
    private val books = DiscoveryRequest("private query")
    private fun json(vararg more: Pair<String, String>) = headersOf(*(listOf(HttpHeaders.ContentType to "application/opds+json") + more).associate { it.first to listOf(it.second) }.toList().toTypedArray())

    @Test fun networkFailuresKeepTheirCategoryWithoutTheirMessages() = runTest {
        for ((exception, kind) in listOf(UnknownHostException("private") to CatalogErrorKind.CONNECTION, ConnectException("private") to CatalogErrorKind.CONNECTION,
            SocketException("private") to CatalogErrorKind.CONNECTION, IOException("private") to CatalogErrorKind.CONNECTION, NoRouteToHostException("private") to CatalogErrorKind.CONNECTION,
            UnresolvedAddressException() to CatalogErrorKind.CONNECTION, SSLHandshakeException("private") to CatalogErrorKind.TLS, IOException("private", CertificateException("private")) to CatalogErrorKind.TLS,
            SocketTimeoutException("private") to CatalogErrorKind.TIMEOUT, IllegalStateException("private") to CatalogErrorKind.INTERNAL)) {
            val events = mutableListOf<GutenbergDiagnostic>(); val service = GutenbergService { throw exception }
            GutenbergSource(service.engine, diagnostics = events::add).use { source ->
                val error = assertFailsWith<CatalogSourceException> { source.discover(books) }
                assertEquals(kind, error.kind); assertTrue(generateSequence(error.cause) { it.cause }.take(8).any { it.javaClass == exception.javaClass })
                val event = events.single(); assertEquals(kind, event.failure); assertEquals(GutenbergStage.ROOT, event.stage)
                assertEquals("www.gutenberg.org", event.host); assertEquals("/opds/", event.path); assertNull(event.status); assertFalse(event.cancelled); assertTrue(event.durationMillis >= 0)
                assertFalse(events.toString().contains("private")); assertFalse(error.message.orEmpty().contains("private"))
            }
            assertEquals(1, service.urls.size)
        }
    }
    @Test fun aTimeoutIsNotRetried() = runTest {
        val service = GutenbergService { throw HttpRequestTimeoutException(it) }
        GutenbergSource(service.engine).use { assertEquals(CatalogErrorKind.TIMEOUT, assertFailsWith<CatalogSourceException> { it.discover(books) }.kind) }
        assertEquals(1, service.urls.size)
    }
    @Test fun httpFailuresAndRedirectsAreReportedNotFollowed() = runTest {
        for ((code, kind) in listOf(301 to CatalogErrorKind.REDIRECT, 302 to CatalogErrorKind.REDIRECT, 307 to CatalogErrorKind.REDIRECT, 308 to CatalogErrorKind.REDIRECT, 403 to CatalogErrorKind.HTTP_FORBIDDEN,
            404 to CatalogErrorKind.HTTP_ERROR, 429 to CatalogErrorKind.HTTP_RATE_LIMITED, 500 to CatalogErrorKind.HTTP_ERROR, 503 to CatalogErrorKind.HTTP_ERROR)) {
            val events = mutableListOf<GutenbergDiagnostic>(); val service = GutenbergService { failing(code, HttpHeaders.Location to GUTENBERG_ROOT) }
            GutenbergSource(service.engine, diagnostics = events::add).use { source -> assertEquals(kind, assertFailsWith<CatalogSourceException> { source.discover(books) }.kind) }
            assertEquals(1, service.urls.size); assertEquals(code, events.single().status); assertEquals(kind, events.single().failure)
            assertFalse(events.toString().contains("private"))
        }
    }
    @Test fun onlyBoundedUncompressedOpdsIsRead() = runTest {
        val type = HttpHeaders.ContentType
        for (headers in listOf(headersOf(), headersOf(type, "text/html"), headersOf(type, "application/atom+xml"), headersOf(type, "application/opds+json; charset=latin1"), json(HttpHeaders.ContentEncoding to "gzip"),
            json(HttpHeaders.ContentLength to "${MAX_FEED_BYTES + 1}"), json(HttpHeaders.ContentLength to "-1"))) {
            val events = mutableListOf<GutenbergDiagnostic>()
            GutenbergSource(GutenbergService { respond(rootDocument(), headers = headers) }.engine, diagnostics = events::add).use { source ->
                assertEquals(CatalogErrorKind.RESPONSE_FORMAT, assertFailsWith<InvalidOpdsException> { source.discover(books) }.kind)
            }
            assertEquals(GutenbergParsingStage.HEADERS, events.single().parsing); assertEquals(200, events.single().status)
        }
        for ((body, headers) in listOf("x".repeat(MAX_FEED_BYTES + 1) to json(), rootDocument() to json(HttpHeaders.ContentLength to "1")))
            GutenbergSource(GutenbergService { respond(body, headers = headers) }.engine).use { source -> assertEquals(CatalogErrorKind.RESPONSE_FORMAT, assertFailsWith<InvalidOpdsException> { source.discover(books) }.kind) }
        for (accepted in listOf("application/opds+json; charset=utf-8", "application/json"))
            GutenbergSource(GutenbergService { if (it.url.encodedPath == "/opds/") typed(rootDocument(), accepted) else null }.engine).use { source -> assertEquals(1, source.discover(DiscoveryRequest("books")).entries.size) }
    }
    @Test fun damagedDocumentsSayWhereReadingStopped() = runTest {
        for ((body, kind, stage) in listOf(Triple("{invalid}", CatalogErrorKind.INVALID_JSON, GutenbergParsingStage.JSON), Triple("{}", CatalogErrorKind.INVALID_OPDS, GutenbergParsingStage.DOCUMENT))) {
            val events = mutableListOf<GutenbergDiagnostic>(); val service = GutenbergService { typed(body, "application/opds+json") }
            GutenbergSource(service.engine, diagnostics = events::add).use { source -> assertEquals(kind, assertFailsWith<InvalidOpdsException> { source.discover(books) }.kind) }
            assertEquals(200, events.first().status); assertEquals(kind, events.last().failure); assertEquals(stage, events.last().parsing); assertEquals(listOf(GUTENBERG_ROOT), service.urls)
        }
    }
    @Test fun everyRequestReportsItsStageAndNothingAboutTheUser() = runTest {
        val events = mutableListOf<GutenbergDiagnostic>()
        GutenbergSource(GutenbergService().engine, diagnostics = events::add).use { source ->
            val first = source.discover(books); source.discover(books, assertNotNull(first.nextToken))
            source.discover(DiscoveryRequest("", section = CatalogSection(GUTENBERG_ID, "bookshelves?id=68", "private shelf")))
            source.catalogInfo(WORK); source.loadResource(EPUB_RESOURCE).let { it.readAll(); it.close() }
        }
        assertEquals(listOf(GutenbergStage.ROOT, GutenbergStage.SEARCH, GutenbergStage.PAGINATION, GutenbergStage.BROWSE, GutenbergStage.DETAIL, GutenbergStage.RIGHTS, GutenbergStage.EPUB), events.map { it.stage }.distinct())
        assertTrue(events.all { it.failure == null }); assertFalse(events.toString().contains("private"))
        assertTrue(events.map { it.path }.none { "84" in it || "68" in it || "query" in it })
    }
    @Test fun aSearchCanBeRetriedWithoutReadingTheRootAgain() = runTest {
        var failures = 1
        val service = GutenbergService { if (it.url.encodedPath == "/opds/search" && failures-- > 0) failing(503) else null }
        GutenbergSource(service.engine).use { source ->
            assertEquals(CatalogErrorKind.HTTP_ERROR, assertFailsWith<CatalogSourceException> { source.discover(books) }.kind)
            assertEquals(1, source.discover(books).entries.size)
        }
        assertEquals(listOf("/opds/", "/opds/search", "/opds/search"), service.paths)
    }
    @Test fun aFailingObserverChangesNothing() = runTest {
        GutenbergSource(GutenbergService().engine, diagnostics = { error("private consumer") }).use { assertEquals(1, it.discover(books).entries.size) }
        GutenbergSource(GutenbergService { throw SSLHandshakeException("private") }.engine, diagnostics = { error("private consumer") }).use {
            assertEquals(CatalogErrorKind.TLS, assertFailsWith<CatalogSourceException> { it.discover(books) }.kind)
        }
    }
    @Test fun otherCatalogsSurviveAFailureAndRetryRecovers() = runTest { withContext(Dispatchers.Default) {
        // Real parser work runs on Default; do not let the virtual timeout outrun that dispatcher.
        var fail = true
        val gutenberg = GutenbergSource(GutenbergService { if (fail) throw SSLHandshakeException("private") else null }.engine)
        val archive = InternetArchiveSource(MockEngine { respond("""{"response":{"numFound":1,"docs":[{"identifier":"original-fixture","title":"Original Cervantes fixture"}]}}""", headers = headersOf(HttpHeaders.ContentType, "application/json")) })
        val catalog = DiscoveryCatalog(listOf(archive, gutenberg), this) { 0 }
        val controller = DiscoveryController(listOf(SourceOption("Archive", archive), SourceOption("Gutenberg", gutenberg)), catalog, this).also { it.catalogOnlyVisibility(true) }
        try {
            controller.edit("cervantes"); controller.submit()
            val first = controller.state.first { it.request != null && !it.loading }
            assertEquals(archive.id, first.entries.single().publication.id.sourceId)
            assertEquals(CatalogErrorKind.TLS, first.catalogs.single { it.id == gutenberg.id }.failure)
            fail = false; controller.retry(gutenberg.id)
            val recovered = controller.state.first { !it.loading && it.catalogs.none { result -> result.failed } }
            assertEquals(setOf(archive.id, gutenberg.id), recovered.entries.map { it.publication.id.sourceId }.toSet())
            assertTrue(recovered.entries.all { it.publication.resources.isEmpty() })
        } finally { controller.close(); catalog.close(); archive.close(); gutenberg.close() }
    } }
}
