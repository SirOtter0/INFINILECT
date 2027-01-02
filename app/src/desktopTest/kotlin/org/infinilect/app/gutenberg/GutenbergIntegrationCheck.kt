// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 SirOtter0 and INFINILECT contributors.
package org.infinilect.app.gutenberg

import java.time.Instant
import kotlinx.coroutines.runBlocking
import org.infinilect.app.discovery.DiscoveryRequest
import org.infinilect.core.PublicationId

/** Opt-in development evidence against the real service, never part of check, build or CI.
 * Arguments: a query, optionally one work number, optionally `epub` to transfer that one file.
 * `lang=es` anywhere asks for one language.
 * At most six requests, one at a time, with no retry; no book text is printed or kept. */
object GutenbergIntegrationCheck {
    @JvmStatic fun main(arguments: Array<String>) = runBlocking {
        val (languages, args) = arguments.partition { it.startsWith("lang=") }
        require(languages.size <= 1 && args.size <= 3 && args.getOrNull(2).let { it == null || it == "epub" })
        val evidence = mutableListOf<GutenbergHttpEvidence>()
        println("OPDS 2 check UTC=${Instant.now()}; root=$GUTENBERG_ROOT")
        try {
            GutenbergSource(observe = { synchronized(evidence) { evidence += it } }).use { source ->
                val page = source.discover(DiscoveryRequest(args.getOrNull(0) ?: "Frankenstein", language = languages.singleOrNull()?.removePrefix("lang=")))
                println("search: works=${page.entries.size}; next=${page.nextToken != null}; covers=${page.entries.count { it.thumbnail != null }}; language applied=${page.languageFiltered}; languages=${page.entries.flatMap { it.publication.languages }.distinct()}")
                page.entries.take(3).forEach { println("  ${it.publication.id.localId}: ${it.publication.title.take(120)} / ${it.publication.authors.take(2)}") }
                val id = PublicationId(GUTENBERG_ID, args.getOrNull(1) ?: return@use)
                val info = source.catalogInfo(id)
                println("work ${id.localId}: epub=${info.epubState}; rights=${info.rightsState}; statement=${info.metadata?.rights}; acquirable=${info.mayRead}")
                println("cover: ${source.coverThumbnail(id)?.raster?.let { "${it.width}x${it.height}" } ?: "none"}")
                if (args.size < 3) return@use
                val offer = source.downloadOffers(id).single()
                val file = source.openDownload(offer)
                try {
                    val buffer = ByteArray(64 * 1024); var received = 0L
                    while (true) { val count = file.read(buffer, 0, buffer.size); if (count < 0) break; received += count }
                    println("file: received=$received; declared=${file.sizeBytes}; published length=${offer.estimatedSize}")
                } finally { file.close() }
            }
        } finally {
            synchronized(evidence) {
                evidence.forEach { println("GET ${it.url}; HTTP=${it.status}; consumed=${it.consumedBytes.get()}") }
                println("requests=${evidence.size}; consumed=${evidence.sumOf { it.consumedBytes.get() }}")
            }
        }
    }
}
