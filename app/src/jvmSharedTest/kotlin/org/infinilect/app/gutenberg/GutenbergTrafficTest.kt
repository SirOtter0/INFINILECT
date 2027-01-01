// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 SirOtter0 and INFINILECT contributors.
package org.infinilect.app.gutenberg

import io.ktor.http.*
import kotlinx.coroutines.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.*
import kotlin.test.*
import org.infinilect.app.discovery.*
import org.infinilect.app.downloads.*
import org.infinilect.core.*

/** Responsible use: waits when asked, one catalog request at a time, nothing left running. */
@OptIn(ExperimentalCoroutinesApi::class)
class GutenbergTrafficTest {
    private val books = DiscoveryRequest("books")
    private val cover = "https://www.gutenberg.org/cache/epub/84/pg84.cover.medium.jpg"
    private suspend fun limited(block: suspend () -> Any?) = assertEquals(CatalogErrorKind.HTTP_RATE_LIMITED, assertFailsWith<CatalogSourceException> { block() }.kind)

    @Test fun theRequestedPauseAppliesToEveryRequest() = runTest {
        class Case(val seconds: Long, val status: Int, vararg val headers: Pair<String, String>)
        for (case in listOf(Case(120, 429, "Retry-After" to "120"), Case(120, 503, "Retry-After" to "120"), Case(1, 429, "Retry-After" to "0"), Case(86_400, 429, "Retry-After" to "999999999"), Case(86_400, 429, "Retry-After" to "9".repeat(40)),
            Case(60, 429), Case(60, 429, "Retry-After" to "soon"), Case(60, 429, "Retry-After" to "-5"),
            Case(300, 429, "Retry-After" to "Sat, 02 Jan 2027 10:05:00 GMT", "Date" to "Sat, 02 Jan 2027 10:00:00 GMT"))) {
            var time = 5_000L; var busy = true
            val service = GutenbergService { if (busy) failing(case.status, *case.headers) else null }
            GutenbergSource(service.engine, now = { time }).use { source ->
                assertFailsWith<CatalogSourceException> { source.discover(books) }
                busy = false; time += case.seconds * 1_000 - 1
                limited { source.discover(books) }; limited { source.catalogInfo(WORK) }; limited { source.loadResource(EPUB_RESOURCE) }
                assertFailsWith<DownloadException> { source.downloadOffers(WORK) }.let { assertEquals(DownloadFailure.HTTP, it.failure); assertEquals(429, it.httpStatus) }
                assertEquals(1, service.urls.size)
                time += 1; assertEquals(1, source.discover(books).entries.size)
            }
        }
    }
    @Test fun aServerErrorWithoutInstructionsOnlyAffectsItsRequest() = runTest {
        var busy = true
        GutenbergSource(GutenbergService { if (busy) failing(503) else null }.engine).use { source ->
            assertEquals(CatalogErrorKind.HTTP_ERROR, assertFailsWith<CatalogSourceException> { source.discover(books) }.kind)
            busy = false; assertEquals(1, source.discover(books).entries.size)
        }
    }
    @Test fun rememberedAnswersRemainAvailableDuringAPause() = runTest {
        val service = GutenbergService { if (it.url.toString() == cover) failing(429, "Retry-After" to "120") else null }
        GutenbergSource(service.engine, now = { 0 }).use { source ->
            source.discover(books); source.catalogInfo(WORK); limited { source.coverThumbnail(WORK) }
            val before = service.urls.size
            assertEquals(1, source.discover(DiscoveryRequest("", section = source.catalogRoot)).entries.size); assertNotNull(source.getPublication(WORK)); limited { source.discover(books) }
            assertEquals(before, service.urls.size)
        }
    }
    @Test fun catalogRequestsNeverOverlap() = runTest {
        val entered = CompletableDeferred<Unit>(); val release = CompletableDeferred<Unit>()
        val service = GutenbergService { if (!entered.isCompleted) { entered.complete(Unit); release.await() }; null }
        GutenbergSource(service.engine).use { source ->
            val first = async { source.discover(books) }; entered.await()
            val second = async { source.discover(books) }; runCurrent(); assertEquals(1, service.urls.size)
            release.complete(Unit); first.await(); second.await(); assertEquals(3, service.urls.size)
        }
    }
    @Test fun aCancelledRequestEndsAndLetsTheNextOneThrough() = runTest {
        val entered = CompletableDeferred<Unit>(); val ended = CompletableDeferred<Unit>(); val events = mutableListOf<GutenbergDiagnostic>()
        val service = GutenbergService { if (!entered.isCompleted) { entered.complete(Unit); try { awaitCancellation() } finally { ended.complete(Unit) } } else null }
        GutenbergSource(service.engine, diagnostics = events::add).use { source ->
            val first = async { source.discover(books) }; entered.await(); first.cancelAndJoin(); ended.await()
            assertTrue(events.any { it.cancelled && it.failure == CatalogErrorKind.CANCELLED })
            assertEquals(1, source.discover(books).entries.size); assertEquals(3, service.urls.size)
        }
    }
    @Test fun closingCancelsTheActiveRequestOnceAndForAll() = runTest {
        val entered = CompletableDeferred<Unit>(); val source = GutenbergSource(GutenbergService { entered.complete(Unit); awaitCancellation() }.engine)
        val request = async { source.discover(books) }; entered.await(); source.close(); source.close(); source.awaitClosed()
        assertFailsWith<CancellationException> { request.await() }
        for (call in listOf<suspend () -> Any?>({ source.discover(books) }, { source.catalogInfo(WORK) }, { source.loadResource(EPUB_RESOURCE) })) assertFailsWith<IllegalStateException> { call() }
    }

    // Covers
    private fun covers(answer: suspend io.ktor.client.engine.mock.MockRequestHandleScope.() -> io.ktor.client.request.HttpResponseData) =
        GutenbergService { if (it.url.encodedPath.endsWith(".jpg")) answer() else null }
    @Test fun aCoverIsRequestedOnlyWhenItsAddressWasPublished() = runTest {
        val service = GutenbergService(); GutenbergSource(service.engine).use { source -> assertNull(source.coverThumbnail(WORK)) }
        assertTrue(service.urls.isEmpty())
    }
    @Test fun aRedirectedOrOversizedCoverIsDropped() = runTest {
        for (oversized in listOf(false, true)) {
            val service = covers { if (oversized) respondBytes(ByteArray(524_289), "image/jpeg") else failing(302, HttpHeaders.Location to "https://outside.invalid/private") }
            GutenbergSource(service.engine).use { source ->
                source.discover(books); assertFails { source.coverThumbnail(WORK) }
                assertEquals(cover, service.urls.last()); assertEquals(3, service.urls.size)
            }
        }
    }
    @Test fun aSlowCoverDoesNotDelayTheCatalog() = runTest {
        val started = CompletableDeferred<Unit>()
        GutenbergSource(covers { started.complete(Unit); awaitCancellation() }.engine).use { source ->
            source.discover(books); val image = launch { source.coverThumbnail(WORK) }; started.await()
            assertEquals(1, source.discover(DiscoveryRequest("other")).entries.size); assertTrue(image.isActive); image.cancelAndJoin()
        }
    }
    @Test fun coverAddressesAreBoundedAndForgottenOnClose() = runTest {
        val service = GutenbergService { if (it.url.encodedPath == "/opds/search") it.url.parameters["query"]!!.let { query -> typed(searchPage(query, items = arrayOf(book(query.removePrefix("book ")))), "application/opds+json") } else null }
        val source = GutenbergSource(service.engine)
        source.use { repeat(101) { number -> source.discover(DiscoveryRequest("book ${number + 1}")) }; val before = service.urls.size
            assertNull(source.coverThumbnail(PublicationId(GUTENBERG_ID, "1"))); assertEquals(before, service.urls.size) }
        assertNull(source.coverThumbnail(PublicationId(GUTENBERG_ID, "101")))
    }
}
