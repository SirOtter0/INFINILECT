// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 SirOtter0 and INFINILECT contributors.
package org.infinilect.app.gutenberg

import java.nio.file.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.infinilect.app.epub.FileEpubPreparer
import org.infinilect.app.reader.EpubException
import org.infinilect.app.reader.epub.*
import org.infinilect.core.*

/** Local, opt-in reader compatibility probe for EPUB files the maintainer already holds.
 * No network, no book text in the output. Arguments: one or more pgNNN-images-3.epub paths. */
object GutenbergEpubCheck {
    @JvmStatic fun main(args: Array<String>) = runBlocking {
        require(args.isNotEmpty())
        val root = Files.createTempDirectory("gutenberg-epub-check")
        val preparer = FileEpubPreparer(root)
        try {
            for (name in args) {
                val file = Path.of(name)
                val local = checkNotNull(Regex("pg([1-9][0-9]{0,9})-images-3\\.epub").matchEntire(file.fileName.toString())).groupValues[1]
                val id = PublicationId(SourceId("gutenberg"), local)
                val resource = PublicationResource(id, file.fileName.toString(), PublicationFormat.EPUB, "application/epub+zip")
                val publication = Publication(id, "Probe $local", PublicationType.BOOK, resources = listOf(resource))
                try { println("ebook=$local; " + read(preparer, publication, resource, file)) }
                catch (error: EpubException) { println("ebook=$local; REJECTED ${error.failure}") }
            }
        } finally { preparer.close(); preparer.awaitClosed(); root.toFile().deleteRecursively() }
    }

    private suspend fun read(preparer: FileEpubPreparer, publication: Publication, resource: PublicationResource, file: Path): String {
        val started = System.nanoTime()
        val document = preparer.prepare(publication, resource, object : ResourceLoader {
            override suspend fun load(resource: PublicationResource): ResourceContent {
                val input = Files.newInputStream(file)
                return object : ResourceContent {
                    override val sizeBytes = Files.size(file)
                    override suspend fun read(buffer: ByteArray, offset: Int, length: Int) = input.read(buffer, offset, length)
                    override fun close() = input.close()
                }
            }
        })
        try {
            val prepared = (System.nanoTime() - started) / 1_000_000
            val parser = defaultEpubParser()
            var points = 0
            val failed = mutableListOf<String>()
            for ((index, item) in document.spine.withIndex()) {
                val path = document.manifest.single { it.id == item.itemId }.path
                try { points += parser.chapter(document, path).codePoints }
                catch (error: EpubException) { failed += "$index:${error.failure}" }
            }
            val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
            val reader = EpubReaderController(document, ReadingProgressId(publication.id, resource.key, PublicationFormat.EPUB), scope)
            var contents = 0
            val navigated = try {
                reader.initialize(null)
                contents = reader.toc.size
                document.spine.indices.count { index ->
                    reader.chapter(index)
                    val state = withTimeout(10_000) { reader.state.first { it is EpubReaderState.Error || it is EpubReaderState.Ready && (it.spineIndex == index || it.error != null) } }
                    (state is EpubReaderState.Ready && state.spineIndex == index && state.error == null).also { if (it) reader.presented((state as EpubReaderState.Ready).ticket) }
                }
            } finally { reader.close(); scope.cancel() }
            return "prepared=${prepared}ms; spine=${document.spine.size}; navigated=$navigated; codePoints=$points; toc=$contents; " +
                "identifier=${document.metadata.identifier}; languages=${document.metadata.languages}; rights=${document.metadata.rights.map { it.text }}; failedChapters=$failed"
        } finally { document.close() }
    }
}
