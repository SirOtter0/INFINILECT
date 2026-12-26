// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 SirOtter0 and INFINILECT contributors.
package org.infinilect.app.reader.pdf

import java.io.*
import java.nio.ByteBuffer
import java.nio.file.Path
import java.util.concurrent.*
import org.infinilect.core.*

internal actual fun platformPdfEngine(): PdfEngine = IsolatedPdfEngine()

/** Runs PDFBox in one child process per open document. Exhausting its heap, crashing or missing a
 * deadline ends that process and reports a [PdfFailure]; the application and other documents
 * continue. The next render starts a new process from the same private spool. */
internal class IsolatedPdfEngine(
    private val heapMegabytes: Int = 1024,
    // Windows Server took 48.7 s for a cold first page, so these only stop work that is really stuck.
    private val openMillis: Long = 120_000,
    private val renderMillis: Long = 120_000,
    // Quick page turns cancel renders that are about to finish. Waiting briefly keeps the process warm.
    private val cancelMillis: Long = 1_000,
    private val onStart: (ProcessHandle) -> Unit = {},
) : PdfEngine {
    override val interruptible get() = true
    override fun open(path: Path): PdfEngineDocument = Document(path)

    private inner class Document(private val path: Path) : PdfEngineDocument {
        private var worker: Worker? = null
        override val pages: List<PdfPageGeometry> = start()

        private fun start(): List<PdfPageGeometry> {
            val started = Worker()
            try { return started.open(path).also { worker = started } }
            catch (error: Throwable) { started.stop(); throw error }
        }
        override fun render(index: Int, size: PdfRenderSize): PdfRaster {
            if (index !in pages.indices) throw PdfException(PdfFailure.PAGE_INDEX)
            if (worker?.running != true) {
                close()
                if (start() != pages) { close(); throw PdfException(PdfFailure.RENDER) }
            }
            return checkNotNull(worker).render(index,size)
        }
        override fun close() { worker?.stop(); worker = null }
    }

    /** Used by one thread at a time, under FilePdfPreparer's engine lock. */
    private inner class Worker {
        private val process: Process
        private val output: DataOutputStream
        private val input: DataInputStream
        private var stopped = false
        val running get() = !stopped && process.isAlive

        init {
            process = try { pdfWorkerProcess(heapMegabytes).start() }
            catch (_: IOException) { throw PdfException(PdfFailure.RENDER) }
            output = DataOutputStream(BufferedOutputStream(process.outputStream))
            input = DataInputStream(BufferedInputStream(process.inputStream))
            onStart(process.toHandle())
        }

        fun open(path: Path): List<PdfPageGeometry> {
            val answer = request(PdfWorkerProtocol.OPEN,path.toString().encodeToByteArray(),PdfWorkerProtocol.PAGES_BYTES,openMillis,PdfFailure.MALFORMED)
            return decoded {
                val count = answer.getInt()
                PdfLimits.pageCount(count)
                if (answer.remaining() != count * 2 * Double.SIZE_BYTES) throw IOException("Unexpected PDF page list")
                List(count) { PdfPageGeometry(answer.getDouble(),answer.getDouble()) }
            }
        }
        fun render(index: Int, size: PdfRenderSize): PdfRaster {
            val payload = ByteBuffer.allocate(3 * Int.SIZE_BYTES).putInt(index).putInt(size.width).putInt(size.height).array()
            val answer = request(PdfWorkerProtocol.RENDER,payload,(2 + size.width * size.height) * Int.SIZE_BYTES,renderMillis,PdfFailure.RENDER)
            return decoded {
                val actual = PdfRenderSize(answer.getInt(),answer.getInt())
                if (actual.width > size.width || actual.height > size.height || answer.remaining() != actual.width * actual.height * Int.SIZE_BYTES)
                    throw IOException("Unexpected PDF raster")
                PdfRaster(actual,IntArray(actual.width * actual.height).also { answer.asIntBuffer().get(it) })
            }
        }
        /** An answer that does not match its request means the process is not trustworthy. */
        private fun <T> decoded(read: () -> T): T = try { read() } catch (_: Exception) { stop(); throw PdfException(PdfFailure.RENDER) }

        private fun request(operation: Int, payload: ByteArray, maximum: Int, millis: Long, broken: PdfFailure): ByteBuffer {
            // Pipe reads ignore interruption, so they run on their own thread. Stopping the process ends it.
            val exchange = FutureTask {
                PdfWorkerProtocol.write(output,operation,payload)
                val answer = PdfWorkerProtocol.read(input,maxOf(maximum,Int.SIZE_BYTES))
                when (answer.operation) {
                    operation -> answer.payload
                    PdfWorkerProtocol.FAILED -> throw PdfException(PdfFailure.entries.getOrNull(answer.payload.getInt()) ?: broken)
                    else -> throw IOException("Unexpected PDF worker answer")
                }
            }
            Thread(exchange,"pdf-worker-exchange").apply { isDaemon = true; start() }
            try { return exchange.get(millis,TimeUnit.MILLISECONDS) }
            catch (_: TimeoutException) { stop(); throw PdfException(PdfFailure.LIMIT) }
            catch (error: InterruptedException) {
                try { exchange.get(cancelMillis,TimeUnit.MILLISECONDS) }
                catch (late: ExecutionException) { if (late.cause !is PdfException) stop() }
                catch (_: Exception) { stop() }
                throw error
            } catch (error: ExecutionException) {
                (error.cause as? PdfException)?.let { throw it }
                val code = if (process.waitFor(2,TimeUnit.SECONDS)) process.exitValue() else null
                stop()
                throw PdfException(when (code) {
                    PdfWorkerProtocol.EXIT_MEMORY -> PdfFailure.LIMIT
                    PdfWorkerProtocol.EXIT_ERROR -> broken
                    else -> PdfFailure.RENDER // It never started or was ended from outside: says nothing about the file.
                })
            }
        }

        fun stop() {
            if (stopped) return
            stopped = true
            // Children first: a packaged launcher can run Java in a second process.
            val processes = process.descendants().toList() + process.toHandle()
            processes.forEach { it.destroyForcibly() }
            // The spool is deleted next, so wait until nothing can still hold it open.
            try { processes.forEach { it.onExit().get(5,TimeUnit.SECONDS) } }
            catch (_: InterruptedException) { Thread.currentThread().interrupt() }
            catch (_: Exception) { /* Already gone, or left to the operating system. */ }
            for (stream in listOf(output,input)) try { stream.close() } catch (_: IOException) { /* The pipe is broken. */ }
        }
    }
}

internal fun pdfWorkerProcess(heapMegabytes: Int): ProcessBuilder {
    val builder = ProcessBuilder(workerCommand()).redirectError(ProcessBuilder.Redirect.DISCARD)
    builder.environment().apply {
        // A jpackage launcher marks its children and would then ignore the worker argument.
        // The other variables could override the limits below.
        keys.removeIf { it.startsWith("_JPACKAGE") || it == "_JAVA_OPTIONS" || it == "JDK_JAVA_OPTIONS" }
        // The packaged launcher has no command line for virtual machine options.
        put("JAVA_TOOL_OPTIONS","-Xmx${heapMegabytes}m -D$PDF_WORKER_HEAP_PROPERTY=$heapMegabytes " +
            "-XX:MaxMetaspaceSize=128m -XX:MaxDirectMemorySize=64m -XX:+UseSerialGC -Djava.awt.headless=true")
    }
    return builder
}

/** A packaged installation has no java executable and relaunches itself. Development runs and tests use the current runtime. */
private fun workerCommand(): List<String> {
    val packaged = System.getProperty("jpackage.app-path")
    if (packaged != null) return listOf(ProcessHandle.current().info().command().orElse(packaged),PDF_WORKER_ARGUMENT)
    return listOf(Path.of(System.getProperty("java.home"),"bin","java").toString(),"-cp",System.getProperty("java.class.path"),PdfWorker::class.java.name)
}
