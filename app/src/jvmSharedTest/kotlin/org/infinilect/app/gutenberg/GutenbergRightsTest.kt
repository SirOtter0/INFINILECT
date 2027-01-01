// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 SirOtter0 and INFINILECT contributors.
package org.infinilect.app.gutenberg

import kotlinx.coroutines.CancellationException
import kotlin.test.*
import org.infinilect.app.discovery.*

/** Rights come from one place, the official record, and only its exact statements count. */
class GutenbergRightsTest {
    private fun read(document: String, id: String = "84") = GutenbergRights.read(bytes(document), id)

    @Test fun theUsStatementIsRecognizedAndKeptVerbatim() {
        val record = read(record())
        assertEquals(CatalogRightsState.US_PUBLIC_DOMAIN, record.rights); assertEquals("Public domain in the USA.", record.statement)
    }
    @Test fun aCopyrightedWorkIsNotFree() {
        val record = read(record(rights = COPYRIGHTED))
        assertEquals(CatalogRightsState.COPYRIGHTED, record.rights); assertEquals(COPYRIGHTED, record.statement)
    }
    @Test fun layoutDoesNotChangeTheStatement() {
        assertEquals(CatalogRightsState.US_PUBLIC_DOMAIN, read(record(rights = "\n  Public domain\n  in the USA.\n")).rights)
        assertEquals(CatalogRightsState.US_PUBLIC_DOMAIN, read(record(rights = "Public domain in the USA")).rights)
        assertEquals(CatalogRightsState.US_PUBLIC_DOMAIN, read(record().replace("dcterms:", "x:").replace("xmlns:dcterms", "xmlns:x")).rights)
    }
    @Test fun anyOtherStatementLeavesTheRightsUnknown() {
        for (statement in listOf("", "None", "Public domain.", "Public domain in Canada.", "Not public domain in the USA.", "Public domain in the USA. Copyrighted elsewhere.",
            "Public domain in the USA, except for the notes.", "Possibly copyrighted.", "CC BY-NC-ND")) {
            val record = read(record(rights = statement))
            assertEquals(CatalogRightsState.UNKNOWN, record.rights, statement); assertEquals(statement.ifEmpty { null }, record.statement)
        }
    }
    @Test fun theLicenceOfTheRecordIsNotTheLicenceOfTheBook() {
        val record = read(record(rights = null))
        assertEquals(CatalogRightsState.UNKNOWN, record.rights); assertNull(record.statement)
    }
    @Test fun statementsOutsideTheBookDoNotCount() {
        val file = "    <dcterms:hasFormat><pgterms:file rdf:about=\"x\"><dcterms:rights>Public domain in the USA.</dcterms:rights></pgterms:file></dcterms:hasFormat>\n"
        assertEquals(CatalogRightsState.UNKNOWN, read(record(rights = null, ebook = file)).rights)
        assertEquals(CatalogRightsState.UNKNOWN, read(record(rights = null).replace("<cc:Work rdf:about=\"\">", "<cc:Work rdf:about=\"\"><dcterms:rights>Public domain in the USA.</dcterms:rights>")).rights)
        assertEquals(CatalogRightsState.UNKNOWN, read(record().replace("http://purl.org/dc/terms/", "http://outside.invalid/terms/")).rights)
    }
    @Test fun contradictoryStatementsLeaveTheRightsUnknown() {
        val record = read(record(ebook = "    <dcterms:rights>$COPYRIGHTED</dcterms:rights>\n"))
        assertEquals(CatalogRightsState.UNKNOWN, record.rights); assertNull(record.statement)
        assertEquals(CatalogRightsState.US_PUBLIC_DOMAIN, read(record(ebook = "    <dcterms:rights>$US_PUBLIC_DOMAIN</dcterms:rights>\n")).rights)
    }
    @Test fun aRecordForAnotherBookIsRejected() {
        for (about in listOf("http://www.gutenberg.org/ebooks/84", "https://www.gutenberg.org/ebooks/84")) assertEquals(CatalogRightsState.US_PUBLIC_DOMAIN, read(record(about = about)).rights)
        for (document in listOf(record("11"), record(about = "ebooks/084"), record(about = "https://outside.invalid/ebooks/84"), record().replace("rdf:about=\"ebooks/84\"", ""),
            record().replace("  <cc:Work rdf:about=\"\">", "  <pgterms:ebook rdf:about=\"ebooks/85\"/>\n  <cc:Work rdf:about=\"\">"), "<html/>", "<rdf:RDF xmlns:rdf=\"http://www.w3.org/1999/02/22-rdf-syntax-ns#\"/>"))
            assertEquals(CatalogErrorKind.RESPONSE_FORMAT, assertFailsWith<InvalidOpdsException>(document) { read(document) }.kind)
    }
    @Test fun longUnrelatedTextDoesNotPreventTheAnswer() =
        assertEquals(CatalogRightsState.US_PUBLIC_DOMAIN, read(record(ebook = "    <dcterms:tableOfContents>${"chapter ".repeat(20_000)}</dcterms:tableOfContents>\n")).rights)
    @Test fun activeOrDamagedXmlIsRejected() {
        val valid = record()
        for (document in listOf("", "{", valid.dropLast(12), valid.replace("<rdf:RDF", "<!DOCTYPE rdf:RDF [<!ENTITY a \"Public domain in the USA.\">]><rdf:RDF").replace(US_PUBLIC_DOMAIN, "&a;"),
            valid.replace("<rdf:RDF", "<!DOCTYPE rdf:RDF SYSTEM \"https://outside.invalid/x.dtd\"><rdf:RDF"), valid.replace("<rdf:RDF", "<?run now?><rdf:RDF"), valid.replace(US_PUBLIC_DOMAIN, "&undefined;"),
            valid.replace(US_PUBLIC_DOMAIN, "x".repeat(4_097)), valid + " ".repeat(MAX_RECORD_BYTES)))
            assertEquals(CatalogErrorKind.RESPONSE_FORMAT, assertFailsWith<InvalidOpdsException>(document.take(80)) { read(document) }.kind)
        assertFailsWith<InvalidOpdsException> { GutenbergRights.read(byteArrayOf(0xc0.toByte(), 0xaf.toByte()), "84") }
    }
    @Test fun cancellationStopsReading() {
        assertFailsWith<CancellationException> { GutenbergRights.read(bytes(record()), "84") { throw CancellationException() } }
    }
}
