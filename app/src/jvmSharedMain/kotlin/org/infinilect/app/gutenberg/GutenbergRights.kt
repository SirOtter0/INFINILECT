// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 SirOtter0 and INFINILECT contributors.
package org.infinilect.app.gutenberg

import org.infinilect.app.discovery.*
import org.infinilect.app.epub.*
import org.infinilect.app.reader.EpubException
import org.xml.sax.Attributes

internal const val MAX_RECORD_BYTES = 512 * 1024
private const val DCTERMS = "http://purl.org/dc/terms/"
private const val PGTERMS = "http://www.gutenberg.org/2009/pgterms/"
private const val RDF = "http://www.w3.org/1999/02/22-rdf-syntax-ns#"

/** [statement] is the service's own wording, kept only when it is the only one. */
internal class GutenbergRecord(val rights: CatalogRightsState, val statement: String?)

/** Only the service's exact public domain statement for the USA counts. Anything else is not permission. */
internal fun gutenbergRights(statement: String?): CatalogRightsState {
    val text = statement?.trim()?.replace(Regex("\\s+"), " ").orEmpty()
    return when {
        text.removeSuffix(".") == "Public domain in the USA" -> CatalogRightsState.US_PUBLIC_DOMAIN
        text.startsWith("Copyrighted") -> CatalogRightsState.COPYRIGHTED
        else -> CatalogRightsState.UNKNOWN
    }
}

/** Official catalog record of one work (/cache/epub/{id}/pg{id}.rdf), the only place where the catalog states its rights. */
internal object GutenbergRights {
    fun read(bytes: ByteArray, id: String, cancelled: () -> Unit = {}): GutenbergRecord {
        val works = setOf("ebooks/$id", "http://$GUTENBERG_HOST/ebooks/$id", GutenbergUrls.canonical(id))
        val statements = mutableListOf<String>()
        var found = false
        try {
            requireEpub(bytes.size <= MAX_RECORD_BYTES)
            parseClosedXml(closedXmlText(bytes), object : ClosedXmlHandler() {
                private var depth = 0
                private var inWork = false
                private var rights: StringBuilder? = null
                override fun startElement(uri: String, local: String, qName: String, attributes: Attributes) {
                    cancelled()
                    depth++
                    if (depth == 2) {
                        inWork = uri == PGTERMS && local == "ebook"
                        if (inWork) { requireEpub(!found && attributes.getValue(RDF, "about") in works); found = true }
                    } else if (depth == 3 && inWork && uri == DCTERMS && local == "rights") rights = StringBuilder()
                }
                override fun characters(ch: CharArray, start: Int, length: Int) {
                    val text = rights?.takeIf { depth == 3 } ?: return
                    requireEpub(text.length + length <= 4096)
                    text.append(ch, start, length)
                }
                override fun endElement(uri: String, local: String, qName: String) {
                    if (depth-- == 3) rights?.let { statements += it.toString(); rights = null }
                }
                override fun skippedEntity(name: String?) = invalid()
            })
            requireEpub(found)
        } catch (error: EpubException) { throw InvalidOpdsException(error, CatalogErrorKind.RESPONSE_FORMAT) }
        val statement = statements.map { it.trim().replace(Regex("\\s+"), " ") }.filter { it.isNotEmpty() }.distinct().singleOrNull()
        return GutenbergRecord(gutenbergRights(statement), statement)
    }
}
