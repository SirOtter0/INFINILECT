// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 SirOtter0 and INFINILECT contributors.
package org.infinilect.app.gutenberg

import io.ktor.client.HttpClient
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.plugins.*
import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.http.*
import io.ktor.utils.io.*
import java.io.ByteArrayOutputStream
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.*
import org.infinilect.app.covers.CoverArtwork
import org.infinilect.app.covers.decodeCoverThumbnail
import org.infinilect.app.discovery.*
import org.infinilect.app.downloads.*
import org.infinilect.app.media.rasterDimensions
import org.infinilect.app.network.PROJECT_USER_AGENT
import org.infinilect.app.network.platformHttpEngine
import org.infinilect.app.reader.EpubException
import org.infinilect.app.reader.EpubFailure
import org.infinilect.app.search.SearchException
import org.infinilect.core.*

internal data class GutenbergHttpEvidence(val url: String, val status: Int) {
    val consumedBytes = AtomicLong()
}
private const val ROOT_MILLIS = 3_600_000L // The service itself regenerates this page once a day.
private const val WORK_MILLIS = 300_000L
private const val COVER_BYTES = 512L * 1024
private const val EPUB_TYPE = "application/epub+zip"
private val OPDS_TYPES = setOf("application/opds+json", "application/opds-publication+json", "application/json")
private val RECORD_TYPES = setOf("application/rdf+xml", "application/xml", "text/xml")

/** Ktor ends a channel whose connection broke like one that finished, unless its cause is asked for. */
private suspend fun ByteReadChannel.next(buffer: ByteArray, offset: Int, length: Int): Int =
    readAvailable(buffer, offset, length).also { count -> if (count < 0) closedCause?.let { throw it } }

/** Project Gutenberg through its official OPDS 2 service (docs/GUTENBERG.md).
 *
 * Every request follows a user action. Catalog requests run one at a time; nothing is retried,
 * redirected or prefetched, and a pause requested by the service applies to all of them. A work
 * can be acquired only while its official record states that it is in the public domain in the USA.
 * The application owns the client and its engine. */
internal class GutenbergSource(
    private val engine: HttpClientEngine = platformHttpEngine(),
    private val observe: (GutenbergHttpEvidence) -> Unit = {},
    private val diagnostics: (GutenbergDiagnostic) -> Unit = {},
    private val now: () -> Long = { System.nanoTime() / 1_000_000 },
    private val stallMillis: Long = 30_000,
) : PublicationSource, DiscoverySource, CatalogPublicationSource, OfflineDownloadProvider, AutoCloseable {
    override val id = GUTENBERG_ID
    override val downloadSourceId = id
    override val catalogRoot = CatalogSection(id, "catalog", "Project Gutenberg", CatalogSectionKind.ROOT)
    override val marksAvailability = true
    override val typingPauseMillis = 1_200L // One search per title typed, not one per word.
    private val catalogGate = Mutex()
    private val coverGate = Semaphore(1)
    private val transferGate = Semaphore(2) // One work being opened and one download.
    private val closed = AtomicBoolean()
    private val lifetime = SupervisorJob()
    private val shutdown = CompletableDeferred<Unit>()
    private val resumeAt = AtomicLong(Long.MIN_VALUE)
    private val client = HttpClient(engine) {
        followRedirects = false; expectSuccess = false
        install(HttpTimeout) { connectTimeoutMillis = 5_000; requestTimeoutMillis = 15_000; socketTimeoutMillis = 15_000 }
    }
    // Guarded by catalogGate. Nothing received from the catalog is written to disk.
    private var root: Pair<Long, GutenbergRoot>? = null
    private val works = linkedMapOf<String, KnownWork>()
    private val covers = linkedMapOf<PublicationId, String>() // Guarded by itself.

    private class KnownWork(val work: GutenbergWork?, record: GutenbergRecord?, val at: Long) {
        val rights = record?.rights ?: CatalogRightsState.UNKNOWN
        val authorized = work?.epubState == CatalogEpubState.ADVERTISED && rights == CatalogRightsState.US_PUBLIC_DOMAIN
        val publication = work?.entry?.publication?.let { it.copy(rights = record?.statement, resources = if (authorized) listOf(epub(it.id)) else emptyList()) }
    }

    // Requests
    /** Each caller owns its child, and closing the source ends them all. Requests, their cancellation
     * and their cleanup stay on IO: Android's HTTP stack must never be disconnected from the UI thread. */
    private suspend fun <T> operation(block: suspend () -> T): T {
        check(!closed.get()) { "Gutenberg source is closed." }
        currentCoroutineContext().ensureActive()
        val request = CoroutineScope(currentCoroutineContext() + lifetime + Dispatchers.IO).async { check(!closed.get()); block() }
        try { return request.await() } finally {
            if (!request.isCompleted) withContext(NonCancellable + Dispatchers.IO) { request.cancelAndJoin() }
        }
    }
    private suspend fun <T> catalog(block: suspend () -> T): T = operation { catalogGate.withLock { block() } }

    private inner class Trace(private val stage: GutenbergStage) {
        private val started = System.nanoTime()
        private var reported = false
        var status: Int? = null
        var parsing = GutenbergParsingStage.HTTP
        fun report(failure: Exception? = null) {
            if (reported) return
            reported = true; reportGutenberg(diagnostics, gutenbergDiagnostic(stage, parsing, status, started, failure))
        }
    }
    private suspend fun <T> traced(stage: GutenbergStage, block: suspend (Trace) -> T): T {
        val trace = Trace(stage)
        try { return block(trace).also { trace.report() } }
        catch (error: Exception) { throw failure(error, trace.parsing).also { trace.report(it) } }
    }
    /** Keeps real cancellation apart from a transport that gave up by itself. */
    private suspend fun failure(error: Exception, parsing: GutenbergParsingStage): Exception = when {
        error is CancellationException && !currentCoroutineContext().isActive -> error
        error is CatalogSourceException || error is EpubException -> error
        error is IllegalArgumentException && parsing != GutenbergParsingStage.HTTP -> CatalogSourceException(CatalogErrorKind.RESPONSE_FORMAT, error)
        else -> CatalogSourceException(gutenbergErrorKind(error), error)
    }
    private suspend fun <T> exchange(trace: Trace, url: String, accept: String, adjust: HttpTimeoutConfig.() -> Unit = {}, block: suspend (HttpResponse, GutenbergHttpEvidence) -> T): T {
        if (now() < resumeAt.get()) throw CatalogSourceException(CatalogErrorKind.HTTP_RATE_LIMITED)
        return client.prepareGet(url) {
            header(HttpHeaders.UserAgent, PROJECT_USER_AGENT); header(HttpHeaders.Accept, accept); header(HttpHeaders.AcceptEncoding, "identity")
            timeout(adjust)
        }.execute { response ->
            val evidence = GutenbergHttpEvidence(url, response.status.value).also(observe)
            trace.status = response.status.value
            if (response.status.value != 200) {
                gutenbergPauseSeconds(response.status.value, response.headers)?.let { seconds -> resumeAt.updateAndGet { maxOf(it, now() + seconds * 1_000) } }
                throw GutenbergHttpException(response.status.value)
            }
            trace.parsing = GutenbergParsingStage.HEADERS
            block(response, evidence)
        }
    }
    /** Checks the representation and returns its declared length. */
    private fun declared(response: HttpResponse, types: Set<String>): Long? {
        fun malformed(): Nothing = throw InvalidOpdsException(kind = CatalogErrorKind.RESPONSE_FORMAT)
        val type = try { ContentType.parse(response.headers[HttpHeaders.ContentType] ?: "") } catch (_: Exception) { malformed() }
        if (type.withoutParameters().toString().lowercase() !in types || type.parameters.any { it.name.lowercase() != "charset" || it.value.lowercase() != "utf-8" }) malformed()
        if (response.headers[HttpHeaders.ContentEncoding]?.trim()?.lowercase().let { it != null && it != "identity" }) malformed()
        return response.headers[HttpHeaders.ContentLength]?.let { length -> length.takeIf { Regex("[0-9]{1,18}").matches(it) }?.toLong()?.takeIf { it > 0 } ?: malformed() }
    }
    private suspend fun body(trace: Trace, response: HttpResponse, evidence: GutenbergHttpEvidence, types: Set<String>, maximum: Long): ByteArray {
        val length = declared(response, types)
        if (length != null && length > maximum) throw InvalidOpdsException(kind = CatalogErrorKind.RESPONSE_FORMAT)
        trace.parsing = GutenbergParsingStage.BODY
        val channel = response.bodyAsChannel()
        try {
            val output = ByteArrayOutputStream(); val buffer = ByteArray(8192)
            while (true) {
                currentCoroutineContext().ensureActive()
                val count = channel.next(buffer, 0, buffer.size)
                if (count < 0) break
                if (output.size() + count > (length ?: maximum)) throw InvalidOpdsException(kind = CatalogErrorKind.RESPONSE_FORMAT)
                evidence.consumedBytes.addAndGet(count.toLong()); output.write(buffer, 0, count)
            }
            if (length != null && length != output.size().toLong()) throw InvalidOpdsException(kind = CatalogErrorKind.RESPONSE_FORMAT)
            return output.toByteArray()
        } finally { channel.cancel(null) }
    }
    /** Null when the service says that the item does not exist. */
    private suspend fun document(stage: GutenbergStage, url: String, accept: String, types: Set<String>, maximum: Int): ByteArray? = traced(stage) { trace ->
        try { exchange(trace, url, accept) { response, evidence -> body(trace, response, evidence, types, maximum.toLong()) } }
        catch (error: GutenbergHttpException) { if (error.status == 404 && stage in setOf(GutenbergStage.DETAIL, GutenbergStage.RIGHTS)) null else throw error }
    }
    private suspend fun opds(stage: GutenbergStage, url: String) =
        document(stage, url, "application/opds+json, application/opds-publication+json, application/json", OPDS_TYPES, MAX_FEED_BYTES)
    private suspend fun <T> parse(stage: GutenbergStage, block: (() -> Unit) -> T): T = traced(stage) { trace ->
        trace.parsing = GutenbergParsingStage.DOCUMENT
        try {
            withContext(Dispatchers.Default) { val job = currentCoroutineContext().job; block { job.ensureActive() } }.also { trace.parsing = GutenbergParsingStage.COMPLETE }
        } catch (error: InvalidOpdsException) {
            if (error.kind == CatalogErrorKind.INVALID_JSON) trace.parsing = GutenbergParsingStage.JSON
            throw error
        }
    }

    // Catalog
    override suspend fun search(query: String, pageToken: String?): SearchPage =
        discover(DiscoveryRequest(normalizedQuery(query)), pageToken).let { page -> SearchPage(page.entries.map { it.publication }, page.nextToken) }

    override suspend fun discover(request: DiscoveryRequest, token: String?): DiscoveryPage {
        val section = request.section
        require(request.genre == null && (section == null || section.sourceId == id)) { "Not a request for this catalog." }
        if (section?.key == catalogRoot.key) {
            require(token == null)
            return catalog { start() }.let { remember(DiscoveryPage(it.popular, sections = it.sections)) }
        }
        val feed = if (section == null) GutenbergFeed.search(request.query, request.language) else GutenbergFeed.section(section.key, request.language)
        val page = token?.let(feed::page) ?: 1
        val stage = if (page > 1) GutenbergStage.PAGINATION else if (section == null) GutenbergStage.SEARCH else GutenbergStage.BROWSE
        val result = catalog {
            if (section == null && !start().searchable) throw InvalidOpdsException(kind = CatalogErrorKind.SEARCH_LINK)
            val bytes = opds(stage, feed.url(page)) ?: throw InvalidOpdsException()
            parse(stage) { cancelled -> GutenbergOpds2Parser.feed(bytes, feed, page, cancelled) }
        }
        return remember(DiscoveryPage(result.entries, if (result.next) feed.token(page + 1) else null, sections = result.sections, languageFiltered = result.languageApplied))
    }
    private suspend fun start(): GutenbergRoot {
        root?.let { (at, value) -> if (now() - at in 0..ROOT_MILLIS) return value }
        val bytes = opds(GutenbergStage.ROOT, GUTENBERG_ROOT) ?: throw InvalidOpdsException()
        return parse(GutenbergStage.ROOT) { GutenbergOpds2Parser.root(bytes, it) }.also { root = now() to it }
    }

    // One work
    private suspend fun resolve(id: PublicationId, fresh: Boolean = false): KnownWork {
        owned(id)
        return catalog {
            val known = works.remove(id.localId)?.takeIf { !fresh && now() - it.at in 0..WORK_MILLIS } ?: describe(id)
            works[id.localId] = known // Most recently used last.
            while (works.size > 16) works.remove(works.keys.first())
            known
        }
    }
    private suspend fun describe(id: PublicationId): KnownWork {
        val work = opds(GutenbergStage.DETAIL, GutenbergUrls.publication(id.localId))
            ?.let { bytes -> parse(GutenbergStage.DETAIL) { GutenbergOpds2Parser.work(bytes, id, it) } }
        // Rights are asked only for the one work being looked at, and only if it has a usable file.
        val record = if (work?.epubState != CatalogEpubState.ADVERTISED) null else
            document(GutenbergStage.RIGHTS, GutenbergUrls.record(id.localId), "application/rdf+xml", RECORD_TYPES, MAX_RECORD_BYTES)
                ?.let { bytes -> parse(GutenbergStage.RIGHTS) { GutenbergRights.read(bytes, id.localId, it) } }
        return KnownWork(work, record, now())
    }
    private fun owned(id: PublicationId) { require(id.sourceId == this.id); GutenbergUrls.identifier(id.localId) }
    private fun info(id: PublicationId, known: KnownWork): CatalogPublicationInfo {
        known.work?.let { remember(DiscoveryPage(listOf(it.entry))) }
        return CatalogPublicationInfo(null, known.work?.epubState ?: CatalogEpubState.UNAVAILABLE, known.work?.entry?.description, GutenbergUrls.canonical(id.localId),
            known.authorized, known.publication, known.rights, subjects = known.work?.entry?.subjects.orEmpty())
    }
    override suspend fun catalogInfo(id: PublicationId): CatalogPublicationInfo = info(id, resolve(id))
    override suspend fun refreshCatalogInfo(id: PublicationId): CatalogPublicationInfo = info(id, resolve(id, fresh = true))
    override suspend fun getPublication(publicationId: PublicationId): Publication? {
        val known = resolve(publicationId)
        if (known.work != null && !known.authorized) throw CatalogSourceException(CatalogErrorKind.NOT_AUTHORIZED)
        return known.publication
    }

    // Files
    override suspend fun loadResource(resource: PublicationResource): ResourceContent {
        owned(resource.publicationId); require(resource == epub(resource.publicationId)) { "Not a file of this source." }
        if (!resolve(resource.publicationId).authorized) throw CatalogSourceException(CatalogErrorKind.NOT_AUTHORIZED)
        return transfer(resource.publicationId)
    }
    override suspend fun downloadOffers(id: PublicationId): List<DownloadOffer> {
        owned(id)
        return downloading {
            val known = resolve(id)
            if (known.work?.epubState != CatalogEpubState.ADVERTISED) throw DownloadException(DownloadFailure.UNSUPPORTED_FORMAT)
            if (!known.authorized) throw DownloadException(DownloadFailure.RIGHTS_UNVERIFIED)
            listOf(DownloadOffer(checkNotNull(known.publication), epub(id), size = null, estimatedSize = known.work.length))
        }
    }
    override suspend fun openDownload(offer: DownloadOffer): ResourceContent {
        val content = downloading { loadResource(offer.resource) }
        return object : ResourceContent by content {
            override suspend fun read(buffer: ByteArray, offset: Int, length: Int) = downloading { content.read(buffer, offset, length) }
        }
    }
    private suspend fun <T> downloading(block: suspend () -> T): T = try { block() }
        catch (error: CancellationException) { throw error }
        catch (error: Exception) { throw gutenbergDownloadError(error) }

    /** The returned handle keeps its connection, and its place among two, until it is closed. */
    private suspend fun transfer(id: PublicationId): ResourceContent {
        check(!closed.get()) { "Gutenberg source is closed." }
        currentCoroutineContext().ensureActive()
        val ready = CompletableDeferred<ResourceContent>()
        val producer = CoroutineScope(lifetime + Dispatchers.IO).launch {
            try {
                transferGate.withPermit { traced(GutenbergStage.EPUB) { trace ->
                    exchange(trace, GutenbergUrls.epub(id.localId), EPUB_TYPE, { requestTimeoutMillis = 600_000; socketTimeoutMillis = stallMillis }) { response, evidence ->
                        val length = declared(response, setOf(EPUB_TYPE))
                        if (length != null && length > GUTENBERG_EPUB_BYTES) throw EpubException(EpubFailure.LIMIT)
                        trace.parsing = GutenbergParsingStage.BODY
                        val channel = response.bodyAsChannel(); val content = Transfer(channel, length, evidence)
                        try { trace.report(); if (ready.complete(content)) content.released.join() }
                        finally { content.close(); channel.cancel(null) }
                    }
                } }
            } catch (error: Exception) { ready.completeExceptionally(error) }
        }
        producer.invokeOnCompletion { ready.completeExceptionally(it ?: CancellationException("Gutenberg source is closed.")) }
        var delivered = false
        try { return ready.await().also { currentCoroutineContext().ensureActive(); delivered = true } }
        finally { if (!delivered) withContext(NonCancellable + Dispatchers.IO) { ready.cancel(); producer.cancelAndJoin() } }
    }
    private inner class Transfer(private val channel: ByteReadChannel, override val sizeBytes: Long?, private val evidence: GutenbergHttpEvidence) : ResourceContent {
        private val open = AtomicBoolean(true)
        private var consumed = 0L
        val released = CompletableDeferred<Unit>()
        override suspend fun read(buffer: ByteArray, offset: Int, length: Int): Int = withContext(Dispatchers.IO) {
            require(offset in 0..buffer.size && length in 0..buffer.size - offset)
            check(open.get()) { "This file is closed." }
            if (length == 0) return@withContext 0
            val count = try { withTimeoutOrNull(stallMillis) { channel.next(buffer, offset, length) } }
                catch (error: Exception) { throw failure(error, GutenbergParsingStage.HTTP) }
                ?: throw CatalogSourceException(CatalogErrorKind.TIMEOUT)
            if (count > 0) { consumed += count; evidence.consumedBytes.addAndGet(count.toLong()) }
            if (consumed > GUTENBERG_EPUB_BYTES) throw EpubException(EpubFailure.LIMIT)
            if (sizeBytes != null && (consumed > sizeBytes || count < 0 && consumed != sizeBytes)) throw EpubException(EpubFailure.TRANSFER)
            count
        }
        override fun close() { if (open.compareAndSet(true, false)) released.complete(Unit) }
    }

    // Covers
    private fun remember(page: DiscoveryPage): DiscoveryPage = page.also { synchronized(covers) {
        if (!closed.get()) for (entry in page.entries) entry.thumbnail?.let { url ->
            covers.remove(entry.publication.id); covers[entry.publication.id] = url
            while (covers.size > 100) covers.remove(covers.keys.first())
        }
    } }
    /** Only a JPEG address published for this work, never one guessed from its number. It does not
     * wait for the catalog nor hold it: a slow image is no reason to delay a search. */
    internal suspend fun coverThumbnail(id: PublicationId): CoverArtwork? {
        owned(id)
        val url = synchronized(covers) { covers.remove(id)?.also { covers[id] = it } } ?: return null
        return operation { coverGate.withPermit { traced(GutenbergStage.THUMBNAIL) { trace ->
            val encoded = exchange(trace, url, "image/jpeg", { requestTimeoutMillis = 3_000; socketTimeoutMillis = 3_000 }) { response, evidence -> body(trace, response, evidence, setOf("image/jpeg"), COVER_BYTES) }
            val (width, height) = rasterDimensions(encoded, "image/jpeg", currentCoroutineContext().job)
            require(width <= 512 && height <= 768)
            CoverArtwork(null, decodeCoverThumbnail(encoded, "image/jpeg"))
        } } }
    }

    override fun close() {
        if (!closed.compareAndSet(false, true)) return
        synchronized(covers) { covers.clear() }
        // One close task per source (CAS above), independent of the disappearing UI job.
        // Close rejects new requests immediately; cancellation/transport release happen on IO.
        CoroutineScope(Dispatchers.IO).launch {
            try { lifetime.cancel() } finally { try { client.close() } finally { engine.close() } }
            lifetime.join()
        }.invokeOnCompletion { failure ->
            if (failure == null) shutdown.complete(Unit) else shutdown.completeExceptionally(failure)
        }
    }
    internal suspend fun awaitClosed() { shutdown.await() }

    private companion object {
        /** No revision: the service publishes none that changes with the file. */
        fun epub(id: PublicationId) = PublicationResource(id, GutenbergUrls.epubKey(id.localId), PublicationFormat.EPUB, EPUB_TYPE)
    }
}
