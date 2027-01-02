// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 SirOtter0 and INFINILECT contributors.
package org.infinilect.app.gutenberg

import io.ktor.client.engine.mock.*
import io.ktor.client.request.*
import io.ktor.http.*
import io.ktor.utils.io.*
import java.io.IOException
import java.nio.file.*
import kotlinx.coroutines.*
import kotlinx.coroutines.CancellationException
import org.infinilect.app.acquisition.DirectResourceLoader
import org.infinilect.app.downloads.*
import org.infinilect.app.epub.*
import org.infinilect.app.progress.FileReadingProgressStore
import org.infinilect.app.progress.ProgressPersistence
import org.infinilect.app.reader.*
import org.infinilect.app.reader.epub.*
import org.infinilect.core.*
import kotlin.test.*

internal fun gutenbergEpub(identifier: String = "http://www.gutenberg.org/84", rights: String? = US_PUBLIC_DOMAIN, change: EpubFixture.() -> Unit = {}): ByteArray = EpubFixture().apply {
    opf { it.replace("urn:synthetic:foundation", identifier).replace("<dc:rights>Original test fixture</dc:rights>", rights?.let { text -> "<dc:rights>$text</dc:rights>" }.orEmpty()) }
    change()
}.zip()

/** The real adapter, preparer, reader and retained files, against a scripted local service. */
class GutenbergOfflineTest {
    private class Owner(val service: GutenbergService, val root: Path = Files.createTempDirectory("gutenberg-offline")) {
        val source = GutenbergSource(service.engine)
        private val others = OfflineFixtureOwner(root, OfflineFixtureSource())
        val epub = FileEpubPreparer(root.resolve("epub"), validateDocument = { document, _, publication -> validateGutenbergEpub(document, publication) })
        private val stores = mutableListOf<FileOfflineDownloads>()
        fun store(free: (Path) -> Long = { Long.MAX_VALUE }) = FileOfflineDownloads(root.resolve("retained"), listOf(source),
            downloadValidator(others.text, epub, others.pages, others.pdf), freeSpace = free).also { stores += it }
        val kept get() = if (!Files.exists(root.resolve("retained"))) emptyList() else Files.list(root.resolve("retained")).use { files ->
            files.map { it.fileName.toString() }.filter { it.endsWith(".part") || it.endsWith(".payload") }.toList() }
        suspend fun close() {
            stores.forEach { it.close() }; epub.close(); epub.awaitClosed(); others.close(); source.close(); source.awaitClosed()
            root.toFile().deleteRecursively()
        }
    }
    private fun service(epub: ByteArray = gutenbergEpub(), answer: suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData? = { null }) =
        GutenbergService(answer).also { it.epub = epub }
    private fun GutenbergService.files() = paths.count { it.endsWith(".epub") }
    private fun run(service: GutenbergService, block: suspend CoroutineScope.(Owner) -> Unit) = runBlocking { val owner = Owner(service); try { block(owner) } finally { owner.close() } }
    private suspend fun FileOfflineDownloads.fetch() = download(pending(offers(WORK).single()), {}, {})

    @Test fun aBookIsFoundReadKeptAndReopenedWithoutTheServiceAtTheSamePlace() = run(service()) { owner ->
        val service = owner.service; val source = owner.source
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default); val places = owner.root.resolve("progress")
        val place = ReadingProgressId(WORK, EPUB_RESOURCE.key, PublicationFormat.EPUB)
        try {
            val found = source.search("books").publications.single(); assertEquals(WORK, found.id); assertTrue(found.resources.isEmpty())
            val publication = assertNotNull(source.catalogInfo(found.id).metadata); assertEquals(0, service.files())
            val document = owner.epub.prepare(publication, publication.resources.single(), DirectResourceLoader(source))
            val writer = ProgressPersistence(FileReadingProgressStore(places)); val reader = EpubReaderController(document, place, scope, persistence = writer)
            try { reader.initialize(null); val ready = reader.state.value as EpubReaderState.Ready; reader.presented(ready.ticket); reader.report(ready.ticket, 0, 1); reader.flush() }
            finally { reader.close(); writer.close(); writer.awaitClosed(); document.close() }
            val saved = assertNotNull(FileReadingProgressStore(places).get(place))

            var store = owner.store(); store.load()
            val kept = store.fetch(); assertEquals(DownloadStatus.DOWNLOADED, kept.status); assertEquals(service.epub.size.toLong(), kept.size); assertEquals(2, service.files())
            store.close(); source.close(); source.awaitClosed(); val requests = service.requests.size

            store = owner.store(); assertEquals(DownloadStatus.DOWNLOADED, store.load().entries.single().status)
            val copy = assertNotNull(store.acquire(WORK))
            try {
                assertEquals(publication, copy.publication); assertContentEquals(service.epub, copy.loader.load(EPUB_RESOURCE).readAll())
                val offline = owner.epub.prepare(copy.publication, EPUB_RESOURCE, copy.loader); val again = EpubReaderController(offline, place, scope)
                try { again.initialize(saved); val ready = again.state.value as EpubReaderState.Ready; assertEquals(saved.locator, ready.chapter.locator(ready.initialPosition.first, ready.initialPosition.second)) }
                finally { again.close(); offline.close() }
            } finally { copy.close() }
            assertEquals(requests, service.requests.size)
            store.remove(WORK); assertNull(store.acquire(WORK)); assertTrue(owner.kept.isEmpty()); assertEquals(saved, FileReadingProgressStore(places).get(place))
        } finally { scope.cancel() }
    }

    @Test fun aFileThatContradictsItsWorkIsNeitherOpenedNorKept() {
        val wrong = mapOf(
            "not an EPUB" to "<html>Moved</html>".toByteArray(),
            "another work" to gutenbergEpub("http://www.gutenberg.org/8086"),
            "another work, newer address" to gutenbergEpub("https://www.gutenberg.org/ebooks/8086"),
            "copyright notice inside" to gutenbergEpub(rights = COPYRIGHTED),
            "one of two notices" to gutenbergEpub(rights = "$US_PUBLIC_DOMAIN</dc:rights><dc:rights>$COPYRIGHTED"),
            "remote content" to gutenbergEpub { change("OPS/chapter.xhtml") { it.replace("</body>", "<img src=\"https://example.org/remote.png\"/></body>") } },
        )
        for ((name, file) in wrong) run(service(file)) { owner ->
            val store = owner.store(); store.load()
            // A notice that reserves rights is not a damaged file, and is not reported as one.
            val reason = if ("notice" in name) DownloadFailure.RIGHTS_UNVERIFIED else DownloadFailure.INVALID
            assertEquals(reason, assertFailsWith<DownloadException>(name) { store.fetch() }.failure, name)
            assertEquals(DownloadStatus.ERROR, store.settle(WORK, DownloadStatus.ERROR, reason)?.status)
            assertNull(store.acquire(WORK)); assertTrue(owner.kept.isEmpty(), name)
            assertFailsWith<EpubException>(name) { owner.epub.prepare(assertNotNull(owner.source.getPublication(WORK)), EPUB_RESOURCE, DirectResourceLoader(owner.source)).close() }
        }
    }
    @Test fun aFileThatSaysNothingAboutItselfIsNotAContradiction() {
        for (file in listOf(gutenbergEpub(rights = null), gutenbergEpub("urn:uuid:0", "Public domain in the USA"), gutenbergEpub("https://www.gutenberg.org/84"))) run(service(file)) { owner ->
            val store = owner.store(); store.load(); assertEquals(DownloadStatus.DOWNLOADED, store.fetch().status)
        }
    }

    @Test fun cancelledInterruptedAndIncompleteTransfersLeaveNothingAndCanBeRetried() {
        val file = gutenbergEpub()
        for ((mode, expected) in listOf("cancelled" to null, "interrupted" to DownloadFailure.CONNECTION, "short" to DownloadFailure.INCOMPLETE, "busy" to DownloadFailure.HTTP)) {
            val entered = CompletableDeferred<Unit>(); var broken = true
            val service = service(file) { request ->
                if (!broken || !request.url.encodedPath.endsWith(".epub")) return@service null
                if (mode == "busy") return@service failing(503)
                val body = ByteChannel(autoFlush = true); body.writeFully(file, 0, 100)
                when (mode) { "cancelled" -> Unit; "interrupted" -> body.cancel(IOException("Synthetic reset")); else -> body.flushAndClose() }
                entered.complete(Unit)
                respond(body, headers = headersOf(HttpHeaders.ContentType to listOf("application/epub+zip"), HttpHeaders.ContentLength to listOf("${file.size}")))
            }
            run(service) { owner ->
                val store = owner.store(); store.load()
                val row = store.pending(store.offers(WORK).single())
                if (expected == null) {
                    val transferring = CompletableDeferred<Unit>()
                    val job = launch { store.download(row, {}, { transferring.complete(Unit) }) }
                    withTimeout(5_000) { entered.await(); transferring.await() }; withTimeout(5_000) { job.cancelAndJoin() }
                } else assertEquals(expected, assertFailsWith<DownloadException>(mode) { store.download(row, {}, {}) }.failure, mode)
                store.settle(WORK, if (expected == null) DownloadStatus.CANCELLED else DownloadStatus.ERROR, expected)
                assertNull(store.acquire(WORK), mode); assertTrue(owner.kept.isEmpty(), mode)
                broken = false; assertEquals(DownloadStatus.DOWNLOADED, store.fetch().status, mode); assertEquals(2, service.files(), "One transfer per attempt, never an automatic one: $mode")
            }
        }
    }

    @Test fun spaceIsCheckedWithThePublishedSizeAndAgainWithTheRealOne() {
        val reserve = 8L * 1024 * 1024; val file = gutenbergEpub()
        fun refusal(free: Long, length: String?) : Pair<DownloadFailure, Int> {
            val service = service(file); service.works = mapOf("84" to book(acquisition = epubLink("84", length))); var failure: DownloadFailure? = null
            run(service) { owner -> val store = owner.store { free }; store.load(); failure = assertFailsWith<DownloadException> { store.fetch() }.failure; assertTrue(owner.kept.isEmpty()) }
            return assertNotNull(failure) to service.files()
        }
        assertEquals(DownloadFailure.SPACE to 0, refusal(reserve + 3 * 440_208 - 1, "440208"), "Too small for the published size: nothing is asked")
        assertEquals(DownloadFailure.SPACE to 1, refusal(reserve + 3 * 100, "100"), "The real file is larger than published")
        assertEquals(DownloadFailure.SPACE to 0, refusal(reserve + 3 * 440_208, null), "Without a published size the largest file is assumed")
        run(service(file).also { it.works = mapOf("84" to book(acquisition = epubLink("84", "100"))) }) { owner ->
            val store = owner.store { reserve + 3 * file.size }; store.load()
            val sizes = mutableListOf<Long?>(); val row = store.pending(store.offers(WORK).single()); assertNull(row.size, "A published size is never treated as the real one")
            assertEquals(file.size.toLong(), store.download(row, {}, { sizes += it.total }).size); assertEquals(setOf<Long?>(file.size.toLong()), sizes.toSet())
        }
    }
    @Test fun aFileBeyondTheReaderIsRefusedBeforeItIsReceived() {
        val service = service { request -> if (!request.url.encodedPath.endsWith(".epub")) null else
            respond(ByteChannel(), headers = headersOf(HttpHeaders.ContentType to listOf("application/epub+zip"), HttpHeaders.ContentLength to listOf("${GUTENBERG_EPUB_BYTES + 1}"))) }
        run(service) { owner ->
            val store = owner.store(); store.load(); assertEquals(DownloadFailure.LIMIT, assertFailsWith<DownloadException> { store.fetch() }.failure)
            val error = assertFailsWith<EpubException> { owner.epub.prepare(assertNotNull(owner.source.getPublication(WORK)), EPUB_RESOURCE, DirectResourceLoader(owner.source)) }
            assertEquals(EpubFailure.LIMIT, error.failure)
        }
    }
    @Test fun aKeptBookIsNotTransferredTwice() = run(service()) { owner ->
        val store = owner.store(); store.load(); store.fetch()
        assertEquals(DownloadFailure.BUSY, assertFailsWith<DownloadException> { store.fetch() }.failure)
        assertEquals(1, owner.service.files()); assertEquals(1, store.snapshot().entries.size)
    }
}
