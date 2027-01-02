// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 SirOtter0 and INFINILECT contributors.
package org.infinilect.app.gutenberg

import io.ktor.client.engine.*
import io.ktor.client.request.*
import io.ktor.http.*
import io.ktor.utils.io.InternalAPI
import java.io.IOException
import java.io.OutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.thread
import kotlin.test.*
import kotlinx.coroutines.*
import org.infinilect.app.discovery.*
import org.infinilect.app.downloads.*
import org.infinilect.app.network.platformHttpEngine

/** The adapter on the platform's own HTTP engine and real loopback connections.
 * Only the destination of each request is replaced; no provider is contacted. */
@OptIn(InternalAPI::class)
class GutenbergTransportTest {
    private class Loopback(private val target: Int, private val delegate: HttpClientEngine = platformHttpEngine()) : HttpClientEngineBase("gutenberg-loopback") {
        override val config get() = delegate.config
        override val dispatcher get() = delegate.dispatcher
        override val supportedCapabilities get() = delegate.supportedCapabilities
        override fun close() { super.close(); delegate.close() }
        override suspend fun execute(data: HttpRequestData): HttpResponseData {
            val url = URLBuilder(data.url).apply { protocol = URLProtocol.HTTP; host = "127.0.0.1"; port = target }.build()
            return delegate.execute(HttpRequestData(url, data.method, data.headers, data.body, data.executionContext, data.attributes))
        }
    }
    /** One answer per connection. [file] writes the whole answer for the EPUB. */
    private class Service(private val file: Socket.(OutputStream) -> Unit) : AutoCloseable {
        private val server = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
        private val sockets = CopyOnWriteArrayList<Socket>()
        val port get() = server.localPort
        init { thread(isDaemon = true) { while (true) {
            val socket = try { server.accept() } catch (_: IOException) { return@thread }
            sockets += socket
            thread(isDaemon = true) { try { socket.use(::answer) } catch (_: IOException) {} }
        } } }
        private fun answer(socket: Socket) {
            val head = socket.getInputStream().bufferedReader(Charsets.ISO_8859_1); val target = head.readLine()?.split(' ')?.getOrNull(1) ?: return
            while (!head.readLine().isNullOrEmpty()) Unit
            val output = socket.getOutputStream()
            when {
                target == "/opds/publications?id=84" -> output.reply("application/opds-publication+json", bytes(book()))
                target == "/cache/epub/84/pg84.rdf" -> output.reply("application/rdf+xml", bytes(record()))
                target == "/cache/epub/84/pg84-images-3.epub" -> socket.file(output)
                else -> output.write("HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray())
            }
            output.flush()
        }
        override fun close() { server.close(); sockets.forEach { it.close() } }
    }
    private companion object {
        val epub = gutenbergEpub(); val half = epub.size / 2
        const val EPUB = "application/epub+zip"
        fun OutputStream.head(type: String, framing: String) { write("HTTP/1.1 200 OK\r\nContent-Type: $type\r\n$framing\r\nConnection: close\r\n\r\n".toByteArray()); flush() }
        fun OutputStream.reply(type: String, body: ByteArray, sent: Int = body.size) { head(type, "Content-Length: ${body.size}"); write(body, 0, sent); flush() }
        fun OutputStream.chunk(body: ByteArray, count: Int) { write("${count.toString(16)}\r\n".toByteArray()); write(body, 0, count); write("\r\n".toByteArray()); flush() }
    }
    private fun run(file: Socket.(OutputStream) -> Unit, block: suspend CoroutineScope.(GutenbergSource) -> Unit) = Service(file).use { service ->
        runBlocking { val source = GutenbergSource(Loopback(service.port)); try { withTimeout(20_000) { block(source) } } finally { source.close(); withTimeout(5_000) { source.awaitClosed() } } }
    }

    @Test fun aWholeFileArrivesWithAndWithoutADeclaredSize() {
        run({ it.reply(EPUB, epub) }) { source ->
            val content = source.openDownload(source.downloadOffers(WORK).single())
            assertEquals(epub.size.toLong(), content.sizeBytes); assertContentEquals(epub, content.readAll()); content.close()
        }
        run({ it.head(EPUB, "Transfer-Encoding: chunked"); it.chunk(epub, epub.size); it.write("0\r\n\r\n".toByteArray()) }) { source ->
            val content = source.loadResource(EPUB_RESOURCE); assertNull(content.sizeBytes); assertContentEquals(epub, content.readAll()); content.close()
        }
    }
    @Test fun aConnectionLostHalfwayIsReportedAndNeverTheEndOfTheFile() {
        val breaks = mapOf<String, Socket.(OutputStream) -> Unit>(
            "closed early" to { it.reply(EPUB, epub, half) },
            "reset" to { it.reply(EPUB, epub, half); setSoLinger(true, 0) },
            "last chunk missing" to { it.head(EPUB, "Transfer-Encoding: chunked"); it.chunk(epub, half) },
        )
        for ((name, file) in breaks) run(file) { source ->
            repeat(5) {
                val failure = assertFailsWith<DownloadException>(name) { source.openDownload(source.downloadOffers(WORK).single()).let { content -> try { content.readAll() } finally { content.close() } } }
                assertTrue(failure.failure == DownloadFailure.CONNECTION || failure.failure == DownloadFailure.INCOMPLETE, "$name: ${failure.failure}")
                assertFailsWith<Exception>(name) { source.loadResource(EPUB_RESOURCE).let { content -> try { content.readAll() } finally { content.close() } } }
            }
        }
    }
    @Test fun closingAStalledFileReleasesItsConnection() {
        val released = CompletableDeferred<Unit>()
        run({
            it.reply(EPUB, epub, half)
            // Ends only when the other side lets go of the connection.
            soTimeout = 10_000; try { while (getInputStream().read() >= 0) Unit; released.complete(Unit) } catch (_: java.net.SocketTimeoutException) {} catch (_: IOException) { released.complete(Unit) }
        }) { source ->
            val content = source.loadResource(EPUB_RESOURCE); assertTrue(content.read(ByteArray(16), 0, 16) > 0)
            content.close(); withTimeout(5_000) { released.await() }
        }
    }
}
