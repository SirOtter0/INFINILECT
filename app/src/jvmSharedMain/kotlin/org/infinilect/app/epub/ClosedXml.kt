// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 SirOtter0 and INFINILECT contributors.
package org.infinilect.app.epub

import java.io.StringReader
import javax.xml.parsers.SAXParserFactory
import kotlinx.coroutines.CancellationException
import org.infinilect.app.reader.EpubException
import org.xml.sax.*
import org.xml.sax.ext.DefaultHandler2

/** Strict UTF-8 text of an XML 1.0 document, whatever its declaration claims. */
internal fun closedXmlText(bytes: ByteArray): String {
    val decoded = try {
        bytes.decodeToString(throwOnInvalidSequence = true).removePrefix("\uFEFF")
    }
    catch (_: Exception) {
        invalid()
    }
    if (decoded.startsWith("<?xml")) {
        val end = decoded.indexOf("?>")
        requireEpub(end in 5..256)
        val declaration = decoded.substring(0, end)
        val encoding = Regex("encoding\\s*=\\s*['\"]([^'\"]+)['\"]").find(declaration)?.groupValues?.get(1)
        requireEpub(encoding==null || encoding.equals("UTF-8", true))
        requireEpub(!Regex("version\\s*=\\s*['\"](?!1\\.0['\"]).*").containsMatchIn(declaration))
    }
    return decoded
}

/** No DTD, entity, processing instruction or external resource ever reaches a subclass. */
internal abstract class ClosedXmlHandler : DefaultHandler2() {
    override fun processingInstruction(target: String, data: String) {
        invalid()
    }
    override fun startDTD(name: String, publicId: String?, systemId: String?) {
        invalid()
    }
    override fun resolveEntity(publicId: String?, systemId: String?): InputSource {
        invalid()
    }
    override fun resolveEntity(name: String?, publicId: String?, baseURI: String?, systemId: String?): InputSource {
        invalid()
    }
    override fun error(e: SAXParseException) {
        invalid()
    }
    override fun fatalError(e: SAXParseException) {
        invalid()
    }
}

/** Namespace-aware parse of already decoded text: no encoding sniffing or second decoding can bypass guards.
* Android API26 supports SAX's lexical handler and external-entity flags (AOSP ExpatReader).
* Required hardening setup fails closed if a provider cannot support it.
*/
internal fun parseClosedXml(text: String, handler: ClosedXmlHandler) {
    val reader = SAXParserFactory.newInstance().apply {
        isNamespaceAware = true
        isValidating = false
    }
    .newSAXParser().xmlReader
    reader.setFeature("http://xml.org/sax/features/external-general-entities", false)
    reader.setFeature("http://xml.org/sax/features/external-parameter-entities", false)
    reader.setProperty("http://xml.org/sax/properties/lexical-handler", handler)
    reader.contentHandler = handler
    reader.entityResolver = handler
    reader.errorHandler = handler
    try {
        reader.parse(InputSource(StringReader(text)))
    }
    catch (error: SAXException) {
        // SAX providers may wrap a handler exception. Preserve cancellation and
        // our bounded-input category without exposing provider exception text.
        var cause: Throwable?  = error
        repeat(8) {
            when (val current = cause) {
                is CancellationException -> throw current
                is EpubException -> throw current
                else -> cause = current?.cause
            }
        }
        invalid()
    }
}
