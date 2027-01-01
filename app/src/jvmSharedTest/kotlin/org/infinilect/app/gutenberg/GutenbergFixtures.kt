// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 SirOtter0 and INFINILECT contributors.
package org.infinilect.app.gutenberg

import io.ktor.http.formUrlEncode
import kotlinx.serialization.json.JsonPrimitive

// Authored documents with the shapes that https://www.gutenberg.org/opds/ served on 2027-01-01.
// Values are shortened or invented; no response body is reproduced.

internal fun bytes(value: String) = value.toByteArray(Charsets.UTF_8)
private fun quoted(value: String) = JsonPrimitive(value).toString()
internal fun feedLink(rel: String, href: String, more: String = "") = """{"rel":"$rel","href":${quoted(href)},"type":"application/opds+json"$more}"""
internal const val SEARCH_LINK = """{"rel":"search","href":"https://www.gutenberg.org/opds/search{?query}","type":"application/opds+json","templated":true}"""

internal fun epubLink(id: String, length: String? = "440208") =
    """{"rel":"http://opds-spec.org/acquisition/open-access","href":"https://www.gutenberg.org/cache/epub/$id/pg$id-images-3.epub","type":"application/epub+zip"${length?.let { ",\"length\":$it" }.orEmpty()},"title":"EPUB3 (E-readers incl. Send-to-Kindle)"}"""
internal fun pageLink(id: String) = """{"rel":"http://opds-spec.org/acquisition/open-access","href":"https://www.gutenberg.org/ebooks/$id","type":"text/html"}"""
internal fun coverImages(id: String) = ""","images":[{"href":"https://www.gutenberg.org/cache/epub/$id/pg$id.cover.medium.jpg","type":"image/jpeg","width":200,"height":300,"rel":"http://opds-spec.org/image"},{"href":"https://www.gutenberg.org/cache/epub/$id/pg$id.cover.small.jpg","type":"image/jpeg","width":66,"height":99,"rel":"http://opds-spec.org/image/thumbnail"}]"""
/** One publication. [metadata] follows the identifier, exactly as the service orders it. */
internal fun book(id: String = "84", title: String = "A Book 🦦",
    metadata: String = """"title":${quoted(title)},"language":"en","author":{"name":"Author, One","sortAs":"Author, One"}""",
    acquisition: String = epubLink(id), images: String = coverImages(id)) =
    """{"metadata":{"@type":"http://schema.org/Book","identifier":"https://www.gutenberg.org/ebooks/$id"${if (metadata.isEmpty()) "" else ",$metadata"}},"links":[{"rel":"self","href":"https://www.gutenberg.org/opds/publications?id=$id","type":"application/opds-publication+json"},$acquisition]$images}"""

internal fun feed(self: String, collections: String, next: String? = null, total: String = "98") =
    """{"metadata":{"title":"Project Gutenberg","numberOfItems":$total,"itemsPerPage":25,"currentPage":1},"links":[${feedLink("self", self)},${feedLink("start", GUTENBERG_ROOT)},${feedLink("up", GUTENBERG_ROOT)},$SEARCH_LINK${next?.let { "," + feedLink("next", it) }.orEmpty()}],$collections}"""
internal fun books(vararg items: String) = "\"publications\":[${items.joinToString(",")}]"
internal fun navigation(vararg items: Pair<String, String>) = "\"navigation\":[" + items.joinToString(",") { (href, title) ->
    """{"href":${quoted(href)},"title":${quoted(title)},"type":"application/opds+json","rel":"subsection","properties":{"numberOfItems":7}}""" } + "]"
/** The service's own pagination address. */
internal fun searchLink(query: String, page: Int = 1, language: String? = null) = GUTENBERG_ROOT + "search?" +
    listOfNotNull("limit" to "25", language?.let { "lang" to it }, "query" to query, "page" to "$page").formUrlEncode()
internal fun searchPage(query: String = "books", page: Int = 1, next: Boolean = false, language: String? = null, vararg items: String = arrayOf(book())) =
    feed(searchLink(query, page, language), books(*items), if (next) searchLink(query, page + 1, language) else null)
/** An empty result is a navigation document that only leads back to the start. */
internal fun emptySearch(query: String = "books") = feed(searchLink(query), navigation(GUTENBERG_ROOT to "Project Gutenberg"), total = "0")

private fun group(title: String, self: String, vararg items: String) =
    """{"metadata":{"title":"$title","numberOfItems":78878},"links":[${feedLink("self", self)}],${books(*items)}}"""
internal fun rootDocument(search: String = SEARCH_LINK, popular: String = book()) =
    """{"metadata":{"title":"Project Gutenberg"},"links":[${feedLink("self", GUTENBERG_ROOT)},${feedLink("start", GUTENBERG_ROOT)}${if (search.isEmpty()) "" else ",$search"}],"groups":[
{"metadata":{"title":"Navigation","numberOfItems":2},${navigation(GUTENBERG_ROOT + "bookshelves" to "Browse all Reading Lists", GUTENBERG_ROOT + "loccs" to "Browse Library Classifications")}},
${group("Recently Added", GUTENBERG_ROOT + "search?sort=release_date&sort_order=desc", book("80001", "Newest"))},
${group("Most Popular", GUTENBERG_ROOT + "search?sort=downloads&sort_order=desc", popular)},
${group("Seasonal: Science Fiction", GUTENBERG_ROOT + "bookshelves?id=68", book("36", "Seasonal work"))}]}"""

internal const val US_PUBLIC_DOMAIN = "Public domain in the USA."
internal const val COPYRIGHTED = "Copyrighted. Read the copyright notice inside this book for details."
/** Shape of /cache/epub/{id}/pg{id}.rdf. The closing CC0 licence covers the record, not the book. */
internal fun record(id: String = "84", rights: String? = US_PUBLIC_DOMAIN, ebook: String = "", about: String = "ebooks/$id") =
    """<?xml version="1.0" encoding="utf-8"?>
<rdf:RDF xml:base="http://www.gutenberg.org/"
  xmlns:dcterms="http://purl.org/dc/terms/"
  xmlns:pgterms="http://www.gutenberg.org/2009/pgterms/"
  xmlns:rdf="http://www.w3.org/1999/02/22-rdf-syntax-ns#"
  xmlns:cc="http://web.resource.org/cc/"
>
  <pgterms:ebook rdf:about="$about">
    <dcterms:publisher>Project Gutenberg</dcterms:publisher>
    <dcterms:license rdf:resource="license"/>
${rights?.let { "    <dcterms:rights>$it</dcterms:rights>\n" }.orEmpty()}$ebook    <dcterms:title>A Book 🦦</dcterms:title>
  </pgterms:ebook>
  <cc:Work rdf:about="">
    <cc:license rdf:resource="https://creativecommons.org/publicdomain/zero/1.0/"/>
  </cc:Work>
</rdf:RDF>
"""
