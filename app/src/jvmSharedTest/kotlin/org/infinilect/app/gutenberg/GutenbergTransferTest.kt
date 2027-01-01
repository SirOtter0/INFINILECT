// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 SirOtter0 and INFINILECT contributors.
package org.infinilect.app.gutenberg

import io.ktor.client.engine.mock.*
import io.ktor.http.*
import io.ktor.utils.io.*
import kotlinx.coroutines.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import kotlin.test.*
import org.infinilect.app.discovery.*
import org.infinilect.app.downloads.*
import org.infinilect.app.network.PROJECT_USER_AGENT
import org.infinilect.app.reader.*
import org.infinilect.core.*

/** EPUB transfer: one exact file, bounded, cancellable, and never resumed or redirected. */
class GutenbergTransferTest {
    private val epub = "https://www.gutenberg.org/cache/epub/84/pg84-images-3.epub"
    private val limit = 32L * 1024 * 1024
    private fun service(reply: suspend MockRequestHandleScope.() -> io.ktor.client.request.HttpResponseData) =
        GutenbergService { if (it.url.encodedPath.endsWith(".epub")) reply() else null }
    private fun headers(length: Long? = null, type: String = "application/epub+zip", encoding: String? = null) = headersOf(*listOfNotNull(
        HttpHeaders.ContentType to listOf(type), length?.let { HttpHeaders.ContentLength to listOf("$it") }, encoding?.let { HttpHeaders.ContentEncoding to listOf(it) }).toTypedArray())
    private suspend fun offer(source: GutenbergSource) = source.downloadOffers(WORK).single()

    @Test fun deliversTheOfficialFileWithTheSizeOfTheTransfer() = runTest {
        val service = GutenbergService()
        GutenbergSource(service.engine).use { source ->
            val content = source.loadResource(EPUB_RESOURCE)
            assertEquals(17, content.sizeBytes) // The feed advertised 440208; it is only an estimate.
            assertContentEquals(service.epub, content.readAll()); content.close(); content.close()
        }
        assertEquals(epub, service.urls.last()); val request = service.requests.last()
        assertEquals(PROJECT_USER_AGENT, request.headers[HttpHeaders.UserAgent]); assertEquals("application/epub+zip", request.headers[HttpHeaders.Accept])
        assertEquals("identity", request.headers[HttpHeaders.AcceptEncoding]); assertNull(request.headers[HttpHeaders.Range])
    }
    @Test fun aFileWithoutDeclaredSizeIsAccepted() = runTest {
        GutenbergSource(service { respond("PK".toByteArray(), headers = headers()) }.engine).use { source ->
            val content = source.loadResource(EPUB_RESOURCE); assertNull(content.sizeBytes); assertEquals(2, content.readAll().size); content.close()
        }
    }
    @Test fun inventedResourcesAreRefusedWithoutTraffic() = runTest {
        val service = GutenbergService()
        GutenbergSource(service.engine).use { source ->
            for (resource in listOf(EPUB_RESOURCE.copy(key = "pg84.epub"), EPUB_RESOURCE.copy(key = epub), EPUB_RESOURCE.copy(key = "pg11-images-3.epub"), EPUB_RESOURCE.copy(mediaType = "text/plain"),
                EPUB_RESOURCE.copy(format = PublicationFormat.TEXT), EPUB_RESOURCE.copy(revision = "forged"), EPUB_RESOURCE.copy(publicationId = WORK.copy(sourceId = SourceId("other"))), EPUB_RESOURCE.copy(publicationId = WORK.copy(localId = "11"))))
                assertFailsWith<IllegalArgumentException> { source.loadResource(resource) }
        }
        assertTrue(service.urls.isEmpty())
    }
    @Test fun aDeclaredSizeBeyondTheReaderIsRefusedBeforeTheBody() = runTest {
        val body = ByteChannel()
        GutenbergSource(service { respond(body, headers = headers(limit + 1)) }.engine).use { source ->
            assertEquals(EpubFailure.LIMIT, assertFailsWith<EpubException> { source.loadResource(EPUB_RESOURCE) }.failure)
            assertEquals(DownloadFailure.LIMIT, assertFailsWith<DownloadException> { source.openDownload(offer(source)) }.failure)
        }
    }
    @Test fun anUndeclaredSizeBeyondTheReaderStopsAtTheLimit() = runTest {
        GutenbergSource(service { respond(ByteArray(limit.toInt() + 1), headers = headers()) }.engine).use { source ->
            val content = source.loadResource(EPUB_RESOURCE); val buffer = ByteArray(1024 * 1024); var total = 0L
            assertEquals(EpubFailure.LIMIT, assertFailsWith<EpubException> { while (true) { val count = content.read(buffer, 0, buffer.size); check(count > 0); total += count } }.failure)
            assertTrue(total <= limit); content.close()
        }
    }
    @Test fun aShortOrLongBodyIsIncomplete() = runTest {
        for (size in listOf(50, 150)) GutenbergSource(service { respond(ByteArray(size), headers = headers(100)) }.engine).use { source ->
            val content = source.openDownload(offer(source)); assertEquals(100, content.sizeBytes)
            assertEquals(DownloadFailure.INCOMPLETE, assertFailsWith<DownloadException>("$size") { content.readAll() }.failure); content.close()
        }
    }
    /** About one break in three reached the reader as an ordinary end of file before its cause was asked for. */
    @Test fun aConnectionBrokenHalfwayIsNeverTheEndOfTheFile() = runBlocking {
        repeat(100) {
            val body = ByteChannel(autoFlush = true); body.writeFully(ByteArray(100))
            GutenbergSource(service { respond(body, headers = headers()) }.engine).use { source ->
                val content = source.loadResource(EPUB_RESOURCE)
                launch(Dispatchers.Default) { body.cancel(java.io.IOException("Synthetic reset")) }
                assertEquals(CatalogErrorKind.CONNECTION, assertFailsWith<CatalogSourceException> { content.readAll() }.kind); content.close()
            }
        }
    }
    @Test fun onlyTheExactAnswerIsAFile() = runTest {
        class Case(val status: Int, val headers: Headers, val kind: CatalogErrorKind, val failure: DownloadFailure)
        for (case in listOf(Case(302, headersOf(HttpHeaders.Location, epub), CatalogErrorKind.REDIRECT, DownloadFailure.HTTP), Case(403, headers(), CatalogErrorKind.HTTP_FORBIDDEN, DownloadFailure.HTTP),
            Case(404, headers(), CatalogErrorKind.HTTP_ERROR, DownloadFailure.HTTP), Case(206, headers(), CatalogErrorKind.HTTP_ERROR, DownloadFailure.HTTP), Case(500, headers(), CatalogErrorKind.HTTP_ERROR, DownloadFailure.HTTP),
            Case(200, headers(type = "text/html"), CatalogErrorKind.RESPONSE_FORMAT, DownloadFailure.INVALID), Case(200, headers(encoding = "gzip"), CatalogErrorKind.RESPONSE_FORMAT, DownloadFailure.INVALID),
            Case(200, headersOf(), CatalogErrorKind.RESPONSE_FORMAT, DownloadFailure.INVALID), Case(200, headersOf(HttpHeaders.ContentType to listOf("application/epub+zip"), HttpHeaders.ContentLength to listOf("0")), CatalogErrorKind.RESPONSE_FORMAT, DownloadFailure.INVALID))) {
            val service = service { respond("PK private body".toByteArray(), HttpStatusCode.fromValue(case.status), case.headers) }
            GutenbergSource(service.engine).use { source ->
                assertEquals(case.kind, assertFailsWith<CatalogSourceException> { source.loadResource(EPUB_RESOURCE) }.kind)
                val failure = assertFailsWith<DownloadException> { source.openDownload(offer(source)) }
                assertEquals(case.failure, failure.failure); if (case.failure == DownloadFailure.HTTP) assertEquals(case.status, failure.httpStatus)
                assertEquals(2, service.urls.count { it == epub }); assertEquals(4, service.urls.size)
            }
        }
    }
    @Test fun aStalledTransferEndsWithoutHoldingTheReader() = runTest {
        val body = ByteChannel()
        GutenbergSource(service { respond(body, headers = headers(100)) }.engine, stallMillis = 50).use { source ->
            val content = source.loadResource(EPUB_RESOURCE)
            assertEquals(CatalogErrorKind.TIMEOUT, assertFailsWith<CatalogSourceException> { content.readAll() }.kind); content.close()
        }
    }
    @Test fun closingTheFileEndsTheTransferAndTheSourceStaysUsable() = runTest {
        val body = ByteChannel()
        GutenbergSource(service { respond(body, headers = headers(100)) }.engine).use { source ->
            source.loadResource(EPUB_RESOURCE).close()
            withContext(Dispatchers.Default) { withTimeout(5_000) { while (!body.isClosedForRead) delay(5) } }
            assertEquals(1, source.discover(DiscoveryRequest("books")).entries.size)
            assertFailsWith<IllegalStateException> { source.loadResource(EPUB_RESOURCE).also { it.close() }.read(ByteArray(1), 0, 1) }
        }
    }
    @Test fun cancellingTheCallerCancelsThePendingTransfer() = runTest {
        val entered = CompletableDeferred<Unit>(); val cancelled = CompletableDeferred<Unit>(); var hold = true
        val service = service { if (hold) { entered.complete(Unit); try { awaitCancellation() } finally { cancelled.complete(Unit) } } else respond("PK".toByteArray(), headers = headers()) }
        GutenbergSource(service.engine).use { source ->
            val request = async { source.loadResource(EPUB_RESOURCE) }; entered.await(); request.cancelAndJoin(); cancelled.await()
            hold = false; source.loadResource(EPUB_RESOURCE).close()
        }
    }
    @Test fun searchingContinuesDuringATransferAndOnlyTwoFilesAreOpen() = runTest {
        val service = service { respond(ByteChannel(), headers = headers(100)) }
        GutenbergSource(service.engine).use { source ->
            val files = List(2) { source.loadResource(EPUB_RESOURCE) }
            assertEquals(1, source.discover(DiscoveryRequest("books")).entries.size)
            val third = async { source.loadResource(EPUB_RESOURCE) }
            withContext(Dispatchers.Default) { delay(50) }; assertEquals(2, service.urls.count { it == epub }); assertFalse(third.isCompleted)
            files.first().close(); third.await().close(); files.last().close(); assertEquals(3, service.urls.count { it == epub })
        }
    }
    @Test fun closingTheSourceEndsOpenTransfers() = runTest {
        val body = ByteChannel(); val source = GutenbergSource(service { respond(body, headers = headers(100)) }.engine)
        val content = source.loadResource(EPUB_RESOURCE); source.close(); source.awaitClosed()
        assertTrue(body.isClosedForRead); assertFails { content.read(ByteArray(1), 0, 1) }
        assertFailsWith<IllegalStateException> { source.loadResource(EPUB_RESOURCE) }; content.close()
    }
    @Test fun networkFailuresKeepTheirCauseInTheDownloadReport() = runTest {
        for ((error, cause) in listOf(java.net.UnknownHostException("private") to DownloadCause.DNS, javax.net.ssl.SSLHandshakeException("private") to DownloadCause.TLS, java.net.SocketTimeoutException("private") to DownloadCause.TIMEOUT, java.io.IOException("private") to DownloadCause.IO))
            GutenbergSource(service { throw error }.engine).use { source ->
                val failure = assertFailsWith<DownloadException> { source.openDownload(offer(source)) }
                assertEquals(DownloadFailure.CONNECTION, failure.failure); assertEquals(cause, failure.technicalCause)
            }
    }
}
