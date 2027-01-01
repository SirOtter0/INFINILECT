// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 SirOtter0 and INFINILECT contributors.
package org.infinilect.app.gutenberg

import io.ktor.client.engine.mock.*
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.*
import java.util.Collections
import org.infinilect.core.*

internal val WORK = PublicationId(GUTENBERG_ID, "84")
internal val EPUB_RESOURCE = PublicationResource(WORK, "pg84-images-3.epub", PublicationFormat.EPUB, "application/epub+zip")

internal fun MockRequestHandleScope.typed(body: String, type: String, status: HttpStatusCode = HttpStatusCode.OK) =
    respond(body, status, headersOf(HttpHeaders.ContentType, type))
internal fun MockRequestHandleScope.respondBytes(body: ByteArray, type: String) = respond(body, headers = headersOf(HttpHeaders.ContentType, type))
internal fun MockRequestHandleScope.failing(status: Int, vararg headers: Pair<String, String>) =
    respond("private body", HttpStatusCode.fromValue(status), headersOf(*headers.map { it.first to listOf(it.second) }.toTypedArray()))

/** A scripted www.gutenberg.org that remembers every request. [answer] may replace any of its replies. */
internal class GutenbergService(private val answer: suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData? = { null }) {
    val requests: MutableList<HttpRequestData> = Collections.synchronizedList(mutableListOf())
    val urls get() = synchronized(requests) { requests.map { it.url.toString() } }
    val paths get() = synchronized(requests) { requests.map { it.url.encodedPath } }
    var root = rootDocument()
    var works = mapOf("84" to book())
    var records = mapOf("84" to record())
    var epub = "PK original bytes".toByteArray()
    val engine = MockEngine { request ->
        requests += request
        answer(request) ?: reply(request)
    }
    private fun MockRequestHandleScope.reply(request: HttpRequestData): HttpResponseData {
        val url = request.url; val path = url.encodedPath
        check(url.protocol == URLProtocol.HTTPS && url.host == "www.gutenberg.org") { "Foreign request $url" }
        val file = Regex("/cache/epub/([0-9]+)/pg[0-9]+(.*)").matchEntire(path)
        return when {
            path == "/opds/" -> typed(root, "application/opds+json")
            path == "/opds/publications" -> works[url.parameters["id"]]?.let { typed(it, "application/opds-publication+json") }
                ?: typed("{\"metadata\":{\"title\":\"404 Not Found\"}}", "application/opds+json", HttpStatusCode.NotFound)
            path == "/opds/search" && url.parameters["query"] != null -> typed(searchPage(url.parameters["query"]!!, url.parameters["page"]?.toInt() ?: 1,
                language = url.parameters["lang"], next = true), "application/opds+json")
            path.startsWith("/opds/") -> typed(feed(url.toString(), if (url.parameters.isEmpty()) navigation("${GUTENBERG_ROOT}bookshelves?id=68" to "Science Fiction") else books(book())), "application/opds+json")
            file != null && file.groupValues[2] == ".rdf" -> records[file.groupValues[1]]?.let { typed(it, "application/rdf+xml") } ?: typed("", "text/html", HttpStatusCode.NotFound)
            file != null && file.groupValues[2] == "-images-3.epub" -> respond(epub, headers = headersOf(HttpHeaders.ContentType to listOf("application/epub+zip"), HttpHeaders.ContentLength to listOf("${epub.size}")))
            else -> error("Unscripted request $url")
        }
    }
}
internal suspend fun ResourceContent.readAll(): ByteArray {
    val output = java.io.ByteArrayOutputStream(); val buffer = ByteArray(1000)
    while (true) { val count = read(buffer, 0, buffer.size); if (count < 0) break; output.write(buffer, 0, count) }
    return output.toByteArray()
}
