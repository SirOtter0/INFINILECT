// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 SirOtter0 and INFINILECT contributors.
package org.infinilect.app.reader.pdf

import java.io.*
import java.nio.ByteBuffer
import java.nio.file.Path
import java.util.concurrent.LinkedBlockingQueue
import kotlin.system.exitProcess
import org.infinilect.core.*

internal const val PDF_WORKER_ARGUMENT = "--pdf-worker"
internal const val PDF_WORKER_HEAP_PROPERTY = "infinilect.pdf.heap"

/** The packaged launcher is the only Java executable of an installation, so it also starts the
 * worker. Check this before creating any interface, session or storage. */
fun isPdfWorker(arguments: Array<String>): Boolean = arguments.contentEquals(arrayOf(PDF_WORKER_ARGUMENT))
fun runPdfWorker() { PdfWorker.main(emptyArray()) }

/** Frames are magic, operation, payload length and payload. Both sides check the length against
 * what the operation allows before allocating. Only one request is outstanding at a time. */
internal object PdfWorkerProtocol {
    const val OPEN = 1
    const val RENDER = 2
    const val FAILED = 3
    const val EXIT_MEMORY = 30
    const val EXIT_ERROR = 31
    const val EXIT_ORPHAN = 32
    const val EXIT_HEAP = 33
    const val REQUEST_BYTES = 128 * 1024
    const val PAGES_BYTES = Int.SIZE_BYTES + PdfLimits.PAGES * 2 * Double.SIZE_BYTES
    private const val MAGIC = 0x49504446

    class Frame(val operation: Int, val payload: ByteBuffer)

    fun write(output: DataOutputStream, operation: Int, payload: ByteArray) {
        output.writeInt(MAGIC); output.writeInt(operation); output.writeInt(payload.size)
        output.write(payload); output.flush()
    }
    fun read(input: DataInputStream, maximum: Int): Frame {
        if (input.readInt() != MAGIC) throw IOException("Unexpected PDF worker frame")
        val operation = input.readInt()
        val length = input.readInt()
        if (length !in 0..maximum) throw IOException("Unexpected PDF worker frame length")
        return Frame(operation,ByteBuffer.wrap(ByteArray(length).also(input::readFully)))
    }
}

/** Child process that owns every PDFBox and Java2D object of one document. It answers requests on
 * standard output and never outlives its parent. It is a separate failure domain with a bounded
 * heap, not a sandbox: it keeps the user's file and network permissions. */
internal object PdfWorker {
    @JvmStatic fun main(arguments: Array<String>) {
        val output = DataOutputStream(BufferedOutputStream(FileOutputStream(FileDescriptor.out)))
        val input = DataInputStream(BufferedInputStream(FileInputStream(FileDescriptor.`in`)))
        System.setOut(System.err) // A stray print must not corrupt the frames.
        // Fail closed when the heap limit did not reach this process.
        val heap = System.getProperty(PDF_WORKER_HEAP_PROPERTY)?.toLongOrNull()
        if (heap == null || Runtime.getRuntime().maxMemory() > heap * 1024 * 1024) halt(PdfWorkerProtocol.EXIT_HEAP)
        val requests = LinkedBlockingQueue<PdfWorkerProtocol.Frame>()
        // Stays responsive during a stuck render: a parent that exits or crashes closes this pipe.
        Thread({
            try { while (true) requests.add(PdfWorkerProtocol.read(input,PdfWorkerProtocol.REQUEST_BYTES)) }
            catch (_: Throwable) { halt(PdfWorkerProtocol.EXIT_ORPHAN) }
        },"pdf-worker-input").apply { isDaemon = true; start() }
        try { serve(requests,output) }
        catch (_: OutOfMemoryError) { halt(PdfWorkerProtocol.EXIT_MEMORY) }
        catch (_: Throwable) { halt(PdfWorkerProtocol.EXIT_ERROR) }
    }

    private fun serve(requests: LinkedBlockingQueue<PdfWorkerProtocol.Frame>, output: DataOutputStream) {
        var document: PdfEngineDocument? = null
        while (true) {
            val request = requests.take()
            val answer = try {
                when (request.operation) {
                    PdfWorkerProtocol.OPEN -> {
                        check(document == null)
                        pdfBoxEngine().open(Path.of(Charsets.UTF_8.decode(request.payload).toString())).also { document = it }.pages.encode()
                    }
                    PdfWorkerProtocol.RENDER -> {
                        val index = request.payload.getInt()
                        val raster = checkNotNull(document).render(index,PdfRenderSize(request.payload.getInt(),request.payload.getInt()))
                        try { raster.encode() } finally { raster.close() }
                    }
                    else -> error("Unknown PDF worker request")
                }
            } catch (error: PdfException) {
                PdfWorkerProtocol.write(output,PdfWorkerProtocol.FAILED,ByteBuffer.allocate(Int.SIZE_BYTES).putInt(error.failure.ordinal).array())
                continue
            }
            // Any other Throwable ends this process. Its state is no longer trusted.
            PdfWorkerProtocol.write(output,request.operation,answer)
        }
    }
    private fun List<PdfPageGeometry>.encode(): ByteArray =
        ByteBuffer.allocate(Int.SIZE_BYTES + size * 2 * Double.SIZE_BYTES).putInt(size).also { buffer ->
            forEach { buffer.putDouble(it.widthPoints).putDouble(it.heightPoints) }
        }.array()
    private fun PdfRaster.encode(): ByteArray =
        ByteBuffer.allocate((2 + argb.size) * Int.SIZE_BYTES).putInt(size.width).putInt(size.height).also { it.asIntBuffer().put(argb) }.array()

    private fun halt(code: Int): Nothing {
        Runtime.getRuntime().halt(code)
        exitProcess(code)
    }
}
