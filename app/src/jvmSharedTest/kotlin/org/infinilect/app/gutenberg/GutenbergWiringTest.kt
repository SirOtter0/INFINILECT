// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 SirOtter0 and INFINILECT contributors.
package org.infinilect.app.gutenberg

import java.nio.file.Files
import kotlinx.coroutines.runBlocking
import org.infinilect.app.cache.DiskResourceCache
import org.infinilect.app.discovery.*
import org.infinilect.app.downloads.DownloadCapability
import org.infinilect.app.network.createSources
import org.infinilect.app.reader.*
import org.infinilect.core.*
import kotlin.test.*

/** The composition used by both applications. It is created, and its files are checked, without a request. */
class GutenbergWiringTest {
    private val publication = Publication(WORK, "Synthetic work", PublicationType.BOOK, resources = listOf(EPUB_RESOURCE))
    private fun loader(file: ByteArray) = object : ResourceLoader {
        override suspend fun load(resource: PublicationResource) = object : ResourceContent {
            private var position = 0
            override val sizeBytes = file.size.toLong()
            override suspend fun read(buffer: ByteArray, offset: Int, length: Int): Int {
                if (position == file.size) return -1
                return minOf(length, file.size - position).also { file.copyInto(buffer, offset, position, position + it); position += it }
            }
            override fun close() = Unit
        }
    }
    @Test fun gutenbergIsAReadingSourceWithDownloadsAndItsOwnCheckOfEveryFile() = runBlocking {
        val root = Files.createTempDirectory("gutenberg-wiring")
        val sources = createSources(DiskResourceCache(root.resolve("cache")), root.resolve("progress"), textDirectory = root.resolve("text"), epubDirectory = root.resolve("epub"), downloadDirectory = root.resolve("downloads"))
        try {
            val option = sources.options.single { it.source.id == GUTENBERG_ID }
            assertEquals("Project Gutenberg", option.name); assertTrue(option.epubReadingEnabled); assertTrue(option.visibleInCatalogs(showCatalogOnly = false))
            assertFalse(option.textReadingEnabled || option.pageReadingEnabled || option.pdfReadingEnabled, "Its official catalog offers no other format the readers can open")
            assertEquals(DownloadCapability.AUTHORIZED_SOURCE, assertNotNull(sources.downloads).backend.capability(WORK))
            val source = assertIs<DiscoverySource>(option.source)
            assertTrue(source.marksAvailability); assertTrue(source.typingPauseMillis >= 1_000, "A search per typed word is more than a person in a browser would send")

            val epub = assertNotNull(sources.epubPreparer)
            epub.prepare(publication, EPUB_RESOURCE, loader(gutenbergEpub())).close()
            val refused = assertFailsWith<EpubException> { epub.prepare(publication, EPUB_RESOURCE, loader(gutenbergEpub(rights = COPYRIGHTED))) }
            assertEquals(CatalogErrorKind.NOT_AUTHORIZED, assertIs<CatalogSourceException>(refused.cause).kind)
        } finally { sources.close(); sources.close(); sources.awaitProgressClosed(); root.toFile().deleteRecursively() }
    }
}
