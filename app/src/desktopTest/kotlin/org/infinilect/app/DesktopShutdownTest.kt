// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 SirOtter0 and INFINILECT contributors.
package org.infinilect.app

import com.sun.net.httpserver.HttpServer
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import java.net.InetSocketAddress
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.*
import kotlin.test.*
import org.infinilect.app.cache.DiskResourceCache
import org.infinilect.app.collections.*
import org.infinilect.app.imports.desktopLocalFileSelection
import org.infinilect.app.network.createSources
import org.infinilect.app.network.platformHttpEngine
import org.infinilect.app.reader.pdf.smallPdf
import org.infinilect.app.ui.ApplicationThemeMode
import org.infinilect.app.updates.createDesktopUpdates
import org.infinilect.core.ReadingLocator
import org.infinilect.core.ReadingProgress

/** Natural JVM exit depends on all these owners releasing their resources together. */
class DesktopShutdownTest {
    private fun sources(root: Path): ApplicationSources {
        val progress = root.resolve("data/progress")
        val store = SqlCollectionsStore({ desktopCollectionsDriver(desktopCollectionsFile(progress)) })
        return createSources(
            DiskResourceCache(root.resolve("cache/resources")), progress,
            collections = ApplicationCollections(store.library, store.history, release = store::close),
            textDirectory = root.resolve("cache/text"), epubDirectory = root.resolve("cache/epub"),
            cbzPreparationDirectory = root.resolve("cache/cbz"),
            downloadDirectory = root.resolve("data/downloads"),
            updates = createDesktopUpdates(root.resolve("cache/updates"), root.resolve("data/updates")),
        )
    }

    // Use the same engine as the catalog clients without redirecting a real provider URL.
    private suspend fun exerciseTransport() = coroutineScope {
        val received = CompletableDeferred<Unit>()
        val release = CountDownLatch(1)
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/ok") { exchange ->
            exchange.sendResponseHeaders(200, 2)
            exchange.responseBody.use { it.write("ok".encodeToByteArray()) }
        }
        server.createContext("/pending") { exchange ->
            received.complete(Unit)
            try { release.await(30, TimeUnit.SECONDS) } finally { exchange.close() }
        }
        server.start()
        try {
            val engine = platformHttpEngine()
            val client = HttpClient(engine) { followRedirects = false }
            try {
                val url = "http://127.0.0.1:${server.address.port}"
                withTimeout(15_000) {
                    assertEquals("ok", client.get("$url/ok").bodyAsText())
                    val pending = async { client.get("$url/pending").bodyAsText() }
                    received.await()
                    assertTrue(pending.isActive)
                    pending.cancelAndJoin()
                    assertTrue(pending.isCancelled)
                }
            } finally {
                client.close()
                engine.close()
            }
        } finally {
            release.countDown()
            server.stop(0)
        }
    }

    private fun nonDaemonThreads() = Thread.getAllStackTraces().keys.filter { it.isAlive && !it.isDaemon }
    private fun children() = ProcessHandle.current().descendants().use { it.toList() }

    @Test fun closingDesktopOwnersLeavesNoNewNonDaemonThreadOrChild() = runBlocking<Unit> {
        val before = nonDaemonThreads().toSet()
        val baseline = children().toSet()
        val workers = mutableSetOf<ProcessHandle>()
        val root = Files.createTempDirectory("desktop-shutdown")
        try {
            val owner = withContext(Dispatchers.Main) { sources(root) }
            try {
                withContext(Dispatchers.Main) { owner.applicationSession() }
                val file = Files.write(root.resolve("fixture.pdf"), smallPdf())
                val book = assertNotNull(owner.localImports).import(desktopLocalFileSelection(file))
                val source = owner.options.single { it.source.id == book.id.sourceId }.source
                val pdf = assertNotNull(owner.pdfPreparer)
                withTimeout(30_000) { pdf.awaitClosed() } // Import inspection also opens a worker.
                repeat(3) { index ->
                    val document = pdf.prepare(book, book.resources.single(), owner.loaderFor(source))
                    val active = children().filter { it !in baseline && it.isAlive }
                    assertTrue(active.isNotEmpty(), "Expected an isolated PDF worker")
                    workers.addAll(active)
                    if (index < 2) {
                        document.close()
                        withTimeout(30_000) { pdf.awaitClosed() }
                    } else {
                        // Leave the final document open for ApplicationSources.close().
                        exerciseTransport()
                        withContext(Dispatchers.Main) {
                            assertNotNull(owner.collections).recordOpened(book, 1)
                            assertNotNull(owner.appearance).change(ApplicationThemeMode.DARK)
                            assertNotNull(owner.progress).submit(
                                ReadingProgress(document.progressId, ReadingLocator.Page("pdf-page-0", 0, 0.0), 0.0, 1)
                            )
                        }
                    }
                }
            } finally {
                withContext(Dispatchers.Main) { owner.close() }
                withTimeout(30_000) { owner.awaitProgressClosed() }
            }
            assertFalse(assertNotNull(owner.collections).historyFailed.value)
            assertFalse(assertNotNull(owner.appearance).saveFailed.value)
            assertFalse(assertNotNull(owner.progress).saveFailed.value)

            fun survivors(): List<String> {
                val threads = nonDaemonThreads().filterNot { it in before }.map { it.toString() }
                val processes = (workers + children()).filter { it !in baseline && it.isAlive }
                return threads + processes.map { "PID ${it.pid()}" }
            }
            val stopped = withTimeoutOrNull(15_000) {
                while (survivors().isNotEmpty()) delay(50)
                true
            }
            assertTrue(stopped == true, "Still alive after closing ApplicationSources: ${survivors()}")
        } finally {
            root.toFile().deleteRecursively()
        }
    }
}
