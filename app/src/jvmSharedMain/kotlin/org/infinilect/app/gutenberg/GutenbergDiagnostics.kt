// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 SirOtter0 and INFINILECT contributors.
package org.infinilect.app.gutenberg

import io.ktor.client.plugins.HttpRequestTimeoutException
import io.ktor.client.network.sockets.ConnectTimeoutException
import io.ktor.http.*
import java.net.*
import java.io.IOException
import java.nio.channels.UnresolvedAddressException
import java.security.cert.CertificateException
import javax.net.ssl.SSLException
import kotlinx.coroutines.CancellationException
import org.infinilect.app.discovery.*
import org.infinilect.app.downloads.*
import org.infinilect.app.reader.EpubException
import org.infinilect.app.reader.EpubFailure

internal enum class GutenbergStage { ROOT, SEARCH, BROWSE, PAGINATION, DETAIL, RIGHTS, EPUB, THUMBNAIL }
internal enum class GutenbergParsingStage { HTTP, HEADERS, BODY, JSON, DOCUMENT, SEARCH_LINK, COMPLETE }
/** No URL/query/body/message is stored. Endpoint labels are fixed, never remote input. */
internal data class GutenbergDiagnostic(
    val stage: GutenbergStage,
    val parsing: GutenbergParsingStage,
    val status: Int?,
    val durationMillis: Long,
    val failure: CatalogErrorKind?,
    val exceptionClass: String?,
    val causeClass: String?,
    val cancelled: Boolean,
) {
    val host get() = GUTENBERG_HOST
    val path get() = when(stage) {
        GutenbergStage.ROOT -> "/opds/"
        GutenbergStage.SEARCH -> "/opds/search"
        GutenbergStage.BROWSE -> "/opds/{list}"
        GutenbergStage.PAGINATION -> "/opds/{list}/{page}"
        GutenbergStage.DETAIL -> "/opds/publications"
        GutenbergStage.RIGHTS -> "/cache/epub/{id}/record.rdf"
        GutenbergStage.EPUB -> "/cache/epub/{id}/book.epub"
        GutenbergStage.THUMBNAIL -> "/cache/epub/{id}/cover.jpg"
    }
}

/** An answer other than the requested document. */
internal class GutenbergHttpException(val status: Int) : CatalogSourceException(gutenbergHttpKind(status))

internal fun gutenbergErrorKind(error: Exception): CatalogErrorKind {
    if(error is CatalogSourceException) return error.kind
    val chain=generateSequence(error as Throwable?) { it.cause }.take(8).toList()
    return when {
        chain.any { it is SSLException || it is CertificateException } -> CatalogErrorKind.TLS
        chain.any { it is HttpRequestTimeoutException || it is ConnectTimeoutException || it is SocketTimeoutException || it is io.ktor.client.network.sockets.SocketTimeoutException } -> CatalogErrorKind.TIMEOUT
        chain.any { it is UnknownHostException || it is ConnectException || it is NoRouteToHostException || it is UnresolvedAddressException || it is IOException } -> CatalogErrorKind.CONNECTION
        error is CancellationException -> CatalogErrorKind.CANCELLED
        else -> CatalogErrorKind.INTERNAL
    }
}
/** What the download journal may know: a failure, an HTTP status and a technical cause. */
internal fun gutenbergDownloadError(error: Exception): DownloadException {
    val chain=generateSequence(error as Throwable?) { it.cause }.take(8).toList()
    chain.firstNotNullOfOrNull { it as? DownloadException }?.let { return it }
    when(chain.firstNotNullOfOrNull { it as? EpubException }?.failure) {
        EpubFailure.LIMIT -> return DownloadException(DownloadFailure.LIMIT)
        EpubFailure.TRANSFER -> return DownloadException(DownloadFailure.INCOMPLETE)
        else -> Unit
    }
    chain.firstNotNullOfOrNull { it as? GutenbergHttpException }?.let { return DownloadException(DownloadFailure.HTTP,it.status) }
    return when((error as? CatalogSourceException)?.kind) {
        CatalogErrorKind.HTTP_RATE_LIMITED -> DownloadException(DownloadFailure.HTTP,429) // Still waiting: no new request was sent.
        CatalogErrorKind.NOT_AUTHORIZED -> DownloadException(DownloadFailure.RIGHTS_UNVERIFIED)
        CatalogErrorKind.RESPONSE_FORMAT, CatalogErrorKind.INVALID_OPDS, CatalogErrorKind.INVALID_JSON -> DownloadException(DownloadFailure.INVALID,technicalCause=DownloadCause.INVALID_DATA)
        CatalogErrorKind.TIMEOUT -> DownloadException(DownloadFailure.CONNECTION,technicalCause=DownloadCause.TIMEOUT)
        else -> if(chain.any { it is UnresolvedAddressException }) DownloadException(DownloadFailure.CONNECTION,technicalCause=DownloadCause.DNS)
            else downloadError(chain.firstNotNullOfOrNull { it as? IOException } ?: error,DownloadFailure.CONNECTION)
    }
}
/** Seconds to leave the service alone: as long as it asks, a minute when it does not say, a day at most.
 * A date is compared with the service's own clock, not with the device's. */
internal fun gutenbergPauseSeconds(status: Int, headers: Headers): Long? {
    val requested=headers[HttpHeaders.RetryAfter]?.trim()
    if(status != 429 && (status != 503 || requested == null)) return null
    fun date(value: String?) = try { value?.fromHttpToGmtDate()?.timestamp } catch (_: Exception) { null }
    val seconds=when {
        requested == null -> null
        Regex("[0-9]{1,64}").matches(requested) -> requested.toLongOrNull() ?: Long.MAX_VALUE
        else -> date(requested)?.let { (it - (date(headers[HttpHeaders.Date]) ?: System.currentTimeMillis())) / 1_000 }
    }
    return (seconds ?: 60).coerceIn(1,86_400)
}
internal fun gutenbergHttpKind(status: Int): CatalogErrorKind = when(status) {
    in 300..399 -> CatalogErrorKind.REDIRECT
    403 -> CatalogErrorKind.HTTP_FORBIDDEN
    429 -> CatalogErrorKind.HTTP_RATE_LIMITED
    else -> CatalogErrorKind.HTTP_ERROR
}
internal fun gutenbergDiagnostic(stage: GutenbergStage, parsing: GutenbergParsingStage, status: Int?, started: Long, error: Exception? = null): GutenbergDiagnostic =
    GutenbergDiagnostic(stage, parsing, status, ((System.nanoTime()-started)/1_000_000).coerceAtLeast(0),
        error?.let(::gutenbergErrorKind), error?.javaClass?.name?.take(160), error?.cause?.javaClass?.name?.take(160), error is CancellationException)
internal fun reportGutenberg(diagnostics: (GutenbergDiagnostic)->Unit, diagnostic: GutenbergDiagnostic) {
    runCatching { diagnostics(diagnostic) }
}
