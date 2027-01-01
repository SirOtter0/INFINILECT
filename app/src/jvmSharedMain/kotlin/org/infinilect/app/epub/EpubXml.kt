// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 SirOtter0 and INFINILECT contributors.
package org.infinilect.app.epub

import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import org.xml.sax.Attributes

internal data class XmlName(val namespace: String, val local: String)

internal sealed interface EpubXmlContent {
    class Text(val value: StringBuilder) : EpubXmlContent
    class Element(val value: EpubXmlNode) : EpubXmlContent
}

internal class EpubXmlNode(val name: XmlName, val attributes: Map<XmlName, String>) {
    val children = mutableListOf<EpubXmlNode>()
    val text = StringBuilder()
    val content = mutableListOf<EpubXmlContent>()
    fun attr(name: String) = attributes[XmlName("", name)]
    fun children(namespace: String, local: String) = children.filter {
        it.name==XmlName(namespace, local)
    }
}

/** Namespace-aware bounded XML1.0/UTF8 subset. No DTD loading/entities/PI/XInclude or URL base. */
internal fun parseEpubXml(bytes: ByteArray, limits: EpubLimits, job: Job?): EpubXmlNode {
    if (bytes.size>limits.xmlBytes) limit()
    val decoded = closedXmlText(bytes)
    val (text, declaredRoot) = legacyEpubXml(decoded)
    val stack = ArrayList<EpubXmlNode>()
    var root:EpubXmlNode?=null
    var nodes = 0
    var textUnits = 0
    val handler = object: ClosedXmlHandler() {
        override fun startElement(uri: String, local: String, qName: String, attributes: Attributes) {
            job?.ensureActive()
            if (++nodes>20_000 || stack.size>=32 || attributes.length>32) limit()
            requireEpub(local.length in 1..128 && uri.length<=256)
            val attrs = linkedMapOf<XmlName, String>()
            for (i in 0 until attributes.length) {
                val value = attributes.getValue(i)
                val name = XmlName(attributes.getURI(i), attributes.getLocalName(i))
                if (value.length>8192) limit()
                requireEpub(name.local.length in 1..128 && name.namespace.length<=256 && attrs.put(name, value)==null)
                requireEpub(name!=XmlName("http://www.w3.org/XML/1998/namespace", "base"))
            }
            requireEpub(uri!="http://www.w3.org/2001/XInclude")
            val node = EpubXmlNode(XmlName(uri, local), attrs)
            if (stack.isEmpty()) {
                requireEpub(root==null)
                root = node
            }
            else {
                stack.last().children.add(node)
                stack.last().content.add(EpubXmlContent.Element(node))
            }
            stack.add(node)
        }
        override fun endElement(uri: String, local: String, qName: String) {
            job?.ensureActive()
            requireEpub(stack.isNotEmpty())
            stack.removeAt(stack.lastIndex)
        }
        override fun characters(ch: CharArray, start: Int, length: Int) {
            job?.ensureActive()
            textUnits+=length
            if (textUnits>limits.xmlBytes) limit()
            if (stack.isNotEmpty()) {
                val out = stack.last().text
                if (out.length+length>8192) limit()
                out.append(ch, start, length)
                // Coalesce SAX character callbacks: bounded by element transitions, not bytes/events.
                val ordered = stack.last().content
                val part = (ordered.lastOrNull() as? EpubXmlContent.Text)
                    ?: EpubXmlContent.Text(StringBuilder()).also(ordered::add)
                part.value.append(ch, start, length)
            }
        }
    }
    parseClosedXml(text, handler)
    requireEpub(stack.isEmpty())
    val document = root ?: invalid()
    requireEpub(declaredRoot == null || document.name == declaredRoot)
    return document
}
internal fun EpubXmlNode.walk(): Sequence<EpubXmlNode>  = sequence {
    val pending = ArrayDeque<EpubXmlNode>()
    pending.add(this@walk)
    while (pending.isNotEmpty()) {
        val node = pending.removeLast()
        yield(node)
        node.children.forEach(pending::add)
    }
}
