// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 SirOtter0 and INFINILECT contributors.
package org.infinilect.app.gutenberg

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.request.*
import java.net.UnknownHostException
import java.nio.file.*
import kotlin.coroutines.ContinuationInterceptor
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.infinilect.app.*
import org.infinilect.app.collections.*
import org.infinilect.app.discovery.*
import org.infinilect.app.downloads.*
import org.infinilect.app.epub.FileEpubPreparer
import org.infinilect.app.progress.*
import org.infinilect.app.reader.*
import org.infinilect.core.*
import kotlin.test.*

/** Library, History, progress and downloads of a whole session, with their real stores and a scripted service. */
class GutenbergLibraryTest {
    /** What v0.1.x stored from its catalog-only Gutenberg results. */
    private val saved = PublicationSnapshot(WORK, "Frankenstein; Or, The Modern Prometheus", PublicationType.BOOK, listOf("Shelley, Mary Wollstonecraft"), listOf("en"), "https://www.gutenberg.org/ebooks/84", null)
    private fun <T> value(result: LocalStoreResult<T>) = assertIs<LocalStoreResult.Success<T>>(result).value

    private fun session(answer: suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData? = { null }, block: suspend CoroutineScope.(Session) -> Unit) = runBlocking {
        val root = Files.createTempDirectory("gutenberg-library")
        fun collections() = SqlCollectionsStore({ JdbcSqliteDriver("jdbc:sqlite:${root.resolve(COLLECTIONS_DATABASE_NAME)}", collectionsJdbcProperties()).also(::initializeCollectionsSchema) })
        collections().let { earlier -> value(earlier.library.put(saved, 1)); earlier.close() } // A different run of the application.
        val service = GutenbergService(answer).also { it.epub = gutenbergEpub() }; val source = GutenbergSource(service.engine); val stores = collections()
        val epub = FileEpubPreparer(root.resolve("epub"), validateDocument = { document, _, publication -> validateGutenbergEpub(document, publication) })
        val others = OfflineFixtureOwner(root, OfflineFixtureSource())
        val downloads = OfflineDownloads(FileOfflineDownloads(root.resolve("retained"), listOf(source), downloadValidator(others.text, epub, others.pages, others.pdf)), coroutineContext[ContinuationInterceptor] as CoroutineDispatcher)
        val progress = ProgressPersistence(FileReadingProgressStore(root.resolve("progress")))
        val owner = ApplicationSources(listOf(SourceOption("Project Gutenberg", source, epubReadingEnabled = true)), collections = ApplicationCollections(stores.library, stores.history),
            progress = progress, epubPreparer = epub, downloads = downloads) { source.close() }
        val app = ApplicationSession(owner, this); owner.attach(app)
        try { block(Session(app, service, stores, downloads, root)) }
        finally { owner.close(); owner.awaitProgressClosed(); downloads.close(); downloads.awaitClosed(); source.awaitClosed(); stores.close(); others.close(); root.toFile().deleteRecursively() }
    }
    private class Session(val app: ApplicationSession, val service: GutenbergService, val stores: SqlCollectionsStore, val downloads: OfflineDownloads, val root: Path) {
        suspend fun settled() = withTimeout(20_000) { app.opening.first { it !is OpenPublicationState.Loading && it !is OpenPublicationState.Idle } }
    }

    @Test fun aBookSavedByAnEarlierVersionOpensUnderTheSameIdentity() = session { session ->
        val entry = assertNotNull(value(session.stores.library.get(WORK)))
        session.app.openSaved(entry.publication)
        val ready = assertIs<OpenPublicationState.EpubReady>(session.settled())
        assertEquals(WORK, ready.publication.id); assertEquals(ReadingProgressId(WORK, "pg84-images-3.epub", PublicationFormat.EPUB), ready.reader.progressId)
        session.app.back(); withTimeout(5_000) { while (value(session.stores.history.listRecent()).isEmpty()) delay(10) }
        assertEquals(WORK, value(session.stores.history.listRecent()).single().publication.id)
        assertEquals(entry.addedAtEpochMillis, assertNotNull(value(session.stores.library.get(WORK))).addedAtEpochMillis)
    }
    @Test fun aKeptBookOpensWhenTheServiceCannotBeReached() {
        var online = true
        session({ if (online) null else throw UnknownHostException("www.gutenberg.org") }) { session ->
            withTimeout(5_000) { session.downloads.catalogue.first { it.loaded } }
            session.downloads.enqueue(session.downloads.offers(WORK).single())
            withTimeout(20_000) { session.downloads.available.first { WORK in it } }
            online = false; val requests = session.service.requests.size
            session.app.openSaved(saved); assertIs<OpenPublicationState.EpubReady>(session.settled())
            assertEquals(requests, session.service.requests.size); session.app.back()
            session.downloads.remove(WORK); withTimeout(5_000) { session.downloads.available.first { WORK !in it } }
            session.app.openSaved(saved)
            assertEquals(catalogFailureMessage("Project Gutenberg", CatalogErrorKind.CONNECTION), assertIs<OpenPublicationState.Error>(session.settled()).userMessage)
            assertNotNull(value(session.stores.library.get(WORK)), "Removing a file does not remove the book")
        }
    }
    @Test fun aWorkThatCannotBeAcquiredExplainsItselfAndLeavesNoTrace() {
        fun refused(kind: CatalogErrorKind, prepare: GutenbergService.() -> Unit, answer: suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData? = { null }) = session(answer) { session ->
            session.service.prepare(); session.app.openSaved(saved)
            assertEquals(catalogFailureMessage("Project Gutenberg", kind), assertIs<OpenPublicationState.Error>(session.settled()).userMessage)
            session.app.back(); assertTrue(value(session.stores.history.listRecent()).isEmpty())
            assertTrue(session.downloads.catalogue.value.entries.isEmpty())
        }
        refused(CatalogErrorKind.NOT_AUTHORIZED, { records = mapOf("84" to record(rights = COPYRIGHTED)) })
        refused(CatalogErrorKind.NOT_AUTHORIZED, { works = mapOf("84" to book(acquisition = pageLink("84"))) })
        refused(CatalogErrorKind.NOT_AUTHORIZED, { epub = gutenbergEpub(rights = COPYRIGHTED) })
        refused(CatalogErrorKind.HTTP_RATE_LIMITED, {}) { if (it.url.encodedPath.endsWith(".epub")) failing(429) else null }
    }
}
