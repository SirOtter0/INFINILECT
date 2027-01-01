// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 SirOtter0 and INFINILECT contributors.
package org.infinilect.app.gutenberg

import io.ktor.http.formUrlEncode
import io.ktor.http.parseQueryString
import java.security.MessageDigest
import org.infinilect.core.SourceId

internal val GUTENBERG_ID = SourceId("gutenberg")
internal const val GUTENBERG_HOST = "www.gutenberg.org"
internal const val GUTENBERG_ROOT = "https://$GUTENBERG_HOST/opds/"
/** The service's default page size. It never answers beyond ten thousand results. */
internal const val GUTENBERG_PAGE = 25
internal const val GUTENBERG_LAST_PAGE = 10_000 / GUTENBERG_PAGE
private const val QUERY_CODE_POINTS = 200
private const val TOKEN = "gutenberg-opds2-1"

/** Every request address is built here from validated parts. Addresses received from the
 * service are compared with them or reduced to a known list, never followed. */
internal object GutenbergUrls {
    private val number = Regex("[1-9][0-9]{0,9}")
    fun identifier(value: String): String {
        require(number.matches(value) && value.toLong() <= Int.MAX_VALUE)
        return value
    }
    fun canonical(id: String) = "https://$GUTENBERG_HOST/ebooks/${identifier(id)}"
    fun localId(canonical: String): String? = canonical.removePrefix("https://$GUTENBERG_HOST/ebooks/")
        .takeIf { it != canonical && number.matches(it) && it.toLong() <= Int.MAX_VALUE }
    fun publication(id: String) = "${GUTENBERG_ROOT}publications?id=${identifier(id)}"
    /** Official catalog record. OPDS 2 carries no rights, this does. */
    fun record(id: String) = "https://$GUTENBERG_HOST/cache/epub/${identifier(id)}/pg$id.rdf"
    fun epubKey(id: String) = "pg${identifier(id)}-images-3.epub"
    fun epub(id: String) = "https://$GUTENBERG_HOST/cache/epub/$id/${epubKey(id)}"
    fun cover(id: String, size: String) = "https://$GUTENBERG_HOST/cache/epub/${identifier(id)}/pg$id.cover.$size.jpg"

    /** A service address split into its route and single-valued parameters. */
    internal fun link(href: String): Pair<String, Map<String, String>>? {
        if (href.length > 8192 || !href.startsWith(GUTENBERG_ROOT) || '#' in href) return null
        val route = href.removePrefix(GUTENBERG_ROOT)
        val parameters = try { parseQueryString(route.substringAfter('?', "")).entries() } catch (_: Exception) { return null }
        if (parameters.any { it.value.size != 1 }) return null
        return route.substringBefore('?') to parameters.associate { it.key to it.value.single() }
    }
    /** Lists this adapter can show, as a route relative to the root. Anything else is null. */
    fun sectionKey(href: String): String? {
        val (path, all) = link(href) ?: return null
        if (all["page"]?.let { it != "1" } == true) return null
        val values = all - setOf("page", "limit")
        fun has(name: String, pattern: String) = values[name]?.let { Regex(pattern).matches(it) } == true
        val order = when (path) {
            "bookshelves" -> when {
                values.isEmpty() -> emptyList()
                values.keys == setOf("category") && has("category", "[A-Z_]{1,64}") -> listOf("category")
                values.keys == setOf("id") && has("id", "[1-9][0-9]{0,8}") -> listOf("id")
                else -> return null
            }
            "loccs" -> when {
                values.isEmpty() -> emptyList()
                !has("parent", "[A-Z][A-Z0-9]{0,9}") -> return null
                values.keys == setOf("parent") -> listOf("parent")
                values.keys == setOf("parent", "general") && values["general"] == "1" -> listOf("parent", "general")
                else -> return null
            }
            "search" -> if (values.keys == setOf("sort", "sort_order") && has("sort", "downloads|release_date") && values["sort_order"] == "desc")
                listOf("sort", "sort_order") else return null
            else -> return null
        }
        return if (order.isEmpty()) path else path + "?" + order.map { it to values.getValue(it) }.formUrlEncode()
    }
}

/** One search or published list. Its first page is the advertised address; later pages are
 * written like the service's own links, so that both share the provider's public cache. */
internal class GutenbergFeed private constructor(private val path: String, parameters: Map<String, String>,
    private val query: String?, private val language: String?) {
    private val sorting = parameters.filterKeys { it in SORTING }.toList()
    private val subject = parameters.filterKeys { it !in SORTING }.toList()
    fun url(page: Int): String {
        require(page in 1..GUTENBERG_LAST_PAGE)
        val later = page > 1
        val parameters = subject + listOfNotNull(("limit" to "$GUTENBERG_PAGE").takeIf { later }, language?.let { "lang" to it }) +
            sorting + listOfNotNull(query?.let { "query" to it }, ("page" to "$page").takeIf { later })
        return GUTENBERG_ROOT + path + if (parameters.isEmpty()) "" else "?" + parameters.formUrlEncode()
    }
    private val identity by lazy { MessageDigest.getInstance("SHA-256").digest(url(1).toByteArray()).joinToString("") { "%02x".format(it) } }
    /** Opaque continuation, valid for this listing only. */
    fun token(page: Int): String {
        require(page in 2..GUTENBERG_LAST_PAGE)
        return "$TOKEN:$page:$identity"
    }
    fun page(token: String): Int {
        val page = token.removePrefix("$TOKEN:").substringBefore(':').takeIf { it.length <= 3 }?.toIntOrNull()
        require(page != null && page in 2..GUTENBERG_LAST_PAGE && token == token(page)) { "The page does not belong to this list." }
        return page
    }
    /** Same listing and page. Parameters this adapter does not know are the service's business. */
    fun describes(href: String, page: Int): Boolean {
        val (route, values) = GutenbergUrls.link(href) ?: return false
        return route == path && (values["page"] ?: "1") == page.toString() &&
            values.filterKeys { it in SUBJECT } == subject.toMap() && sorting.all { (name, value) -> values[name] == value } &&
            values["query"]?.let(::folded) == query?.let(::folded)
    }
    /** The next page, as long as the service still counts pages of the size asked for here. */
    fun continues(href: String, page: Int) = describes(href, page + 1) && GutenbergUrls.link(href)?.second?.get("limit") in setOf(null, "$GUTENBERG_PAGE")
    fun languageApplied(href: String) = language != null && GutenbergUrls.link(href)?.second?.get("lang") == language

    companion object {
        private val SORTING = setOf("sort", "sort_order")
        private val SUBJECT = setOf("id", "category", "parent", "general", "locc", "author_id", "subject_id", "bookshelf_id")
        private fun folded(value: String) = value.trim().lowercase().split(Regex("\\s+"))
        private fun language(value: String?) = value?.also { require(Regex("[a-z]{2,3}").matches(it)) }
        fun search(query: String, language: String?): GutenbergFeed {
            val trimmed = query.trim()
            val end = if (trimmed.codePointCount(0, trimmed.length) > QUERY_CODE_POINTS) trimmed.offsetByCodePoints(0, QUERY_CODE_POINTS) else trimmed.length
            val sent = trimmed.substring(0, end).trim()
            require(sent.isNotEmpty() && sent.none { it.isISOControl() } && Charsets.UTF_8.newEncoder().canEncode(sent))
            return GutenbergFeed("search", emptyMap(), sent, language(language))
        }
        fun section(key: String, language: String?): GutenbergFeed {
            require(GutenbergUrls.sectionKey(GUTENBERG_ROOT + key) == key)
            val (path, parameters) = checkNotNull(GutenbergUrls.link(GUTENBERG_ROOT + key))
            return GutenbergFeed(path, parameters, null, language(language))
        }
    }
}
