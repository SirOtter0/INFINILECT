// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 SirOtter0 and INFINILECT contributors.
package org.infinilect.app.gutenberg

import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import kotlinx.serialization.json.*
import org.infinilect.app.discovery.*
import org.infinilect.core.*

internal const val MAX_FEED_BYTES = 1024 * 1024
private const val MAX_TEXT = 65_536
/** What the EPUB reader accepts; a larger file is announced as such instead of being transferred. */
internal const val GUTENBERG_EPUB_BYTES = 32L * 1024 * 1024
private const val OPEN_ACCESS = "http://opds-spec.org/acquisition/open-access"
private const val POPULAR = "search?sort=downloads&sort_order=desc"
private const val RECENT = "search?sort=release_date&sort_order=desc"

internal class InvalidOpdsException(cause: Throwable? = null, kind: CatalogErrorKind = CatalogErrorKind.INVALID_OPDS) :
    CatalogSourceException(kind, cause)
internal class GutenbergRoot(val searchable: Boolean, val sections: List<CatalogSection>, val popular: List<DiscoveryEntry>)
internal class GutenbergPage(val entries: List<DiscoveryEntry>, val sections: List<CatalogSection>, val next: Boolean, val languageApplied: Boolean)
/** [length] is the published size, close to the real one but never exact. */
internal class GutenbergWork(val entry: DiscoveryEntry, val epubState: CatalogEpubState, val length: Long?)

/** OPDS 2 as www.gutenberg.org publishes it. A defective or unknown item is left out; a document
 * of another kind, or beyond the bounds, is rejected. Rights are never read here: OPDS has none. */
internal object GutenbergOpds2Parser {
    private val json = Json { isLenient = false }
    private val blank = Regex("[\\s\\p{Cntrl}]+")
    private val size = Regex("[1-9][0-9]{0,18}")
    private fun invalid(): Nothing = throw InvalidOpdsException()

    private fun document(bytes: ByteArray, cancelled: () -> Unit): JsonObject {
        if (bytes.size > MAX_FEED_BYTES) invalid()
        val text = try { Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes)).toString() }
        catch (_: Exception) { invalid() }
        // Preflight recursive-parser depth and duplicate keys, including escaped aliases.
        val objects = mutableListOf<MutableSet<String>?>()
        var i = 0
        while (i < text.length) {
            if (i % 1024 == 0) cancelled()
            when (text[i]) {
                '{', '[' -> { objects += if (text[i] == '{') mutableSetOf<String>() else null; if (objects.size > 32) invalid() }
                '}', ']' -> { if (objects.isEmpty()) invalid(); objects.removeAt(objects.lastIndex) }
                '"' -> {
                    val begin = i++; var escaped = false
                    while (i < text.length) {
                        if (i % 1024 == 0) cancelled()
                        if (i - begin > MAX_TEXT) invalid()
                        val char = text[i]
                        if (!escaped && char == '"') break
                        escaped = !escaped && char == '\\'
                        i++
                    }
                    if (i == text.length) invalid()
                    var next = i + 1
                    while (next < text.length && text[next].isWhitespace()) next++
                    if (next < text.length && text[next] == ':') {
                        val key = try { (json.parseToJsonElement(text.substring(begin, i + 1)) as JsonPrimitive).content }
                        catch (_: Exception) { invalid() }
                        val keys = objects.lastOrNull() ?: invalid()
                        if (!keys.add(key) || keys.size > 64) invalid()
                    }
                }
            }
            i++
        }
        if (objects.isNotEmpty()) invalid()
        cancelled()
        val root = try { json.parseToJsonElement(text) as? JsonObject }
        catch (error: kotlinx.serialization.SerializationException) { throw InvalidOpdsException(error, CatalogErrorKind.INVALID_JSON) } ?: invalid()
        var nodes = 0
        fun bound(element: JsonElement) {
            if (++nodes > 20_000) invalid()
            if (nodes % 128 == 0) cancelled()
            when (element) {
                is JsonObject -> { if (element.size > 64) invalid(); element.values.forEach(::bound) }
                // The largest published classification has 628 entries.
                is JsonArray -> { if (element.size > 1024) invalid(); element.forEach(::bound) }
                is JsonPrimitive -> if (element.content.length > MAX_TEXT) invalid()
            }
        }
        bound(root); cancelled(); return root
    }

    // Absent and unusable optional values mean the same. OPDS allows one value or a list almost everywhere.
    private fun JsonElement?.items(): List<JsonElement> = when (this) { null, JsonNull -> emptyList(); is JsonArray -> this; else -> listOf(this) }
    private fun JsonElement?.objects() = items().filterIsInstance<JsonObject>()
    private fun JsonElement?.text(max: Int = 16_384): String? =
        (this as? JsonPrimitive)?.takeIf { it.isString && it.content.isNotBlank() && it.content.length <= max }?.content
    private fun JsonElement?.line(max: Int): String? = text()?.replace(blank, " ")?.trim()?.take(max)?.takeIf { it.isNotEmpty() }
    private fun JsonObject.links() = this["links"].objects()
    private fun JsonObject.address() = this["href"].text(8192)
    private fun JsonObject.has(relation: String) = this["rel"].items().any { it.text() == relation }
    private fun JsonObject.self() = links().firstOrNull { it.has("self") }?.address()

    fun root(bytes: ByteArray, cancelled: () -> Unit = {}): GutenbergRoot {
        val root = document(bytes, cancelled)
        if (root["groups"] !is JsonArray && root["navigation"] !is JsonArray) invalid()
        val popular = root["groups"].objects().firstOrNull { it.self()?.let(GutenbergUrls::sectionKey) == POPULAR }
        return GutenbergRoot(root.links().any(::searches), sections(root).sortedBy { it.kind }, popular?.let { works(it["publications"].items(), cancelled) }.orEmpty())
    }
    private fun searches(link: JsonObject): Boolean {
        val templated = link["templated"] as? JsonPrimitive
        val variables = link.address()?.removePrefix("${GUTENBERG_ROOT}search")?.let { Regex("\\{\\?([a-z_,]{1,256})}").matchEntire(it) } ?: return false
        return link.has("search") && templated?.isString == false && templated.booleanOrNull == true && "query" in variables.groupValues[1].split(',')
    }

    fun feed(bytes: ByteArray, feed: GutenbergFeed, page: Int, cancelled: () -> Unit = {}): GutenbergPage {
        val root = document(bytes, cancelled)
        val self = root.self() ?: invalid()
        if (!feed.describes(self, page) || listOf("publications", "navigation", "groups").none { root[it] is JsonArray }) invalid()
        val published = root["publications"].items()
        val entries = works(published.take(GUTENBERG_PAGE), cancelled)
        val sections = sections(root)
        // An empty result only leads back to the start. Lists of an unknown kind are not an empty result.
        if (entries.isEmpty() && sections.isEmpty() && root["navigation"].objects().any { it.address() != GUTENBERG_ROOT }) invalid()
        val more = page == 1 && published.size > GUTENBERG_PAGE || root.links().any { it.has("next") && it.address()?.let { next -> feed.continues(next, page) } == true }
        return GutenbergPage(entries, sections, more && entries.isNotEmpty() && page < GUTENBERG_LAST_PAGE, feed.languageApplied(self))
    }
    fun work(bytes: ByteArray, expected: PublicationId, cancelled: () -> Unit = {}): GutenbergWork =
        work(document(bytes, cancelled))?.takeIf { it.entry.publication.id == expected } ?: invalid()

    private fun sections(root: JsonObject): List<CatalogSection> {
        val groups = root["groups"].objects()
        val links = (listOf(root) + groups).flatMap { it["navigation"].objects() }.map { it.address() to it["title"] } +
            groups.map { it.self() to (it["metadata"] as? JsonObject)?.get("title") }
        return links.mapNotNull { (address, title) ->
            val key = address?.let(GutenbergUrls::sectionKey) ?: return@mapNotNull null
            title.line(256)?.let { CatalogSection(GUTENBERG_ID, key, it, when (key) {
                POPULAR -> CatalogSectionKind.POPULAR; RECENT -> CatalogSectionKind.RECENT
                "bookshelves" -> CatalogSectionKind.SHELVES; "loccs" -> CatalogSectionKind.CLASSES
                else -> CatalogSectionKind.PUBLISHED
            }) }
        }.distinctBy { it.key }
    }
    private fun works(items: List<JsonElement>, cancelled: () -> Unit): List<DiscoveryEntry> {
        val entries = items.mapNotNull { cancelled(); (it as? JsonObject)?.let(::work)?.entry }
        if (entries.isEmpty() && items.isNotEmpty()) invalid()
        return entries.distinctBy { it.publication.id }
    }
    private fun work(root: JsonObject): GutenbergWork? {
        val metadata = root["metadata"] as? JsonObject ?: return null
        val number = metadata["identifier"].text()?.let(GutenbergUrls::localId) ?: return null
        fun names(key: String, max: Int) = metadata[key].items().mapNotNull { (if (it is JsonObject) it["name"] else it).line(max) }.distinct()
        val epub = root.links().firstOrNull { it.has(OPEN_ACCESS) && it["type"].text() == "application/epub+zip" && it.address() == GutenbergUrls.epub(number) }
        val length = (epub?.get("length") as? JsonPrimitive)?.takeIf { !it.isString && size.matches(it.content) }?.content?.toLongOrNull()
        val state = when {
            epub == null -> CatalogEpubState.WEB_ONLY
            length != null && length > GUTENBERG_EPUB_BYTES -> CatalogEpubState.TOO_LARGE
            else -> CatalogEpubState.ADVERTISED
        }
        val covers = root["images"].objects().filter { it["type"].text() == "image/jpeg" }.map { it.address() }
        val publication = Publication(PublicationId(GUTENBERG_ID, number), metadata["title"].line(2048) ?: "Project Gutenberg #$number", PublicationType.BOOK,
            names("author", 512).take(64), languages = metadata["language"].items().mapNotNull { it.line(64) }.distinct().take(32), sourceUrl = GutenbergUrls.canonical(number))
        return GutenbergWork(DiscoveryEntry(publication, names("subject", 256).take(16), metadata["description"].text(MAX_TEXT)?.let(::catalogPlainText),
            listOf("medium", "small").map { GutenbergUrls.cover(number, it) }.firstOrNull { it in covers }, when (state) {
                CatalogEpubState.WEB_ONLY -> CatalogReadability.WEB_ONLY
                CatalogEpubState.TOO_LARGE -> CatalogReadability.UNAVAILABLE
                else -> null // Nothing is known about its rights until the work itself is opened.
            }), state, length)
    }
}
